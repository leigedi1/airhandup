import {
  useCallback,
  useEffect,
  useId,
  useLayoutEffect,
  useRef,
  useState,
  useSyncExternalStore,
} from "react";
import { closeTab, fmtCode, setAutoHostMute, setAutoPrivacy, toggleFullscreen } from "../lib/actions";
import { watchLocalScreen } from "../lib/local-screen";
import { ORIENTATIONS } from "../lib/connection-form";
import { api, MOUSE_MODES, type MouseMode, type Platform } from "../lib/api";
import { type MsgKey, t, useT } from "../lib/i18n";
import { LocalFiles } from "../lib/files";
import { gamepads } from "../lib/gamepad";
import { OS } from "../lib/platform";
import { errorText, gamepadHint, noticeText, sessionStateText } from "../lib/messages";
import { CODEC_LABEL } from "../lib/presets";
import { SCROLL_STYLES } from "../lib/scroll-style";
import { SCALE_MODES, ZOOM_LEVELS, type RemoteSession } from "../lib/session";
import { inConsole, isDesktop, store, useSession, useSessionTitle, useStore, type Session } from "../lib/store";
import {
  IconChevron,
  IconClipboard,
  IconExpand,
  IconGamepad,
  IconKeyboard,
  IconMic,
  IconMicOff,
  IconMonitor,
  IconMouse,
  IconPointer,
  IconPopOut,
  IconPower,
  IconShield,
  IconShrink,
  IconSliders,
  IconVolume,
  IconVolumeOff,
  IconWarn,
} from "./Icons";
import { Popover } from "./Popover";
import { SessionOverlay } from "./SessionOverlay";
import { HudControls } from "./HudControls";
import { ShortcutPicker, SystemShortcuts } from "./SystemShortcuts";
import { RemoteTabs, RemoteFrameButtons } from "./RemoteTabs";
import { SessionToolbar } from "./SessionToolbar";
import { QualityPanel, fmtKbps } from "./QualityPanel";
import { VirtualDisplayPanel } from "./VirtualDisplayPanel";
import { ApplicationPicker, ApplicationStatus, DetachedApplication } from "./ApplicationPanel";
import { AnnotationPanel, AnnotationToggle } from "./Annotation";
import { SignalTimer, useSessionElapsed } from "./TitleBar";

/** 把会话的 canvas 挂到当前位置（同一时刻只会挂在一个地方） */
export function CanvasHost({ s, interactive }: { s: RemoteSession; interactive: boolean }) {
  const ref = useRef<HTMLDivElement>(null);
  const scrollStyle = useStore((st) => st.scrollStyle);
  useLayoutEffect(() => {
    const el = ref.current!;
    s.attach(el);
    s.setInteractive(interactive);
    s.screen.tabIndex = interactive ? 0 : -1;
    if (interactive) s.focus();
    return () => {
      s.setInteractive(false);
      s.detach();
    };
  }, [s, interactive]);
  const native = interactive && s.scaleMode === "native";
  return (
    <div
      ref={ref}
      className={`canvas-host ${native ? "native" : ""} ${native && !s.annotating && s.zoom === 1 && scrollStyle !== "bar" ? "auto-scroll" : ""}`}
    />
  );
}

type Combo = { label: MsgKey; keys: string[] };

const WINDOWS_COMBOS: Combo[] = [
  { label: "combo.ctrlAltDel", keys: ["ControlLeft", "AltLeft", "Delete"] },
  { label: "combo.winStart", keys: ["MetaLeft"] },
  { label: "combo.altTab", keys: ["AltLeft", "Tab"] },
  { label: "combo.winD", keys: ["MetaLeft", "KeyD"] },
  { label: "combo.winE", keys: ["MetaLeft", "KeyE"] },
  { label: "combo.winR", keys: ["MetaLeft", "KeyR"] },
  { label: "combo.taskManager", keys: ["ControlLeft", "ShiftLeft", "Escape"] },
  { label: "combo.altF4", keys: ["AltLeft", "F4"] },
  { label: "combo.printScreen", keys: ["PrintScreen"] },
];

const LINUX_COMBOS: Combo[] = [
  { label: "combo.super", keys: ["MetaLeft"] },
  { label: "combo.altTab", keys: ["AltLeft", "Tab"] },
  { label: "combo.superD", keys: ["MetaLeft", "KeyD"] },
  { label: "combo.terminal", keys: ["ControlLeft", "AltLeft", "KeyT"] },
  { label: "combo.altF2", keys: ["AltLeft", "F2"] },
  { label: "combo.superL", keys: ["MetaLeft", "KeyL"] },
  { label: "combo.altF4", keys: ["AltLeft", "F4"] },
  { label: "combo.printScreen", keys: ["PrintScreen"] },
];

const MAC_COMBOS: Combo[] = [
  { label: "combo.cmdTab", keys: ["MetaLeft", "Tab"] },
  { label: "combo.spotlight", keys: ["MetaLeft", "Space"] },
  { label: "combo.missionControl", keys: ["ControlLeft", "ArrowUp"] },
  { label: "combo.forceQuit", keys: ["MetaLeft", "AltLeft", "Escape"] },
  { label: "combo.cmdQ", keys: ["MetaLeft", "KeyQ"] },
  { label: "combo.lockMac", keys: ["ControlLeft", "MetaLeft", "KeyQ"] },
  { label: "combo.screenshotMac", keys: ["MetaLeft", "ShiftLeft", "Digit5"] },
];

