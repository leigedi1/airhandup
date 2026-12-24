// 账户系统客户端（登录 / 注册 / 绑定邮箱 / 找回密码 / 云端设备同步）
// 账户服务器地址通过构建时环境变量 AIRHAND_ACCOUNT_URL（来自 git-ignored .env）注入，不硬编码进仓库。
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
}

function loadToken(): string {
  try {
    return globalThis.localStorage?.getItem(TOKEN_KEY) ?? "";
  } catch {
    return "";
  }
}

function loadUser(): AccountUser | null {
  try {
    const raw = globalThis.localStorage?.getItem(USER_KEY);
    return raw ? (JSON.parse(raw) as AccountUser) : null;
  } catch {
    return null;
  }
}

function persistAuth(token: string, user: AccountUser | null) {
  try {
    if (token) globalThis.localStorage?.setItem(TOKEN_KEY, token);
    else globalThis.localStorage?.removeItem(TOKEN_KEY);
    if (user) globalThis.localStorage?.setItem(USER_KEY, JSON.stringify(user));
    else globalThis.localStorage?.removeItem(USER_KEY);
  } catch {
    // ignore storage errors
  }
}

let state: AccountState = {
  token: loadToken(),
  user: loadUser(),
  loading: false,
  smtpConfigured: false,
  syncing: false,
  lastSyncedAt: null,
  modalOpen: false,
};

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
  openModal: () => emit({ modalOpen: true }),
  closeModal: () => emit({ modalOpen: false }),
};

export function useAccount<T>(select: (s: AccountState) => T): T {
  return useSyncExternalStore(accountStore.subscribe, () => select(state));
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  if (!ACCOUNT_URL) {
    throw new Error("未配置账户服务器地址（AIRHAND_ACCOUNT_URL）");
  }
  const headers: Record<string, string> = {
    "Content-Type": "application/json",
    ...((init.headers as Record<string, string>) ?? {}),
  };
  if (state.token) headers.Authorization = `Bearer ${state.token}`;
  const res = await fetch(`${ACCOUNT_URL}${path}`, { ...init, headers });
  const data = (await res.json().catch(() => ({}))) as T & { error?: string };
  if (!res.ok) {
    throw new Error(data.error || `请求失败 (${res.status})`);
  }
  return data;
}

export async function initAccount(): Promise<void> {
  if (!ACCOUNT_URL) return;
  try {
    const h = await request<{ ok: boolean; smtp: boolean }>("/health");
    emit({ smtpConfigured: !!h.smtp });
  } catch {
    // ignore offline check
  }
  if (!state.token) return;
  emit({ loading: true });
  try {
    const data = await request<{ user: AccountUser; smtp: boolean }>("/api/auth/me");
    persistAuth(state.token, data.user);
    emit({ user: data.user, smtpConfigured: !!data.smtp, loading: false });
  } catch {
    persistAuth("", null);
    emit({ token: "", user: null, loading: false });
  }
}

export async function login(account: string, password: string): Promise<AccountUser> {
  const data = await request<{ token: string; user: AccountUser; smtp: boolean }>("/api/auth/login", {
    method: "POST",
    body: JSON.stringify({ account: account.trim(), password }),
  });
  persistAuth(data.token, data.user);
  emit({ token: data.token, user: data.user, smtpConfigured: !!data.smtp });
  return data.user;
}

export async function register(username: string, password: string, email?: string): Promise<AccountUser> {
  const data = await request<{ token: string; user: AccountUser; smtp: boolean }>("/api/auth/register", {
    method: "POST",
    body: JSON.stringify({ username: username.trim(), password, email: email?.trim() || undefined }),
  });
  persistAuth(data.token, data.user);
  emit({ token: data.token, user: data.user, smtpConfigured: !!data.smtp });
  return data.user;
}

export async function logout(): Promise<void> {
  try {
    if (state.token) await request("/api/auth/logout", { method: "POST" });
  } catch {
    // ignore
  }
  persistAuth("", null);
  emit({ token: "", user: null, lastSyncedAt: null });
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

export async function bindEmail(email: string, code?: string): Promise<AccountUser> {
  const data = await request<{ user: AccountUser }>("/api/account/email", {
    method: "POST",
    body: JSON.stringify({ email: email.trim(), code: code?.trim() || "" }),
  });
  persistAuth(state.token, data.user);
  emit({ user: data.user });
  return data.user;
}

export async function changePassword(oldPassword: string, newPassword: string): Promise<void> {
  await request("/api/account/password", {
    method: "POST",
    body: JSON.stringify({ oldPassword, newPassword }),
  });
}

export async function syncWithAccount(
  devices: SavedDevice[],
  localHost?: { server: string; code: string; name: string; os: string } | null,
): Promise<CloudDevice[]> {
  if (!state.token || !state.user || !ACCOUNT_URL) return [];
  emit({ syncing: true });
  try {
    const payload = devices.map((d) => ({
      server: d.server,
      code: d.code,
      name: d.name,
      alias: d.alias,
      os: d.os,
    }));
    if (localHost && localHost.server && localHost.code) {
      payload.push({
        server: localHost.server,
        code: localHost.code,
        name: localHost.name,
        alias: null,
        os: localHost.os,
      });
    }
    const data = await request<{ devices: CloudDevice[] }>("/api/devices/sync", {
      method: "POST",
      body: JSON.stringify({ devices: payload }),
    });
    emit({ lastSyncedAt: Date.now(), syncing: false });
    return data.devices;
  } catch (err) {
    emit({ syncing: false });
    throw err;
  }
}
