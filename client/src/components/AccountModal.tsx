// 精简登录 / 注册 / 找回密码弹窗（登录成功后自动关闭并同步设备；邮箱绑定与修改密码已移至「设置 → 账户」）
import { useEffect, useState } from "react";
import {
  ACCOUNT_URL,
  accountStore,
  login,
  register,
  resetPassword,
  sendEmailCode,
  useAccount,
  validatePassword,
  validEmail,
  validUsername,
} from "../lib/account";
import { syncAccountDevices } from "../lib/actions";
import { IconCheck, IconClose, IconWarn } from "./Icons";
import { Logo } from "./Logo";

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

  const [tab, setTab] = useState<Tab>("login");
  const [account, setAccount] = useState("");
  const [username, setUsername] = useState("");
  const [email, setEmail] = useState("");
  const [code, setCode] = useState("");
  const [password, setPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<{ kind: "error" | "ok"; text: string } | null>(null);
  const [cooldown, setCooldown] = useState(0);

  useEffect(() => {
    if (!open) return;
    setMsg(null);
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") accountStore.closeModal();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open]);

  useEffect(() => {
    if (cooldown <= 0) return;
    const t = window.setTimeout(() => setCooldown((c) => c - 1), 1000);
    return () => window.clearTimeout(t);
  }, [cooldown]);

  if (!open || user) return null;

  const close = () => accountStore.closeModal();
  const triggerSync = () => {
    if (onSync) onSync();
    else void syncAccountDevices().catch(() => {});
  };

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
      triggerSync();
      close();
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
      triggerSync();
      close();
    } catch (err) {
      setMsg({ kind: "error", text: err instanceof Error ? err.message : String(err) });
    } finally {
      setBusy(false);
    }
  };

  const handleSendCode = async () => {
    setMsg(null);
    if (!validEmail(email)) {
      setMsg({ kind: "error", text: "请输入正确的邮箱地址" });
      return;
    }
    setBusy(true);
    try {
      const cd = await sendEmailCode(email, "reset");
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

  return (
    <div className="uu-modal-backdrop" onMouseDown={(e) => { if (e.target === e.currentTarget) close(); }}>
      <div className="uu-modal uu-auth-card" role="dialog" aria-modal="true" aria-label="登录 Airhandup">
        <button type="button" className="uu-auth-close" aria-label="关闭" onClick={close}>
          <IconClose size={16} />
        </button>

        <div className="uu-auth-brand">
          <Logo size={28} />
          <div className="uu-auth-heading">
            {tab === "login" ? "登录 Airhandup" : tab === "register" ? "创建账户" : "找回密码"}
          </div>
          <div className="uu-auth-sub">登录后自动同步你的全部设备</div>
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

        {tab === "login" && (
          <form className="uu-modal-form" onSubmit={(e) => void handleLogin(e)}>
            <input
              type="text"
              placeholder="用户名或已绑定邮箱"
              value={account}
              onChange={(e) => setAccount(e.target.value)}
              autoFocus
            />
            <input
              type="password"
              placeholder="密码"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
            />
            <button type="submit" className="uu-modal-submit" disabled={busy || !ACCOUNT_URL}>
              {busy ? "登录中…" : "登录"}
            </button>
            <div className="uu-auth-links">
              <button type="button" onClick={() => { setTab("register"); setMsg(null); }}>注册新账号</button>
              <button type="button" onClick={() => { setTab("reset"); setMsg(null); }}>忘记密码？</button>
            </div>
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
              onChange={(e) => setEmail(e.target.value)}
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
            <div className="uu-auth-links center">
              <button type="button" onClick={() => { setTab("login"); setMsg(null); }}>已有账号？返回登录</button>
            </div>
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
                onClick={() => void handleSendCode()}
              >
                {cooldown > 0 ? `${cooldown}s` : "发验证码"}
              </button>
            </div>
            {!smtp && (
              <div className="uu-modal-note">
                管理员尚未配置发信邮箱（SMTP），配置后即可发送验证码。
              </div>
            )}
            <input
              type="text"
              placeholder="6 位邮箱验证码"
              value={code}
              onChange={(e) => setCode(e.target.value)}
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
            <div className="uu-auth-links center">
              <button type="button" onClick={() => { setTab("login"); setMsg(null); }}>返回登录</button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
