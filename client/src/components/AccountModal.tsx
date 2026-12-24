// UU 风格账户弹窗：登录 / 注册（8~32位含大小写）/ 绑定邮箱 / 邮箱验证码找回密码 / 云端设备同步
import { useEffect, useState } from "react";
import {
  ACCOUNT_URL,
  accountStore,
  bindEmail,
  changePassword,
  login,
  logout,
  register,
  resetPassword,
  sendEmailCode,
  useAccount,
  validatePassword,
  validEmail,
  validUsername,
} from "../lib/account";
import { IconCheck, IconClose, IconLogOut, IconRefresh, IconWarn } from "./Icons";

type Tab = "login" | "register" | "reset";

function PasswordHints({ value }: { value: string }) {
  const c = validatePassword(value);
  return (
    <div className="uu-pw-hints">
      <span className={c.lengthOk ? "ok" : ""}>8~32 位</span>
      <span className={c.hasUpper ? "ok" : ""}>含大写字母</span>
      <span className={c.hasLower ? "ok" : ""}>含小写字母</span>
      <span className="opt">特殊符号可选</span>
    </div>
  );
}

export function AccountModal({ onSync }: { onSync?: () => void }) {
  const open = useAccount((s) => s.modalOpen);
  const user = useAccount((s) => s.user);
  const smtp = useAccount((s) => s.smtpConfigured);
  const syncing = useAccount((s) => s.syncing);
  const lastSyncedAt = useAccount((s) => s.lastSyncedAt);

  const [tab, setTab] = useState<Tab>("login");
  const [account, setAccount] = useState("");
  const [username, setUsername] = useState("");
  const [email, setEmail] = useState("");
  const [code, setCode] = useState("");
  const [password, setPassword] = useState("");
  const [oldPassword, setOldPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<{ kind: "error" | "ok"; text: string } | null>(null);
  const [cooldown, setCooldown] = useState(0);

  useEffect(() => {
    if (!open) return;
    setMsg(null);
    if (user) setEmail(user.email || "");
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") accountStore.closeModal();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, user]);

  useEffect(() => {
    if (cooldown <= 0) return;
    const t = window.setTimeout(() => setCooldown((c) => c - 1), 1000);
    return () => window.clearTimeout(t);
  }, [cooldown]);

  if (!open) return null;

  const close = () => accountStore.closeModal();

  const handleLogin = async (e: React.FormEvent) => {
    e.preventDefault();
    setMsg(null);
    if (!account.trim() || !password) {
      setMsg({ kind: "error", text: "请输入账号和密码" });
      return;
    }
    setBusy(true);
    try {
      await login(account, password);
      setPassword("");
      onSync?.();
      setMsg({ kind: "ok", text: "登录成功，正在同步设备…" });
    } catch (err) {
      setMsg({ kind: "error", text: err instanceof Error ? err.message : String(err) });
    } finally {
      setBusy(false);
    }
  };

  const handleRegister = async (e: React.FormEvent) => {
    e.preventDefault();
    setMsg(null);
    if (!validUsername(username)) {
      setMsg({ kind: "error", text: "用户名需为 3~32 位字母、数字、下划线或点" });
      return;
    }
    if (!validatePassword(password).ok) {
      setMsg({ kind: "error", text: "密码需为 8~32 位，且同时包含大写和小写字母" });
      return;
    }
    if (email.trim() && !validEmail(email)) {
      setMsg({ kind: "error", text: "邮箱格式不正确" });
      return;
    }
    setBusy(true);
    try {
      await register(username, password, email || undefined);
      setPassword("");
      onSync?.();
      setMsg({ kind: "ok", text: "注册成功并已自动登录" });
    } catch (err) {
      setMsg({ kind: "error", text: err instanceof Error ? err.message : String(err) });
    } finally {
      setBusy(false);
    }
  };

  const handleSendCode = async (purpose: "reset" | "bind") => {
    setMsg(null);
    if (!validEmail(email)) {
      setMsg({ kind: "error", text: "请输入正确的邮箱地址" });
      return;
    }
    setBusy(true);
    try {
      const cd = await sendEmailCode(email, purpose);
      setCooldown(cd);
      setMsg({ kind: "ok", text: "验证码已发送到邮箱，请注意查收" });
    } catch (err) {
      setMsg({ kind: "error", text: err instanceof Error ? err.message : String(err) });
    } finally {
      setBusy(false);
    }
  };

  const handleReset = async (e: React.FormEvent) => {
    e.preventDefault();
    setMsg(null);
    if (!validEmail(email)) {
      setMsg({ kind: "error", text: "请输入正确的邮箱地址" });
      return;
    }
    if (!code.trim()) {
      setMsg({ kind: "error", text: "请输入邮箱收到的 6 位验证码" });
      return;
    }
    if (!validatePassword(newPassword).ok) {
      setMsg({ kind: "error", text: "新密码需为 8~32 位，且同时包含大写和小写字母" });
      return;
    }
    setBusy(true);
    try {
      await resetPassword(email, code, newPassword);
      setCode("");
      setNewPassword("");
      setTab("login");
      setMsg({ kind: "ok", text: "密码已重置，请使用新密码登录" });
    } catch (err) {
      setMsg({ kind: "error", text: err instanceof Error ? err.message : String(err) });
    } finally {
      setBusy(false);
    }
  };

  const handleBindEmail = async (e: React.FormEvent) => {
    e.preventDefault();
    setMsg(null);
    if (!validEmail(email)) {
      setMsg({ kind: "error", text: "请输入正确的邮箱地址" });
      return;
    }
    setBusy(true);
    try {
      await bindEmail(email, code || undefined);
      setCode("");
      setMsg({ kind: "ok", text: "邮箱绑定已更新" });
    } catch (err) {
      setMsg({ kind: "error", text: err instanceof Error ? err.message : String(err) });
    } finally {
      setBusy(false);
    }
  };

  const handleChangePassword = async (e: React.FormEvent) => {
    e.preventDefault();
    setMsg(null);
    if (!validatePassword(newPassword).ok) {
      setMsg({ kind: "error", text: "新密码需为 8~32 位，且同时包含大写和小写字母" });
      return;
    }
    setBusy(true);
    try {
      await changePassword(oldPassword, newPassword);
      setOldPassword("");
      setNewPassword("");
      setMsg({ kind: "ok", text: "密码修改成功" });
    } catch (err) {
      setMsg({ kind: "error", text: err instanceof Error ? err.message : String(err) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="uu-modal-backdrop" onMouseDown={(e) => { if (e.target === e.currentTarget) close(); }}>
      <div className="uu-modal" role="dialog" aria-modal="true" aria-label="账户">
        <div className="uu-modal-head">
          <span className="uu-modal-title">{user ? "我的账户" : "Airhand 账户"}</span>
          <button type="button" className="uu-cc-close" aria-label="关闭" onClick={close}>
            <IconClose size={16} />
          </button>
        </div>

        {!ACCOUNT_URL && (
          <div className="uu-modal-msg error">
            <IconWarn size={14} />
            <span>未配置账户服务器地址（AIRHAND_ACCOUNT_URL）</span>
          </div>
        )}

        {msg && (
          <div className={`uu-modal-msg ${msg.kind}`}>
            {msg.kind === "ok" ? <IconCheck size={14} /> : <IconWarn size={14} />}
            <span>{msg.text}</span>
          </div>
        )}

        {!user ? (
          <>
            <div className="uu-modal-tabs">
              <button type="button" className={tab === "login" ? "active" : ""} onClick={() => { setTab("login"); setMsg(null); }}>登录</button>
              <button type="button" className={tab === "register" ? "active" : ""} onClick={() => { setTab("register"); setMsg(null); }}>注册</button>
              <button type="button" className={tab === "reset" ? "active" : ""} onClick={() => { setTab("reset"); setMsg(null); }}>找回密码</button>
            </div>

            {tab === "login" && (
              <form className="uu-modal-form" onSubmit={(e) => void handleLogin(e)}>
                <input
                  type="text"
                  placeholder="用户名或已绑定邮箱"
                  value={account}
                  onChange={(e) => setAccount(e.currentTarget.value)}
                  autoFocus
                />
                <input
                  type="password"
                  placeholder="密码"
                  value={password}
                  onChange={(e) => setPassword(e.currentTarget.value)}
                />
                <button type="submit" className="uu-modal-submit" disabled={busy || !ACCOUNT_URL}>
                  {busy ? "登录中…" : "登录"}
                </button>
              </form>
            )}

            {tab === "register" && (
              <form className="uu-modal-form" onSubmit={(e) => void handleRegister(e)}>
                <input
                  type="text"
                  placeholder="用户名（3~32 位字母/数字/_.-）"
                  value={username}
                  onChange={(e) => setUsername(e.currentTarget.value)}
                  autoFocus
                />
                <input
                  type="email"
                  placeholder="绑定邮箱（可选，用于找回密码）"
                  value={email}
                  onChange={(e) => setEmail(e.currentTarget.value)}
                />
                <input
                  type="password"
                  placeholder="设置密码"
                  value={password}
                  onChange={(e) => setPassword(e.currentTarget.value)}
                />
                <PasswordHints value={password} />
                <button type="submit" className="uu-modal-submit" disabled={busy || !ACCOUNT_URL}>
                  {busy ? "注册中…" : "注册并登录"}
                </button>
              </form>
            )}

            {tab === "reset" && (
              <form className="uu-modal-form" onSubmit={(e) => void handleReset(e)}>
                <div className="uu-relay-input-row">
                  <input
                    type="email"
                    placeholder="已绑定的邮箱"
                    value={email}
                    onChange={(e) => setEmail(e.currentTarget.value)}
                    autoFocus
                  />
                  <button
                    type="button"
                    className="uu-relay-paste"
                    disabled={busy || cooldown > 0}
                    onClick={() => void handleSendCode("reset")}
                  >
                    {cooldown > 0 ? `${cooldown}s` : "发送验证码"}
                  </button>
                </div>
                {!smtp && (
                  <div className="uu-modal-note">
                    提示：管理员尚未在服务器配置发信邮箱（SMTP），配置后即可发送验证码。
                  </div>
                )}
                <input
                  type="text"
                  placeholder="6 位邮箱验证码"
                  value={code}
                  onChange={(e) => setCode(e.currentTarget.value)}
                />
                <input
                  type="password"
                  placeholder="新密码"
                  value={newPassword}
                  onChange={(e) => setNewPassword(e.currentTarget.value)}
                />
                <PasswordHints value={newPassword} />
                <button type="submit" className="uu-modal-submit" disabled={busy || !ACCOUNT_URL}>
                  {busy ? "提交中…" : "重置密码"}
                </button>
              </form>
            )}
          </>
        ) : (
          <div className="uu-modal-profile">
            <div className="uu-profile-card">
              <div className="uu-profile-avatar">{user.username.slice(0, 1).toUpperCase()}</div>
              <div className="uu-profile-meta">
                <div className="uu-profile-name">{user.username}</div>
                <div className="uu-profile-email">{user.email ? `绑定邮箱：${user.email}` : "尚未绑定邮箱"}</div>
              </div>
              <button
                type="button"
                className="uu-relay-paste"
                disabled={syncing}
                onClick={() => onSync?.()}
              >
                <IconRefresh size={13} />
                <span>{syncing ? "同步中…" : "同步设备"}</span>
              </button>
            </div>
            {lastSyncedAt && (
              <div className="uu-modal-note">
                上次同步：{new Date(lastSyncedAt).toLocaleTimeString()}
              </div>
            )}

            <form className="uu-modal-form" onSubmit={(e) => void handleBindEmail(e)}>
              <div className="uu-modal-sec">绑定 / 更换邮箱</div>
              <div className="uu-relay-input-row">
                <input
                  type="email"
                  placeholder="输入邮箱地址"
                  value={email}
                  onChange={(e) => setEmail(e.currentTarget.value)}
                />
                {smtp && (
                  <button
                    type="button"
                    className="uu-relay-paste"
                    disabled={busy || cooldown > 0}
                    onClick={() => void handleSendCode("bind")}
                  >
                    {cooldown > 0 ? `${cooldown}s` : "发验证码"}
                  </button>
                )}
              </div>
              {smtp && (
                <input
                  type="text"
                  placeholder="邮箱验证码"
                  value={code}
                  onChange={(e) => setCode(e.currentTarget.value)}
                />
              )}
              <button type="submit" className="uu-modal-sec-btn" disabled={busy}>
                保存邮箱
              </button>
            </form>

            <form className="uu-modal-form" onSubmit={(e) => void handleChangePassword(e)}>
              <div className="uu-modal-sec">修改密码</div>
              <input
                type="password"
                placeholder="原密码"
                value={oldPassword}
                onChange={(e) => setOldPassword(e.currentTarget.value)}
              />
              <input
                type="password"
                placeholder="新密码"
                value={newPassword}
                onChange={(e) => setNewPassword(e.currentTarget.value)}
              />
              <PasswordHints value={newPassword} />
              <button type="submit" className="uu-modal-sec-btn" disabled={busy}>
                更新密码
              </button>
            </form>

            <button
              type="button"
              className="uu-cc-disconnect"
              onClick={() => void logout().then(close)}
            >
              <IconLogOut size={14} />
              <span>退出登录</span>
            </button>
          </div>
        )}
      </div>
    </div>
  );
}
