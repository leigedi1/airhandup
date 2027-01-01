// UU Remote-style HomeView:
// Left sidebar: collapsible "我的设备" (online lit with green dot + blue OS icon, offline dimmed) + pinned "设置"
// Right card: selected device header (● 在线 + name + ⋮ menu), dark hero preview banner with "进入桌面 →",
//             attached quick-action bar, and compact bottom strip for local host control code & autostart toggle.
import { useEffect, useLayoutEffect, useMemo, useRef, useState } from "react";
import { accountStore, accountPresence, canTakeoverCode, useAccount } from "../lib/account";
import {
  fmtCode,
  forgetDevice,
  hostAction,
  openSession,
  openTerminal,
  renameDevice,
  resetDraft,
  restoreDevice,
  setAutoHostMute,
  setAutoPrivacy,
  setDeviceQuality,
} from "../lib/actions";
import { api, type Codec, type DevicePresence, type HostState, type SavedDevice } from "../lib/api";
import { bestCodec } from "../lib/codec";
import { devicePlatform, deviceTitle, matchDevice, relativeTime } from "../lib/devices";
import { getLang, useT } from "../lib/i18n";
import { problemText } from "../lib/messages";
import { matchPreset, PRESETS, presetName, presetSettings } from "../lib/presets";
import type { RemoteSession } from "../lib/session";
import { isDesktop, selectedRelay, store, useStore, type Draft } from "../lib/store";
import { DeviceActionDialog, type DeviceOperation } from "./DeviceActionDialog";
import { OS } from "../lib/platform";
import { FileTransfer } from "./FileTransfer";
import { ConnectCard } from "./ConnectCard";
import {
  IconAndroid,
  IconApple,
  IconAppWindow,
  IconArrowLeft,
  IconArrowRight,
  IconCheck,
  IconChevron,
  IconCopy,
  IconExtension,
  IconEye,
  IconInfo,
  IconLinux,
  IconLock,
  IconPower,
  IconClock,
  IconMonitor,
  IconMore,
  IconPencil,
  IconPlus,
  IconRefresh,
  IconSearch,
  IconSettings,
  IconShield,
  IconTerminal,
  IconTrash,
  IconVolumeOff,
  IconWarn,
  IconWindows,
} from "./Icons";

const DEVICE_ICONS = {
  mac: IconApple,
  ios: IconApple,
  windows: IconWindows,
  linux: IconLinux,
  android: IconAndroid,
  unknown: IconMonitor,
};

