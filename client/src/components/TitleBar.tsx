// Adaptive UU Remote-style top bar / window titlebar.
// Home/Settings mode: Brand + background session pills + connect (+) + status + settings + window controls.
// Active session mode: Logo + device name + shield + browser-style display/session tabs + (+) + signal/timer + mic + Control Center + window controls.
import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { closeTab, fmtCode, setAutoHostMute, setAutoPrivacy, syncAccountDevices } from "../lib/actions";
import { useT } from "../lib/i18n";
import { NATIVE_WINDOW_BUTTONS } from "../lib/platform";
import type { RemoteSession } from "../lib/session";
import {
  controlledBy,
  isBuiltinServer,
  isDesktop,
  serverStatus,
  showGrid,
  store,
  useSession,
  useSessionTitle,
  useStore,
  visibleRelay,
  type Session,
} from "../lib/store";
import { useAccount, accountStore, logout } from "../lib/account";
import {
  IconAccount,
  IconAppWindow,
  IconClose,
  IconExtension,
  IconEye,
  IconGrid,
  IconLogOut,
  IconMic,
  IconMicOff,
  IconMonitor,
  IconPlus,
  IconRefresh,
  IconSettings,
  IconShield,
  IconShieldCheck,
  IconSliders,
  IconTerminal,
  IconVolume,
  IconVolumeOff,
  IconWinClose,
  IconWinMaximize,
  IconWinMinimize,
  IconWinRestore,
} from "./Icons";
import { Logo } from "./Logo";
import { fmtKbps } from "./QualityPanel";
import { CODEC_LABEL } from "../lib/presets";
import { QuickRelayPopover } from "./QuickRelayPopover";

/** 按下标题栏里的按钮时不抢走远程画面或输入框的焦点 */
const keepFocus = (e: React.MouseEvent) => e.preventDefault();

/** 00:00:11 格式的会话时长 */
export function formatDuration(ms: number): string {
  const total = Math.max(0, Math.floor(ms / 1000));
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = total % 60;
  return [h, m, s].map((v) => String(v).padStart(2, "0")).join(":");
}

/** 跟踪会话进入 live 后的持续时间（每秒刷新） */
export function useSessionElapsed(s: RemoteSession | undefined): string {
  const startedRef = useRef<{ id: string; at: number } | null>(null);
  const [, setTick] = useState(0);
  const live = s?.state === "live";
  const id = s?.id ?? "";

  useEffect(() => {
    if (!live || !id) {
      startedRef.current = null;
      return;
    }
    if (!startedRef.current || startedRef.current.id !== id) {
      startedRef.current = { id, at: Date.now() };
    }
    const timer = window.setInterval(() => setTick((n) => n + 1), 1000);
    return () => window.clearInterval(timer);
  }, [live, id]);

  if (!live || !startedRef.current || startedRef.current.id !== id) return "00:00:00";
  return formatDuration(Date.now() - startedRef.current.at);
}

