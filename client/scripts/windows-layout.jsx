// Only loaded by the layout test. Keep the actual Windows components and replace device I/O.
import { createRoot } from "react-dom/client";
import { Popouts } from "/src/components/PopoutView";
import { submitDeviceAction } from "/src/lib/device-actions";
import { openSession } from "/src/lib/actions";
import { presetSettings } from "/src/lib/presets";
import { HomeView } from "/src/components/HomeView";
import { SettingsView } from "/src/components/SettingsView";
import { TitleBar } from "/src/components/TitleBar";
import { WallpaperProvider } from "/src/components/Wallpaper";
import { api } from "/src/lib/api";
import { accountStore, connectionKey } from "/src/lib/account";
import { setLang } from "/src/lib/i18n";
import { store, useStore } from "/src/lib/store";
import "/src/styles.css";
import "/src/glass.css";
import "/src/home.css";
import "/src/uu.css";

document.documentElement.classList.add("os-win");
Object.assign(api, {
  frame: {
    isMaximized: async () => false,
    visibilityWindow: async () => null,
    focus: async () => window.focus(),
    onResized: () => () => {},
    onMoved: () => () => {},
    monitorSize: async () => ({ width: 1920, height: 1080 }),
  },
  watchDevices(_server, _devices, update) {
    update(new Map([["123456", true]]));
    return () => {};
  },
  host: {}, serverSettings: {}, updates: {},
  saveDevices: async () => {},
  deviceAction: async (...args) => {
    calls.push(args);
    return "accepted";
  },
  view: () => new Proxy({}, { get: () => () => {} }),
  command: async cmd => {
    if (cmd.cmd === "disconnect") disconnected.push(cmd.sid);
    if (cmd.cmd === "clipboardSync") clipboard.push([cmd.sid, cmd.enabled]);
  },
  connect: async (code, opts, _view, onEvent) => {
    if (code === "999999") await new Promise(resolve => { window.layout.finish = resolve; });
    if (code === "888888") throw {kind:"pairingRequired"};
    const hostname = code === "123456" ? "DESKTOP" : "Office " + code;
    onEvent({ type: "hello", hostname, os: "Windows", platform: "windows",
      displays: [{ name: "Main", index: 0, width: 1280, height: 720 }], current: 0,
      shown: [0], maxStreams: 2, actions: [], codecs: ["h264"] });
    return { sid: Number(code), hostName: hostname, hostOs: "Windows", hostKey: "ab".repeat(32),
      resume: Array(16).fill(1), safety: "test" };
  },
  loadWallpaper: async () => "default",
});

const server = "test.invalid:443";
const state = store.get();
state.playRemoteSound = false;
state.app = { version: "1.0.0", configPath: "C:/test/sample", pinned: true, server };
state.servers[0].server = state.defaultServer = state.selectedServer = server;
state.servers[0].status = { state: "connected" };
state.update = { enabled: true, state: "idle", channel: "stable" };
accountStore.get().user = { username: "W".repeat(32), email: "user@example.invalid" };
store.setWebDecoders(["h264", "h265", "av1"]);
store.setHost({
  available: true, runtime: "running", server: { state: "connected" }, code: "111222",
  controllers: [{ viewOnly: false }], autostart: { enabled: true, on: true },
});
store.setDevices(["DESKTOP", "LONG-".repeat(12)].map((name, i) => ({
  name, server, hostKey: "ab".repeat(32), code: String(123456 + i), os: "Windows", lastUsed: 10 - i, resume: [1],
})));

function Console() {
  const settings = useStore((s) => s.view === "settings");
  return (
    <div className="app">
      <WallpaperProvider visible={false}>
        <TitleBar />
        <Popouts />
        <main className="main">{settings ? <SettingsView /> : <HomeView />}</main>
      </WallpaperProvider>
    </div>
  );
}

const calls = [], disconnected = [], clipboard = [];
window.layout = { store, setLang, calls, disconnected, clipboard, api, accountStore, connectionKey, submitDeviceAction,
  open: code => openSession(code, presetSettings(store.get().draft.preset, "h264")) };
setLang("zh");
createRoot(document.getElementById("root")).render(<Console />);