const combosFor = (platform: Platform | null, os: string) => {
  if (platform === "mac") return MAC_COMBOS;
  if (platform === "linux") return LINUX_COMBOS;
  if (platform === "windows") return WINDOWS_COMBOS;
  return os === "" || /windows/i.test(os) ? WINDOWS_COMBOS : /^macos/i.test(os) ? MAC_COMBOS : LINUX_COMBOS;
};

const MOUSE_ICONS: Record<MouseMode, typeof IconMouse> = { auto: IconMouse, remote: IconMonitor, desktop: IconPointer, game: IconGamepad };

function resLabel(width: number, height: number): string {
  if (width <= 0 || height <= 0) return "";
  const short = Math.min(width, height);
  if (short >= 2160) return "4K";
  if (short >= 1440) return "1440P";
  if (short >= 1080) return "1080P";
  if (short >= 720) return "720P";
  return `${width}×${height}`;
}

function toggleSessionFullscreen(s: RemoteSession) {
  const p = s.sessionWindow;
  return p ? p.setFullscreen(!p.fullscreen) : toggleFullscreen();
}

export function SessionView({ s }: { s: RemoteSession }) {
  useT();
  useSession(s);
  const owner = s.sessionWindow?.win ?? window;
  const immersive = useStore((st) => s.sessionWindow?.fullscreen ?? st.immersive);
  const multi = useStore(st => switcherSessions(st.sessions, s).length > 1);
  const consoleOpen = useStore((st) => st.controlCenterOpen);
  const [windowOpen, setWindowOpen] = useState(false);
  const controlCenterOpen = s.sessionWindow ? windowOpen : consoleOpen;
  const showHud = useStore((st) => st.showHud);
  const title = useSessionTitle(s);
  const [switcherOpen, setSwitcherOpen] = useState(false);
  const [toast, setToast] = useState<string | null>(null);
  const [dropping, setDropping] = useState(false);
  const wasAnnotating = useRef(false);

  useEffect(() => {
    if (s.viewOnly) setDropping(false);
  }, [s.viewOnly]);

  useEffect(() => {
    if (wasAnnotating.current && !s.annotationGeneration && s.state === "live" && !s.viewOnly && !s.privacyWanted) {
      setToast(t("annotation.unavailable"));
    }
    wasAnnotating.current = s.annotating;
  }, [s, s.annotating, s.annotationGeneration]);

  const closeControlCenter = useCallback(() => {
    if (s.sessionWindow) setWindowOpen(false);
    else store.setControlCenterOpen(false);
    s.focus();
  }, [s]);

  const followScreen = s.extension?.follow && s.extensionRotatable && s.extensionState === "on" && s.state === "live" && s.sid !== null;
  useEffect(() => {
    if (followScreen) return watchLocalScreen(({ width, height }) => {
      if (s.extension?.follow && width !== height) s.orientExtension(width > height);
    });
  }, [s, followScreen, s.extension?.width]);

  useEffect(() => {
    if (!toast) return;
    const timer = window.setTimeout(() => setToast(null), 2400);
    return () => clearTimeout(timer);
  }, [toast]);

  const pointerLocked = s.pointerLocked;
  const lockHinted = useRef(false);
  useEffect(() => {
    if (!pointerLocked || lockHinted.current) return;
    lockHinted.current = true;
    setToast(t("session.mouseLocked"));
  }, [pointerLocked]);

  useEffect(() => {
    if (s.appPopupBlocked) setToast(t("apps.blocked"));
  }, [s.appPopupBlocked]);

  // Escape 关闭控制中心
  useEffect(() => {
    if (!controlCenterOpen) return;
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        e.stopPropagation();
        closeControlCenter();
      }
    };
    owner.addEventListener("keydown", onKey, true);
    return () => owner.removeEventListener("keydown", onKey, true);
  }, [owner, controlCenterOpen, closeControlCenter]);

  const live = s.state === "live";
  const notice = s.privacyWarning ? privacyHint(s) : s.notice && noticeText(s.notice, s.hostPlatform);
  const detachedApp = s.application && s.isPopped(0);

  return (
    <div className={`session-view ${immersive ? "immersive" : ""}`}>
      {!immersive && !s.sessionWindow && (
        <div className="session-key-status">
          <SystemShortcuts s={s} screen={s.screen} fullscreen={false} />
        </div>
      )}
      {(immersive || s.sessionWindow) && (
        <SessionToolbar fullscreen={immersive}>
          {s.sessionWindow && !immersive ? (
            <>
              <RemoteTabs popup={s.sessionWindow} active={s} />
              {live && <SignalTimer s={s} />}
            </>
          ) : <div className="addr">
            {multi ? (
              <div className="menu-anchor addr-switch">
                <button
                  className={`addr-title switcher ${switcherOpen ? "on" : ""}`}
                  title={t("session.switchSession")}
                  aria-expanded={switcherOpen}
                  onClick={() => setSwitcherOpen((o) => !o)}
                >
                  <span className={`dot ${s.state}`} />
                  <span className="host" title={title}>{title}</span>
                  <IconChevron size={14} />
                </button>
                {switcherOpen && <SessionSwitcher current={s} onClose={() => { setSwitcherOpen(false); s.focus(); }} />}
              </div>
            ) : (
              <div className="addr-title">
                <span className={`dot ${s.state}`} />
                <span className="host" title={title}>{title}</span>
              </div>
            )}
            {live && <SignalTimer s={s} />}
          </div>}

          <div className="tb-right">
            <SystemShortcuts s={s} screen={s.screen} fullscreen={immersive} />
            {s.sessionWindow && (
              <button type="button" className="tb-btn icon"
                title={t(s.audioEnabled ? "session.sound" : "session.soundMuted")}
                onClick={() => s.setAudioEnabled(!s.audioEnabled)}>
                {s.audioEnabled ? <IconVolume size={16} /> : <IconVolumeOff size={16} />}
              </button>
            )}
            {s.micState !== null && s.micState !== "unsupported" && (
              <button
                type="button"
                className={`tb-btn icon ${s.micEnabled ? "on" : ""}`}
                title={s.micLive ? t("session.micOn") : t("session.mic")}
                onClick={() => s.setMicEnabled(!s.micEnabled)}
              >
                {s.micEnabled ? <IconMic size={17} /> : <IconMicOff size={17} />}
              </button>
            )}
            <button
              type="button"
              className={`tb-btn uu-cc-trigger ${controlCenterOpen ? "on" : ""}`}
              aria-expanded={controlCenterOpen}
              title={t("uu.controlCenter")}
              onClick={s.sessionWindow ? () => setWindowOpen((v) => !v) : store.toggleControlCenter}
            >
              <IconSliders size={16} />
              <span>{t("uu.controlCenter")}</span>
            </button>
            <button
              type="button"
              className="tb-btn icon"
              title={t(immersive ? "session.exitFullscreen" : "session.fullscreen")}
              onClick={() => {
                closeControlCenter();
                void toggleSessionFullscreen(s).then(() => s.focus());
              }}
            >
              {immersive ? <IconShrink size={17} /> : <IconExpand size={17} />}
            </button>
            {(!s.sessionWindow || immersive) && <button
              type="button"
              className="tb-btn icon danger"
              title={t("session.disconnect")}
              onClick={() => closeTab(s.id)}
            >
              <IconPower size={17} />
            </button>}
          </div>
          {s.sessionWindow && !immersive && <RemoteFrameButtons popup={s.sessionWindow} />}
        </SessionToolbar>
      )}

      <div
        className={`stage ${dropping ? "dropping" : ""}`}
        onDragOver={(e) => {
          if (api.kind !== "web" || !live || !e.dataTransfer.types.includes("Files")) return;
          e.preventDefault();
          if (!s.clipboardSync) {
            e.dataTransfer.dropEffect = "none";
            return;
          }
          e.dataTransfer.dropEffect = "copy";
          if (!dropping) setDropping(true);
        }}
        onDragLeave={(e) => {
          if (e.currentTarget === e.target) setDropping(false);
        }}
        onDrop={(e) => {
          if (api.kind !== "web" || !live) return;
          e.preventDefault();
          setDropping(false);
          if (!s.clipboardSync) return;
          const files = LocalFiles.fromDataTransfer(e.dataTransfer);
          if (files && s.offerFiles(files)) setToast(t("session.filesOffered"));
        }}
      >
        {live && s.extension && s.extensionState !== "on" ? (
          <ExtensionStatus s={s} />
        ) : !s.application ? (
          <CanvasHost s={s} interactive={live} />
        ) : live && (
          !s.appWindow ? (
            <ApplicationPicker s={s} />
          ) : detachedApp ? (
            <DetachedApplication s={s} />
          ) : (
            <>
              <CanvasHost s={s} interactive={s.appInteractive} />
              <ApplicationStatus s={s} />
            </>
          )
        )}

        {live && s.annotating && <AnnotationPanel s={s} screen={s.screen} />}
        {dropping && <div className="drop-hint">{t("session.dropFiles")}</div>}
        {!live && <SessionOverlay key={s.state} s={s} />}

        {notice && (
          <button className="notice" onClick={() => { s.dismissNotice(); s.focus(); }}>
            <IconWarn size={16} />
            <span role={s.privacyWarning ? "alert" : undefined}>{notice}</span>
          </button>
        )}
        {live && s.gamePaused && <div className="lock-hint">{t("session.clickToLock")}</div>}

        {s.remoteFiles && (
          <div className="files-bar">
            <span className="files-bar-text">
              {s.download
                ? t("session.downloading", {
                    pct: s.download.total > 0 ? Math.floor((s.download.done * 100) / s.download.total) : 0,
                  })
                : t("session.remoteFiles", {
                    n: s.remoteFiles.items.length,
                    names: s.remoteFiles.items
                      .slice(0, 3)
                      .map((i) => i.path[0])
                      .join("、")
                      .concat(s.remoteFiles.items.length > 3 ? "…" : ""),
                  })}
            </span>
            <button className="primary-btn small" disabled={s.download !== null} onClick={() => void s.downloadRemoteFiles()}>
              {t("session.download")}
            </button>
            <button className="ghost-btn small" disabled={s.download !== null} onClick={() => s.dismissRemoteFiles()}>
              ✕
            </button>
          </div>
        )}

        {/* 右下角性能监控浮窗（图二） */}
        {live && showHud && <HudOverlay s={s} />}

        {/* 统一控制中心面板 */}
        {controlCenterOpen && (
          <>
            {/* The dismissing click must never reach the remote desktop. */}
            <div className="uu-cc-shield" aria-hidden="true" />
            <ControlCenter s={s} onClose={closeControlCenter} setToast={setToast} />
          </>
        )}

        {toast && <div className="toast" role="status">{toast}</div>}
      </div>
    </div>
  );
}