/** 四格信号强度图标 + 会话时长（点击弹出网络与编解码详情卡片） */
export function SignalTimer({ s }: { s: RemoteSession }) {
  useSession(s);
  const elapsed = useSessionElapsed(s);
  const showHud = useStore((st) => st.showHud);
  const appVer = useStore((st) => st.app?.version ?? "1.0.0");
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onDown = (e: MouseEvent) => {
      if (!ref.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    window.addEventListener("mousedown", onDown);
    window.addEventListener("keydown", onKey);
    return () => {
      window.removeEventListener("mousedown", onDown);
      window.removeEventListener("keydown", onKey);
    };
  }, [open]);

  const st = s.stats;
  const rtt = st.rttMs != null ? Math.round(st.rttMs) : null;
  const level = rtt == null ? 0 : rtt < 50 ? 4 : rtt < 100 ? 3 : rtt < 180 ? 2 : 1;
  const tone = rtt == null ? "muted" : rtt < 60 ? "good" : rtt < 150 ? "ok" : "bad";
  const bars = (
    <svg width="16" height="12" viewBox="0 0 16 12" aria-hidden="true">
      <rect x="0" y="8" width="2.8" height="4" rx="1" className={level >= 1 ? "lit" : ""} />
      <rect x="4.3" y="5.5" width="2.8" height="6.5" rx="1" className={level >= 2 ? "lit" : ""} />
      <rect x="8.6" y="3" width="2.8" height="9" rx="1" className={level >= 3 ? "lit" : ""} />
      <rect x="12.9" y="0.5" width="2.8" height="11.5" rx="1" className={level >= 4 ? "lit" : ""} />
    </svg>
  );

  return (
    <div className="uu-sig-anchor" ref={ref} data-tauri-drag-region="false">
      <button
        type="button"
        className={`uu-signal-timer uu-signal-btn ${tone} ${open ? "open" : ""}`}
        title={rtt != null ? `网络延时：${rtt} ms` : "网络状态"}
        aria-expanded={open}
        onMouseDown={keepFocus}
        onClick={() => setOpen((o) => !o)}
      >
        {bars}
        <span className="uu-timer">{elapsed}</span>
      </button>
      {open && (
        <div className="uu-stats-popover" role="dialog" aria-label="网络与画面状态">
          <div className="uu-sp-head">
            <span className={`uu-signal-timer ${tone}`}>{bars}</span>
            <span>网络延时：{rtt != null ? `${rtt} ms` : "—"}</span>
          </div>
          <div className="uu-sp-group">
            <div className="uu-sp-row"><span>帧延时：</span><span>{s.syncActive ? `${Math.round(s.syncStats.videoDelayMs)} ms` : "—"}</span></div>
            <div className="uu-sp-row"><span>帧率：</span><span>{Math.round(st.fps)} fps</span></div>
            <div className="uu-sp-row"><span>带宽占用：</span><span>{fmtKbps(st.kbps)}</span></div>
            <div className="uu-sp-row"><span>分辨率：</span><span>{st.width > 0 ? `${st.width}×${st.height}` : "—"}</span></div>
          </div>
          <div className="uu-sp-sep" />
          <div className="uu-sp-group">
            <div className="uu-sp-row"><span>加密通道：</span><span>{st.direct === true ? "UDP P2P" : st.direct === false ? "中转转发" : "—"}</span></div>
            <div className="uu-sp-row"><span>被控端系统：</span><span>{s.hostOs || "—"}</span></div>
            <div className="uu-sp-row"><span>客户端版本：</span><span>{appVer}</span></div>
          </div>
          <div className="uu-sp-sep" />
          <div className="uu-sp-group">
            <div className="uu-sp-row"><span>编解码器：</span><span>{s.encoder ? (s.encoder.hardware ? "硬件编码" : "软件编码") : "—"}</span></div>
            <div className="uu-sp-row"><span>编码模式：</span><span>{s.encoder ? CODEC_LABEL[s.encoder.codec] : "—"}</span></div>
          </div>
          <div className="uu-sp-sep" />
          <label className="uu-sp-toggle">
            <span>右下角性能浮窗</span>
            <input
              type="checkbox"
              className="switch"
              checked={showHud}
              onChange={(e) => store.setShowHud(e.target.checked)}
            />
          </label>
        </div>
      )}
    </div>
  );
}

export function TitleBar() {
  const view = useStore((s) => s.view);
  const sessions = useStore((s) => s.sessions);
  const active = sessions.find((s) => s.id === view);

  if (active) {
    return <SessionTitleBar active={active} sessions={sessions} />;
  }
  return <HomeTitleBar sessions={sessions} />;
}

// ───────────────────────── 主页 / 设置模式 ─────────────────────────

