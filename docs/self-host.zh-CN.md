# 自建 Airhandup 服务器

[返回首页](../README.md) · [English](self-host.md) · [客户端构建环境](building.zh-CN.md)

两端首先要连到同一个中转服务。只使用控制码和配对码，可以完成第 1、3 步后直接验证连接。要使用登录、设备列表和同账户授权，再部署账户 API，让两端都使用同一个 HTTPS 地址。

以下示例用于一台新装的 Debian 12 主机。在 root 终端执行，客户端构建命令除外。已有部署请先读文末的升级说明，保留原配置与数据。

| 准备项 | 要求 |
| --- | --- |
| 中转 | `relay.example.com` 解析到主机，防火墙和云安全组放行 **UDP 4433**。域名需支持直接访问 UDP。 |
| 账户 | `account.example.com` 解析到主机，放行 **TCP 80、443**。Python 仅监听回环地址，**不要对外开放 8795**。 |
| 工具 | Git、Docker Engine、Docker Compose v2。账户服务另需 Python 3.11、venv、systemd 和 Caddy。两端和服务器保持系统时间同步。 |

示例域名都要换成自己的。两个域名可以指向同一 IP。所有服务器命令都从同一份源码的根目录执行。

## 1. 从本仓库构建中转

```sh
git clone https://github.com/leigedi1/airhandup.git
cd airhandup
git rev-parse HEAD
docker compose version
install -d -m 700 data
docker compose -f docker-compose.yml -f deploy/compose.source.yaml config --quiet
docker compose -f docker-compose.yml -f deploy/compose.source.yaml build airhand
docker compose -f docker-compose.yml -f deploy/compose.source.yaml up -d --no-build airhand
docker compose -f docker-compose.yml -f deploy/compose.source.yaml ps
docker compose -f docker-compose.yml -f deploy/compose.source.yaml logs airhand | grep 'Certificate SHA-256 fingerprint'
```

记下当前提交号及日志里的证书指纹。`deploy/compose.source.yaml` 使用本地镜像名，避免部署时拉取根配置中的上游镜像。后续管理该实例时继续带上这两个 `-f` 参数。

首次启动会生成 `data/cert.pem`、`data/key.pem` 和 `data/airhand.db`。保留整个目录。换证书后需重新核验客户端指纹，丢失数据库会影响已有控制码。有关 UDP 缓冲区、多连接限制和可选浏览器控制台，见[中转参数](deploy.zh-CN.md)。

## 2. 配置账户服务与 HTTPS

### 安装账户 API

```sh
apt-get update
apt-get install -y python3 python3-venv caddy curl
install -d -m 755 /opt/airhandup/account
install -m 644 account-server/server.py account-server/security.py account-server/requirements.txt /opt/airhandup/account/
python3 -m venv /opt/airhandup/account/.venv
/opt/airhandup/account/.venv/bin/python -m pip install -r /opt/airhandup/account/requirements.txt
install -d -m 700 /etc/airhandup
test -e /etc/airhandup/account.env || install -m 600 deploy/account.env.example /etc/airhandup/account.env
install -m 644 deploy/airhandup-account.service /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now airhandup-account
curl -fsS http://127.0.0.1:8795/health
```

健康检查应返回 `"ok": true`。服务由 systemd 分配运行身份和可写目录，SQLite 文件位于 `/var/lib/airhandup-account/account.db`。如启动失败，查看 `journalctl -u airhandup-account -n 50 --no-pager`。

**可选邮件验证**　在 `/etc/airhandup/account.env` 中填写发信服务商提供的 `SMTP_HOST`、`SMTP_PORT`、`SMTP_USER`、`SMTP_PASS` 和 `SMTP_FROM`。隐式 TLS 使用 `SMTP_SSL=1`，STARTTLS 使用 `SMTP_SSL=0`。执行 `systemctl restart airhandup-account`。`/health` 中的 `smtp` 仅表示已配置主机和发件人，请用测试邮箱实际收取验证码。未配置时邮箱验证码功能不可用。

