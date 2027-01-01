// 账户系统客户端（登录 / 注册 / 绑定邮箱 / 找回密码 / 云端设备同步）
// 账户服务器地址通过构建时环境变量 AIRHAND_ACCOUNT_URL（来自 git-ignored .env）注入，不硬编码进仓库。
import { invoke, isTauri } from "@tauri-apps/api/core";
import { listen } from "@tauri-apps/api/event";
import { compatiblePublisher, fileHeartbeat, type FileStatus, type FileWork } from "./fileLink.ts";
import { useSyncExternalStore } from "react";
import type { SavedDevice } from "./api.ts";

export interface AccountUser {
  id: number;
  username: string;
  email: string;
  emailVerified: boolean;
  createdAt: number;
}

export interface CloudDevice {
  server: string;
  code: string;
  name: string;
  alias: string | null;
  os: string;
  wallpaper?: string;
  updatedAt: number;
}

export interface PasswordCheck {
  ok: boolean;
  lengthOk: boolean;
  hasUpper: boolean;
  hasLower: boolean;
}

/** 密码规则：8~32 位，必须同时包含大写字母和小写字母，特殊符号可有可无 */
export function validatePassword(pw: string): PasswordCheck {
  const lengthOk = pw.length >= 8 && pw.length <= 32;
  const hasUpper = /[A-Z]/.test(pw);
  const hasLower = /[a-z]/.test(pw);
  return { ok: lengthOk && hasUpper && hasLower, lengthOk, hasUpper, hasLower };
}

export function validEmail(email: string): boolean {
  const e = email.trim();
  return e.length > 0 && e.length <= 120 && /^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(e);
}

export function validUsername(username: string): boolean {
  return /^[A-Za-z0-9_.-]{3,32}$/.test(username.trim());
}

const TOKEN_KEY = "airhand.account.token";
const USER_KEY = "airhand.account.user";
const CLOUD_CODES_KEY = "airhand.account.cloudCodes";

function getBaseUrl(): string {
  const raw = (import.meta as { env?: { AIRHAND_ACCOUNT_URL?: string } }).env?.AIRHAND_ACCOUNT_URL ?? "";
  return raw.replace(/\/+$/, "");
}

export const ACCOUNT_URL = getBaseUrl();

interface AccountState {
  token: string;
  user: AccountUser | null;
  loading: boolean;
  smtpConfigured: boolean;
  syncing: boolean;
  lastSyncedAt: number | null;
  modalOpen: boolean;
  fileStatus?: FileStatus | null;
  fileLoginTab?: "login" | "register";
  wallpapers: Record<string, string>;
  cloudCodes: string[];
}

interface HostPresence {
  server: string;
  code: string;
  hostKey: string;
  ticket: string;
}

let hostPresence: HostPresence | undefined;

interface StoredAccount {
  hostPresence?: HostPresence;
  token: string;
  user: AccountUser;
  service?: string;
  cloudCodes?: string[];
  wallpapers?: Record<string, string>;
  proof?: JsonWebKey;
}

let signingKey: Promise<CryptoKeyPair> | undefined;
let savedProof: JsonWebKey | undefined;
let writes = Promise.resolve();

function keyPair(): Promise<CryptoKeyPair> {
  if (!signingKey) {
    const algorithm = { name: "ECDSA", namedCurve: "P-256" };
    const stored = savedProof;
    signingKey = (async () => {
      if (stored) {
        const { kty, crv, x, y } = stored;
        const privateKey = await crypto.subtle.importKey("jwk", stored, algorithm, false, ["sign"]);
        const publicKey = await crypto.subtle.importKey("jwk", { kty, crv, x, y }, algorithm, true, ["verify"]);
        return { privateKey, publicKey };
      }
      const pair = await crypto.subtle.generateKey(algorithm, true, ["sign", "verify"]);
      savedProof = await crypto.subtle.exportKey("jwk", pair.privateKey);
      return pair;
    })();
  }
  return signingKey;
}