function HomeTitleBar({ sessions }: { sessions: Session[] }) {
  const t = useT();
  const view = useStore((s) => s.view);
  const grid = useStore(showGrid);
  const web = api.kind === "web";

  return (
    <header
      className={`titlebar uu-titlebar-home ${NATIVE_WINDOW_BUTTONS ? "native-buttons" : ""}`}
      data-tauri-drag-region="deep"
    >
      <div className="uu-tb-left">
        <button
          type="button"
          className="uu-brand-btn"
          title={t(web ? "tabs.home" : "tabs.homeTip")}
          data-tauri-drag-region="false"
          onMouseDown={keepFocus}
          onClick={store.goHome}
        >
          <Logo size={20} />
          <span className="uu-brand-name">Airhandup</span>
        </button>

        {grid && (
          <button
            type="button"
            className={`uu-bg-pill ${view === "grid" ? "active" : ""}`}
            title={t("tabs.grid")}
            data-tauri-drag-region="false"
            onMouseDown={keepFocus}
            onClick={() => store.setView("grid")}
          >
            <IconGrid size={14} />
            <span>{sessions.filter(isDesktop).length}</span>
          </button>
        )}

        {sessions.length > 0 && (
          <div className="uu-bg-sessions" data-tauri-drag-region="false">
            {sessions.map((s) => (
              <BgSessionPill key={s.id} s={s} active={view === s.id} />
            ))}
          </div>
        )}
      </div>

      <div className="title-actions" data-tauri-drag-region="false">
        <ControlledIndicator />
        <ServerIndicator />
        <AccountButton />
      </div>
      {api.frame && !NATIVE_WINDOW_BUTTONS && <WindowButtons />}
    </header>
  );
}

function BgSessionPill({ s, active }: { s: Session; active: boolean }) {
  const t = useT();
  useSession(s);
  const name = useSessionTitle(s);
  return (
    <span className={`uu-bg-pill ${active ? "active" : ""}`}>
      <button
        type="button"
        className="uu-bg-pill-main"
        title={`${name} · ${fmtCode(s.code)}`}
        onMouseDown={keepFocus}
        onClick={() => store.setView(s.id)}
      >
        <span className={`dot ${s.state}`} />
        <span className="ellipsis">{name}</span>
      </button>
      <button
        type="button"
        className="uu-bg-pill-close"
        aria-label={t("tabs.closeSession")}
        onMouseDown={keepFocus}
        onClick={() => closeTab(s.id)}
      >
        <IconClose size={11} />
      </button>
    </span>
  );
}

// ───────────────────────── 会话模式（图二顶部栏） ─────────────────────────

