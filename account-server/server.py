#!/usr/bin/env python3
"""Lightweight Airhand Account Server (Python 3.11 stdlib + SQLite WAL).

Features:
- Register / Login (username or email) with scrypt password hashing
- Password policy: 8..32 chars, must contain uppercase AND lowercase (special chars optional)
- Email binding & 6-digit SMTP verification code password reset (rate-limited, 10m TTL)
- Account-based device list sync across computers
"""

from __future__ import annotations

import hashlib
import hmac
import json
import os
import re
import secrets
import smtplib
import sqlite3
import ssl
import threading
import time
from email.message import EmailMessage
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any
from urllib.parse import urlparse

LISTEN = os.environ.get("ACCOUNT_LISTEN", "127.0.0.1:8795")
DB_PATH = os.environ.get("ACCOUNT_DB", "/opt/airhand/account/account.db")
SESSION_TTL = 60 * 60 * 24 * 30  # 30 days
CODE_TTL = 60 * 10  # 10 minutes
CODE_COOLDOWN = 60  # 60 seconds
MAX_CODE_ATTEMPTS = 5

SMTP_HOST = os.environ.get("SMTP_HOST", "").strip()
SMTP_PORT = int(os.environ.get("SMTP_PORT", "465") or "465")
SMTP_USER = os.environ.get("SMTP_USER", "").strip()
SMTP_PASS = os.environ.get("SMTP_PASS", "").strip()
SMTP_FROM = os.environ.get("SMTP_FROM", SMTP_USER).strip()
SMTP_SSL = os.environ.get("SMTP_SSL", "1").strip() not in ("0", "false", "no")

USERNAME_RE = re.compile(r"^[A-Za-z0-9_.-]{3,32}$")
EMAIL_RE = re.compile(r"^[^@\s]+@[^@\s]+\.[^@\s]+$")
UPPER_RE = re.compile(r"[A-Z]")
LOWER_RE = re.compile(r"[a-z]")

_db_lock = threading.Lock()


def smtp_configured() -> bool:
    return bool(SMTP_HOST and SMTP_FROM)