async function proofHeaders(method: string, path: string, token: string, body: string) {
  const pair = await keyPair();
  const timestamp = Math.floor(Date.now() / 1000).toString();
  const nonce = crypto.randomUUID();
  const encode = (bytes: ArrayBuffer) => btoa(String.fromCharCode(...new Uint8Array(bytes)));
  const utf8 = new TextEncoder();
  const hash = async (value: string) => encode(await crypto.subtle.digest("SHA-256", utf8.encode(value)));
  const message = [method, path, await hash(token), timestamp, nonce, await hash(body)].join("\n");
  const signature = await crypto.subtle.sign({ name: "ECDSA", hash: "SHA-256" }, pair.privateKey, utf8.encode(message));
  return {
    "X-Airhand-Key": encode(await crypto.subtle.exportKey("spki", pair.publicKey)),
    "X-Airhand-Time": timestamp,
    "X-Airhand-Nonce": nonce,
    "X-Airhand-Proof": "raw." + encode(signature),
  };
}

function updateHostAccount(user: AccountUser | null) {
  void invoke("app_action", { action: { cmd: "setAccountId", id: user ? String(user.id) : null } }).catch(() => {});
}

function clearLegacyAccount() {
  for (const key of [TOKEN_KEY, USER_KEY, CLOUD_CODES_KEY]) globalThis.localStorage?.removeItem(key);
}

let saveFailed = false;
function persistAuth() {
  if (!isTauri()) return;
  const { user, token, cloudCodes, wallpapers } = state;
  const data = token && user
    ? JSON.stringify({ token, user, cloudCodes, wallpapers, proof: savedProof, service: ACCOUNT_URL, hostPresence })
    : "";
  // Serialize writes so a slow device sync cannot overwrite a later logout.
  writes = writes.then(async () => {
    await invoke("account_save", { data });
    clearLegacyAccount();
    saveFailed = false;
  }).catch(() => {
    saveFailed = true;
    console.warn("Could not save account state");
  });
  updateHostAccount(user);
}

function clearSession() {
  signingKey = undefined;
  savedProof = undefined;
  hostPresence = undefined;
  emit({ token: "", user: null, loading: false, syncing: false, lastSyncedAt: null, wallpapers: {}, cloudCodes: [] });
  persistAuth();
}

let state: AccountState = {
  token: "",
  user: null,
  loading: false,
  smtpConfigured: false,
  syncing: false,
  lastSyncedAt: null,
  modalOpen: false,
  wallpapers: {},
  cloudCodes: [],
};

export function canTakeoverCode(code: string): boolean {
  const digits = code.replace(/\D/g, "");
  return !!state.user && !!digits && state.cloudCodes.includes(digits);
}

const listeners = new Set<() => void>();
function emit(patch: Partial<AccountState>) {
  state = { ...state, ...patch };
  for (const l of listeners) l();
}

export const accountStore = {
  get: () => state,
  subscribe: (fn: () => void) => {
    listeners.add(fn);
    return () => listeners.delete(fn);
  },
  openModal: () => emit({ modalOpen: true, fileLoginTab: undefined }),
  closeModal: () => emit({ modalOpen: false }),
};

export function useAccount<T>(select: (s: AccountState) => T): T {
  return useSyncExternalStore(accountStore.subscribe, () => select(state));
}

class AccountError extends Error {
  status: number;
  constructor(message: string, status: number) {
    super(message);
    this.status = status;
  }
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  if (!ACCOUNT_URL) {
    throw new AccountError("账户服务未配置", 0);
  }
  const headers: Record<string, string> = {
    "Content-Type": "application/json",
    ...((init.headers as Record<string, string>) ?? {}),
  };
  if (new URL(ACCOUNT_URL).protocol !== "https:") throw new AccountError("账户连接需要 HTTPS", 0);
  const token = state.token;
  if (token) headers.Authorization = `Bearer ${token}`;
  if (token || path === "/api/auth/login" || path === "/api/auth/register") {
    Object.assign(headers, await proofHeaders(init.method ?? "GET", path, token, String(init.body ?? "")));
  }
  const res = await fetch(`${ACCOUNT_URL}${path}`, {
    ...init, headers, redirect: "error", cache: "no-store", credentials: "omit", referrerPolicy: "no-referrer",
    signal: init.signal ?? AbortSignal.timeout(15000),
  });
  const data = (await res.json()) as T & { error?: string };
  if (token && token !== state.token) throw new AccountError("登录状态已改变", 0);
  if (token && res.status === 401) {
    if (path === "/api/localsendup" || path === "/api/devices/presence" || path.endsWith("/prepare")) {
      // A rejected presence request alone must not sign out the desktop.
      // Only a rejection from the account API invalidates the saved session.
      await request("/api/auth/me", { signal: AbortSignal.timeout(5000) }).catch(() => {});
    } else {
      clearSession();
    }
  }
  if (!res.ok) {
    throw new AccountError(data.error || `请求失败 (${res.status})`, res.status);
  }
  return data;
}