function SessionTitleBar({ active, sessions }: { active: Session; sessions: Session[] }) {
  const t = useT();
  useSession(active);
  const title = useSessionTitle(active);
  const desktop = isDesktop(active) ? active : null;
  const controlCenterOpen = useStore((s) => s.controlCenterOpen);
  const safetyTitle = desktop?.safety
    ? `${t("session.safety", { code: desktop.safety })} · ${fmtCode(active.code)}`
    : fmtCode(active.code);

  const showDisplayTabs =
    desktop !== null &&
    desktop.displays.length > 1 &&
    !desktop.allDisplays &&
    !desktop.application &&
    !desktop.extension;

  const activeTabLabel = desktop
    ? desktop.application
      ? desktop.appWindow?.title ?? t("connect.application")
      : desktop.extension
        ? `${t("connect.extension")} · ${desktop.extension.width}×${desktop.extension.height}`
        : (() => {
            const cur = desktop.displays[desktop.currentDisplay];
            const info = cur?.width && cur?.height ? ` (${cur.width}×${cur.height})` : cur?.name ? ` (${cur.name})` : "";
            return `${t("session.display", { n: desktop.currentDisplay + 1 })}${info}`;
          })()
    : title;

  return (
    <header
      className={`titlebar uu-titlebar-session ${NATIVE_WINDOW_BUTTONS ? "native-buttons" : ""}`}
      data-tauri-drag-region="deep"
    >
      <div className="uu-sess-left">
        <div className="uu-sess-brand-wrap" data-tauri-drag-region="false">
          <button
            type="button"
            className="uu-sess-brand"
            title={t("tabs.homeTip")}
            onMouseDown={keepFocus}
            onClick={store.goHome}
          >
            <Logo size={18} />
            <span className="uu-sess-device ellipsis">{title}</span>
          </button>
          {desktop ? (
            <SecurityShieldButton s={desktop} safetyTitle={safetyTitle} />
          ) : (
            <span className="uu-sess-shield" title={safetyTitle}>
              <IconShieldCheck size={14} />
            </span>
          )}
        </div>

        <div className="uu-sess-tabs" data-tauri-drag-region="false">
          {showDisplayTabs && desktop
            ? desktop.displays.map((d) => {
                const isCur = d.index === desktop.currentDisplay;
                return (
                  <button
                    key={d.index}
                    type="button"
                    className={`uu-sess-tab ${isCur ? "active" : ""}`}
                    onMouseDown={keepFocus}
                    onClick={() => {
                      desktop.selectDisplay(d.index);
                      desktop.focus();
                    }}
                  >
                    <IconMonitor size={14} />
                    <span className="ellipsis">
                      {t("session.display", { n: d.index + 1 })}
                      {d.width > 0 ? ` (${d.width}×${d.height})` : ""}
                    </span>
                  </button>
                );
              })
            : (
              <div className="uu-sess-tab active">
                {active.kind === "terminal" ? (
                  <IconTerminal size={14} />
                ) : desktop?.application ? (
                  <IconAppWindow size={14} />
                ) : desktop?.extension ? (
                  <IconExtension size={14} />
                ) : desktop?.viewOnly ? (
                  <IconEye size={14} />
                ) : (
                  <IconMonitor size={14} />
                )}
                <span className="ellipsis">{activeTabLabel}</span>
                <button
                  type="button"
                  className="uu-sess-tab-close"
                  title={t("tabs.closeSession")}
                  aria-label={t("tabs.closeSession")}
                  onMouseDown={keepFocus}
                  onClick={() => closeTab(active.id)}
                >
                  <IconClose size={12} />
                </button>
              </div>
            )}

          {sessions
            .filter((s) => s.id !== active.id)
            .map((s) => (
              <OtherSessionTab key={s.id} s={s} />
            ))}

          <button
            type="button"
            className="uu-sess-add"
            title={t("tabs.newTip")}
            aria-label={t("tabs.newTip")}
            onMouseDown={keepFocus}
            onClick={store.goHome}
          >
            <IconPlus size={15} />
          </button>
        </div>

        {desktop && desktop.state === "live" && <SignalTimer s={desktop} />}
      </div>

      <div className="uu-sess-right" data-tauri-drag-region="false">
        {desktop && desktop.privacyWanted && (
          <span className="uu-sess-badge" title={t("session.privacyOn")}>
            <IconShield size={13} />
          </span>
        )}
        {desktop && desktop.viewOnly && (
          <span className="uu-sess-badge" title={t("connect.viewOnly")}>
            <IconEye size={13} />
          </span>
        )}
        {desktop && !desktop.application && (
          <button
            type="button"
            className={`uu-sess-tool-btn icon ${desktop.audioEnabled ? "" : "muted"}`}
            title={desktop.audioEnabled ? t("session.sound") : t("session.soundMuted")}
            aria-label={desktop.audioEnabled ? t("session.sound") : t("session.soundMuted")}
            onMouseDown={keepFocus}
            onClick={() => desktop.setAudioEnabled(!desktop.audioEnabled)}
          >
            {desktop.audioEnabled ? <IconVolume size={16} /> : <IconVolumeOff size={16} />}
          </button>
        )}
        {desktop && desktop.micState !== null && desktop.micState !== "unsupported" && (
          <button
            type="button"
            className={`uu-sess-tool-btn icon ${desktop.micEnabled ? "on" : ""}`}
            title={desktop.micLive ? t("session.micOn") : t("session.mic")}
            aria-label={desktop.micLive ? t("session.micOn") : t("session.mic")}
            onMouseDown={keepFocus}
            onClick={() => desktop.setMicEnabled(!desktop.micEnabled)}
          >
            {desktop.micEnabled ? <IconMic size={16} /> : <IconMicOff size={16} />}
          </button>
        )}

        {desktop && (
          <button
            type="button"
            className={`uu-sess-tool-btn uu-cc-trigger ${controlCenterOpen ? "on" : ""}`}
            aria-expanded={controlCenterOpen}
            onMouseDown={keepFocus}
            onClick={store.toggleControlCenter}
          >
            <IconSliders size={15} />
            <span>{t("uu.controlCenter")}</span>
          </button>
        )}
      </div>
      {api.frame && !NATIVE_WINDOW_BUTTONS && <WindowButtons onClose={() => closeTab(active.id)} />}
    </header>
  );
}

