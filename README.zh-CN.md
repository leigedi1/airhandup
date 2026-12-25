<p align="center">
  <img src="assets/icon.svg" width="96" alt="Airhandup">
</p>

<h1 align="center">Airhandup</h1>

<p align="center">
  <b>轻快、安全、低延迟的跨平台远程桌面</b><br>
  QUIC 传输 · GPU 硬件编解码 · 最高 120 fps · 账户设备同步<br>
  Windows · Android（手机 / 平板）· macOS · Linux · iOS · 浏览器
</p>

<p align="center">
  <a href="https://github.com/leigedi1/airhandup/releases"><img src="https://img.shields.io/github/v/release/leigedi1/airhandup?style=flat-square&color=111827&label=release" alt="Release"></a>
  <img src="https://img.shields.io/badge/platform-Windows%20%7C%20Android-111827?style=flat-square" alt="Platform">
  <img src="https://img.shields.io/badge/license-MIT-111827?style=flat-square" alt="License">
  <a href="https://github.com/sqlpxc/airhand"><img src="https://img.shields.io/badge/based%20on-sqlpxc%2Fairhand-374151?style=flat-square" alt="Upstream"></a>
</p>

<p align="center">
  <a href="https://air.wole110.me/"><b>立即下载</b></a> ·
  <a href="https://github.com/leigedi1/airhandup/releases"><b>GitHub Releases</b></a> ·
  <b>简体中文</b> ·
  <a href="README.en.md">English</a>
</p>

---

**Airhandup** 是一款基于 [sqlpxc/airhand](https://github.com/sqlpxc/airhand) 深度定制优化的高性能、低延迟远程桌面软件。底层沿用 **QUIC + GPU 硬件编解码**（AV1 / HEVC / H.264，最高 120 fps）与 **端到端加密** 引擎，并在界面设计、账户同步、独占控制、移动端操控与日常使用体验上进行了全面升级。

> [!TIP]
> 直接访问下载站 **[air.wole110.me](https://air.wole110.me/)** 即可自动识别你的 Windows 电脑、Android 手机或平板并获取最新安装包。

---

## ✨ Airhandup 增强特性

| 模块 | 亮点说明 |
| :--- | :--- |
| **全新现代化 UI** | 桌面端与移动端全面重构：清晰展示账户下的在线/离线设备、实时同步对方桌面壁纸卡片，点击整张卡片即可直连；支持独立远程窗口与分类控制中心，设置中可随时切换新版 / 原版 UI。 |
| **账户与云端设备同步** | 支持注册、登录与邮箱找回密码，登录态持久化保存；自动去重避免重装产生同名设备，默认隐藏设备自己（可在设置中开启）；**同一账户下的设备免配对码直连**。 |
| **独占控制与一键接管** | 默认开启“同时仅允许一台设备控制”，避免多端误操作冲突；当同账户的另一台设备尝试连接已被控制的电脑时，支持弹窗一键**接管控制**。 |
| **Android 手机 & 平板深度适配** | 手机端右侧加宽常驻快捷栏，平板端支持可拖拽吸边悬浮球；提供**屏幕触控 / 鼠标指针**双模式切换、可调节大小的悬浮鼠标四键（左键/右键拖动选中、持续滚轮、普通滚轮）；键盘上方快捷键栏支持横向滑动（含 `Del` 等常用键）、状态记忆折叠以及醒目的独立立体「快捷键」切换按钮。 |
| **隐私安全与细节体验** | 顶部快捷隐私安全面板、**防窥状态记忆**、独立的系统鼠标/软件鼠标开关、多中转服务器添加与自由切换、内置服务器地址保护、Windows 支持**任意盘符安装**、内置 **GitHub Releases 在线更新**。 |

---

## ⚡ 核心引擎能力

- **GPU 硬件编解码**：支持 AV1 / HEVC / H.264，低延迟无 B 帧模式，按双方能力自动选择最优格式；静止画面几乎不占带宽。
- **QUIC + BBR 低延迟传输**：每帧独立 QUIC 流，丢包不阻塞整条画面；控制指令、音频与画面分离排队，鼠标指针本地绘制。
- **P2P 打洞直连**：支持 IPv4 / IPv6 双向打洞，直连延迟更低时自动绕过中转；直连断开时无缝回退中转。
- **端到端加密**：画面、音频、键鼠与剪贴板均在两端加密传输，中转服务器无法查看内容。
- **Windows 系统服务**：为所有用户安装时支持查看和控制锁屏、登录界面与 UAC 弹窗。
- **更多实用功能**：无线扩展屏、防窥模式、远程终端、双向剪贴板（文字/图片/文件）、音频转发、虚拟 USB 键鼠/手柄/摄像头支持。

---

## 📦 快速下载

| 平台 | 推荐下载 | 说明 |
| :--- | :--- | :--- |
| **Windows 10 / 11 (x64)** | [air.wole110.me](https://air.wole110.me/) · [Releases](https://github.com/leigedi1/airhandup/releases) | `Airhandup_<ver>_windows-x64-setup.exe`，支持任意盘符安装 |
| **Android 7+ (手机 / 平板)** | [air.wole110.me](https://air.wole110.me/) · [Releases](https://github.com/leigedi1/airhandup/releases) | `Airhandup_<ver>_android.apk`（`arm64-v8a`） |

---

## 🛠️ 自建中转与源码构建

### 1. 部署中转服务器（Docker）

需要一台两端均可访问、开放 **UDP 4433** 的机器：

```bash
git clone https://github.com/leigedi1/airhandup.git
cd airhandup
docker compose up -d
docker compose logs airhand | grep fingerprint   # 记录证书 SHA-256 指纹
```

> 证书与控制码数据库保存在 `data/` 目录，请妥善保留。

### 2. 构建桌面客户端（Windows）

```powershell
cd client
npm install
$env:AIRHAND_SERVER    = "relay.example.com:4433"
$env:AIRHAND_SERVER_FP = "<你的证书指纹>"
npm run tauri build
```

产物位于 `client/src-tauri/target/release/bundle/nsis/Airhandup_<version>_x64-setup.exe`。更多平台与参数说明见 [`docs/`](docs/)。

---

## 📁 目录结构

| 目录 | 说明 |
| :--- | :--- |
| `crates/` | 通信协议（`airhand-proto`）、连接层（`airhand-link`）与移动端核心（`airhand-mobile`） |
| `server/` | 中转服务器 |
| `web/` | 网页控制台服务 |
| `client/` | 桌面客户端（Tauri + Rust + React） |
| `android/` | Android 客户端（Kotlin + Jetpack Compose） |
| `ios/` | iOS / iPadOS 客户端（SwiftUI + UIKit） |

---

## 🙏 致谢与许可

- 本项目基于 [sqlpxc/airhand](https://github.com/sqlpxc/airhand) 进行定制与功能增强，感谢原作者及所有贡献者。
- 遵循 [MIT License](LICENSE) 开源协议。