// ───────────────────────── 右下角性能监控浮窗 ─────────────────────────

function HudOverlay({ s }: { s: RemoteSession }) {
  useSession(s);
  const opacity = useStore((st) => 1 - st.hudTransparency / 100);
  const elapsed = useSessionElapsed(s);
  const st = s.stats;
  const rtt = st.rttMs != null ? Math.round(st.rttMs) : null;
  const route = st.direct === true ? t("uu.directP2P") : st.direct === false ? t("uu.relayRoute") : null;
  const res = resLabel(st.width, st.height);
  const enc = s.encoder ? `${CODEC_LABEL[s.encoder.codec]} ${s.encoder.hardware ? "HW" : "SW"}` : null;

  return (
    <div className="uu-hud" style={{ opacity }} aria-hidden="true">
      <div>{elapsed}</div>
      {route && <div>{route}</div>}
      {enc && <div>{enc}</div>}
      <div>{Math.round(st.fps)} fps</div>
      <div>{fmtKbps(st.kbps)}</div>
      <div>{rtt != null ? `${rtt} ms` : "— ms"}</div>
      {s.syncActive && s.syncStats.videoDelayMs >= 5 && (
        <div>{Math.round(s.syncStats.videoDelayMs)} ms frm.</div>
      )}
      {res && <div>{res}</div>}
    </div>
  );
}

