<p align="center">
  <img src="assets/icon.svg" width="96" alt="Airhandup">
</p>

<h1 align="center">Airhandup</h1>

<p align="center">
  <b>Fast, secure, low-latency cross-platform remote desktop</b><br>
  QUIC transport · GPU hardware encoding & decoding · up to 120 fps · account device sync<br>
  Windows · Android (phone & tablet) · macOS · Linux · iOS · browser
</p>

<p align="center">
  <a href="https://github.com/leigedi1/airhandup/releases"><img src="https://img.shields.io/github/v/release/leigedi1/airhandup?style=flat-square&color=111827&label=release" alt="Release"></a>
  <img src="https://img.shields.io/badge/platform-Windows%20%7C%20Android-111827?style=flat-square" alt="Platform">
  <img src="https://img.shields.io/badge/license-MIT-111827?style=flat-square" alt="License">
  <a href="https://github.com/sqlpxc/airhand"><img src="https://img.shields.io/badge/based%20on-sqlpxc%2Fairhand-374151?style=flat-square" alt="Upstream"></a>
</p>

<p align="center">
  <a href="https://air.wole110.me/"><b>Download</b></a> ·
  <a href="https://github.com/leigedi1/airhandup/releases"><b>GitHub Releases</b></a> ·
  <a href="README.md">简体中文</a> ·
  <b>English</b>
</p>

---

**Airhandup** is a high-performance, low-latency remote desktop customized from [sqlpxc/airhand](https://github.com/sqlpxc/airhand). Built on **QUIC + GPU hardware encoding/decoding** (AV1 / HEVC / H.264, up to 120 fps) with **end-to-end encryption**, it upgrades the desktop and mobile UI, account synchronization, single-controller takeover, and Android phone/tablet ergonomics.

> [!TIP]
> Visit **[air.wole110.me](https://air.wole110.me/)** to automatically detect your Windows PC, Android phone, or tablet and grab the latest installer.

---

## ✨ What's Enhanced in Airhandup

| Area | Highlights |
| :--- | :--- |
| **Modern Desktop & Mobile UI** | Redesigned device list with live online/offline status, synced remote desktop wallpaper cards (click anywhere on the card to connect), separate remote session windows, categorized control menus, and an option to toggle between the new and classic UI. |
| **Account & Cloud Device Sync** | Sign up, sign in, and reset password via email with persistent login state; automatic deduplication across reinstalls; option to hide the current device (on by default); **no pairing code needed** between devices on the same account. |
| **Exclusive Control & Takeover** | Enabled by default to prevent conflicting multi-device input. When another device on the same account connects to a busy host, it can prompt for one-click **takeover**. |
| **Android Phone & Tablet Polish** | Widened right-side quick bar on phones, draggable edge-snapping floating button on tablets, **Touch / Mouse Pointer** dual mode, resizable 4-button mouse overlay (drag-to-select left/right, continuous scroll, wheel), and a scrollable keyboard shortcut bar (including `Del`) with persistent collapse state and a distinct elevated shortcut toggle. |
| **Privacy & Everyday Polish** | Quick privacy/security popup, **remembered privacy screen state**, independent system/software cursor toggle, multi-relay switching, built-in relay redaction, **custom drive installation on Windows**, and built-in **GitHub Releases auto-update**. |

---

## ⚡ Core Engine

- **GPU Hardware Encoding & Decoding**: AV1 / HEVC / H.264 low-latency mode without B-frames; automatically picks the best format both ends support.
- **QUIC + BBR**: One QUIC stream per frame so packet loss never stalls the stream; control, audio, and video are queued separately with local cursor rendering.
- **Direct P2P Path**: Bidirectional IPv4 / IPv6 hole punching with automatic relay fallback.
- **End-to-End Encryption**: Video, audio, input, and clipboard are encrypted between host and controller.
- **Windows System Service**: View and control the lock screen, sign-in screen, and UAC prompts when installed for all users.
- **Extras**: Wireless second display, privacy mode, remote terminal, two-way clipboard, audio forwarding, and virtual USB input/gamepads/camera support.

---

## 📦 Download

| Platform | Links | Notes |
| :--- | :--- | :--- |
| **Windows 10 / 11 (x64)** | [air.wole110.me](https://air.wole110.me/) · [Releases](https://github.com/leigedi1/airhandup/releases) | `Airhandup_<ver>_windows-x64-setup.exe`, supports installing on any drive |
| **Android 7+ (Phone / Tablet)** | [air.wole110.me](https://air.wole110.me/) · [Releases](https://github.com/leigedi1/airhandup/releases) | `Airhandup_<ver>_android.apk` (`arm64-v8a`) |

---

## 🛠️ Self-Hosting & Building

### 1. Relay Server (Docker)

```bash
git clone https://github.com/leigedi1/airhandup.git
cd airhandup
docker compose up -d
docker compose logs airhand | grep fingerprint   # note the SHA-256 fingerprint
```

### 2. Build Desktop Client (Windows)

```powershell
cd client
npm install
$env:AIRHAND_SERVER    = "relay.example.com:4433"
$env:AIRHAND_SERVER_FP = "<your-cert-fingerprint>"
npm run tauri build
```

Output: `client/src-tauri/target/release/bundle/nsis/Airhandup_<version>_x64-setup.exe`. See [`docs/`](docs/) for other platforms.

---

## 🙏 Credits & License

- Built on top of [sqlpxc/airhand](https://github.com/sqlpxc/airhand). Huge thanks to the original author and contributors.
- Released under the [MIT License](LICENSE).