function SecurityShieldButton({ s, safetyTitle }: { s: RemoteSession; safetyTitle: string }) {
  const t = useT();
  useSession(s);
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onDown = (e: MouseEvent) => {
      if (!ref.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    window.addEventListener("mousedown", onDown);
    window.addEventListener("keydown", onKey);
    return () => {
      window.removeEventListener("mousedown", onDown);
      window.removeEventListener("keydown", onKey);
    };
  }, [open]);

  const protectedOn = s.privacyWanted;
  return (
    <div className="uu-sec-anchor" ref={ref}>
      <button
        type="button"
        className={`uu-sess-shield-btn ${protectedOn ? "safe" : "warn"} ${open ? "open" : ""}`}
        title={protectedOn ? t("session.privacyOn") : safetyTitle}
        aria-expanded={open}
        onMouseDown={keepFocus}
        onClick={() => setOpen((o) => !o)}
      >
        <IconShieldCheck size={14} />
      </button>
      {open && (
        <div className="uu-security-popover" role="dialog" aria-label="安全状态">
          <div className="uu-sec-head">
            <span className="uu-sec-title">安全状态</span>
            <span className={`uu-sec-badge ${protectedOn ? "safe" : "warn"}`}>
              <IconShieldCheck size={12} />
              <span>{protectedOn ? "已防护" : "需关注"}</span>
            </span>
          </div>
          {s.privacyState !== null && (
            <label className="uu-sec-row">
              <span className="uu-sec-icon"><IconShield size={16} /></span>
              <span className="uu-sec-text">
                <span className="uu-sec-name">防窥模式</span>
                <span className="uu-sec-desc">{s.privacyWanted ? "对方屏幕已遮挡" : "未开启"}</span>
              </span>
              <input
                type="checkbox"
                className="switch"
                checked={s.privacyWanted}
                onChange={(e) => {
                  const next = e.target.checked;
                  s.setPrivacy(next);
                  setAutoPrivacy(s, next);
                }}
              />
            </label>
          )}
          {s.hostMute !== null && !s.application && (
            <label className="uu-sec-row">
              <span className="uu-sec-icon"><IconVolumeOff size={16} /></span>
              <span className="uu-sec-text">
                <span className="uu-sec-name">被控静音</span>
                <span className="uu-sec-desc">{s.hostMute ? "已静音" : "未静音"}</span>
              </span>
              <input
                type="checkbox"
                className="switch"
                checked={s.hostMute}
                onChange={(e) => {
                  const next = e.target.checked;
                  s.setHostMute(next);
                  setAutoHostMute(s, next);
                }}
              />
            </label>
          )}
          {s.state === "live" && s.viewOnlyLocked === false && (
            <label className="uu-sec-row">
              <span className="uu-sec-icon"><IconEye size={16} /></span>
              <span className="uu-sec-text">
                <span className="uu-sec-name">仅观看模式</span>
                <span className="uu-sec-desc">{s.viewOnly ? "仅查看画面，不发送键鼠操作" : "可远程操控"}</span>
              </span>
              <input
                type="checkbox"
                className="switch"
                checked={s.viewOnly}
                disabled={s.viewOnlyPending}
                onChange={(e) => s.setViewOnly(e.target.checked)}
              />
            </label>
          )}
          {s.safety && (
            <div className="uu-sec-foot">
              <span>安全码：{s.safety}</span>
            </div>
          )}
        </div>
      )}
    </div>
  );
}

