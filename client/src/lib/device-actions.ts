import { accountStore, prepareAccess, prepareShutdownTimer } from "./account";
import { rememberPrivacy } from "./actions";
import { toProblem, type DeviceAction, type SavedDevice } from "./api";
import { sameDevice } from "./devices";
import { t } from "./i18n";
import { problemText } from "./messages";
import { store } from "./store";

const pending = new Set<string>();

/** Single submission, independent of the desktop session. A lost reply is not a reason to retry. */
export async function submitDeviceAction(device: SavedDevice, action: DeviceAction): Promise<string> {
  const { code, server } = device;
  const id = server + "/" + code;
  if (pending.has(id)) return t("deviceOp.busy");
  const relay = store.get().servers.find(r => r.server === server);
  const link = relay?.link;
  if (!link || relay.status.state !== "connected") return t("problem.notConnected");
  const minutes = typeof action === "object" ? action.scheduleShutdown : action === "cancelShutdown" ? 0 : null;
  if (typeof action === "object" && (!Number.isInteger(minutes) || action.scheduleShutdown < 1 || action.scheduleShutdown > 1440)) {
    return t("deviceOp.range");
  }
  pending.add(id);
  try {
    let key = device.hostKey;
    const token = accountStore.get().token;
    if (token) {
      const cloud = await link.controllerPublicKey()
        .then(controller => minutes !== null ? prepareShutdownTimer(server, code, controller, minutes)
          : prepareAccess(server, code, controller, String(action))).catch(() => null);
      if (token !== accountStore.get().token) return t("deviceOp.changed");
      if (key && cloud && key.toLowerCase() !== cloud.toLowerCase()) return problemText({ kind: "hostKeyChanged" });
      key ||= cloud;
    }
    const pairing = () => t(minutes === null ? "deviceOp.pair" : "deviceOp.timerAuth");
    if (!key) return pairing();
    const current = store.get();
    if (!current.servers.some(r => r.server === server && r.link === link && r.status.state === "connected")
        || !current.devices.some(d => sameDevice(d, device) && d.hostKey === device.hostKey)) {
      return t("deviceOp.changed");
    }
    const status = await link.deviceAction(server, code, key, device.resume, action);
    switch (status) {
      case "accepted":
        if (action === "privacyOn" || action === "privacyOff") rememberPrivacy(device, action === "privacyOn");
        return "";
      case "noTimer": return t("deviceOp.noTimer");
      case "pairingRequired": return pairing();
      case "unavailable": return t("deviceOp.unavailable");
      case "failed": return t("deviceOp.failed");
      default: return t("deviceOp.unknown");
    }
  } catch (e) {
    const p = toProblem(e);
    switch (p.kind) {
      case "pairingRequired": return t(minutes === null ? "deviceOp.pair" : "deviceOp.timerAuth");
      case "consoleLost": case "hostEnded": case "hostUnresponsive": case "serverTimeout":
      case "serverLost": case "failed": return t("deviceOp.unknown");
      default: return problemText(p);
    }
  } finally {
    pending.delete(id);
  }
}
