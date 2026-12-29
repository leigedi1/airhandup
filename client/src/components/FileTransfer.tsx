import { invoke } from "@tauri-apps/api/core";
import { useRef, useState } from "react";
import { useAccount } from "../lib/account";
import { api } from "../lib/api";
import { OS } from "../lib/platform";
import { useT } from "../lib/i18n";

export function FileTransfer() {
  const t = useT();
  const status = useAccount((s) => s.fileStatus);
  const [busy, setBusy] = useState(false);
  const [missing, setMissing] = useState(false);
  const dialog = useRef<HTMLDialogElement>(null);
  if (api.kind !== "desktop" || OS !== "win") return null;

  async function launch() {
    if (busy) return;
    setBusy(true);
    const result = await invoke<string>("localsendup_launch").catch(() => "failed");
    setBusy(false);
    if (result === "started") return;
    setMissing(result === "missing");
    dialog.current?.showModal();
  }

  return <>
    <button type="button" className="uu-settings-link" disabled={busy} onClick={launch}>
      <svg aria-hidden width="17" height="17" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
        <path d="M3 7h17m-5-5 5 5-5 5M21 17H4m5-5-5 5 5 5" />
      </svg>
      <span>{t("fileTransfer.title")}</span>
      {status && <span className={`uu-file-state ellipsis ${status}`}>{t(status === "failed" ? "fileTransfer.failedPunch" : `fileTransfer.${status}`)}</span>}
    </button>
    <dialog ref={dialog} className="uu-file-dialog" aria-labelledby="file-title" aria-describedby="file-info">
      <strong id="file-title">{t("fileTransfer.title")}</strong>
      <p id="file-info">{t(missing ? "fileTransfer.missing" : "fileTransfer.failed")}</p>
      <form method="dialog"><button type="submit">{t("fileTransfer.close")}</button></form>
    </dialog>
  </>;
}
