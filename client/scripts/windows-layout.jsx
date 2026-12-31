// Only loaded by the layout test. Keep the actual Windows components and replace device I/O.
import { createRoot } from "react-dom/client";
import { HomeView } from "/src/components/HomeView";
import { SettingsView } from "/src/components/SettingsView";
import { TitleBar } from "/src/components/TitleBar";
import { WallpaperProvider } from "/src/components/Wallpaper";
import { api } from "/src/lib/api";
import { accountStore } from "/src/lib/account";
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
    onResized: () => () => {},
    onMoved: () => () => {},
    monitorSize: async () => ({ width: 1920, height: 1080 }),
  },
  watchDevices(_server, _devices, update) {
    update(new Map([["123456", true]]));
    return () => {};
  },
  host: {}, serverSettings: {}, updates: {},
  loadWallpaper: async () => "default",
});

const server = "test.invalid:443";
const state = store.get();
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
  name, server, code: String(123456 + i), os: "Windows", lastUsed: 10 - i, resume: [1],
})));

function Console() {
  const settings = useStore((s) => s.view === "settings");
  return (
    <div className="app">
      <WallpaperProvider visible={false}>
        <TitleBar />
        <main className="main">{settings ? <SettingsView /> : <HomeView />}</main>
      </WallpaperProvider>
    </div>
  );
}

window.layout = { store, setLang };
setLang("zh");
createRoot(document.getElementById("root")).render(<Console />);
