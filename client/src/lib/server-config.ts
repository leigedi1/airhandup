// 中转服务器设置的检查（桌面版的控制台里改服务器地址和证书指纹，见 AppMenu.tsx 的 ServerForm）。
// 规则和 Rust 端的 config::ServerChoice::new、Android 设置里的 validServer 相同：Rust 端会再检查一遍。

/** 主机名里不能有的：空白和控制字符 */
const BAD_HOST_CHAR = /[\s\u0000-\u001f\u007f-\u009f]/;

/** 服务器地址 host:port：端口 1~65535，主机名里不能有空白，IPv6 地址写在方括号里（[2001:db8::1]:4433） */
export function validServer(value: string): boolean {
  const s = value.trim();
  const i = s.lastIndexOf(":");
  if (i <= 0) return false;
  const host = s.slice(0, i);
  const port = s.slice(i + 1);
  if (!/^\d+$/.test(port)) return false;
  const n = Number(port);
  if (n < 1 || n > 65535) return false;
  if (BAD_HOST_CHAR.test(host)) return false;
  const bracketed = host.startsWith("[");
  return bracketed === host.endsWith("]") && (bracketed || !host.includes(":"));
}

/**
 * 证书指纹：64 位十六进制，可以用 `:` 和空白分隔，大小写都行。返回整理后的（64 位小写，没有分隔符，
 * 和服务器日志里打印的一样）；空的是 ""（不固定指纹）；写得不对是 null
 */
export function normalizeFingerprint(value: string): string | null {
  if (/[^0-9a-fA-F:\s]/.test(value)) return null;
  const hex = value.replace(/[:\s]/g, "").toLowerCase();
  return hex.length === 0 || hex.length === 64 ? hex : null;
}

export const DEFAULT_RELAY_PORT = 4433;

/**
 * 智能解析中转服务器输入：
 * - 支持裸域名/IP（自动补 `:4433`）
 * - 支持 `udp://`、`airhand://`、`http(s)://` 前缀与末尾 `/`
 * - 支持 `host:port#fingerprint` 分享格式
 * - 支持从服务器日志直接粘贴（空白分隔或带冒号的 64 位 SHA-256 指纹）
 */
export function parseRelayInput(raw: string): { server: string; fingerprint: string } | null {
  const input = raw.trim();
  if (!input) return null;

  let addrPart = input;
  let fpPart = "";

  const hashIdx = input.indexOf("#");
  if (hashIdx >= 0) {
    addrPart = input.slice(0, hashIdx).trim();
    fpPart = input.slice(hashIdx + 1).trim();
  } else {
    const parts = input.split(/\s+/).filter(Boolean);
    if (parts.length > 1) {
      addrPart = parts[0];
      fpPart = parts.slice(1).join("");
    }
  }

  // 去掉常见协议头和末尾斜杠
  addrPart = addrPart.replace(/^(?:udp|airhand|https?):\/\//i, "").replace(/\/+$/, "").trim();
  if (!addrPart) return null;

  // 若未带端口则默认补 :4433
  let server = addrPart;
  if (addrPart.startsWith("[") && addrPart.endsWith("]")) {
    server = `${addrPart}:${DEFAULT_RELAY_PORT}`;
  } else if (!addrPart.includes(":")) {
    server = `${addrPart}:${DEFAULT_RELAY_PORT}`;
  }

  if (!validServer(server)) return null;
  const fingerprint = normalizeFingerprint(fpPart);
  if (fingerprint === null) return null;
  return { server, fingerprint };
}

/** 格式化为一键分享字符串：`host:port#fingerprint` 或 `host:port` */
export function formatRelayShare(server: string, fingerprint: string): string {
  return fingerprint ? `${server}#${fingerprint}` : server;
}