### 配置反向代理

将 [Caddy 模板](../deploy/Caddyfile.example) 中的域名换成实际域名，把以下站点块加入 `/etc/caddy/Caddyfile`，已有同名站点则合并配置。保留其他站点，确保请求路径和签名头原样传到 API。

```caddyfile
account.example.com {
    reverse_proxy 127.0.0.1:8795
}
```

```sh
caddy validate --config /etc/caddy/Caddyfile
systemctl enable --now caddy
systemctl reload caddy
curl -fsS https://account.example.com/health
```

若本机检查成功而公网失败，检查 DNS、证书、端口和代理日志。只有回环地址上的代理应能连接 8795。使用其他代理时，应由代理写入实际客户端来源地址。

## 3. 配置客户端

在**客户端构建机**准备[构建依赖](building.zh-CN.md)。Android 可以将根目录 [.env.example](../.env.example) 复制为 `.env` 后填写。Windows 桌面端请在同一 PowerShell 终端显式设置全部构建变量。以下设置两端都能读取。

```powershell
$env:AIRHAND_SERVER = "relay.example.com:4433"
$env:AIRHAND_SERVER_FP = "<替换为中转日志里的 64 位十六进制指纹>"
$env:AIRHAND_ACCOUNT_URL = "https://account.example.com"
$env:AIRHAND_UPDATE_REPO = "your-org/your-repo"
```

只部署中转时，省略账户地址，同时检查本地 `.env` 是否留有旧值。账户地址使用 HTTPS 根地址，不带 `/api`。自行维护安装包时，更新仓库填自己的 GitHub `owner/repo`。省略该项时 Windows 和 Android 默认检查 Airhandup 发布页，安装公开版本可能覆盖自建配置。

从源码根目录分别运行所需平台的命令。

```powershell
# Windows
Push-Location client
npm ci
npm run tauri build
Pop-Location

# Android 测试包
Push-Location android
.\gradlew.bat assembleDebug
Pop-Location
```

正式发布请配置独立的签名密钥，详见[构建说明](building.zh-CN.md)。客户端可读取编译进去的服务地址和指纹。SMTP 密码、私钥、数据库、签名材料不得写入客户端配置或提交到仓库。

## 4. 验收与排错

| 测试 | 预期和排查方法 |
| --- | --- |
| 控制码连接 | 两端选同一中转并核对指纹。用不同账户首次连接，确认需要配对。连接超时先查 UDP 4433，TCP 端口测试无法验证 QUIC。 |
| 同账户设备 | 两端登录同一测试账户并等待设备上线，检查列表与连接。异常时核对两端的账户地址、中转地址、时钟和代理转发头。 |
| 邮箱 | 需要验证码时实际收一封测试邮件。检查发件人授权、端口和 TLS 模式，日志中不要公开验证码。 |
| 持久化 | 在测试环境重启服务，核对证书指纹、原控制码和登录后的设备列表。 |

## 5. 升级、备份和回滚

1. 安排维护窗口，记录当前提交、镜像 ID 和配置版本。停止中转会断开会话。先停止需要备份的服务，避免复制到正在写入的 SQLite 文件。
2. 将整个 `data/`、`/var/lib/airhandup-account/` 的实际内容、`/etc/airhandup/` 和 Caddy 配置备份到仓库外的受限位置。systemd 动态用户目录可能是符号链接，检查备份中确实包含数据库、WAL 和私钥。先在隔离位置验证备份。
3. 切换到要部署的源码提交。按第 1 步重新构建并启动中转。账户服务更新 `server.py`、`security.py` 和依赖，保留原环境文件与数据库，执行 `systemctl restart airhandup-account`。若改动了服务单元，先重新安装单元并执行 `systemctl daemon-reload`。
4. 复测第 4 步。回滚时先停服务，恢复备份对应的代码、镜像、配置、目录权限和数据，再启动并核对指纹。回滚数据库会丢失备份之后的变更，操作前另存当前状态。