async function restoreAccount() {
  if (!isTauri()) return;
  const raw = await invoke<string>("account_load");
  const stored: StoredAccount = raw ? JSON.parse(raw) : {
    token: globalThis.localStorage?.getItem(TOKEN_KEY),
    user: JSON.parse(globalThis.localStorage?.getItem(USER_KEY) ?? "null"),
    cloudCodes: JSON.parse(globalThis.localStorage?.getItem(CLOUD_CODES_KEY) ?? "[]"),
  };
  if (!stored.token || !stored.user || (stored.service && stored.service !== ACCOUNT_URL)) return;
  savedProof = stored.proof;
  hostPresence = stored.hostPresence;
  emit({
    token: stored.token, user: stored.user,
    cloudCodes: stored.cloudCodes ?? [], wallpapers: stored.wallpapers ?? {},
  });
  // Save the upgrade key before the first authenticated request binds this session.
  await keyPair();
  if (stored.proof && stored.service === ACCOUNT_URL) {
    updateHostAccount(stored.user);
    clearLegacyAccount();
  } else {
    persistAuth();
    await writes;
  }
}

let restoring: Promise<void> | undefined;
export async function initAccount(): Promise<AccountUser | null> {
  restoring ??= restoreAccount().catch(() => {});
  await restoring;
  if (!ACCOUNT_URL) return state.user;
  if (!state.token) {
    try {
      const h = await request<{ smtp: boolean }>("/health");
      if (!state.token) emit({ smtpConfigured: !!h.smtp });
    } catch {
      // Optional when offline.
    }
    return null;
  }
  emit({ loading: true });
  try {
    const data = await request<{ user: AccountUser; smtp: boolean }>("/api/auth/me");
    const changed = JSON.stringify(data.user) !== JSON.stringify(state.user);
    emit({ user: changed ? data.user : state.user, smtpConfigured: !!data.smtp });
    if (changed || saveFailed) persistAuth();
  } catch {
    // A transient failure keeps the cached profile and covers.
  } finally {
    emit({ loading: false });
  }
  return state.user;
}

let cachedOsWallpaper: Promise<string> | undefined;
export function getLocalOsWallpaperDataUrl(): Promise<string> {
  return cachedOsWallpaper ??= loadOsWallpaper();
}

async function loadOsWallpaper(): Promise<string> {
  if (!isTauri()) return "";
  let bmp: ImageBitmap | undefined;
  try {
    const buf = await invoke<ArrayBuffer>("os_wallpaper");
    if (!buf?.byteLength) return "";
    bmp = await createImageBitmap(new Blob([buf]));
    const canvas = document.createElement("canvas");
    const w = canvas.width = 640;
    const h = canvas.height = 360;
    const ctx = canvas.getContext("2d");
    if (!ctx) return "";
    const scale = Math.max(w / bmp.width, h / bmp.height);
    const sw = w / scale;
    const sh = h / scale;
    ctx.drawImage(bmp, (bmp.width - sw) / 2, (bmp.height - sh) / 2, sw, sh, 0, 0, w, h);
    return canvas.toDataURL("image/jpeg", 0.75);
  } catch {
    return "";
  } finally {
    bmp?.close();
  }
}

export async function login(account: string, password: string): Promise<AccountUser> {
  const data = await request<{ token: string; user: AccountUser; smtp: boolean }>("/api/auth/login", {
    method: "POST",
    body: JSON.stringify({ account: account.trim(), password }),
  });
  hostPresence = undefined;
  emit({ token: data.token, user: data.user, smtpConfigured: !!data.smtp, cloudCodes: [], wallpapers: {} });
  persistAuth();
  await writes;
  return data.user;
}

export async function register(username: string, password: string, email?: string): Promise<AccountUser> {
  const data = await request<{ token: string; user: AccountUser; smtp: boolean }>("/api/auth/register", {
    method: "POST",
    body: JSON.stringify({ username: username.trim(), password, email: email?.trim() || undefined }),
  });
  hostPresence = undefined;
  emit({ token: data.token, user: data.user, smtpConfigured: !!data.smtp, cloudCodes: [], wallpapers: {} });
  persistAuth();
  await writes;
  return data.user;
}