// ───────────────────────── UU 风格控制中心下拉菜单（图五分类） ─────────────────────────

type CcSub = "display" | "quality" | "window" | "sound" | "security" | "peripherals" | "tools" | "more" | null;

function ControlCenter({
  s,
  onClose,
  setToast,
}: {
  s: RemoteSession;
  onClose: () => void;
  setToast: (msg: string | null) => void;
}) {
  useT();
  useSession(s);
  useSyncExternalStore(gamepads.subscribe, gamepads.getVersion);
  const pads = gamepads.pads;
  const hostMuteId = useId();
  const owner = s.sessionWindow?.win ?? window;
  const immersive = useStore((st) => s.sessionWindow?.fullscreen ?? st.immersive);
  const localCursor = useStore((st) => st.localCursor);
  const scrollStyle = useStore((st) => st.scrollStyle);
  const [sub, setSub] = useState<CcSub>(null);
  useEffect(() => {
    // Remote input cancels pointerdown, so the compatibility mousedown may never fire.
    const outside = (e: PointerEvent) => {
      if ((e.target as Element | null)?.closest?.(".uu-cc-trigger, .uu-cc-menu, .uu-cc-submenu")) return;
      onClose();
    };
    owner.addEventListener("pointerdown", outside, true);
    return () => owner.removeEventListener("pointerdown", outside, true);
  }, [owner, onClose]);

  const live = s.state === "live";
  const canSendCamera = !s.viewOnly && s.cameraState !== null && s.cameraState !== "unsupported";
  const canOutputScreen = api.kind === "desktop" && OS !== "mac" && !s.application;
  const showingAll = s.allDisplays && s.shown.length > 1;
  const fixedZoom = s.scaleMode === "native" && s.zoom !== 1;
  const usesRemoteCursor = s.mouseMode === "game" || s.mouseMode === "remote";

  const curDisp = s.displays[s.currentDisplay];
  const dispLabel = curDisp
    ? `${t("session.display", { n: curDisp.index + 1 })}${curDisp.width > 0 ? ` (${curDisp.width}×${curDisp.height})` : ""}`
    : t("session.display", { n: s.currentDisplay + 1 });

  const nextDisplay = () => {
    if (s.displays.length <= 1) return;
    const idx = s.displays.findIndex((d) => d.index === s.currentDisplay);
    const next = s.displays[(idx + 1) % s.displays.length];
    s.selectDisplay(next.index);
    onClose();
  };

  const typeClipboard = async () => {
    try {
      const text = await api.localClipboardText();
      if (!text) return setToast(t("session.noClipboard"));
      s.sendText(text);
      setToast(t("session.typed", { n: text.length }));
    } catch (e) {
      setToast(errorText(e));
    }
    onClose();
  };

  const fullscreen = async () => {
    onClose();
    await toggleSessionFullscreen(s);
    s.focus();
  };

  const menuRow = (id: Exclude<CcSub, null>, icon: React.ReactNode, label: string) => (
    <button
      key={id}
      type="button"
      className={`uu-cc-row ${sub === id ? "active" : ""}`}
      aria-expanded={sub === id}
      onMouseEnter={() => {
        if (owner.matchMedia("(hover: hover) and (min-width: 601px)").matches) setSub(id);
      }}
      onClick={() => setSub(id)}
    >
      <span className="uu-cc-row-ico">{icon}</span>
      <span className="uu-cc-row-label ellipsis">{label}</span>
      <span className="uu-cc-row-arrow">›</span>
    </button>
  );

  return (
    <div className="uu-cc-menu-wrap" role="dialog" aria-label={t("uu.controlCenter")}>
      {sub && (
        <div key={sub} className={`uu-cc-submenu${sub === "quality" ? " wide" : ""}`}>
          <button className="uu-cc-back uu-cc-row" type="button" onClick={() => setSub(null)}>
            ‹ {t("settings.back")}
          </button>
          {sub === "display" && (
            <div className="uu-cc-display">
              {!s.extension && s.displays.length > 1 && (
                <>
                  {s.displays.map((d) => {
                    const active = showingAll ? s.shown.includes(d.index) : d.index === s.currentDisplay;
                    return (
                      <button
                        key={d.index}
                        type="button"
                        className={`uu-cc-sub-item ${active ? "active" : ""}`}
                        onClick={() => {
                          s.selectDisplay(d.index);
                          onClose();
                        }}
                      >
                        <span className="uu-cc-radio">{active ? "•" : ""}</span>
                        <span className="ellipsis">
                          {t("session.display", { n: d.index + 1 })}
                          {d.width > 0 ? ` (${d.width}×${d.height})` : ""}
                        </span>
                      </button>
                    );
                  })}
                  <div className="uu-cc-sep" />
                </>
              )}
              <button
                type="button"
                className={`uu-cc-sub-item ${s.scaleMode === "fit" ? "active" : ""}`}
                onClick={() => {
                  s.setScaleMode("fit", 1);
                  onClose();
                }}
              >
                <span className="uu-cc-radio">{s.scaleMode === "fit" ? "•" : ""}</span>
                <span>跟随当前显示屏</span>
              </button>
              <button
                type="button"
                className={`uu-cc-sub-item ${s.scaleMode === "native" && s.zoom === 1 ? "active" : ""}`}
                onClick={() => {
                  s.setScaleMode("native", 1);
                  onClose();
                }}
              >
                <span className="uu-cc-radio">{s.scaleMode === "native" && s.zoom === 1 ? "•" : ""}</span>
                <span>跟随被控端{curDisp && curDisp.width > 0 ? ` (${curDisp.width}×${curDisp.height})` : ""}</span>
              </button>
              <div className="uu-cc-sep" />
              {[1, 1.25, 1.5, 1.75].map((z) => {
                const active = s.scaleMode === "native" && s.zoom === z;
                return (
                  <button
                    key={z}
                    type="button"
                    className={`uu-cc-sub-item ${active ? "active" : ""}`}
                    onClick={() => {
                      s.setScaleMode("native", z);
                      onClose();
                    }}
                  >
                    <span className="uu-cc-radio">{active ? "•" : ""}</span>
                    <span>缩放 {Math.round(z * 100)}%{z === 1 ? "（推荐）" : ""}</span>
                  </button>
                );
              })}
              {s.extension && s.extensionRotatable && (
                <>
                  <div className="uu-cc-sep" />
                  {ORIENTATIONS.map((mode) => (
                    <button
                      key={mode}
                      type="button"
                      className={`uu-cc-sub-item ${s.extensionOrientation === mode ? "active" : ""}`}
                      onClick={() => s.setExtensionOrientation(mode)}
                    >
                      <span className="uu-cc-radio">{s.extensionOrientation === mode ? "•" : ""}</span>
                      <span>{t(`extension.${mode}`)}</span>
                    </button>
                  ))}
                </>
              )}
              {(s.virtualDisplay || s.virtualLayout) && (
                <>
                  <div className="uu-cc-sep" />
                  <VirtualDisplayPanel
                    s={s}
                    key={JSON.stringify(s.virtualLayout?.monitors.length ? s.virtualLayout.monitors : s.virtualDisplay?.settings)}
                  />
                </>
              )}
              {s.canPopOut(s.currentDisplay) && (
                <>
                  <div className="uu-cc-sep" />
                  <button
                    type="button"
                    className="uu-cc-sub-item"
                    onClick={() => {
                      if (!s.popOut(s.currentDisplay)) setToast(t("session.popOutFailed"));
                      onClose();
                    }}
                  >
                    <span className="uu-cc-radio"><IconPopOut size={14} /></span>
                    <span>{t("session.popOut")}</span>
                  </button>
                </>
              )}
            </div>
          )}

          {sub === "quality" && <QualityPanel s={s} onClose={onClose} inline />}

          {sub === "window" && (
            <div className="uu-cc-section">
              <div className="pop-title">{t("scale.title")}</div>
              {SCALE_MODES.map((m) =>
                m === "localFit" && s.extension ? null : (
                  <button
                    key={m}
                    type="button"
                    className={`dd-item ${s.scaleMode === m && s.zoom === 1 ? "active" : ""}`}
                    onClick={() => s.setScaleMode(m, 1)}
                  >
                    {t(`scale.${m}`)}
                  </button>
                ),
              )}
              <div className="scale-levels">
                {ZOOM_LEVELS.map((zoom) => (
                  <button
                    key={zoom}
                    type="button"
                    className={`dd-item ${s.scaleMode === "native" && s.zoom === zoom ? "active" : ""}`}
                    onClick={() => s.setScaleMode("native", zoom)}
                  >
                    {t("scale.zoomPercent", { percent: zoom * 100 })}
                  </button>
                ))}
              </div>
              <div className="pop-title">{t("scale.scrollStyle")}</div>
              {SCROLL_STYLES.map((m) => (
                <button
                  key={m}
                  type="button"
                  className={`dd-item ${scrollStyle === m ? "active" : ""}`}
                  disabled={fixedZoom}
                  onClick={() => store.setScrollStyle(m)}
                >
                  {t(`scroll.${m}`)}
                </button>
              ))}
              <HudControls />
              {s.canPopOut(s.currentDisplay) && (
                <button
                  type="button"
                  className="dd-item"
                  onClick={() => {
                    if (!s.popOut(s.currentDisplay)) setToast(t("session.popOutFailed"));
                    onClose();
                  }}
                >
                  <IconPopOut size={15} />
                  <span>{t("session.popOut")}</span>
                </button>
              )}
            </div>
          )}

          {sub === "sound" && (
            <div className="uu-cc-section">
              {!s.application && (
                <label className="dd-item toggle">
                  <span>{t("session.playSound")}</span>
                  <input
                    type="checkbox"
                    className="switch"
                    checked={s.audioEnabled}
                    onChange={(e) => s.setAudioEnabled(e.target.checked)}
                  />
                </label>
              )}
              {s.hostMute !== null && !s.application && (
                <label className="dd-item toggle" htmlFor={hostMuteId}>
                  <span>{t("session.hostMute")}</span>
                  <input
                    id={hostMuteId}
                    type="checkbox"
                    className="switch"
                    checked={s.hostMute}
                    onChange={(e) => s.setHostMute(e.target.checked)}
                  />
                </label>
              )}
              {s.micState !== null && s.micState !== "unsupported" && (
                <label className="dd-item toggle">
                  <span>{t("mic.send")}</span>
                  <input
                    type="checkbox"
                    className="switch"
                    checked={s.micEnabled}
                    onChange={(e) => s.setMicEnabled(e.target.checked)}
                  />
                </label>
              )}
            </div>
          )}

          {sub === "security" && (
            <div className="uu-cc-security">
              {s.hostMute !== null && !s.application && (
                <button
                  type="button"
                  className="uu-cc-check-item"
                  onClick={() => {
                    const next = !s.hostMute;
                    s.setHostMute(next);
                    setAutoHostMute(s, next);
                  }}
                >
                  <span className="uu-cc-check">{s.hostMute ? "✓" : ""}</span>
                  <span className="uu-cc-check-text">
                    <span className="uu-cc-check-title">被控端静音运行</span>
                    <span className="uu-cc-check-desc">
                      {s.hostMute ? "对方已静音，关闭后恢复原音量。" : "让对方设备静音。"}
                    </span>
                  </span>
                </button>
              )}
              {s.privacyState !== null && (
                <>
                  <div className="uu-cc-sep" />
                  <button
                    type="button"
                    className="uu-cc-check-item"
                    disabled={!privacyUsable(s)}
                    onClick={() => {
                      const next = !s.privacyWanted;
                      s.setPrivacy(next);
                      setAutoPrivacy(s, next);
                    }}
                  >
                    <span className="uu-cc-check">{s.privacyWanted ? "✓" : ""}</span>
                    <span className="uu-cc-check-text">
                      <span className="uu-cc-check-title">被控端防窥模式</span>
                      <span className="uu-cc-check-desc">
                        {s.privacyWanted ? "对方屏幕已遮挡。" : "遮挡对方屏幕。"}
                      </span>
                    </span>
                  </button>
                </>
              )}
              {live && s.viewOnlyLocked === false && (
                <>
                  <div className="uu-cc-sep" />
                  <button
                    type="button"
                    className="uu-cc-check-item"
                    disabled={s.viewOnlyPending}
                    onClick={() => s.setViewOnly(!s.viewOnly)}
                  >
                    <span className="uu-cc-check">{s.viewOnly ? "✓" : ""}</span>
                    <span className="uu-cc-check-text">
                      <span className="uu-cc-check-title">仅观看模式</span>
                      <span className="uu-cc-check-desc">仅查看画面，不发送键鼠操作。</span>
                    </span>
                  </button>
                </>
              )}
              {s.mode === "desktop" && (
                <>
                  <div className="uu-cc-sep" />
                  <button
                    type="button"
                    className="uu-cc-check-item"
                    onClick={() => s.setClipboardSync(!s.clipboardSync)}
                  >
                    <span className="uu-cc-check">{s.clipboardSync ? "✓" : ""}</span>
                    <span className="uu-cc-check-text">
                      <span className="uu-cc-check-title">{t("session.clipSync")}</span>
                    </span>
                  </button>
                </>
              )}
            </div>
          )}

          {sub === "peripherals" && (
            <div className="uu-cc-section">
              {s.mode === "desktop" && s.hostPlatform !== "android" && s.hostPlatform !== "ios" && (
                <>
                  <ShortcutPicker s={s} />
                  <div className="pop-title">{t("mouse.title")}</div>
                  <details className="peripheral-options">
                    <summary className="dd-item">
                      <IconMouse size={16} />
                      <span>{t("mouse.mode")}</span>
                      <small>{t(`mouse.${s.mouseMode}`)}</small>
                      <IconChevron size={14} />
                    </summary>
                    {MOUSE_MODES.map((m) => {
                      const Icon = MOUSE_ICONS[m];
                      return (
                        <button key={m} type="button" aria-pressed={s.mouseMode === m}
                          className={`dd-item mode ${s.mouseMode === m ? "active" : ""}`}
                          onClick={() => { s.setMouseMode(m); onClose(); }}>
                          <Icon size={16} />
                          <span>{t(`mouse.${m}`)}<small>{t(`mouse.${m}.hint`)}</small></span>
                        </button>
                      );
                    })}
                    <label className="dd-item toggle">
                      <span>{t("mouse.hideLocal")}</span>
                      <input type="checkbox" className="switch" checked={usesRemoteCursor || !localCursor}
                        disabled={usesRemoteCursor} onChange={(e) => store.setLocalCursor(!e.target.checked)} />
                    </label>
                  </details>
                  <div className="pop-title">{t("session.mic")}</div>
                  <label className="dd-item toggle">
                    <span>{t("session.enableMic")}</span>
                    <input type="checkbox" className="switch" checked={s.micEnabled}
                      disabled={s.micState === null || s.micState === "unsupported"}
                      onChange={(e) => s.setMicEnabled(e.target.checked)} />
                  </label>
                  {s.hostPlatform === "mac" && (
                    <label className="dd-item toggle">
                      <span>{t("session.swapCtrlCommand")}</span>
                      <input
                        type="checkbox"
                        className="switch"
                        checked={s.swapCtrlCommand}
                        onChange={(e) => s.setSwapCtrlCommand(e.target.checked)}
                      />
                    </label>
                  )}
                </>
              )}
              {s.gamepadState !== null && pads.length > 0 && (
                <label className="dd-item toggle">
                  <span>
                    {t("gamepad.send")}
                    <span className="muted small block">
                      {gamepadHint(s.gamepadState, s.hostPlatform, s.gamepadDetail)}
                    </span>
                  </span>
                  <input
                    type="checkbox"
                    className="switch"
                    checked={s.gamepadEnabled}
                    onChange={(e) => s.setGamepadEnabled(e.target.checked)}
                  />
                </label>
              )}
              {live && canSendCamera && <CameraSwitch s={s} output={false} />}
              {live && canOutputScreen && <CameraSwitch s={s} output />}
            </div>
          )}

          {sub === "tools" && (
            <div className="uu-cc-section">
              {s.mode === "desktop" && (
                <>
                  <div className="pop-title">{t("uu.shortcuts")}</div>
                  <div className="uu-cc-combos">
                    {s.hostActions.length > 0
                      ? s.hostActions.map((a) => (
                          <button
                            key={a}
                            type="button"
                            className="uu-combo-btn"
                            onClick={() => {
                              s.sendSystem(a);
                              onClose();
                            }}
                          >
                            {t(`action.${a}` as const)}
                          </button>
                        ))
                      : combosFor(s.hostPlatform, s.hostOs).map((c) => (
                          <button
                            key={c.label}
                            type="button"
                            className="uu-combo-btn"
                            onClick={() => {
                              s.sendCombo(c.keys);
                              onClose();
                            }}
                          >
                            {t(c.label)}
                          </button>
                        ))}
                  </div>
                  <button type="button" className="dd-item" onClick={() => void typeClipboard()}>
                    <IconKeyboard size={15} />
                    <span>{t("session.clipType")}</span>
                  </button>
                </>
              )}
              <AnnotationToggle s={s} screen={s.screen} />
            </div>
          )}

          {sub === "more" && (
            <div className="uu-cc-section">
              {s.safety && (
                <div className="dd-item" style={{ cursor: "default" }}>
                  <span className="muted small">安全码：{s.safety}</span>
                </div>
              )}
              <div className="dd-item" style={{ cursor: "default" }}>
                <span className="muted small">控制码：{fmtCode(s.code)}</span>
              </div>
              {live && (
                <button
                  type="button"
                  className="dd-item"
                  onClick={() => {
                    s.reconnect();
                    onClose();
                  }}
                >
                  <span>重新连接</span>
                </button>
              )}
            </div>
          )}
        </div>
      )}

      <div className="uu-cc-menu">
        {menuRow("display", <IconMonitor size={15} />, dispLabel)}
        {s.displays.length > 1 && (
          <button type="button" className="uu-cc-row" onClick={nextDisplay}>
            <span className="uu-cc-row-ico"><IconMonitor size={15} /></span>
            <span className="uu-cc-row-label ellipsis">切换下一个屏幕</span>
            <span className="uu-cc-row-kbd">Ctrl+Alt+→</span>
          </button>
        )}
        <div className="uu-cc-sep" />
        {menuRow("quality", <IconSliders size={15} />, "画质")}
        {menuRow("window", <IconPopOut size={15} />, "窗口")}
        {menuRow("sound", <IconVolume size={15} />, "声音")}
        {menuRow("security", <IconShield size={15} />, "安全")}
        {menuRow("peripherals", <IconMouse size={15} />, "外设")}
        {menuRow("tools", <IconKeyboard size={15} />, "工具")}
        {menuRow("more", <IconClipboard size={15} />, "更多")}
        <div className="uu-cc-sep" />
        <button type="button" className="uu-cc-row" onClick={() => void fullscreen()}>
          <span className="uu-cc-row-ico">{immersive ? <IconShrink size={15} /> : <IconExpand size={15} />}</span>
          <span className="uu-cc-row-label">{immersive ? "退出全屏" : "全屏"}</span>
          <span className="uu-cc-row-kbd">Ctrl+Alt+F</span>
        </button>
        <div className="uu-cc-sep" />
        <button
          type="button"
          className="uu-cc-row danger"
          onClick={() => {
            onClose();
            closeTab(s.id);
          }}
        >
          <span className="uu-cc-row-ico"><IconPower size={15} /></span>
          <span className="uu-cc-row-label">退出远控</span>
        </button>
      </div>
    </div>
  );
}

