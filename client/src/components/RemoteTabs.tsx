import { useEffect, useLayoutEffect, useRef, useState } from "react";
import { api, type PopoutFrames } from "../lib/api";
import { cancelConnect, closeTab, fmtCode } from "../lib/actions";
import { useT } from "../lib/i18n";
import type { Popout } from "../lib/popout";
import type { RemoteSession } from "../lib/session";
import { isDesktop, store, useSession, useSessionTitle, useStore } from "../lib/store";
import { IconClose, IconPlus, IconWinClose, IconWinMaximize, IconWinMinimize, IconWinRestore } from "./Icons";

function frame(popup: Popout, action: Parameters<PopoutFrames["sessionFrame"]>[1]) {
  return api.popouts?.sessionFrame(popup.label, action).catch(() => false);
}

function RemoteTab({ s, selected }: { s: RemoteSession; selected: boolean }) {
  const t = useT();
  useSession(s);
  const name = useSessionTitle(s);
  const label = s.extension ? name + " · " + t("connect.extension")
    : s.viewOnly ? name + " · " + t("connect.viewOnly") : name;
  return (
    <div className={selected ? "remote-tab selected" : "remote-tab"}
      onAuxClick={e => { if (e.button === 1) closeTab(s.id); }}>
      <button type="button" className="remote-select" aria-pressed={selected}
        title={label + " · " + fmtCode(s.code)} onClick={() => store.setView(s.id)}>
        <span className={"dot " + s.state} /><span className="ellipsis">{label}</span>
      </button>
      <button type="button" className="remote-close" title={t("session.disconnect") + " · " + label}
        onMouseDown={e => e.preventDefault()} onClick={() => closeTab(s.id)}>
        <IconClose size={13} />
      </button>
    </div>
  );
}

export function RemoteTabs({ popup, active }: { popup: Popout; active?: RemoteSession }) {
  const t = useT();
  const sessions = useStore(st => st.sessions);
  const opening = useStore(st => st.openingTab);
  const strip = useRef<HTMLDivElement>(null);
  useLayoutEffect(() => {
    const el = strip.current!;
    const reveal = () => el.querySelector(opening ? ".pending" : ".selected")
      ?.scrollIntoView({ inline: "nearest", block: "nearest" });
    reveal();
    const observer = new (el.ownerDocument.defaultView ?? window).ResizeObserver(reveal);
    observer.observe(el);
    return () => observer.disconnect();
  }, [sessions, active, opening]);
  return (
    <div className="remote-tabs">
      <div ref={strip} className="remote-strip" role="group" aria-label={t("session.switchSession")}
        onWheel={e => { if (Math.abs(e.deltaY) > Math.abs(e.deltaX)) e.currentTarget.scrollLeft += e.deltaY; }}>
        {sessions.filter(isDesktop).filter(s => s.sessionWindow === popup).map(s =>
          <RemoteTab key={s.id} s={s} selected={s === active} />)}
        {opening?.popup === popup && (
          <div className="remote-tab pending">
            <span className="remote-select"><span className="spinner" /><span className="ellipsis">{opening.title}</span></span>
            <button type="button" className="remote-close" title={t("connect.cancel")} onClick={cancelConnect}>
              <IconClose size={13} />
            </button>
          </div>
        )}
      </div>
      <button type="button" className="remote-add" title={t("remote.add")} onClick={() => {
        store.goHome();
        if (api.frame) void api.frame.focus().catch(() => window.focus());
        else window.focus();
      }}><IconPlus size={16} /></button>
      <div className="remote-drag" onMouseDown={e => {
        if (e.button === 0) void frame(popup, e.detail === 2 ? "toggleMaximize" : "drag");
      }} />
    </div>
  );
}

export function RemoteFrameButtons({ popup }: { popup: Popout }) {
  const t = useT();
  const confirmClose = useRef<HTMLDialogElement>(null);
  const [maximized, setMaximized] = useState(false);
  useEffect(() => {
    let timer: number;
    const read = () => void frame(popup, "isMaximized")?.then(setMaximized);
    const resize = () => {
      window.clearTimeout(timer);
      timer = window.setTimeout(read, 100);
    };
    read();
    popup.win.addEventListener("resize", resize);
    return () => {
      window.clearTimeout(timer);
      popup.win.removeEventListener("resize", resize);
    };
  }, [popup]);
  return (
    <div className="win-buttons">
      <button type="button" className="win-btn" title={t("window.minimize")} onClick={() => void frame(popup, "minimize")}>
        <IconWinMinimize />
      </button>
      <button type="button" className="win-btn" title={t(maximized ? "window.restore" : "window.maximize")}
        onClick={() => void frame(popup, "toggleMaximize")?.then(setMaximized)}>
        {maximized ? <IconWinRestore /> : <IconWinMaximize />}
      </button>
      <button type="button" className="win-btn close" title={t("remote.closeAll")} onClick={() => {
        const state = store.get();
        if (state.openingTab?.popup === popup || state.sessions.some(s => isDesktop(s) && s.sessionWindow === popup && s.state !== "closed")) {
          confirmClose.current?.showModal();
        } else popup.close();
      }}>
        <IconWinClose />
      </button>
      <dialog className="remote-close-dialog" ref={confirmClose} aria-label={t("confirm.close.title")}
        onKeyDown={e => e.stopPropagation()} onPointerDown={e => e.stopPropagation()}>
        <strong>{t("confirm.close.title")}</strong>
        <p>{t("remote.closePrompt")}</p>
        <div>
          <button className="secondary-btn" type="button" onClick={() => confirmClose.current?.close()}>{t("confirm.cancel")}</button>
          <button className="danger-btn" type="button" onClick={() => popup.close()}>{t("confirm.close.ok")}</button>
        </div>
      </dialog>
    </div>
  );
}