export async function logout(): Promise<void> {
  try {
    if (state.token) await request("/api/auth/logout", { method: "POST" });
  } catch {
    // ignore
  }
  clearSession();
  await writes;
}

export async function sendEmailCode(email: string, purpose: "reset" | "bind"): Promise<number> {
  const data = await request<{ ok: boolean; cooldown: number }>("/api/auth/send-code", {
    method: "POST",
    body: JSON.stringify({ email: email.trim(), purpose }),
  });
  return data.cooldown || 60;
}

export async function resetPassword(email: string, code: string, newPassword: string): Promise<void> {
  await request("/api/auth/reset-password", {
    method: "POST",
    body: JSON.stringify({ email: email.trim(), code: code.trim(), newPassword }),
  });
}

export async function bindEmail(email: string, code: string, password: string): Promise<AccountUser> {
  const data = await request<{ user: AccountUser }>("/api/account/email", {
    method: "POST",
    body: JSON.stringify({ email: email.trim(), code: code.trim(), password }),
  });
  emit({ user: data.user });
  persistAuth();
  return data.user;
}

/** A permit is valid for a single handshake or command. It never becomes a local pairing. */
export async function prepareAccess(server: string, code: string, controllerKey: string, action: string,
                                    takeover = false) {
  if (!state.user || !state.token || !/^[0-9a-f]{64}$/i.test(controllerKey)) return null;
  const route = action === "privacyOn" || action === "privacyOff" ? "privacy" : "access";
  const data = await request<{ hostKey?: string }>(`/api/${route}/prepare`, {
    method: "POST", body: JSON.stringify({ server, code, controllerKey, action, takeover }),
    signal: AbortSignal.timeout(4000),
  });
  return data.hostKey && /^[0-9a-f]{64}$/i.test(data.hostKey) ? data.hostKey : null;
}

export async function connectionKey(link: { controllerPublicKey(): Promise<string> },
    server: string, code: string, pinned: string | null, action: string, takeover = false) {
  const token = state.token;
  if (!token || !state.user) return pinned;
  const cloud = await link.controllerPublicKey()
    .then(key => prepareAccess(server, code, key, action, takeover)).catch(() => null);
  if (token !== state.token) throw { kind: "pairingRequired" };
  if (cloud && pinned && pinned.toLowerCase() !== cloud.toLowerCase()) throw { kind: "hostKeyChanged" };
  return pinned || cloud;
}

/** Same-account authorization only covers this timer. Never save the response as a pairing. */
export async function prepareShutdownTimer(server: string, code: string, controllerKey: string, minutes: number) {
  if (!state.user || !state.token || !/^[0-9a-f]{64}$/i.test(controllerKey)) return null;
  const data = await request<{ hostKey?: string }>("/api/timer/prepare", {
    method: "POST", body: JSON.stringify({ server, code, controllerKey, minutes }),
    signal: AbortSignal.timeout(4000),
  });
  return data.hostKey && /^[0-9a-f]{64}$/i.test(data.hostKey) ? data.hostKey : null;
}

export async function changePassword(oldPassword: string, newPassword: string): Promise<void> {
  await request("/api/account/password", {
    method: "POST",
    body: JSON.stringify({ oldPassword, newPassword }),
  });
}

export async function accountPresence(server: string, signal: AbortSignal) {
  const result = await request<{ devices: { server: string; code: string; online: boolean }[] }>(
    "/api/devices/presence", { signal: AbortSignal.any([signal, AbortSignal.timeout(5000)]) },
  );
  return new Map(result.devices
    .filter(d => d.server === server && typeof d.online === "boolean")
    .map(d => [d.code, d.online] as const));
}