export function HomeView() {
  const t = useT();
  const relay = useStore(selectedRelay);
  const allDevices = useStore((s) => s.devices);
  const showSelfDevice = useStore((s) => s.showSelfDevice);
  const host = useStore((s) => s.host);
  const selfCode = host?.code?.replace(/\D/g, "") ?? "";
  const user = useAccount((s) => s.user);
  const devices = useMemo(() => !user ? [] : allDevices.filter(
    (d) => d.server === relay.server && (showSelfDevice || !selfCode || d.code.replace(/\D/g, "") !== selfCode),
  ), [user, allDevices, relay.server, showSelfDevice, selfCode]);
  const savingServers = useStore((s) => s.savingServers);
  const sessions = useStore((s) => s.sessions);
  const preset = useStore((s) => s.draft.preset);
  const busy = useStore((s) => s.draft.busy || s.savingServers);
  const homeFocus = useStore((s) => s.homeFocus);
  const codec = bestCodec(useStore((s) => s.decoders));
  const updateAvailable = useStore((s) => !!(s.update?.enabled && s.update.state === "available"));
  const showHost = !!api.host && (host === null || host.available);

  const [paired, setPresence] = useState<DevicePresence>(() => new Map());
  const [cloud, setCloud] = useState<DevicePresence>(() => new Map());
  const token = useAccount(s => s.token);
  const needsPresence = !!token && devices.some(d => !paired.has(d.code));
  useLayoutEffect(() => {
    setCloud(new Map());
    if (!needsPresence || savingServers || !relay.server) return;
    let timer: number | undefined;
    let busy = false;
    let last = 0;
    const controller = new AbortController();
    const refresh = async () => {
      if (busy || controller.signal.aborted || document.hidden) return;
      clearTimeout(timer);
      busy = true;
      try {
        const snapshot = await accountPresence(relay.server, controller.signal);
        if (!controller.signal.aborted) {
          last = Date.now();
          setCloud(snapshot);
        }
      } catch {
        if (!controller.signal.aborted && Date.now() - last > 18000) setCloud(new Map());
      } finally {
        busy = false;
        if (!controller.signal.aborted) timer = window.setTimeout(refresh, 8000);
      }
    };
    void refresh();
    document.addEventListener("visibilitychange", refresh);
    return () => {
      controller.abort();
      clearTimeout(timer);
      document.removeEventListener("visibilitychange", refresh);
    };
  }, [token, relay.server, needsPresence, savingServers]);
  // A direct relay subscription wins, including an explicit offline event.
  const presence = useMemo(() => new Map([...cloud, ...paired]), [paired, cloud]);
  useLayoutEffect(() => {
    if (savingServers || !relay.link || !relay.server) {
      setPresence(new Map());
      return;
    }
    return relay.link.watchDevices(relay.server, allDevices, setPresence);
  }, [relay.link, relay.server, allDevices, savingServers]);

  const desktops = useMemo(() => new Map(
    sessions
      .filter(isDesktop)
      .filter((s) => s.server === relay.server && s.mode === "desktop")
      .map((s) => [s.code, s]),
  ), [sessions, relay.server]);

  const { sortedDevices, onlineCount } = useMemo(() => {
    const online: SavedDevice[] = [];
    const offline: SavedDevice[] = [];
    for (const d of devices) {
      const group = desktops.has(d.code) || presence.get(d.code) === true ? online : offline;
      group.push(d);
    }
    const byRecent = (a: SavedDevice, b: SavedDevice) => b.lastUsed - a.lastUsed;
    return { sortedDevices: online.sort(byRecent).concat(offline.sort(byRecent)), onlineCount: online.length };
  }, [devices, desktops, presence]);

  const [collapsed, setCollapsed] = useState(false);
  const [query, setQuery] = useState("");
  const [removed, setRemoved] = useState<SavedDevice | null>(null);
  const [selectedCode, setSelectedCode] = useState<string | null>(() => sortedDevices[0]?.code ?? null);
  const [showConnectForm, setShowConnectForm] = useState(() => devices.length === 0);

  const pane = useRef<HTMLElement>(null);
  // 切换设备或从展开的表单返回时，不沿用上一个页面的滚动位置。
  const paneKey = showConnectForm || !selectedCode ? "connect" : selectedCode;
  useLayoutEffect(() => {
    if (pane.current) pane.current.scrollTop = 0;
  }, [paneKey, relay.server]);


  const draftError = useStore((s) => s.draft.error);
  const draftCode = useStore((s) => s.draft.code);
  const draftMode = useStore((s) => s.draft.mode);
  // Device shortcuts can also require pairing. Show the existing form with the exact failed target.
  useEffect(() => {
    if (draftError && draftError.kind !== "hostBusy" && draftCode) setShowConnectForm(true);
  }, [draftError, draftCode]);

  // 响应标题栏 "+" 或 Ctrl+T：切到控制码连接表单
  const lastFocusRef = useRef(homeFocus);
  useEffect(() => {
    if (homeFocus !== lastFocusRef.current) {
      lastFocusRef.current = homeFocus;
      setCollapsed(false);
      setShowConnectForm(true);
      requestAnimationFrame(() => document.getElementById("connect-code")?.focus());
    }
  }, [homeFocus]);

  // 选中的设备被移除或切换了服务器时自动修正选中项
  useEffect(() => {
    if (!selectedCode || !sortedDevices.some((d) => d.code === selectedCode)) {
      setSelectedCode(sortedDevices[0]?.code ?? null);
    }
  }, [sortedDevices, selectedCode]);

  useEffect(() => {
    if (!removed) return;
    const timer = window.setTimeout(() => setRemoved(null), 6000);
    return () => clearTimeout(timer);
  }, [removed]);

  const shownDevices = useMemo(
    () => query ? sortedDevices.filter((d) => matchDevice(d, query)) : sortedDevices,
    [sortedDevices, query],
  );
  const selectedDevice = useMemo(() => devices.find((d) => d.code === selectedCode) ?? null, [devices, selectedCode]);
  const connectDisabled = busy || relay.status.state !== "connected";

  const openDevice = (d: SavedDevice, mode: Draft["mode"]) => {
    if (mode === "terminal") {
      void openTerminal(d.code);
    } else if (codec) {
      void openSession(d.code, d.quality ?? presetSettings(preset, codec), { mode });
    }
  };

  return (
    <div className="uu-home">
      {/* 左侧边栏：我的设备 + 底部设置 */}
      <aside className="uu-sidebar">
        <div className="uu-sidebar-head">
          <button
            type="button"
            className="uu-sidebar-toggle"
            aria-expanded={!collapsed}
            onClick={() => setCollapsed((c) => !c)}
          >
            <IconMonitor size={16} />
            <span>{t("devices.title")}</span>
            {devices.length > 0 && (
              <span className="uu-sidebar-count">
                {onlineCount}/{devices.length}
              </span>
            )}
            <IconChevron size={15} className={`uu-chevron ${collapsed ? "collapsed" : ""}`} />
          </button>
          <button
            type="button"
            className={`uu-sidebar-add ${showConnectForm ? "active" : ""}`}
            title={t("uu.connectNew")}
            aria-label={t("uu.connectNew")}
            onClick={() => {
              setCollapsed(false);
              resetDraft();
              setShowConnectForm(true);
              requestAnimationFrame(() => document.getElementById("connect-code")?.focus());
            }}
          >
            <IconPlus size={16} />
          </button>
        </div>

        {user && !collapsed && (devices.length > 4 || query) && (
          <div className="uu-sidebar-search">
            <IconSearch size={14} />
            <input
              type="search"
              value={query}
              autoComplete="off"
              spellCheck={false}
              placeholder={t("devices.search")}
              aria-label={t("devices.search")}
              onChange={(e) => setQuery(e.currentTarget.value)}
              onKeyDown={(e) => {
                if (e.key === "Escape") setQuery("");
              }}
            />
          </div>
        )}

        {user && removed?.server === relay.server && (
          <div className="uu-undo-bar" role="status">
            <span className="ellipsis">{t("devices.removed", { name: deviceTitle(removed) })}</span>
            <button
              type="button"
              className="text-btn"
              onClick={() => {
                restoreDevice(removed);
                setSelectedCode(removed.code);
                setShowConnectForm(false);
                setRemoved(null);
              }}
            >
              {t("devices.undo")}
            </button>
          </div>
        )}

        {!user ? (
          <div className="uu-sidebar-login">
            <span>{t("devices.loginHint")}</span>
            <button type="button" className="primary-btn" onClick={accountStore.openModal}>
              {t("devices.login")}
            </button>
          </div>
        ) : !collapsed && (
          <ul className="uu-device-list" role="list">
            {shownDevices.length > 0 ? (
              shownDevices.map((d) => {
                const session = desktops.get(d.code);
                const online = session ? true : presence.get(d.code);
                const isLit = online === true;
                const isSelected = !showConnectForm && selectedCode === d.code;
                const platform = session?.hostPlatform ?? devicePlatform(d.os);
                const Icon = DEVICE_ICONS[platform];
                const title = deviceTitle(d);
                return (
                  <li key={`${d.server}/${d.code}`}>
                    <div
                      className={`uu-device-row ${isSelected ? "selected" : ""} ${isLit ? "online" : "offline"}`}
                    >
                      <button
                        type="button"
                        className="uu-device-row-main"
                        title={`${title} · ${fmtCode(d.code)}`}
                        onClick={() => {
                          setSelectedCode(d.code);
                          setShowConnectForm(false);
                        }}
                        onDoubleClick={() => {
                          if (isLit && !connectDisabled && codec) {
                            openDevice(d, "desktop");
                          }
                        }}
                      >
                        <span className={`uu-online-dot ${isLit ? "lit" : ""}`} aria-hidden="true" />
                        <span className={`uu-os-badge ${isLit ? "lit" : ""}`} aria-hidden="true">
                          <Icon size={14} />
                        </span>
                        <span className="uu-device-name ellipsis">{title}</span>
                      </button>
                      {isLit && !connectDisabled && codec && (
                        <button
                          type="button"
                          className="uu-row-go"
                          title={t("uu.quickConnect")}
                          aria-label={`${t("uu.quickConnect")} · ${title}`}
                          onClick={() => openDevice(d, "desktop")}
                        >
                          <IconArrowRight size={13} />
                        </button>
                      )}
                    </div>
                  </li>
                );
              })
            ) : query ? (
              <li className="uu-sidebar-empty">{t("devices.noMatch")}</li>
            ) : (
              <li className="uu-sidebar-empty">{t("uu.noDevicesHint")}</li>
            )}
          </ul>
        )}

        <div className="uu-sidebar-foot">
          <FileTransfer />
          <button
            type="button"
            className="uu-settings-link"
            onClick={() => store.openSettings()}
          >
            <IconSettings size={17} />
            <span>{t("settings.title")}</span>
            {updateAvailable && <span className="uu-dot-badge" />}
          </button>
        </div>
      </aside>

      {/* 右侧主卡片 */}
      <section ref={pane} className="uu-main-pane">
        <div className="uu-main-card">
          {showConnectForm || !selectedDevice ? (
            <div className="uu-connect-wrap">
              {selectedDevice && (
                <button
                  type="button"
                  className="uu-back-btn"
                  onClick={() => setShowConnectForm(false)}
                >
                  <IconArrowLeft size={15} />
                  <span>{t("uu.backToDevices")}</span>
                </button>
              )}
              <ConnectCard />
            </div>
          ) : (
            <DeviceDetail
              key={selectedDevice.server + "/" + selectedDevice.code}
              device={selectedDevice}
              online={desktops.has(selectedDevice.code) ? true : presence.get(selectedDevice.code)}
              session={desktops.get(selectedDevice.code)}
              disabled={connectDisabled}
              codec={codec}
              fallbackPreset={preset}
              onOpen={(mode) => openDevice(selectedDevice, mode)}
              onForget={() => {
                forgetDevice(selectedDevice);
                setRemoved(selectedDevice);
              }}
            />
          )}
        </div>

        {/* 底部本机被控与开机自启快捷条 */}
        {showHost && <HostStrip host={host} />}
      </section>

      {draftError?.kind === "hostBusy" && draftCode && (() => {
        const allowTakeover = canTakeoverCode(draftCode) && !!user;
        return (
          <div className="stage-overlay" role="dialog" aria-modal="true" style={{ position: "fixed", inset: 0, zIndex: 1000 }}>
            <div className="overlay-card">
              <IconWarn size={26} />
              <h2 className="overlay-title">
                {allowTakeover ? "接管这台设备？" : "无法连接"}
              </h2>
              <p className="muted">
                {allowTakeover
                  ? "接管后，另一台设备会断开连接。"
                  : "已有其他设备在控制这台电脑。"}
              </p>
              <div className="overlay-actions">
                {allowTakeover ? (
                  <>
                    <button
                      type="button"
                      className="primary-btn"
                      onClick={() => {
                        const target = devices.find((d) => d.code === draftCode);
                        const mode = draftMode === "terminal" ? "desktop" : draftMode;
                        store.patchDraft({ error: null });
                        if (codec) {
                          void openSession(
                            draftCode,
                            target?.quality ?? presetSettings(preset, codec),
                            { mode, takeoverAccount: String(user.id) },
                          );
                        }
                      }}
                    >
                      接管
                    </button>
                    <button type="button" className="ghost-btn" onClick={() => store.patchDraft({ error: null })}>
                      取消
                    </button>
                  </>
                ) : (
                  <button type="button" className="primary-btn" onClick={() => store.patchDraft({ error: null })}>
                    确定
                  </button>
                )}
              </div>
            </div>
          </div>
        );
      })()}
    </div>
  );
}