// ───────────────────────── 辅助组件 ─────────────────────────

function CameraSwitch({ s, output }: { s: RemoteSession; output: boolean }) {
  const id = useId();
  const state = output ? s.screenState : s.cameraState;
  const on = output ? s.screenEnabled : s.cameraEnabled;
  const hint = () => {
    if (!output && s.cameraError) return t(`camera.local.${s.cameraError}` as const);
    switch (state) {
      case "ready": return t(output ? "camera.screenReady" : "camera.ready");
      case "streaming": return t(output ? "camera.screenLive" : "camera.live");
      case "noDriver": return t(output ? "camera.driverHere" : "camera.driverThere");
      case "noPermission": return t(output ? "camera.permissionHere" : "camera.permissionThere");
      case "busy": return t("camera.busy");
      case "failed": return t("camera.failed");
      default: return t(on ? "camera.starting" : output ? "camera.screenHint" : "camera.hint");
    }
  };
  return (
    <label className="dd-item toggle" htmlFor={id}>
      <span>
        <span id={`${id}-label`}>{t(output ? "camera.screen" : "camera.send")}</span>
        <span id={`${id}-hint`} className="muted small block" aria-live="polite">{hint()}</span>
      </span>
      <input
        id={id}
        type="checkbox"
        className="switch"
        checked={on}
        aria-labelledby={`${id}-label`}
        aria-describedby={`${id}-hint`}
        onChange={(e) => (output ? s.setScreenEnabled(e.target.checked) : s.setCameraEnabled(e.target.checked))}
      />
    </label>
  );
}

