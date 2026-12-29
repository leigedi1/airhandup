# Windows 文件直传与服务器更新

## 使用

1. 两台 Windows 电脑安装带有 Airhandup 桥接模块的 localsendup。旧版 0.0.1beta 安装包和直接运行 Flutter 调试目录不适用。安装器需写入当前用户的卸载项 `{39A84162-3D20-44F1-B1AF-204B9C95C73A}_is1` 和 `InstallLocation`。
2. 在 Airhandup 首页的「设置」上方点击「文件传输」。缺少应用时会提示下载。下载地址暂留空，见 `client/src-tauri/src/localsendup/companion.rs` 的 `DOWNLOAD_URL`。将来接入下载页时应同步更新提示文案，沿用受限链接策略。
3. 两端在 localsendup 启用 HTTPS 接收、关闭网页分享，打开「发送 → 在线传输」。登录、注册由 Airhandup 窗口完成。两端用同一账户。已登录时复用当前身份，切换账户须重新开启在线传输。在 localsendup 退出只解除关联，不退出 Airhandup。
4. 只有同一账户下已开启在线传输、心跳有效的设备参与发现。侧栏显示汇总状态，具体设备在 localsendup 中显示「打洞中」「已直连」或失败。直连成功后再选择设备发送。原有局域网、USB 及远控剪贴板功能各自独立。
5. 在线时关闭主窗口会隐藏到后台，从托盘可以再次打开。停止在线传输、退出应用、撤销登录会关闭相应链路。网络恢复后会重新发现和打洞。重新建链不等于文件断点续传，中断的文件是否需要重发请以 localsendup 的传输结果为准。

## 更新顺序

| 组件 | 变更和兼容性 |
| --- | --- |
| 账户服务 | 必须支持新增的 `POST /api/localsendup`。原登录、注册、设备同步、定时关机和旧版会话的接口保留。只有文件发现强制使用已登录的签名请求。 |
| 中转服务 | 现有 v10 服务已在 `Role::Observe` 的 `ServerHello.observed` 返回发起方公网端点。本次只增加服务端测试，无需更新具备该能力的中转服务。缺少观测能力时请先在测试环境按[中转部署说明](deploy.zh-CN.md)更新到兼容 v10 的实现，保留原证书、数据库和配置。 |
| 两台电脑 | 更新 Windows 客户端并使用支持 v1 管道的 localsendup。旧版 Airhandup 没有管道。旧账户服务或不支持观测的中转会导致在线发现或直连失败，不会回退到服务器传文件。无需修改安卓、网页端或旧版远控协议。 |

### 账户服务操作

1. 确认当前 Python 环境能运行项目的 `account-server/server.py`，依赖见同目录 `requirements.txt`。在隔离环境运行下方测试。保存当前服务代码、服务配置和数据库的可恢复备份。SQLite 运行时请使用在线备份接口，避免遗漏 WAL。
2. 对照现有版本，更新 `account-server/server.py`，保持同目录的 `security.py` 与当前项目匹配。保留现有运行用户、数据库路径、密钥和服务环境。新表和索引仅在 SQLite 连接内临时创建，不需要执行持久化迁移。沿用现有单进程、单数据库连接的账户服务。多进程或多实例部署需要共享有过期时间的在线记录，或让同一账户所有设备落在同一实例。普通按客户端 IP 粘滞无法保证这一点。
3. HTTPS 反向代理沿用现有账户 API 前缀。若已有整段转发规则，无需新端口。若路由使用白名单，加入 `POST` 和预检 `OPTIONS`，保留 Authorization、原始 JSON 字节及现有签名请求头，关闭缓存。不要记录认证头和请求正文。
4. 依照现有服务管理方式重启账户进程。现有 systemd 服务名为 `airhand-account.service` 时可用 `systemctl restart airhand-account.service` 和 `systemctl is-active airhand-account.service`。无需重启正在处理远控的中转服务。
5. 确认账户服务前缀下 `GET /health` 返回 200，未登录提交 `{"offer":null}` 到新接口返回 401。返回 404 时检查代理路径或服务版本。用独立测试账号核对登录、注册、旧版设备同步和跨账户不可见，再逐步升级客户端。

### 回滚

还原原账户服务代码并重启，临时在线记录随进程退出清除。保留升级后的用户数据，正常回滚无需回灌旧数据库。需要回退桌面端时先停止在线传输，再恢复上一个客户端。原有远程桌面不依赖文件发现接口。

## 数据与故障边界

- 管道按 Windows 会话隔离。校验安装目录、调用进程、会话和 TCP 回环连接归属，阻止别的本机进程直接复用代理端口。仅允许本机请求，消息为四字节小端长度加 UTF-8 JSON，请求最长 4096 字节。密码、登录令牌、签名私钥和远控配对凭据不交给 localsendup。安装目录校验不能防御已取得本机用户权限并能替换安装文件的攻击者。
- 账户服务从签名登录会话确定用户。设备每约 6 秒发布设备名、公网 UDP 地址、临时 QUIC 证书摘要和 localsendup HTTPS 证书指纹，单次最多返回 16 个其他端点。停止时撤回，意外退出的记录 24 秒过期。客户端约 9 秒收不到本机心跳或超过 23 秒不能重新验证账户就停止现有隧道。短暂账户超时不立即断开传输。状态请求受每会话、每 IP 和现有全局限流保护。
- 中转只提供地址观测，文件走独立 QUIC 双向流，内层仍为 localsendup 的 HTTPS。每条连接每方向最多 8 条流，转发有背压。没有服务器文件通道、落盘转存或远控会话。物理上网带宽仍由文件和桌面共享。
- 仅接受公网单播端点。双方地址族不通、UDP 被拦截、对称 NAT 或路由器不支持 NAT 回环时可能无法直连。客户端约 8 秒后重试，无活动连接时周期性重新获取映射。同局域网可使用 localsendup 本身的局域网传输。

## 验证

从 Airhandup 根目录在已配置的 Windows 开发环境执行以下命令。均为检查或测试，不生成安装包。

```powershell
Push-Location account-server
python -B -m unittest test_server
Pop-Location
cargo check --locked -p airhand-server
cargo test --locked -p airhand-link -p airhand-server
cargo check --locked --manifest-path client/src-tauri/Cargo.toml --tests
cargo test --locked --manifest-path client/src-tauri/Cargo.toml --lib localsendup
Push-Location client
npm test
Pop-Location
```

自动化覆盖进程与回环校验、会话过期和撤销、用户隔离、双向转发、停止中转后再打洞及重连。发布前仍需用两台已安装的 Windows 电脑跨网络验收。比较收发文件的 SHA-256，测试关闭主窗口、大文件和远控同时使用、禁用 UDP、切换网络、切换账号、关闭接收服务与退出应用。检查失败时不会走中转或留有可用代理端口。