// ───────────────────────── 设备详情卡片（图一右侧） ─────────────────────────

function DeviceDetail({
  device,
  online,
  session,
  disabled,
  codec,
  fallbackPreset,
  onOpen,
  onForget,
}: {
  device: SavedDevice;
  online?: boolean;
  session?: RemoteSession;
  disabled: boolean;
  codec: Codec | null;
  fallbackPreset: typeof PRESETS[number]["id"];
  onOpen: (mode: Draft["mode"]) => void;
  onForget: () => void;
}) {
  const videoReady = !!codec;
  const t = useT();
  const [menuOpen, setMenuOpen] = useState(false);
  const [operation, setOperation] = useState<DeviceOperation | null>(null);
  const more = (op: DeviceOperation) => {
    setMenuOpen(false);
    setOperation(op);
  };
  const [editing, setEditing] = useState(false);
  const menuRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    setMenuOpen(false);
    setEditing(false);
  }, [device.server, device.code]);

  useLayoutEffect(() => {
    if (!menuOpen) return;
    const menu = menuRef.current!.querySelector<HTMLElement>(".uu-dropdown")!;
    const card = menu.closest<HTMLElement>(".uu-main-card")!;
    const fit = () => {
      const available = card.getBoundingClientRect().bottom - menu.getBoundingClientRect().top - 8;
      menu.style.maxHeight = Math.max(120, Math.min(available, window.innerHeight - 150)) + "px";
    };
    fit();
    const observer = new ResizeObserver(fit);
    observer.observe(card);
    window.addEventListener("resize", fit);
    const close = (e: MouseEvent) => {
      if (!menuRef.current?.contains(e.target as Node)) setMenuOpen(false);
    };
    const escape = (e: KeyboardEvent) => {
      if (e.key !== "Escape") return;
      e.preventDefault();
      setMenuOpen(false);
      menuRef.current?.querySelector("button")?.focus({ preventScroll: true });
    };
    window.addEventListener("pointerdown", close, true);
    window.addEventListener("keydown", escape);
    return () => {
      observer.disconnect();
      window.removeEventListener("resize", fit);
      window.removeEventListener("pointerdown", close, true);
      window.removeEventListener("keydown", escape);
    };
  }, [menuOpen]);

  const title = deviceTitle(device);
  const platform = session?.hostPlatform ?? devicePlatform(device.os);
  const windowsOrMac = platform === "windows" || platform === "mac";
  const isComputer = platform !== "android" && platform !== "ios";
  const actions = OS === "win" && api.kind === "desktop";
  const power = actions && (windowsOrMac || platform === "linux");
  const lastUsed = relativeTime(device.lastUsed, Date.now(), getLang() === "zh" ? "zh-CN" : "en");

  const statusTone = online === true ? "online" : online === false ? "offline" : "muted";
  const statusLabel =
    online === true
      ? t("devices.online")
      : online === false
        ? t("devices.offline")
        : t("uu.statusUnknown");

  const canEnter = (online === true || online === undefined || !!session) && !disabled && videoReady;
  const wallpaper = useAccount((s) => s.wallpapers[`${device.server}/${device.code}`] ?? "");

  return (
    <div className="uu-detail">
      {operation && <DeviceActionDialog device={device} initial={operation}
        onClose={() => { setOperation(null); menuRef.current?.querySelector("button")?.focus(); }} />}
      <header className="uu-detail-head">
        <span className={`uu-status-pill ${statusTone}`}>
          <span className="dot" />
          {statusLabel}
        </span>

        {editing ? (
          <input
            className="uu-rename-input"
            autoFocus
            defaultValue={title}
            maxLength={60}
            aria-label={t("devices.rename")}
            onFocus={(e) => e.currentTarget.select()}
            onKeyDown={(e) => {
              if (e.nativeEvent.isComposing || e.keyCode === 229) return;
              if (e.key === "Escape") e.currentTarget.value = title;
              if (e.key === "Escape" || e.key === "Enter") {
                e.preventDefault();
                e.currentTarget.blur();
              }
            }}
            onBlur={(e) => {
              if (e.currentTarget.value !== title) renameDevice(device, e.currentTarget.value);
              setEditing(false);
            }}
          />
        ) : (
          <h1 className="uu-detail-title ellipsis" title={title}>
            {title}
          </h1>
        )}

        <div className="uu-detail-more" ref={menuRef}>
          <button
            type="button"
            className="uu-more-btn"
            aria-label={t("devices.actions", { name: title })}
            aria-expanded={menuOpen}
            onClick={() => setMenuOpen((o) => !o)}
          >
            <IconMore size={20} />
          </button>

          {menuOpen && (
            <div className="uu-dropdown" role="menu">
              <button
                type="button"
                className="uu-dd-item"
                onClick={() => {
                  setMenuOpen(false);
                  setEditing(true);
                }}
              >
                <IconPencil size={15} />
                <span>{t("devices.rename")}</span>
              </button>
              <button
                type="button"
                className="uu-dd-item"
                onClick={() => {
                  void navigator.clipboard?.writeText(device.code);
                  setMenuOpen(false);
                }}
              >
                <IconCopy size={15} />
                <span>{t("host.copyCode")} ({fmtCode(device.code)})</span>
              </button>
              {actions && windowsOrMac && (
                <button type="button" className="uu-dd-item toggle" role="switch"
                  aria-checked={!!device.persistentPrivacy}
                  onClick={() => more(device.persistentPrivacy ? "privacyOff" : "privacyOn")}>
                  <span className="uu-dd-label"><IconShield size={15} />{t("deviceOp.privacy")}</span>
                  <span className="switch" />
                </button>
              )}
              {windowsOrMac && (
                <label className="uu-dd-item toggle">
                  <span className="uu-dd-label">
                    <IconShield size={15} />
                    <span>{t("devices.autoPrivacy")}</span>
                  </span>
                  <input
                    type="checkbox"
                    className="switch"
                    checked={device.autoPrivacy === true}
                    onChange={(e) => setAutoPrivacy(device, e.target.checked)}
                  />
                </label>
              )}
              {isComputer && (
                <label className="uu-dd-item toggle">
                  <span className="uu-dd-label">
                    <IconVolumeOff size={15} />
                    <span>{t("devices.autoHostMute")}</span>
                  </span>
                  <input
                    type="checkbox"
                    className="switch"
                    checked={device.autoHostMute === true}
                    onChange={(e) => setAutoHostMute(device, e.target.checked)}
                  />
                </label>
              )}
              {(power || (actions && platform === "android")) && (
                <>
                  <div className="uu-dd-sep" />
                  <button type="button" className="uu-dd-item" onClick={() => more("lockScreen")}>
                    <IconLock size={15} />{t("deviceOp.lockScreen")}
                  </button>
                  {power ? (
                    <>
                      <button type="button" className="uu-dd-item" onClick={() => more("shutdown")}>
                        <IconPower size={15} />{t("deviceOp.shutdown")}
                      </button>
                      <button type="button" className="uu-dd-item" onClick={() => more("restart")}>
                        <IconRefresh size={15} />{t("deviceOp.restart")}
                      </button>
                      <button type="button" className="uu-dd-item" onClick={() => more("scheduleShutdown")}>
                        <IconClock size={15} />{t("deviceOp.scheduleShutdown")}
                      </button>
                    </>
                  ) : (
                    <button type="button" className="uu-dd-item" onClick={() => more("powerMenu")}>
                      <IconPower size={15} />{t("deviceOp.powerMenu")}
                    </button>
                  )}
                </>
              )}
              <div className="uu-dd-sep" />
              <button
                type="button"
                className="uu-dd-item danger"
                onClick={() => {
                  setMenuOpen(false);
                  onForget();
                }}
              >
                <IconTrash size={15} />
                <span>{t("devices.forget")}</span>
              </button>
            </div>
          )}
        </div>
      </header>

      {/* 桌面壁纸 / 深空渐变预览横幅（整张卡片可点击连接） + 底部无缝快捷动作栏 */}
      <div className="uu-hero-wrap">
        <div
          className={`uu-hero-banner ${online === false && !session ? "dimmed" : ""} ${canEnter ? "clickable" : ""} ${wallpaper ? "has-wallpaper" : ""}`}
          role="button"
          tabIndex={canEnter ? 0 : -1}
          aria-disabled={!canEnter}
          onClick={() => {
            if (canEnter) onOpen("desktop");
          }}
          onKeyDown={(e) => {
            if (canEnter && (e.key === "Enter" || e.key === " ")) {
              e.preventDefault();
              onOpen("desktop");
            }
          }}
        >
          {wallpaper ? (
            <>
              <img className="uu-hero-wallpaper" src={wallpaper} alt="" draggable={false} />
              <div className="uu-hero-scrim" aria-hidden="true" />
            </>
          ) : (
            <div className="uu-hero-arc" aria-hidden="true" />
          )}
          <div className="uu-hero-meta">
            <span>{fmtCode(device.code)}</span>
            {device.os && <span>· {device.os}</span>}
            {lastUsed && <span>· {lastUsed}</span>}
          </div>

          <div className="uu-hero-center">
            {online === false && !session ? (
              <>
                <span className="uu-enter-btn disabled">
                  {t("uu.deviceOffline")}
                </span>
                <button
                  type="button"
                  className="uu-try-link"
                  disabled={disabled || !videoReady}
                  onClick={(e) => {
                    e.stopPropagation();
                    onOpen("desktop");
                  }}
                >
                  {t("uu.tryAnyway")}
                </button>
              </>
            ) : (
              <span className={`uu-enter-btn ${canEnter ? "" : "disabled"}`}>
                <span>{session?.state === "live" ? t("devices.open") : t("uu.enterDesktop")}</span>
                <IconArrowRight size={18} strokeWidth={2} />
              </span>
            )}
          </div>
        </div>

        <div className="uu-action-bar">
          <button
            type="button"
            className="uu-action-item"
            disabled={disabled || !videoReady}
            onClick={() => onOpen("viewOnly")}
          >
            <IconEye size={16} />
            <span>{t("connect.viewOnly")}</span>
          </button>

          {isComputer && (
            <button
              type="button"
              className="uu-action-item"
              disabled={disabled}
              onClick={() => onOpen("terminal")}
            >
              <IconTerminal size={16} />
              <span>{t("connect.short.terminal")}</span>
            </button>
          )}

          {platform === "windows" && (
            <button
              type="button"
              className="uu-action-item"
              disabled={disabled || !videoReady}
              onClick={() => onOpen("application")}
            >
              <IconAppWindow size={16} />
              <span>{t("connect.application")}</span>
            </button>
          )}

          {windowsOrMac && (
            <button
              type="button"
              className="uu-action-item"
              disabled={disabled || !videoReady}
              onClick={() => onOpen("extension")}
            >
              <IconExtension size={16} />
              <span>{t("connect.extension")}</span>
            </button>
          )}
        </div>
      </div>

      {/* 每台设备的连接偏好（画质预设、自动防窥、自动静音） */}
      <div className="uu-device-prefs">
        <div className="uu-pref-row">
          <span className="uu-pref-label">{t("uu.defaultQuality")}</span>
          <div className="uu-pref-pills" role="group" aria-label={t("uu.defaultQuality")}>
            {PRESETS.map(({ id }) => {
              const current = device.quality ? matchPreset(device.quality) : fallbackPreset;
              const active = current === id;
              return (
                <button
                  key={id}
                  type="button"
                  className={`uu-pref-pill ${active ? "active" : ""}`}
                  disabled={!codec}
                  onClick={() => {
                    if (codec) setDeviceQuality(device, presetSettings(id, codec));
                  }}
                >
                  {presetName(id)}
                </button>
              );
            })}
          </div>
        </div>

        {(windowsOrMac || isComputer) && (
          <div className="uu-pref-toggles">
            {windowsOrMac && (
              <label className="uu-pref-toggle">
                <IconShield size={14} />
                <span>{t("devices.autoPrivacy")}</span>
                <input
                  type="checkbox"
                  className="switch"
                  checked={device.autoPrivacy === true}
                  onChange={(e) => setAutoPrivacy(device, e.target.checked)}
                />
              </label>
            )}
            {isComputer && (
              <label className="uu-pref-toggle">
                <IconVolumeOff size={14} />
                <span>{t("devices.autoHostMute")}</span>
                <input
                  type="checkbox"
                  className="switch"
                  checked={device.autoHostMute === true}
                  onChange={(e) => setAutoHostMute(device, e.target.checked)}
                />
              </label>
            )}
          </div>
        )}
      </div>
    </div>
  );
}