function OtherSessionTab({ s }: { s: Session }) {
  const t = useT();
  useSession(s);
  const name = useSessionTitle(s);
  return (
    <div className="uu-sess-tab other" title={`${name} · ${fmtCode(s.code)}`}>
      <button
        type="button"
        className="uu-sess-tab-btn"
        onMouseDown={keepFocus}
        onClick={() => store.setView(s.id)}
      >
        <span className={`dot ${s.state}`} />
        <span className="ellipsis">{name}</span>
      </button>
      <button
        type="button"
        className="uu-sess-tab-close"
        title={t("tabs.closeSession")}
        aria-label={t("tabs.closeSession")}
        onMouseDown={keepFocus}
        onClick={() => closeTab(s.id)}
      >
        <IconClose size={11} />
      </button>
    </div>
  );
}

// ───────────────────────── 右侧状态按钮 ─────────────────────────

function ControlledIndicator() {
  const t = useT();
  const n = useStore(controlledBy);
  const watching = useStore((s) => s.host?.controllers.every((c) => c.viewOnly));
  if (n === 0) return null;
  return (
    <button
      className="pill-btn warn"
      title={t("host.controlledBy", { n })}
      onMouseDown={keepFocus}
      onClick={() => {
        store.setView("home");
        requestAnimationFrame(() => document.querySelector(".controllers")?.scrollIntoView({ block: "nearest" }));
      }}
    >
      <span className="dot live-ring" />
      <span className="pill-text">{t(watching ? "tabs.watched" : "tabs.controlled")}</span>
      {n > 1 && <span className="pill-count">{n}</span>}
    </button>
  );
}

function ServerIndicator() {
  const t = useT();
  const relay = useStore(visibleRelay);
  const defaultServer = useStore((s) => s.defaultServer);
  const builtin = isBuiltinServer(relay.server, defaultServer);
  const status = serverStatus(relay);
  const multi = useStore((s) => s.servers.length > 1);
  const [open, setOpen] = useState(false);
  const displayName = builtin ? "内置服务器" : (relay.name || relay.server);
  const label = `${t("server.title")} · ${t(`server.${relay.status.state}`)}${builtin ? " · 内置服务器" : ` · ${relay.server}`}`;
  return (
    <div className="uu-relay-anchor">
      <button
        type="button"
        className={`pill-btn server ${status} ${relay.status.state === "connecting" ? "trying" : ""}`}
        title={label}
        aria-label={label}
        aria-expanded={api.serverSettings ? open : undefined}
        onMouseDown={keepFocus}
        onClick={() => {
          if (api.serverSettings) setOpen((o) => !o);
          else store.openSettings("server");
        }}
      >
        <span className="dot" />
        {multi && <span className="relay-name ellipsis">{displayName}</span>}
        <span className="pill-text">{t(`server.short.${status}`)}</span>
      </button>
      {open && <QuickRelayPopover onClose={() => setOpen(false)} />}
    </div>
  );
}

