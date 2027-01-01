<p align="center"><img src="assets/icon.svg" width="84" alt="Airhandup"></p>

<h1 align="center">Airhandup</h1>

<p align="center">用手机或电脑访问远程桌面，支持自建中转和账户服务。</p>

<p align="center">
  <a href="https://github.com/leigedi1/airhandup/releases"><b>下载安装包</b></a> ·
  <a href="docs/self-host.zh-CN.md"><b>部署服务器</b></a> ·
  <a href="docs/building.zh-CN.md">从源码构建</a> ·
  <a href="README.en.md">English</a>
</p>

## 开始使用

1. 在被控电脑安装 Windows 版，启动后确认设备在线。
2. 在手机或另一台电脑打开 Airhandup。两端登录同一账户后，从设备列表选择电脑。不同账户首次连接时，输入对方的控制码，再用配对码确认。
3. 选择「远程桌面」进行操作，或选择「仅观看」。临时协助结束后，在被控电脑上断开连接。

| 平台 | 在 [Releases](https://github.com/leigedi1/airhandup/releases) 中选择 |
| --- | --- |
| Windows 10 / 11 x64 | 文件名以 `_windows-x64-setup.exe` 结尾的安装程序 |
| Android 手机 / 平板 | 文件名以 `_android.apk` 结尾的安装包 |

Windows 和 Android 分别更新。发布标签和客户端版本号可能不同。如果最新一条发布里只有一个平台，向下查找包含另一平台安装包的最近一次正式发布。

## 可以做什么

- **多台设备**　同步设备名称、在线状态与桌面封面。在 Windows 上用标签页切换远程会话，或在主窗口内连接。
- **手机操作电脑**　切换触控和鼠标模式，按习惯配置悬浮鼠标按钮与键盘快捷栏。常用应用可以从设备详情页启动。
- **远程管理**　按被控端支持情况使用远程终端、防窥、定时关机和扩展屏。部分功能需要系统服务或虚拟显示驱动。
- **连接与画质**　使用 QUIC 传输，支持 P2P 直连和中转。可用的 H.264、HEVC、AV1 编解码方式与设备硬件有关。
- **文件传输**　支持远程剪贴板。另可在 Windows 上配合 [localsendup](docs/localsendup.zh-CN.md) 进行同账户文件直传，需单独安装兼容版本。

## 自建服务器

[完整部署指南](docs/self-host.zh-CN.md) 包含从源码构建中转、配置账户 API 和 HTTPS、设置客户端、验证、备份及回滚。只使用控制码和配对码连接时，可以只部署中转。

| 服务 | 默认端口 | 用途 |
| --- | --- | --- |
| [中转服务](server/) | UDP 4433 | 设备连接、直连协商和远程桌面中转 |
| [账户服务](account-server/) | 本机 TCP 8795，对外 HTTPS 443 | 注册登录、设备同步和同账户授权 |
| [网页控制台](web/) | 按需配置 | 在浏览器中连接设备，见[网页部署说明](docs/deploy.zh-CN.md) |

已有 Docker Compose 的 Linux 主机可在仓库根目录运行以下命令，用当前源码启动中转。

```sh
docker compose -f docker-compose.yml -f deploy/compose.source.yaml build airhand
docker compose -f docker-compose.yml -f deploy/compose.source.yaml up -d --no-build airhand
docker compose -f docker-compose.yml -f deploy/compose.source.yaml logs airhand | grep fingerprint
```

请保存 `data/`，在两端核对同一份证书指纹。自建账户服务需要在构建客户端时指定 `AIRHAND_ACCOUNT_URL`。公开模板见 [客户端配置](.env.example) 和 [账户服务配置](deploy/account.env.example)。

## 源码与文档

| 位置 | 内容 |
| --- | --- |
| [client](client/) · [android](android/) | Tauri / React 桌面端与 Kotlin / Jetpack Compose 安卓端 |
| [crates](crates/) · [server](server/) | Rust 协议、网络连接、移动核心和中转 |
| [account-server](account-server/) · [deploy](deploy/) | Python 账户服务、SQLite 数据和部署模板 |
| [ios](ios/) · [web](web/) | iOS 工程及浏览器控制台源码，发布支持以实际附件为准 |

[构建环境](docs/building.zh-CN.md) · [架构](docs/architecture.zh-CN.md) · [使用说明](docs/usage.zh-CN.md) · [Android](docs/android.zh-CN.md) · [安全设计](docs/security.zh-CN.md) · [已知限制](docs/limitations.zh-CN.md)

提交问题前，请遮盖截图和日志里的控制码、配对码、邮箱、令牌及私人服务器地址。请勿上传 `.env`、数据库、私钥或签名文件。

Airhandup 基于 [sqlpxc/airhand](https://github.com/sqlpxc/airhand) 开发，感谢上游作者和贡献者。项目采用 [MIT 许可证](LICENSE)，第三方组件保留各自许可。