function ExtensionStatus({ s }: { s: RemoteSession }) {
  const state = s.extensionState;
  const waiting = state === null || state === "starting";
  const hint = waiting
    ? t("extension.starting")
    : state === "unavailable"
      ? t("problem.extensionUnavailable")
      : state === "privacy"
        ? t("extension.privacy")
        : t("extension.failed");
  return (
    <div className="stage-overlay">
      <div className="overlay-card" role="status">
        {waiting ? <span className="spinner" /> : <IconWarn size={22} />}
        <p>{hint}</p>
        <button className="ghost-btn" onClick={() => closeTab(s.id)}>{t("common.disconnect")}</button>
      </div>
    </div>
  );
}

function privacyUsable(s: RemoteSession): boolean {
  return s.privacyState !== "unavailable" && s.privacyState !== "notAllowed";
}

function privacyHint(s: RemoteSession): string {
  const mac = s.hostPlatform === "mac";
  switch (s.privacyState) {
    case "unavailable":
      return t(mac ? "privacy.unavailableMac" : "privacy.unavailable");
    case "notAllowed":
      return t("privacy.notAllowed");
    case "starting":
      return t(mac ? "privacy.startingMac" : "privacy.starting");
    case "on":
      return t("privacy.on");
    case "screenOnly":
      return t("privacy.screenOnly");
    case "failed":
      return t("privacy.failed", { detail: s.privacyDetail ?? "—" });
    default:
      if (s.privacyWarning) return t("privacy.notStarted");
      return t(mac ? "privacy.offMac" : "privacy.off");
  }
}