function AccountButton() {
  const user = useAccount((s) => s.user);
  const syncing = useAccount((s) => s.syncing);
  const lastSyncedAt = useAccount((s) => s.lastSyncedAt);
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onDown = (e: MouseEvent) => {
      if (!ref.current?.contains(e.target as Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") setOpen(false);
    };
    window.addEventListener("mousedown", onDown);
    window.addEventListener("keydown", onKey);
    return () => {
      window.removeEventListener("mousedown", onDown);
      window.removeEventListener("keydown", onKey);
    };
  }, [open]);

  if (!user) {
    return (
      <button
        type="button"
        className="uu-account-btn"
        title="登录 / 注册账户"
        onMouseDown={keepFocus}
        onClick={accountStore.openModal}
      >
        <IconAccount size={16} />
        <span>登录</span>
      </button>
    );
  }

  return (
    <div className="uu-relay-anchor" ref={ref}>
      <button
        type="button"
        className="uu-account-btn logged"
        title={`已登录：${user.username}`}
        aria-expanded={open}
        onMouseDown={keepFocus}
        onClick={() => setOpen((o) => !o)}
      >
        <span className="uu-account-avatar">{user.username.slice(0, 1).toUpperCase()}</span>
        <span className="uu-account-name ellipsis">{user.username}</span>
      </button>
      {open && (
        <div className="uu-account-popover" role="menu">
          <div className="uu-ap-head">
            <div className="uu-profile-avatar sm">{user.username.slice(0, 1).toUpperCase()}</div>
            <div className="uu-ap-meta">
              <div className="uu-ap-name ellipsis">{user.username}</div>
              <div className="uu-ap-email ellipsis">{user.email || "未绑定邮箱"}</div>
            </div>
          </div>
          {lastSyncedAt && (
            <div className="uu-ap-sync-time">
              上次同步：{new Date(lastSyncedAt).toLocaleTimeString()}
            </div>
          )}
          <div className="uu-dd-sep" />
          <button
            type="button"
            className="uu-dd-item"
            disabled={syncing}
            onClick={() => void syncAccountDevices().catch(() => {})}
          >
            <IconRefresh size={14} />
            <span>{syncing ? "正在同步…" : "同步设备"}</span>
          </button>
          <button
            type="button"
            className="uu-dd-item"
            onClick={() => {
              setOpen(false);
              store.openSettings("account");
            }}
          >
            <IconSettings size={14} />
            <span>账户设置</span>
          </button>
          <div className="uu-dd-sep" />
          <button
            type="button"
            className="uu-dd-item danger"
            onClick={() => {
              setOpen(false);
              void logout();
            }}
          >
            <IconLogOut size={14} />
            <span>退出登录</span>
          </button>
        </div>
      )}
    </div>
  );
}

// ───────────────────────── 窗口按钮 ─────────────────────────

function WindowButtons({ onClose }: { onClose?: () => void }) {
  const t = useT();
  const frame = api.frame!;
  const [maximized, setMaximized] = useState(false);
  useEffect(() => {
    const update = () =>
      void frame.isMaximized().then((m) => {
        setMaximized(m);
        document.documentElement.classList.toggle("maximized", m);
      });
    update();
    return frame.onResized(update);
  }, [frame]);
  return (
    <div className="win-buttons" data-tauri-drag-region="false">
      <button type="button" className="win-btn" title={t("window.minimize")} aria-label={t("window.minimize")} onMouseDown={keepFocus} onClick={() => void frame.minimize()}>
        <IconWinMinimize />
      </button>
      <button
        type="button"
        className="win-btn"
        title={maximized ? t("window.restore") : t("window.maximize")}
        aria-label={maximized ? t("window.restore") : t("window.maximize")}
        onMouseDown={keepFocus}
        onClick={() => void frame.toggleMaximize()}
      >
        {maximized ? <IconWinRestore /> : <IconWinMaximize />}
      </button>
      <button type="button" className="win-btn close" title={t("window.close")} aria-label={t("window.close")} onClick={() => (onClose ? onClose() : void frame.close())}>
        <IconWinClose />
      </button>
    </div>
  );
}