// ───────────────────────── 底部本机被控 & 开机自启条 ─────────────────────────

function HostStrip({ host }: { host: HostState | null }) {
  const t = useT();
  const running = host?.runtime === "running";
  const autostart = host?.autostart ?? null;
  const [copied, setCopied] = useState<"code" | "pairing" | null>(null);

  useEffect(() => {
    if (!copied) return;
    const timer = window.setTimeout(() => setCopied(null), 1500);
    return () => clearTimeout(timer);
  }, [copied]);

  const copy = async (what: "code" | "pairing") => {
    const val = host?.[what];
    if (!val) return;
    try {
      await navigator.clipboard.writeText(val);
      setCopied(what);
    } catch {
      // ignore
    }
  };

  return (
    <div className="uu-host-strip">
      {host?.runtime === "stopped" && (
        <div className="uu-host-alert bad" role="alert">
          <IconWarn size={15} />
          <span>{t("host.stopped")}</span>
          <button
            type="button"
            className="primary-btn small"
            onClick={() => hostAction({ cmd: "startService" })}
          >
            {t("host.startService")}
          </button>
        </div>
      )}

      {host?.runtime === "elsewhere" && (
        <div className="uu-host-alert" role="status">
          <IconInfo size={15} />
          <span>{t("host.elsewhere")}</span>
        </div>
      )}

      {running && host.controllers.length > 0 && (
        <div className="uu-host-alert warn" role="status">
          <span className="dot live-ring" />
          <span>{t("host.controlledBy", { n: host.controllers.length })}</span>
          <button
            type="button"
            className="danger-ghost small"
            onClick={() => hostAction({ cmd: "kickAll" })}
          >
            {t("host.kickAll")}
          </button>
        </div>
      )}

      <div className="uu-host-row">
        <div className="uu-host-codes">
          <span
            className={`uu-host-dot ${
              running && host.server.state === "connected" && host.code
                ? "online"
                : host?.runtime === "stopped" || host?.server.state === "disconnected"
                  ? "offline"
                  : "pending"
            }`}
            aria-hidden="true"
          />
          <span className="uu-host-label">{t("uu.thisDevice")}</span>
          {running && host.code ? (
            <button
              type="button"
              className="uu-code-chip"
              title={t("host.clickToCopy")}
              onClick={() => void copy("code")}
            >
              <span className="mono">{fmtCode(host.code)}</span>
              {copied === "code" ? <IconCheck size={14} /> : <IconCopy size={14} />}
            </button>
          ) : (
            <span className="uu-host-sub">
              {host?.server.state === "disconnected"
                ? problemText(host.server.reason)
                : t("host.status.starting")}
            </span>
          )}
          {running && (
            <button
              type="button"
              className="uu-icon-subtle"
              title={t("host.newCode")}
              aria-label={t("host.newCode")}
              disabled={!host.code}
              onClick={() => store.setConfirm({ kind: "newCode" })}
            >
              <IconRefresh size={14} />
            </button>
          )}
        </div>

        {autostart && (
          <label className="uu-autostart-toggle">
            <span>{t("uu.autostart")}</span>
            <input
              type="checkbox"
              className="switch"
              checked={autostart.on}
              disabled={!autostart.enabled}
              onChange={(e) => hostAction({ cmd: "setAutostart", on: e.target.checked })}
            />
          </label>
        )}
      </div>
    </div>
  );
}