def connect_db() -> sqlite3.Connection:
    os.makedirs(os.path.dirname(os.path.abspath(DB_PATH)), exist_ok=True)
    conn = sqlite3.connect(DB_PATH, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA journal_mode=WAL")
    conn.execute("PRAGMA foreign_keys=ON")
    return conn


DB = connect_db()


def init_db() -> None:
    with _db_lock:
        DB.executescript(
            """
            CREATE TABLE IF NOT EXISTS users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username TEXT UNIQUE NOT NULL COLLATE NOCASE,
                email TEXT UNIQUE COLLATE NOCASE,
                email_verified INTEGER NOT NULL DEFAULT 0,
                pw_salt BLOB NOT NULL,
                pw_hash BLOB NOT NULL,
                created_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS sessions (
                token_hash TEXT PRIMARY KEY,
                user_id INTEGER NOT NULL,
                expires_at INTEGER NOT NULL,
                created_at INTEGER NOT NULL,
                FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
            );
            CREATE TABLE IF NOT EXISTS email_codes (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                email TEXT NOT NULL COLLATE NOCASE,
                purpose TEXT NOT NULL,
                code_hash TEXT NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 0,
                expires_at INTEGER NOT NULL,
                created_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS devices (
                user_id INTEGER NOT NULL,
                server TEXT NOT NULL,
                code TEXT NOT NULL,
                name TEXT NOT NULL DEFAULT '',
                alias TEXT,
                os TEXT NOT NULL DEFAULT '',
                wallpaper TEXT NOT NULL DEFAULT '',
                updated_at INTEGER NOT NULL,
                PRIMARY KEY (user_id, server, code),
                FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
            );
            """
        )
        try:
            DB.execute("ALTER TABLE devices ADD COLUMN wallpaper TEXT NOT NULL DEFAULT ''")
        except sqlite3.OperationalError:
            pass
        # One-time deduplication: keep only the newest row per (user_id, server, LOWER(name)) when name != ''
        DB.execute(
            """
            DELETE FROM devices
            WHERE name != '' AND rowid NOT IN (
                SELECT rowid FROM (
                    SELECT rowid,
                           ROW_NUMBER() OVER (
                               PARTITION BY user_id, server, LOWER(name)
                               ORDER BY updated_at DESC, rowid DESC
                           ) AS rn
                    FROM devices
                    WHERE name != ''
                ) WHERE rn = 1
            )
            """
        )
        DB.commit()


def hash_password(pw: str, salt: bytes | None = None) -> tuple[bytes, bytes]:
    if salt is None:
        salt = secrets.token_bytes(16)
    digest = hashlib.scrypt(pw.encode("utf-8"), salt=salt, n=16384, r=8, p=1, dklen=32)
    return salt, digest


def verify_password(pw: str, salt: bytes, expected: bytes) -> bool:
    _, digest = hash_password(pw, salt)
    return hmac.compare_digest(digest, expected)


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def hash_code(email: str, purpose: str, code: str) -> str:
    raw = f"{email.lower()}:{purpose}:{code}".encode("utf-8")
    return hashlib.sha256(raw).hexdigest()


def validate_username(u: str) -> bool:
    return bool(USERNAME_RE.match(u))


def validate_password(pw: str) -> tuple[bool, str]:
    if len(pw) < 8 or len(pw) > 32:
        return False, "密码长度需在 8 到 32 位之间"
    if not UPPER_RE.search(pw) or not LOWER_RE.search(pw):
        return False, "密码必须同时包含大写字母和小写字母"
    return True, ""


def validate_email(e: str) -> bool:
    return 0 < len(e) <= 120 and bool(EMAIL_RE.match(e))


def public_user(row: sqlite3.Row) -> dict[str, Any]:
    return {
        "id": row["id"],
        "username": row["username"],
        "email": row["email"] or "",
        "emailVerified": bool(row["email_verified"]),
        "createdAt": row["created_at"],
    }


def send_email_code(to_email: str, code: str, purpose: str) -> None:
    msg = EmailMessage()
    msg["Subject"] = "Airhand 密码找回验证码" if purpose == "reset" else "Airhand 邮箱绑定验证码"
    msg["From"] = SMTP_FROM
    msg["To"] = to_email
    msg.set_content(
        f"您的 Airhand 验证码是：{code}\n\n"
        f"该验证码 10 分钟内有效。如非本人操作，请忽略此邮件。"
    )
    if SMTP_SSL:
        ctx = ssl.create_default_context()
        with smtplib.SMTP_SSL(SMTP_HOST, SMTP_PORT, timeout=15, context=ctx) as server:
            if SMTP_USER and SMTP_PASS:
                server.login(SMTP_USER, SMTP_PASS)
            server.send_message(msg)
    else:
        with smtplib.SMTP(SMTP_HOST, SMTP_PORT, timeout=15) as server:
            server.ehlo()
            server.starttls(context=ssl.create_default_context())
            if SMTP_USER and SMTP_PASS:
                server.login(SMTP_USER, SMTP_PASS)
            server.send_message(msg)


def create_session(user_id: int) -> str:
    now = int(time.time())
    token = secrets.token_urlsafe(32)
    with _db_lock:
        DB.execute("DELETE FROM sessions WHERE expires_at < ?", (now,))
        DB.execute(
            "INSERT INTO sessions(token_hash, user_id, expires_at, created_at) VALUES (?, ?, ?, ?)",
            (hash_token(token), user_id, now + SESSION_TTL, now),
        )
        DB.commit()
    return token


def get_session_user(token: str) -> sqlite3.Row | None:
    if not token:
        return None
    now = int(time.time())
    th = hash_token(token)
    with _db_lock:
        row = DB.execute(
            """
            SELECT u.* FROM sessions s
            JOIN users u ON u.id = s.user_id
            WHERE s.token_hash = ? AND s.expires_at > ?
            """,
            (th, now),
        ).fetchone()
    return row


def verify_and_consume_code(email: str, purpose: str, code: str) -> tuple[bool, str]:
    now = int(time.time())
    with _db_lock:
        row = DB.execute(
            """
            SELECT * FROM email_codes
            WHERE email = ? AND purpose = ?
            ORDER BY id DESC LIMIT 1
            """,
            (email, purpose),
        ).fetchone()
        if not row or row["expires_at"] < now:
            return False, "验证码已过期或不存在，请重新获取"
        if row["attempts"] >= MAX_CODE_ATTEMPTS:
            return False, "尝试次数过多，请重新获取验证码"
        expected = row["code_hash"]
        actual = hash_code(email, purpose, code)
        if not hmac.compare_digest(expected, actual):
            DB.execute("UPDATE email_codes SET attempts = attempts + 1 WHERE id = ?", (row["id"],))
            DB.commit()
            return False, "验证码不正确"
        DB.execute("DELETE FROM email_codes WHERE email = ? AND purpose = ?", (email, purpose))
        DB.commit()
    return True, ""


def list_devices(user_id: int) -> list[dict[str, Any]]:
    with _db_lock:
        rows = DB.execute(
            """
            SELECT server, code, name, alias, os, wallpaper, updated_at
            FROM devices WHERE user_id = ?
            ORDER BY updated_at DESC
            """,
            (user_id,),
        ).fetchall()
    return [
        {
            "server": r["server"],
            "code": r["code"],
            "name": r["name"],
            "alias": r["alias"],
            "os": r["os"],
            "wallpaper": r["wallpaper"] or "",
            "updatedAt": r["updated_at"],
        }
        for r in rows
    ]


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt: str, *args: Any) -> None:
        print(f"[account] {self.client_address[0]} {fmt % args}", flush=True)

    def _cors(self) -> None:
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "Content-Type, Authorization")

    def _json(self, status: int, body: dict[str, Any]) -> None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self._cors()
        self.end_headers()
        self.wfile.write(data)

    def _read_json(self) -> dict[str, Any] | None:
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            return None
        if length > 4 * 1024 * 1024:
            return None
        raw = self.rfile.read(length) if length > 0 else b"{}"
        try:
            obj = json.loads(raw.decode("utf-8"))
            return obj if isinstance(obj, dict) else None
        except Exception:
            return None

    def _bearer(self) -> str:
        auth = self.headers.get("Authorization", "")
        if auth.lower().startswith("bearer "):
            return auth[7:].strip()
        return ""

    def do_OPTIONS(self) -> None:  # noqa: N802
        self.send_response(204)
        self._cors()
        self.end_headers()

    def do_GET(self) -> None:  # noqa: N802
        path = urlparse(self.path).path.rstrip("/") or "/"
        if path == "/health":
            return self._json(200, {"ok": True, "smtp": smtp_configured()})
        if path == "/api/auth/me":
            user = get_session_user(self._bearer())
            if not user:
                return self._json(401, {"error": "未登录或登录已过期"})
            return self._json(200, {"user": public_user(user), "smtp": smtp_configured()})
        if path == "/api/devices":
            user = get_session_user(self._bearer())
            if not user:
                return self._json(401, {"error": "未登录或登录已过期"})
            return self._json(200, {"devices": list_devices(user["id"])})
        return self._json(404, {"error": "Not found"})

    def do_DELETE(self) -> None:  # noqa: N802
        path = urlparse(self.path).path.rstrip("/")
        if path != "/api/devices":
            return self._json(404, {"error": "Not found"})
        user = get_session_user(self._bearer())
        if not user:
            return self._json(401, {"error": "未登录或登录已过期"})
        body = self._read_json() or {}
        server = str(body.get("server", "")).strip()
        code = str(body.get("code", "")).strip()
        if server and code:
            with _db_lock:
                DB.execute(
                    "DELETE FROM devices WHERE user_id = ? AND server = ? AND code = ?",
                    (user["id"], server, code),
                )
                DB.commit()
        return self._json(200, {"ok": True, "devices": list_devices(user["id"])})

    def do_POST(self) -> None:  # noqa: N802
        path = urlparse(self.path).path.rstrip("/")
        body = self._read_json()
        if body is None:
            return self._json(400, {"error": "请求格式错误"})

        if path == "/api/auth/register":
            username = str(body.get("username", "")).strip()
            password = str(body.get("password", ""))
            email = str(body.get("email", "")).strip().lower() or None
            if not validate_username(username):
                return self._json(400, {"error": "用户名需为 3~32 位字母、数字、下划线或点"})
            ok, msg = validate_password(password)
            if not ok:
                return self._json(400, {"error": msg})
            if email is not None and not validate_email(email):
                return self._json(400, {"error": "邮箱格式不正确"})
            salt, pw_hash = hash_password(password)
            now = int(time.time())
            try:
                with _db_lock:
                    cur = DB.execute(
                        "INSERT INTO users(username, email, email_verified, pw_salt, pw_hash, created_at) VALUES (?, ?, 0, ?, ?, ?)",
                        (username, email, salt, pw_hash, now),
                    )
                    user_id = cur.lastrowid
                    DB.commit()
                    row = DB.execute("SELECT * FROM users WHERE id = ?", (user_id,)).fetchone()
            except sqlite3.IntegrityError:
                return self._json(409, {"error": "用户名或邮箱已被注册"})
            token = create_session(user_id)
            return self._json(200, {"token": token, "user": public_user(row), "smtp": smtp_configured()})

        if path == "/api/auth/login":
            account = str(body.get("account", "")).strip()
            password = str(body.get("password", ""))
            if not account or not password:
                return self._json(400, {"error": "请输入账号和密码"})
            with _db_lock:
                row = DB.execute(
                    "SELECT * FROM users WHERE username = ? OR email = ? LIMIT 1",
                    (account, account.lower()),
                ).fetchone()
            if not row or not verify_password(password, row["pw_salt"], row["pw_hash"]):
                return self._json(401, {"error": "账号或密码错误"})
            token = create_session(row["id"])
            return self._json(200, {"token": token, "user": public_user(row), "smtp": smtp_configured()})

        if path == "/api/auth/logout":
            token = self._bearer()
            if token:
                with _db_lock:
                    DB.execute("DELETE FROM sessions WHERE token_hash = ?", (hash_token(token),))
                    DB.commit()
            return self._json(200, {"ok": True})

        if path == "/api/auth/send-code":
            email = str(body.get("email", "")).strip().lower()
            purpose = str(body.get("purpose", "reset")).strip()
            if purpose not in ("reset", "bind"):
                return self._json(400, {"error": "无效的用途"})
            if not validate_email(email):
                return self._json(400, {"error": "邮箱格式不正确"})
            if not smtp_configured():
                return self._json(503, {"error": "服务器尚未配置发信邮箱（SMTP），请联系管理员在 /opt/airhand/account/.env 中填写 SMTP 参数"})
            if purpose == "reset":
                with _db_lock:
                    exists = DB.execute("SELECT id FROM users WHERE email = ?", (email,)).fetchone()
                if not exists:
                    return self._json(404, {"error": "该邮箱未绑定任何账号"})
            now = int(time.time())
            with _db_lock:
                recent = DB.execute(
                    "SELECT created_at FROM email_codes WHERE email = ? AND purpose = ? ORDER BY id DESC LIMIT 1",
                    (email, purpose),
                ).fetchone()
                if recent and now - recent["created_at"] < CODE_COOLDOWN:
                    wait = CODE_COOLDOWN - (now - recent["created_at"])
                    return self._json(429, {"error": f"发送过于频繁，请 {wait} 秒后再试"})
                code = f"{secrets.randbelow(900000) + 100000}"
                DB.execute(
                    "INSERT INTO email_codes(email, purpose, code_hash, attempts, expires_at, created_at) VALUES (?, ?, ?, 0, ?, ?)",
                    (email, purpose, hash_code(email, purpose, code), now + CODE_TTL, now),
                )
                DB.commit()
            try:
                send_email_code(email, code, purpose)
            except Exception as exc:
                self.log_message("SMTP error: %s", exc)
                return self._json(502, {"error": "邮件发送失败，请稍后重试或检查 SMTP 配置"})
            return self._json(200, {"ok": True, "cooldown": CODE_COOLDOWN})

        if path == "/api/auth/reset-password":
            email = str(body.get("email", "")).strip().lower()
            code = str(body.get("code", "")).strip()
            new_pw = str(body.get("newPassword", ""))
            if not validate_email(email):
                return self._json(400, {"error": "邮箱格式不正确"})
            ok, msg = validate_password(new_pw)
            if not ok:
                return self._json(400, {"error": msg})
            ok, msg = verify_and_consume_code(email, "reset", code)
            if not ok:
                return self._json(400, {"error": msg})
            salt, pw_hash = hash_password(new_pw)
            with _db_lock:
                row = DB.execute("SELECT id FROM users WHERE email = ?", (email,)).fetchone()
                if not row:
                    return self._json(404, {"error": "该邮箱未绑定任何账号"})
                DB.execute("UPDATE users SET pw_salt = ?, pw_hash = ? WHERE id = ?", (salt, pw_hash, row["id"]))
                DB.execute("DELETE FROM sessions WHERE user_id = ?", (row["id"],))
                DB.commit()
            return self._json(200, {"ok": True})

        if path == "/api/account/email":
            user = get_session_user(self._bearer())
            if not user:
                return self._json(401, {"error": "未登录或登录已过期"})
            email = str(body.get("email", "")).strip().lower()
            code = str(body.get("code", "")).strip()
            if not validate_email(email):
                return self._json(400, {"error": "邮箱格式不正确"})
            verified = 0
            if smtp_configured() and code:
                ok, msg = verify_and_consume_code(email, "bind", code)
                if not ok:
                    return self._json(400, {"error": msg})
                verified = 1
            try:
                with _db_lock:
                    DB.execute(
                        "UPDATE users SET email = ?, email_verified = ? WHERE id = ?",
                        (email, verified, user["id"]),
                    )
                    DB.commit()
                    row = DB.execute("SELECT * FROM users WHERE id = ?", (user["id"],)).fetchone()
            except sqlite3.IntegrityError:
                return self._json(409, {"error": "该邮箱已被其他账号绑定"})
            return self._json(200, {"user": public_user(row)})

        if path == "/api/account/password":
            user = get_session_user(self._bearer())
            if not user:
                return self._json(401, {"error": "未登录或登录已过期"})
            old_pw = str(body.get("oldPassword", ""))
            new_pw = str(body.get("newPassword", ""))
            if not verify_password(old_pw, user["pw_salt"], user["pw_hash"]):
                return self._json(400, {"error": "原密码不正确"})
            ok, msg = validate_password(new_pw)
            if not ok:
                return self._json(400, {"error": msg})
            salt, pw_hash = hash_password(new_pw)
            with _db_lock:
                DB.execute("UPDATE users SET pw_salt = ?, pw_hash = ? WHERE id = ?", (salt, pw_hash, user["id"]))
                DB.commit()
            return self._json(200, {"ok": True})

        if path == "/api/devices/sync":
            user = get_session_user(self._bearer())
            if not user:
                return self._json(401, {"error": "未登录或登录已过期"})
            items = body.get("devices")
            if not isinstance(items, list):
                return self._json(400, {"error": "devices 必须是数组"})
            now = int(time.time())
            with _db_lock:
                for item in items[:100]:
                    if not isinstance(item, dict):
                        continue
                    server = str(item.get("server", "")).strip()
                    code = str(item.get("code", "")).strip()
                    if not server or not code:
                        continue
                    name = str(item.get("name", "")).strip()[:80]
                    alias = item.get("alias")
                    alias_str = str(alias).strip()[:80] if isinstance(alias, str) and alias.strip() else None
                    os_name = str(item.get("os", "")).strip()[:80]
                    is_self = bool(item.get("isSelf"))
                    raw_wp = str(item.get("wallpaper", "")).strip()
                    wallpaper = raw_wp if (raw_wp.startswith("data:image/") and len(raw_wp) <= 180_000) else ""
                    if is_self and name:
                        DB.execute(
                            "DELETE FROM devices WHERE user_id = ? AND server = ? AND LOWER(name) = LOWER(?) AND code != ?",
                            (user["id"], server, name, code),
                        )
                    elif name:
                        dup = DB.execute(
                            "SELECT 1 FROM devices WHERE user_id = ? AND server = ? AND LOWER(name) = LOWER(?) AND code != ? LIMIT 1",
                            (user["id"], server, name, code),
                        ).fetchone()
                        if dup:
                            continue
                    DB.execute(
                        """
                        INSERT INTO devices(user_id, server, code, name, alias, os, wallpaper, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT(user_id, server, code) DO UPDATE SET
                            name = CASE WHEN excluded.name != '' THEN excluded.name ELSE devices.name END,
                            alias = COALESCE(excluded.alias, devices.alias),
                            os = CASE WHEN excluded.os != '' THEN excluded.os ELSE devices.os END,
                            wallpaper = CASE WHEN excluded.wallpaper != '' THEN excluded.wallpaper ELSE devices.wallpaper END,
                            updated_at = excluded.updated_at
                        """,
                        (user["id"], server, code, name, alias_str, os_name, wallpaper, now),
                    )
                DB.commit()
            return self._json(200, {"devices": list_devices(user["id"])})

        return self._json(404, {"error": "Not found"})


def main() -> None:
    init_db()
    host, _, port_str = LISTEN.rpartition(":")
    host = host or "127.0.0.1"
    port = int(port_str or "8795")
    server = ThreadingHTTPServer((host, port), Handler)
    print(f"Airhand account server listening on http://{host}:{port} (db={DB_PATH}, smtp={smtp_configured()})", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