export async function syncWithAccount(
  devices: SavedDevice[],
  localHost?: { server: string; code: string; name: string; os: string; wallpaper?: string; hostKey?: string | null } | null,
): Promise<CloudDevice[]> {
  if (!state.token || !state.user || !ACCOUNT_URL || state.syncing) return [];
  const session = state.token;
  emit({ syncing: true });
  try {
    const payload: Array<{
      server: string;
      code: string;
      name: string;
      alias: string | null;
      os: string;
      isSelf: boolean;
      hostKey?: string;
      presenceHash?: string;
      wallpaper?: string;
    }> = devices.map((d) => ({
      server: d.server,
      code: d.code,
      name: d.name,
      alias: d.alias,
      os: d.os,
      isSelf: false,
    }));
    let publication = hostPresence;
    if (localHost && localHost.server && localHost.code) {
      let presenceHash: string | undefined;
      if (isTauri() && localHost.hostKey) {
        const { server, code, hostKey } = localHost;
        if (!publication || publication.server !== server || publication.code !== code || publication.hostKey !== hostKey) {
          publication = { server, code, hostKey, ticket: crypto.randomUUID() };
        }
        const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(publication.ticket));
        presenceHash = Array.from(new Uint8Array(digest), n => n.toString(16).padStart(2, "0")).join("");
      }
      payload.push({
        presenceHash,
        server: localHost.server,
        code: localHost.code,
        name: localHost.name,
        alias: null,
        os: localHost.os,
        isSelf: true,
        hostKey: localHost.hostKey || undefined,
        wallpaper: localHost.wallpaper || undefined,
      });
    }
    if (state.token !== session) return [];
    const data = await request<{ devices: CloudDevice[] }>("/api/devices/sync", {
      method: "POST",
      body: JSON.stringify({ devices: payload }),
    });
    const wallpapers: Record<string, string> = {};
    const cloudCodes: string[] = [];
    for (const d of data.devices) {
      if (d.code) cloudCodes.push(d.code.replace(/\D/g, ""));
      if (d.wallpaper && /^data:image\/(jpeg|png|webp);base64,/.test(d.wallpaper)) wallpapers[`${d.server}/${d.code}`] = d.wallpaper;
    }
    // 封面可能有数 MB。内容不变时不再序列化、跨进程发送和加密写入。
    const keys = Object.keys(wallpapers);
    const sameCovers = keys.length === Object.keys(state.wallpapers).length &&
      keys.every((key) => wallpapers[key] === state.wallpapers[key]);
    const sameCodes = cloudCodes.length === state.cloudCodes.length &&
      cloudCodes.every((code, index) => code === state.cloudCodes[index]);
    emit({
      lastSyncedAt: Date.now(), syncing: false,
      wallpapers: sameCovers ? state.wallpapers : wallpapers,
      cloudCodes: sameCodes ? state.cloudCodes : cloudCodes,
    });
    const changed = publication !== hostPresence;
    hostPresence = publication;
    if (changed || !sameCovers || !sameCodes || saveFailed) persistAuth();
    return data.devices;
  } catch (err) {
    emit({ syncing: false });
    throw err;
  }
}

// Only the main account client holds the installation key and bearer token.
// Native pipe heartbeats wake a hidden window. No permanent browser timer.
export function startFileLink() {
  if (!isTauri() || !/Windows/i.test(navigator.userAgent)) return;
  const exchange = (report: object) => invoke<FileWork | null>("localsendup_poll", { report });
  const link = fileHeartbeat({
    exchange: async (report) => {
      await restoring;
      const work = await exchange(report);
      if (!Object.keys(report).length || "logout" in report) {
        const status = work?.status ?? null;
        if (state.fileStatus !== status) emit({ fileStatus: status });
      }
      return work;
    },
    current: () => state.token && state.user ? { id: state.user.id, username: state.user.username } : null,
    prompt: (fileLoginTab) => emit({ modalOpen: true, fileLoginTab }),
    check: async () => (await request<{user: AccountUser}>("/api/auth/me", { signal: AbortSignal.timeout(5000) })).user.id,
    publish: compatiblePublisher((offer) => request<{ account: number; peers: unknown[] }>("/api/localsendup", {
      method: "POST", body: JSON.stringify({ offer }), signal: AbortSignal.timeout(5000),
    }), () => state.token),
  });
  let token = state.token;
  const unsubscribe = accountStore.subscribe(() => {
    if (token === state.token) return;
    const changed = !!token;
    token = state.token;
    if (changed) link.invalidate();
    void link.tick();
  });
  const tick = () => { void link.tick(); };
  const listener = listen("localsendup-tick", tick).catch(() => {
    // A WebView listener setup failure must not disable discovery until restart.
    // This only polls the local command. An idle link sends no account requests.
    const timer = setInterval(tick, 2000);
    return () => clearInterval(timer);
  });
  void listener.then(tick);
  return () => {
    link.dispose();
    unsubscribe();
    void listener.then((unlisten) => unlisten()).catch(() => {});
  };
}
