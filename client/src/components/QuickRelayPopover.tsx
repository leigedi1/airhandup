// 一键添加/切换/分享中转服务器的快捷浮层（点击标题栏服务器状态胶囊打开）
import { useEffect, useRef, useState } from "react";
import { api } from "../lib/api";
import { useT } from "../lib/i18n";
import { errorText } from "../lib/messages";
import { formatRelayShare, parseRelayInput } from "../lib/server-config";
import { isBuiltinServer, serverStatus, store, useStore } from "../lib/store";
import { IconCheck, IconClipboard, IconCopy, IconPlus, IconSettings, IconTrash, IconWarn } from "./Icons";

export function QuickRelayPopover({ onClose }: { onClose: () => void }) {
  const t = useT();
  const servers = useStore((s) => s.servers);
  const selected = useStore((s) => s.selectedServer);
  const defaultServer = useStore((s) => s.defaultServer);
  const sessions = useStore((s) => s.sessions);
  const app = useStore((s) => s.app);
  const saving = useStore((s) => s.savingServers);
  const [input, setInput] = useState("");
  const [name, setName] = useState("");
  const [error, setError] = useState<string | null>(null);
  const [copiedServer, setCopiedServer] = useState<string | null>(null);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const onDown = (e: MouseEvent) => {
      const target = e.target as Element;
      if (ref.current?.contains(target)) return;
      if (target.closest(".pill-btn.server")) return;
      onClose();
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") onClose();
    };
    window.addEventListener("mousedown", onDown);
    window.addEventListener("keydown", onKey);
    return () => {
      window.removeEventListener("mousedown", onDown);
      window.removeEventListener("keydown", onKey);
    };
  }, [onClose]);

  useEffect(() => {
    if (!copiedServer) return;
    const timer = window.setTimeout(() => setCopiedServer(null), 1500);
    return () => clearTimeout(timer);
  }, [copiedServer]);

  const copyShare = async (server: string, fingerprint: string) => {
    try {
      await navigator.clipboard.writeText(formatRelayShare(server, fingerprint));
      setCopiedServer(server);
    } catch {
      // ignore
    }
  };

  const pasteImport = async () => {
    try {
      const text = await api.localClipboardText();
      if (text) {
        setInput(text.trim());
        setError(null);
      }
    } catch {
      setError(t("connect.pasteDenied"));
    }
  };

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!api.serverSettings || !app || saving) return;
    const parsed = parseRelayInput(input);
    if (!parsed) {
      setError(t("uu.relayInvalid"));
      return;
    }
    setError(null);
    store.setSavingServers(true);
    try {
      const cfg = await api.serverSettings.get();
      const exists =
        cfg.server.toLowerCase() === parsed.server.toLowerCase() ||
        cfg.relays.some((r) => r.server.toLowerCase() === parsed.server.toLowerCase());
      if (exists) {
        store.selectServer(
          cfg.server.toLowerCase() === parsed.server.toLowerCase()
            ? cfg.server
            : cfg.relays.find((r) => r.server.toLowerCase() === parsed.server.toLowerCase())!.server,
        );
        setInput("");
        setName("");
        onClose();
        return;
      }
      const nextRelays = [
        ...cfg.relays,
        { name: name.trim(), server: parsed.server, fingerprint: parsed.fingerprint },
      ];
      const saved = await api.serverSettings.setRelays(nextRelays);
      store.configureServers(app, saved, parsed.server);
      setInput("");
      setName("");
      onClose();
    } catch (err) {
      setError(errorText(err));
    } finally {
      store.setSavingServers(false);
    }
  };

  const removeRelay = async (server: string) => {
    if (!api.serverSettings || !app || saving) return;
    store.setSavingServers(true);
    try {
      const cfg = await api.serverSettings.get();
      if (cfg.server.toLowerCase() === server.toLowerCase()) {
        const [first, ...rest] = cfg.relays;
        if (first) {
          await api.serverSettings.setRelays(rest);
          const saved = await api.serverSettings.set(first.server, first.fingerprint);
          store.configureServers(app, saved);
        } else {
          const saved = await api.serverSettings.set("127.0.0.1:4433", "");
          store.configureServers(app, saved);
        }
      } else {
        const nextRelays = cfg.relays.filter((r) => r.server.toLowerCase() !== server.toLowerCase());
        const saved = await api.serverSettings.setRelays(nextRelays);
        store.configureServers(app, saved);
      }
    } catch (err) {
      setError(errorText(err));
    } finally {
      store.setSavingServers(false);
    }
  };

  return (
    <div className="uu-relay-pop" ref={ref} role="dialog" aria-label={t("uu.relayQuickTitle")}>
      <div className="uu-relay-pop-head">
        <span>{t("uu.relayQuickTitle")} ({servers.length})</span>
      </div>

      <ul className="uu-relay-list" role="list">
        {servers.map((r, i) => {
          const st = serverStatus(r);
          const isSelected = r.server === selected;
          const builtin = isBuiltinServer(r.server, defaultServer);
          const inUse = sessions.some((s) => s.server === r.server);
          const label = builtin ? "内置默认服务器" : i === 0 ? r.name || t("server.primary") : r.name || r.server;
          return (
            <li key={r.server} className={`uu-relay-item ${isSelected ? "active" : ""}`}>
              <button
                type="button"
                className="uu-relay-item-main"
                onClick={() => {
                  store.selectServer(r.server);
                  onClose();
                }}
              >
                <span className={`dot ${st}`} />
                <span className="uu-relay-item-meta">
                  <span className="uu-relay-item-name ellipsis">{label}</span>
                  <span className="uu-relay-item-addr mono ellipsis">{builtin ? "地址与证书已隐藏" : r.server}</span>
                </span>
                {isSelected && <IconCheck size={14} className="uu-relay-check" />}
              </button>
              {!builtin && (
                <button
                  type="button"
                  className="uu-icon-subtle"
                  title={t(copiedServer === r.server ? "uu.relayCopied" : "uu.relayCopyShare")}
                  aria-label={t("uu.relayCopyShare")}
                  onClick={() => void copyShare(r.server, r.fingerprint)}
                >
                  {copiedServer === r.server ? <IconCheck size={13} /> : <IconCopy size={13} />}
                </button>
              )}
              {api.serverSettings && (builtin || i > 0) && !inUse && (
                <button
                  type="button"
                  className="uu-icon-subtle"
                  title={t("server.remove")}
                  aria-label={t("server.remove")}
                  disabled={saving}
                  onClick={() => void removeRelay(r.server)}
                >
                  <IconTrash size={13} />
                </button>
              )}
            </li>
          );
        })}
      </ul>

      {api.serverSettings && (
        <form className="uu-relay-form" onSubmit={(e) => void submit(e)}>
          <div className="uu-relay-input-row">
            <input
              type="text"
              value={input}
              autoComplete="off"
              spellCheck={false}
              placeholder={t("uu.relayPlaceholder")}
              onChange={(e) => {
                setInput(e.currentTarget.value);
                setError(null);
              }}
            />
            <button
              type="button"
              className="uu-relay-paste"
              title={t("uu.relayPaste")}
              onClick={() => void pasteImport()}
            >
              <IconClipboard size={13} />
              <span>{t("uu.relayPaste")}</span>
            </button>
          </div>
          <input
            type="text"
            className="uu-relay-name-input"
            value={name}
            autoComplete="off"
            maxLength={40}
            placeholder={t("uu.relayNamePlaceholder")}
            onChange={(e) => setName(e.currentTarget.value)}
          />
          {error && (
            <div className="uu-relay-error" role="alert">
              <IconWarn size={13} />
              <span>{error}</span>
            </div>
          )}
          <button type="submit" className="uu-relay-submit" disabled={saving || !input.trim()}>
            <IconPlus size={14} />
            <span>{t("uu.relayAddUse")}</span>
          </button>
        </form>
      )}

      <div className="uu-relay-foot">
        <button
          type="button"
          className="uu-relay-more"
          onClick={() => {
            onClose();
            store.openSettings("server");
          }}
        >
          <IconSettings size={13} />
          <span>{t("uu.relayAdvanced")}</span>
        </button>
      </div>
    </div>
  );
}
