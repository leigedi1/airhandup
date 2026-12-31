import { useLayoutEffect, useState } from "react";
import { api } from "../lib/api";
import { useT } from "../lib/i18n";
import { store, useStore } from "../lib/store";
import { LOCAL_SHORTCUTS, pageFullscreen, SHORTCUT_MODES, type ShortcutStatus } from "../lib/keyboard-lock";
import { OS } from "../lib/platform";
import type { RemoteSession } from "../lib/session";
import { IconCheck, IconChevron, IconKeyboard, IconWarn } from "./Icons";

// 只有 Windows 桌面版的 WebView2 能在保持原窗口大小的同时进入网页全屏并锁定键盘。
const WINDOWED = api.kind === "desktop" && OS === "win";

export function ShortcutPicker({ s }: { s: RemoteSession }) {
  const t = useT();
  const exceptions = useStore((st) => st.shortcutExceptions);
  if (!WINDOWED || s.hostPlatform === "ios") return null;
  return (
    <>
      <div className="pop-title">{t("shortcuts.keyboard")}</div>
      <label className="dd-item toggle">
        <span>{t("shortcuts.forward")}</span>
        <input type="checkbox" className="switch" checked={s.shortcutMode !== "local"}
          onChange={(e) => s.setShortcutMode(e.target.checked ? "focus" : "local")} />
      </label>
      <details className="peripheral-options">
        <summary className="dd-item">
          <IconKeyboard size={16} />
          <span>{t("shortcuts.configure")}</span>
          {s.shortcutMode === "fullscreen" && <small>{t("shortcuts.fullscreen")}</small>}
          <IconChevron size={14} />
        </summary>
        <fieldset className="shortcut-modes" aria-describedby="shortcut-hint">
          <legend className="pop-title">{t("shortcuts.title")}</legend>
          {SHORTCUT_MODES.map((mode) => (
            <label key={mode} className="dd-item toggle">
              {t(`shortcuts.${mode}`)}
              <input type="radio" className="visually-hidden" name="shortcuts" value={mode} checked={s.shortcutMode === mode}
                onChange={() => s.setShortcutMode(mode)} />
              <IconCheck className="choice-check" />
            </label>
          ))}
          <div id="shortcut-hint" className="dd-foot muted small">{t("shortcuts.hint")}</div>
        </fieldset>
        <div className="pop-title">{t("shortcuts.keepLocal")}</div>
        {LOCAL_SHORTCUTS.map(({ bit, label }) => (
          <label key={bit} className="dd-item toggle">
            {label}
            <input className="switch" type="checkbox" checked={!!(exceptions & bit)}
              onChange={(e) => store.setShortcutExceptions(e.target.checked ? exceptions | bit : exceptions & ~bit)} />
          </label>
        ))}
      </details>
    </>
  );
}

/** 主窗口和每个独立窗口只管自己的画面。仅观看、等首帧、重连时不占用快捷键。 */
export function SystemShortcuts({ s, screen, fullscreen }: {
  s: RemoteSession; screen: HTMLElement; fullscreen: boolean;
}) {
  const t = useT();
  const exceptions = useStore((st) => WINDOWED ? st.shortcutExceptions : 0);
  const [status, setStatus] = useState<ShortcutStatus>("off");
  const mode = !s.canCaptureKeyboard ? "local" : WINDOWED ? s.shortcutMode : "fullscreen";
  useLayoutEffect(() => {
    setStatus("off");
    return pageFullscreen(screen.ownerDocument).bind(screen, mode, setStatus, exceptions);
  }, [screen, mode, exceptions]);

  if (fullscreen || mode !== "focus" || status === "off") return null;
  return status === "locked" ? (
    <span className="badge" role="status" title={t("shortcuts.hint")}><IconKeyboard size={15} />{t("shortcuts.locked")}</span>
  ) : (
    <span className="badge warn" role="status"><IconWarn size={15} />{t("shortcuts.failed")}</span>
  );
}
