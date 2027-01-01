import { useLayoutEffect, useRef, useState } from "react";
import type { DeviceAction, SavedDevice } from "../lib/api";
import { fmtCode, deviceTitle } from "../lib/devices";
import { store } from "../lib/store";
import { submitDeviceAction } from "../lib/device-actions";
import { useT } from "../lib/i18n";

export type DeviceOperation = Exclude<DeviceAction, object> | "scheduleShutdown";

export function DeviceActionDialog({ device, initial, onClose }: {
  device: SavedDevice; initial: DeviceOperation; onClose: () => void;
}) {
  const t = useT();
  const dialog = useRef<HTMLDialogElement>(null);
  const [op, setOp] = useState(initial);
  const [minutes, setMinutes] = useState("30");
  const [phase, setPhase] = useState<"ask" | "busy" | "done" | "error">("ask");
  const [error, setError] = useState("");
  const schedule = op === "scheduleShutdown";
  const valid = !schedule || (/^[0-9]{1,4}$/.test(minutes) && +minutes >= 1 && +minutes <= 1440);
  const busy = phase === "busy";
  const destructive = op === "shutdown" || op === "restart";
  const label = t(`deviceOp.${op}`);
  const submit = async () => {
    if (!valid || phase !== "ask") return;
    setPhase("busy");
    const problem = await submitDeviceAction(device, schedule ? { scheduleShutdown: +minutes } : op);
    setError(problem);
    setPhase(problem ? "error" : "done");
  };
  useLayoutEffect(() => {
    const el = dialog.current!;
    el.showModal();
    el.querySelector<HTMLButtonElement>(".ghost-btn")?.focus();
    return () => el.close();
  }, []);
  return (
    <dialog ref={dialog} className="device-action-dialog" aria-labelledby="operation-title"
      onCancel={e => { e.preventDefault(); if (!busy) onClose(); }}>
      <h2 id="operation-title">{label}</h2>
      <div className="action-device">{deviceTitle(device)} · {fmtCode(device.code)}</div>
      {phase === "ask" ? (
        <>
          {schedule && (
            <label className="timer-delay">
              <input type="number" min="1" max="1440" step="1" value={minutes} aria-invalid={!valid}
                onChange={e => setMinutes(e.target.value)} />
              {t("deviceOp.minutes")}
            </label>
          )}
          <p>{valid ? t(`deviceOp.${op}Hint`) : t("deviceOp.range")}</p>
          <div className="action-buttons">
            {schedule && <button type="button" className="text-btn" onClick={() => setOp("cancelShutdown")}>
              {t("deviceOp.cancelShutdown")}
            </button>}
            <button type="button" className="ghost-btn" autoFocus onClick={onClose}>{t("confirm.cancel")}</button>
            <button type="button" className={"primary-btn" + (destructive ? " destructive" : "")}
              disabled={!valid} onClick={() => void submit()}>{label}</button>
          </div>
        </>
      ) : (
        <>
          <p role="status">{busy ? t("deviceOp.sending") : error ||
            (schedule ? t("deviceOp.scheduled", { minutes: +minutes })
            : op === "cancelShutdown" ? t("deviceOp.cancelled") : t("deviceOp.received", { action: label }))}</p>
          {!busy && <div className="action-buttons">
            {(error === t("deviceOp.pair") || error === t("deviceOp.timerAuth")) && (
              <button type="button" className="ghost-btn" onClick={() => {
                onClose();
                store.patchDraft({ code: device.code, mode: "viewOnly", pairing: "", error: { kind: "pairingRequired" } });
              }}>{t("devices.pair")}</button>
            )}
            <button type="button" className="primary-btn" autoFocus onClick={onClose}>{t("session.close")}</button>
          </div>}
        </>
      )}
    </dialog>
  );
}