function switcherSessions(sessions: Session[], current: RemoteSession) {
  return current.sessionWindow
    ? sessions.filter(s => isDesktop(s) && s.sessionWindow === current.sessionWindow)
    : sessions.filter(inConsole);
}

function SessionSwitcher({ current, onClose }: { current: RemoteSession; onClose: () => void }) {
  const sessions = switcherSessions(useStore((st) => st.sessions), current);
  return (
    <Popover className="dropdown left session-menu" onClose={onClose}>
      {sessions.map((x) => (
        <SwitcherItem
          key={x.id}
          s={x}
          active={x === current}
          onPick={() => {
            onClose();
            store.setView(x.id);
          }}
        />
      ))}
    </Popover>
  );
}

function SwitcherItem({ s, active, onPick }: { s: Session; active: boolean; onPick: () => void }) {
  useSession(s);
  const title = useSessionTitle(s);
  return (
    <button className={`dd-item ${active ? "active" : ""}`} onClick={onPick}>
      <span className="dd-main">
        <span className={`dot ${s.state}`} />
        <span className="ellipsis">{title}</span>
        {s.kind === "desktop" && s.viewOnly && <span className="badge">{t("connect.viewOnly")}</span>}
        {s.kind === "desktop" && s.extension && <span className="badge">{t("connect.extension")}</span>}
      </span>
      <span className="muted small">{s.state === "live" ? fmtCode(s.code) : sessionStateText(s)}</span>
    </button>
  );
}
