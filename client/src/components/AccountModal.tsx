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
import { IconAccount, IconArrowRight, IconCheck, IconClose, IconEye, IconLock, IconWarn } from "./Icons";
import { Logo } from "./Logo";

type Tab = "login" | "register" | "reset";

function PasswordHints({ value }: { value: string }) {
  const c = validatePassword(value);
  return (
    <div className="uu-pw-hints">
      <span className={c.lengthOk ? "ok" : ""}>8~32 位</span>
      <span className={c.hasUpper ? "ok" : ""}>含大写字母</span>
      <span className={c.hasLower ? "ok" : ""}>含小写字母</span>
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
  const [visible, setVisible] = useState(false);
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<{ kind: "error" | "ok"; text: string } | null>(null);
  const [cooldown, setCooldown] = useState(0);

  useEffect(() => {
    if (!open) {
      setPassword("");
      setNewPassword("");
      setCode("");
      setVisible(false);
      setTab("login");
      return;
    }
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
  function switchTab(next: Tab) {
    setVisible(false);
    setPassword("");
    setNewPassword("");
    setCode("");
    setMsg(null);
    setTab(next);
  }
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
      setMsg({ kind: "error", text: "密码需为 8–32 位，包含大小写字母" });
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
      setMsg({ kind: "ok", text: "如已绑定，请查收验证码" });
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
      setMsg({ kind: "error", text: "新密码需为 8–32 位，包含大小写字母" });
      return;
    }
    setBusy(true);
    try {
      await resetPassword(email, code, newPassword);
      setCode("");
      setNewPassword("");
      setTab("login");
      setMsg({ kind: "ok", text: "密码已重置，请重新登录" });
    } catch (err) {
      setMsg({ kind: "error", text: err instanceof Error ? err.message : String(err) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="uu-modal-backdrop" onMouseDown={(e) => { if (e.target === e.currentTarget) close(); }}>
      <div className="uu-modal uu-auth-card" role="dialog" aria-modal="true" aria-labelledby="account-heading">
        <button type="button" className="uu-auth-close" aria-label="关闭" onClick={close}>
          <IconClose size={16} />
        </button>

        <div className="uu-auth-brand">
          <Logo size={44} />
          <div className="uu-auth-heading" id="account-heading">
            {tab === "login" ? "登录 Airhandup" : tab === "register" ? "创建账户" : "找回密码"}
          </div>
        </div>

        {!ACCOUNT_URL && (
          <div className="uu-modal-msg error">
            <IconWarn size={14} />
            <span>账户服务未配置</span>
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
            <label htmlFor="login-account">账号</label>
            <div className="uu-auth-field">
              <IconAccount />
              <input id="login-account" type="text" placeholder="用户名或邮箱" autoComplete="username"
                value={account} onChange={(e) => setAccount(e.target.value)} autoFocus required />
            </div>
            <div className="uu-auth-links">
              <label htmlFor="login-password">密码</label>
              <button type="button" disabled={busy} onClick={() => switchTab("reset")}>忘记密码？</button>
            </div>
            <div className="uu-auth-field">
              <IconLock />
              <input id="login-password" type={visible ? "text" : "password"} placeholder="输入密码"
                autoComplete="current-password" value={password} onChange={(e) => setPassword(e.target.value)} required />
              <button type="button" aria-label={visible ? "隐藏密码" : "显示密码"} aria-pressed={visible}
                onClick={() => setVisible(!visible)}><IconEye /></button>
            </div>
            <button type="submit" className="uu-modal-submit" disabled={busy || !ACCOUNT_URL || !account.trim() || !password}>
              {busy ? "登录中…" : <>登录 <IconArrowRight size={17} /></>}
            </button>
            <div className="uu-auth-links center">
              <span>还没有账号？</span>
              <button type="button" disabled={busy} onClick={() => switchTab("register")}>创建账户</button>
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
              placeholder="邮箱（选填）"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
            />
            <input
              type="password"
              placeholder="设置密码" autoComplete="new-password"
              value={password}
              onChange={(e) => setPassword(e.currentTarget.value)}
            />
            <PasswordHints value={password} />
            <button type="submit" className="uu-modal-submit" disabled={busy || !ACCOUNT_URL}>
              {busy ? "注册中…" : "注册并登录"}
            </button>
            <div className="uu-auth-links center">
              <button type="button" disabled={busy} onClick={() => switchTab("login")}>返回登录</button>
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
                disabled={busy || !smtp || cooldown > 0}
                onClick={() => void handleSendCode()}
              >
                {cooldown > 0 ? `${cooldown}s` : "发验证码"}
              </button>
            </div>
            {!smtp && (
              <div className="uu-modal-note">
                暂时无法发送验证码。
              </div>
            )}
            <input
              type="text"
              placeholder="6 位邮箱验证码" autoComplete="one-time-code" inputMode="numeric" maxLength={6}
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
            <input
              type="password"
              placeholder="新密码" autoComplete="new-password"
              value={newPassword}
              onChange={(e) => setNewPassword(e.currentTarget.value)}
            />
            <PasswordHints value={newPassword} />
            <button type="submit" className="uu-modal-submit" disabled={busy || !ACCOUNT_URL}>
              {busy ? "提交中…" : "重置密码"}
            </button>
            <div className="uu-auth-links center">
              <button type="button" disabled={busy} onClick={() => switchTab("login")}>返回登录</button>
            </div>
          </form>
        )}
      </div>
    </div>
  );
}
