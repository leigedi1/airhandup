#!/usr/bin/env python3
"""Lightweight Airhand Account Server (Python 3.11 + cryptography + SQLite WAL).

Features:
- Register / Login (username or email) with scrypt password hashing
- Password policy: 8..32 chars, must contain uppercase AND lowercase (special chars optional)
- Email binding & 6-digit SMTP verification code password reset (rate-limited, 10m TTL)
- Account-based device list sync across computers
"""

from __future__ import annotations

import base64
import hashlib
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from security import digest
import hmac
import ipaddress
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
from http.server import BaseHTTPRequestHandler

from security import ALLOWED_ORIGINS, PROOF_ERRORS, PROOF_HEADERS, AccountServer, RateLimits, source_ip, verify_proof
from typing import Any

BIOMETRIC_PATHS = {"/api/account/biometric", "/api/auth/biometric/challenge", "/api/auth/biometric/reset"}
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

_db_lock = threading.RLock()
_limits = RateLimits()
_hash_slots = threading.BoundedSemaphore(2)
_sync_slots = threading.BoundedSemaphore(2)
_file_slots = threading.BoundedSemaphore(3)
_code_key = secrets.token_bytes(32)
_DUMMY_SALT = secrets.token_bytes(16)
_DUMMY_HASH = secrets.token_bytes(32)


def smtp_configured() -> bool:
    return bool(SMTP_HOST and SMTP_FROM)


def connect_db() -> sqlite3.Connection:
    os.makedirs(os.path.dirname(os.path.abspath(DB_PATH)), exist_ok=True)
    conn = sqlite3.connect(DB_PATH, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA journal_mode=WAL")
    conn.execute("PRAGMA foreign_keys=ON")
    return conn


if __name__ == "__main__":
    os.umask(0o077)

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
            CREATE TABLE IF NOT EXISTS recovery_keys (
                device TEXT NOT NULL PRIMARY KEY,
                user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
                public_key TEXT NOT NULL,
                nonce TEXT,
                expires_at INTEGER
            );
            CREATE TRIGGER IF NOT EXISTS revoke_recovery AFTER UPDATE OF pw_hash ON users
            BEGIN
                DELETE FROM recovery_keys WHERE user_id=NEW.id;
            END;
            CREATE TABLE IF NOT EXISTS request_nonces (
                fingerprint TEXT NOT NULL,
                nonce TEXT NOT NULL,
                expires_at INTEGER NOT NULL,
                PRIMARY KEY (fingerprint, nonce)
            );
            CREATE INDEX IF NOT EXISTS nonce_expiry ON request_nonces(expires_at);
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
        cols = {col["name"] for col in DB.execute("PRAGMA table_info(devices)")}
        for col in ("timer_key", "timer_session", "presence_hash"):
            if col not in cols:
                DB.execute(f"ALTER TABLE devices ADD COLUMN {col} TEXT")
        DB.execute("CREATE INDEX IF NOT EXISTS device_ticket ON devices(presence_hash) WHERE presence_hash IS NOT NULL")
        # No permanent writes for heartbeats. A lost tray process expires in three intervals.
        DB.execute("""CREATE TEMP TABLE IF NOT EXISTS host_presence (
            ticket TEXT PRIMARY KEY, session TEXT NOT NULL, expires INTEGER NOT NULL
        )""")
        DB.execute("CREATE INDEX IF NOT EXISTS host_expiry ON host_presence(expires)")
        DB.execute("""CREATE TEMP TABLE IF NOT EXISTS file_presence (
            session TEXT PRIMARY KEY, uid INTEGER, fingerprint TEXT, offer TEXT, expires INTEGER
        )""")
        DB.execute("CREATE INDEX IF NOT EXISTS file_expiry ON file_presence(expires)")
        DB.execute("CREATE INDEX IF NOT EXISTS file_account ON file_presence(uid, expires)")
        DB.execute("""CREATE TEMP TABLE IF NOT EXISTS timer_requests (
            user_id INTEGER, server TEXT, code TEXT, host_key TEXT, controller_key TEXT,
            minutes INTEGER, host_session TEXT, phone_session TEXT, expires INTEGER,
            PRIMARY KEY(user_id, host_key, controller_key, minutes)
        )""")
        if "proof_key" not in {col["name"] for col in DB.execute("PRAGMA table_info(sessions)")}:
            DB.execute("ALTER TABLE sessions ADD COLUMN proof_key TEXT")
        # Codes are keyed to this service process. Never accept codes across a restart.
        DB.execute("DELETE FROM email_codes")
        if DB.execute("PRAGMA user_version").fetchone()[0] >= 1:
            DB.commit()
            return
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
        DB.execute("PRAGMA user_version=1")
        DB.commit()


def hash_password(pw: str, salt: bytes | None = None) -> tuple[bytes, bytes]:
    if salt is None:
        salt = secrets.token_bytes(16)
    digest = hashlib.scrypt(pw.encode("utf-8"), salt=salt, n=16384, r=8, p=1, dklen=32)
    return salt, digest


def verify_password(pw: str, salt: bytes, expected: bytes) -> bool:
    _, digest = hash_password(pw, salt)
    return hmac.compare_digest(digest, expected)


def recovery_signature(public, body, message):
    try:
        if len(public) > 160:
            return False
        key = serialization.load_der_public_key(base64.b64decode(public, validate=True))
        if not isinstance(key, ec.EllipticCurvePublicKey) or not isinstance(key.curve, ec.SECP256R1):
            return False
        signature = base64.b64decode(str(body.get("signature", "")), validate=True)
        key.verify(signature, message.encode(), ec.ECDSA(hashes.SHA256()))
        return True
    except PROOF_ERRORS:
        return False


def hash_token(token: str) -> str:
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def hash_code(email: str, purpose: str, code: str) -> str:
    raw = f"{email.lower()}:{purpose}:{code}".encode("utf-8")
    return hmac.new(_code_key, raw, hashlib.sha256).hexdigest()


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


def create_session(user_id: int, proof_key: str | None, expected_hash: bytes) -> str | None:
    now = int(time.time())
    token = secrets.token_urlsafe(32)
    with _db_lock:
        if not DB.execute("SELECT 1 FROM users WHERE id=? AND pw_hash=?", (user_id, expected_hash)).fetchone():
            return None
        DB.execute("DELETE FROM sessions WHERE expires_at <= ?", (now,))
        DB.execute(
            """DELETE FROM sessions WHERE token_hash IN (
                   SELECT token_hash FROM sessions WHERE user_id = ?
                   ORDER BY created_at DESC, rowid DESC LIMIT -1 OFFSET 31
               )""",
            (user_id,),
        )
        DB.execute(
            "INSERT INTO sessions(token_hash, user_id, expires_at, created_at, proof_key) VALUES (?, ?, ?, ?, ?)",
            (hash_token(token), user_id, now + SESSION_TTL, now, proof_key),
        )
        DB.commit()
    return token


def get_session_user(token: str, proof_key: str | None) -> sqlite3.Row | None:
    if not token:
        return None
    now = int(time.time())
    th = hash_token(token)
    with _db_lock:
        row = DB.execute(
            """
            SELECT u.*, s.proof_key FROM sessions s
            JOIN users u ON u.id = s.user_id
            WHERE s.token_hash = ? AND s.expires_at > ?
            """,
            (th, now),
        ).fetchone()
        if row and row["proof_key"] and row["proof_key"] != proof_key:
            return None
        if row and not row["proof_key"] and proof_key:
            DB.execute("UPDATE sessions SET proof_key=? WHERE token_hash=?", (proof_key, th))
            DB.commit()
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


def file_endpoint(addr):
    if not isinstance(addr, str) or len(addr) > 64 or "%" in addr:
        raise ValueError()
    host, port = addr.rsplit(":", 1)
    ip = ipaddress.ip_address(host.removeprefix("[").removesuffix("]"))
    if (not ip.is_global or ip.is_multicast or ip.is_reserved or ip.is_loopback
            or ip.is_link_local or getattr(ip, "ipv4_mapped", None)
            or not re.fullmatch("[1-9][0-9]{3,4}", port) or not 1024 <= int(port) <= 65535
            or host != (f"[{ip}]" if ip.version == 6 else str(ip))):
        raise ValueError()
    return ip.version


def file_offer(obj):
    """Only relay-observed public addresses, one per family."""
    if not isinstance(obj, dict) or set(obj) - {"alternate"} != {"addr", "cert", "name", "fingerprint"}:
        raise ValueError()
    name, addr, cert, fp = (obj[k] for k in ("name", "addr", "cert", "fingerprint"))
    if (not isinstance(cert, list) or len(cert) != 32
            or not all(type(n) is int and 0 <= n <= 255 for n in cert)
            or not isinstance(name, str) or not name.strip() or len(name) > 64
            or any(not ch.isprintable() and ch not in "\u200c\u200d\u3000\u00a0" for ch in name)
            or not isinstance(fp, str) or not re.fullmatch("[A-F0-9]{64}", fp)):
        raise ValueError()
    family = file_endpoint(addr)
    result = dict(name=name.strip(), addr=addr, cert=cert, fingerprint=fp)
    if "alternate" in obj:
        if file_endpoint(obj["alternate"]) == family:
            raise ValueError()
        result["alternate"] = obj["alternate"]
    return result


class Handler(BaseHTTPRequestHandler):
    server_version = "Airhandup"
    sys_version = ""

    def log_message(self, fmt: str, *args: Any) -> None:
        # Do not put request lines, query parameters or SMTP errors in the journal.
        pass

    def _cors(self) -> None:
        origin = self.headers.get("Origin")
        if origin in ALLOWED_ORIGINS:
            self.send_header("Access-Control-Allow-Origin", origin)
            self.send_header("Vary", "Origin")
            self.send_header("Access-Control-Max-Age", "600")
            self.send_header("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS")
            self.send_header("Access-Control-Allow-Headers", ", ".join(("Content-Type", "Authorization", *PROOF_HEADERS)))

    def _json(self, status: int, body: dict[str, Any]) -> None:
        data = json.dumps(body, ensure_ascii=False).encode("utf-8")
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.send_header("X-Content-Type-Options", "nosniff")
        if status == 429:
            self.send_header("Retry-After", "60")
        self._cors()
        self.end_headers()
        self.wfile.write(data)

    def _dispatch(self) -> None:
        path = self.path.partition("?")[0].rstrip("/") or "/"
        if self.headers.get("X-Forwarded-Proto", "https") != "https":
            return self._json(403, {"error": "需要 HTTPS"})
        if self.headers.get("Origin") and self.headers.get("Origin") not in ALLOWED_ORIGINS:
            return self._json(403, {"error": "来源不受支持"})
        ip = source_ip(self.client_address[0], self.headers)
        if not _limits.allow(("all", ip), 180):
            return self._json(429, {"error": "请求过于频繁，请稍后重试"})
        if self.command == "OPTIONS":
            self.send_response(204)
            self._cors()
            self.end_headers()
            return
        auth = path in BIOMETRIC_PATHS or path in ("/api/auth/login", "/api/auth/register", "/api/auth/reset-password",
                        "/api/account/password", "/api/account/email")
        files = path == "/api/localsendup"
        devices = path in ("/api/devices/sync", "/api/devices", "/api/timer/prepare", "/api/timer/consume")
        status = path in ("/api/devices/presence", "/api/devices/heartbeat", "/api/privacy/prepare", "/api/privacy/consume", "/api/access/prepare", "/api/access/consume")
        if status or files or auth or devices or path == "/api/auth/send-code":
            limit = 120 if files or status else 30 if devices else 6 if path in ("/api/auth/register", "/api/auth/send-code") else 18
            if not _limits.allow((path, ip), limit):
                return self._json(429, {"error": "请求过于频繁，请稍后重试"})
        slots = _file_slots if files else _hash_slots if auth else _sync_slots if devices or status else None
        if slots and not slots.acquire(blocking=False):
            return self._json(429, {"error": "服务繁忙，请稍后重试"})
        try:
            self._handle(path)
        finally:
            if slots:
                slots.release()

    do_GET = do_DELETE = do_POST = do_OPTIONS = _dispatch

    def _handle(self, path: str) -> None:
        if self.headers.get("Transfer-Encoding") or len(self.headers.get_all("Content-Length", [])) > 1:
            return self._json(400, {"error": "请求格式错误"})
        try:
            length = int(self.headers.get("Content-Length", "0"))
        except ValueError:
            return self._json(400, {"error": "请求格式错误"})
        if not 0 <= length <= (512 * 1024 if path == "/api/devices/sync" else 8192):
            return self._json(413, {"error": "请求大小超出限制"})
        if length and self.headers.get_content_type() != "application/json":
            return self._json(415, {"error": "需要 JSON"})
        raw = self.rfile.read(length)
        try:
            body = json.loads(raw.decode("utf-8")) if raw else {}
            if not isinstance(body, dict) or len(raw) != length:
                raise ValueError()
            json.dumps(body, ensure_ascii=False, allow_nan=False).encode()
        except (ValueError, RecursionError):
            return self._json(400, {"error": "请求格式错误"})
        if path in ("/api/auth/login", "/api/auth/reset-password", "/api/auth/send-code"):
            target = str(body.get("account" if path.endswith("login") else "email", "")).strip().lower()
            if not _limits.allow((path, hash_token(target)), 10):
                return self._json(429, {"error": "尝试次数过多，请稍后重试"})
        try:
            self.proof = verify_proof(self.headers, self.command, path, self._bearer(), raw, DB, _db_lock)
        except PROOF_ERRORS:
            return self._json(403, {"error": "请求验证失败，请检查设备时间后重试"})
        if self.command == "GET":
            return self._get(path)
        if self.command == "DELETE":
            return self._delete(path, body)
        return self._post(path, body)

    def _bearer(self) -> str:
        auth = self.headers.get("Authorization", "")
        if auth.lower().startswith("bearer "):
            return auth[7:].strip()
        return ""

    def _user(self):
        return get_session_user(self._bearer(), self.proof)

    def _get(self, path: str) -> None:
        if path == "/health":
            return self._json(200, {"ok": True, "smtp": smtp_configured()})
        if path == "/api/auth/me":
            user = self._user()
            if not user:
                return self._json(401, {"error": "未登录或登录已过期"})
            return self._json(200, {"user": public_user(user), "smtp": smtp_configured()})
        if path == "/api/devices/presence":
            user = self._user() if self.proof else None
            if not user:
                return self._json(401, {"error": "请重新登录"})
            now = int(time.time())
            with _db_lock:
                rows = DB.execute("""
                    SELECT d.server, d.code, p.expires > ? AS online FROM devices d
                    LEFT JOIN host_presence p ON p.ticket=d.presence_hash AND p.session=d.timer_session
                    LEFT JOIN sessions s ON s.token_hash=d.timer_session AND s.user_id=d.user_id
                    WHERE d.user_id=? AND d.presence_hash IS NOT NULL AND s.expires_at>?
                    """, (now, user["id"], now)).fetchall()
            return self._json(200, {"devices": [
                {"server": r["server"], "code": r["code"], "online": bool(r["online"])} for r in rows
            ]})
        if path == "/api/devices":
            user = self._user()
            if not user:
                return self._json(401, {"error": "未登录或登录已过期"})
            return self._json(200, {"devices": list_devices(user["id"])})
        return self._json(404, {"error": "Not found"})

    def _delete(self, path, body) -> None:
        if path != "/api/devices":
            return self._json(404, {"error": "Not found"})
        user = self._user()
        if not user:
            return self._json(401, {"error": "未登录或登录已过期"})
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

    def _biometric(self, path, body):
        # No account identifier lookup without a verified installation proof.
        device = self.proof
        if not device:
            return self._json(403, {"error": "请在已绑定的手机上验证"})
        if path == "/api/account/biometric":
            user = self._user()
            if not user:
                return self._json(401, {"error": "请重新登录"})
            public = str(body.get("publicKey", ""))
            if public:
                if not verify_password(str(body.get("password", "")), user["pw_salt"], user["pw_hash"]):
                    return self._json(400, {"error": "当前密码不正确"})
                if not recovery_signature(public, body, "Airhandup/enroll/v1\n" + user["username"]):
                    return self._json(403, {"error": "生物验证失败"})
            with _db_lock, DB:
                current = self._user()
                if not current or current["pw_hash"] != user["pw_hash"]:
                    return self._json(401, {"error": "请重新登录"})
                if public:
                    DB.execute("INSERT OR REPLACE INTO recovery_keys(device,user_id,public_key) VALUES(?,?,?)",
                               (device, user["id"], public))
                elif body.get("disable") is True:
                    DB.execute("DELETE FROM recovery_keys WHERE user_id=? AND device=?", (user["id"], device))
                else:
                    return self._json(400, {"error": "请求格式错误"})
            return self._json(200, {"ok": True})

        username = str(body.get("username", "")).strip()
        unavailable = {"error": "请先在这台手机上开启生物验证"}
        with _db_lock, DB:
            row = DB.execute(
                "SELECT k.*,u.username FROM recovery_keys k JOIN users u ON k.user_id=u.id "
                "WHERE k.device=? AND u.username=?", (device, username),
            ).fetchone()
            if not row:
                return self._json(403, unavailable)
            if path == "/api/auth/biometric/challenge":
                nonce = secrets.token_hex(32)
                DB.execute("UPDATE recovery_keys SET nonce=?,expires_at=? WHERE device=?",
                           (nonce, int(time.time()) + 120, device))
                return self._json(200, {"challenge": nonce, "username": row["username"]})

        new_pw = str(body.get("newPassword", ""))
        ok, reason = validate_password(new_pw)
        if not ok:
            return self._json(400, {"error": reason})
        nonce = row["nonce"]
        message = f"Airhandup/reset/v1\n{row['username']}\n{nonce}\n{digest(new_pw.encode())}"
        invalid = {"error": "验证已失效，请重新验证"}
        if not nonce or row["expires_at"] <= time.time() or not recovery_signature(row["public_key"], body, message):
            return self._json(403, invalid)
        salt, pw_hash = hash_password(new_pw)
        with _db_lock, DB:
            # Consume atomically, including when the user has changed the password in another session.
            if not DB.execute("DELETE FROM recovery_keys WHERE device=? AND user_id=? AND nonce=? AND expires_at>?",
                              (device, row["user_id"], nonce, int(time.time()))).rowcount:
                return self._json(403, invalid)
            DB.execute("UPDATE users SET pw_salt=?,pw_hash=? WHERE id=?", (salt, pw_hash, row["user_id"]))
            DB.execute("DELETE FROM sessions WHERE user_id=?", (row["user_id"],))
            DB.execute("DELETE FROM email_codes WHERE email=(SELECT email FROM users WHERE id=?)", (row["user_id"],))
        return self._json(200, {"ok": True})

    def _device_grant(self, path, body):
        # Existing temporary permit table: timers >=0, privacy -1..-3, access <=-100.
        # The route determines the namespace. Clients cannot submit a numeric access scope.
        privacy = path.startswith("/api/privacy/")
        access = path.startswith("/api/access/")
        if access:
            # Distinct one-shot permits. Never accept an account ID supplied by a controller.
            scopes = ("desktop", "viewOnly", "extension", "application", "terminal",
                      "lockScreen", "powerMenu", "shutdown", "restart")
            action = body.get("action")
            if action not in scopes or type(body.get("takeover", False)) is not bool:
                return self._json(400, {"error": "设备操作无效"})
            minutes = -100 - scopes.index(action) - (20 if body.get("takeover") else 0)
        elif privacy:
            action = body.get("action")
            if action not in ("privacyOn", "privacyOff", "privacyStatus"):
                return self._json(400, {"error": "防窥操作无效"})
            minutes = {"privacyOn": -1, "privacyOff": -2, "privacyStatus": -3}[action]
        else:
            minutes = body.get("minutes")
        key = body.get("controllerKey")
        if (type(minutes) is not int or (not (privacy or access) and not 0 <= minutes <= 1440) or
                not isinstance(key, str) or not re.fullmatch("[0-9a-f]{64}", key)):
            return self._json(400, {"error": "设备操作参数无效"})
        now = int(time.time())
        if path.endswith("/prepare"):
            user = self._user()
            if not user or not self.proof:
                return self._json(401, {"error": "请重新登录"})
            server, code = str(body.get("server", "")).strip(), str(body.get("code", "")).strip()
            with _db_lock, DB:
                DB.execute("DELETE FROM timer_requests WHERE expires <= ?", (now,))
                row = DB.execute("""
                    SELECT d.timer_key, d.timer_session FROM devices d
                    JOIN sessions s ON s.token_hash=d.timer_session AND s.user_id=d.user_id
                    WHERE d.user_id=? AND d.server=? AND d.code=? AND s.expires_at>?
                    """, (user["id"], server, code, now)).fetchone()
                if row and row["timer_key"]:
                    DB.execute("""DELETE FROM timer_requests WHERE user_id=? AND host_key=?
                                  AND controller_key=? AND
                                  ((? BETWEEN -3 AND -1 AND minutes BETWEEN -3 AND -1)
                                  OR (? >= 0 AND minutes >= 0))""",
                               (user["id"], row["timer_key"], key, minutes, minutes))
                    DB.execute("INSERT OR REPLACE INTO timer_requests VALUES(?,?,?,?,?,?,?,?,?)",
                               (user["id"], server, code, row["timer_key"], key, minutes,
                                row["timer_session"], hash_token(self._bearer()), now + 30))
            if not row or not row["timer_key"]:
                return self._json(404, {"error": "未找到同账户设备"})
            return self._json(200, {"hostKey": row["timer_key"]})

        # 仅核销现有授权。被控端提交本机账户和握手验证过的公钥，不返回设备信息。
        with _db_lock, DB:
            accepted = DB.execute("""
                DELETE FROM timer_requests AS r
                WHERE user_id=? AND host_key=? AND controller_key=? AND minutes=? AND expires>?
                AND EXISTS (SELECT 1 FROM devices d WHERE d.user_id=r.user_id AND d.server=r.server
                    AND d.code=r.code AND d.timer_key=r.host_key AND d.timer_session=r.host_session)
                AND EXISTS (SELECT 1 FROM sessions s WHERE s.token_hash=r.phone_session
                    AND s.user_id=r.user_id AND s.expires_at>?)
                AND EXISTS (SELECT 1 FROM sessions s WHERE s.token_hash=r.host_session
                    AND s.user_id=r.user_id AND s.expires_at>?)
                """, (str(body.get("accountId", "")), str(body.get("hostKey", "")),
                      key, minutes, now, now, now)).rowcount == 1
        return self._json(200, {"accepted": accepted})

    def _file_presence(self, body):
        # Older clients can keep their legacy session. File offers require signed requests.
        user = self._user() if self.proof else None
        if not user:
            return self._json(401, {"error": "login required"})
        sid, uid = hash_token(self._bearer()), user["id"]
        if not _limits.allow(("file_session", sid), 24):
            return self._json(429, {"error": "too many requests"})
        if set(body) != {"offer"}:
            return self._json(400, {"error": "invalid request"})
        offer = body["offer"]
        if offer is not None:
            try:
                offer = file_offer(offer)
            except (TypeError, ValueError, KeyError):
                return self._json(400, {"error": "invalid offer"})
        now = int(time.time())
        peers = []
        with _db_lock, DB:
            DB.execute("DELETE FROM file_presence WHERE expires <= ? OR session = ?", (now, sid))
            if offer:
                # Never publish a session revoked between authentication and this transaction.
                fp = offer["fingerprint"]
                inserted = DB.execute("""INSERT INTO file_presence
                    SELECT token_hash, user_id, ?, ?, ? FROM sessions
                    WHERE token_hash=? AND user_id=? AND proof_key=? AND expires_at>?""",
                    (fp, json.dumps(offer), now + 24, sid, uid, self.proof, now)).rowcount
                peers = [json.loads(row[0]) for row in DB.execute("""
                    SELECT offer FROM (
                        SELECT p.offer, p.expires, p.rowid AS seq,
                            ROW_NUMBER() OVER (PARTITION BY p.fingerprint ORDER BY p.expires DESC, p.rowid DESC) AS newest
                        FROM file_presence p JOIN sessions s ON p.session=s.token_hash
                        WHERE p.uid=? AND s.user_id=? AND s.expires_at>? AND p.fingerprint<>?
                    ) WHERE newest=1 ORDER BY expires DESC, seq DESC LIMIT 16""", (uid, uid, now, fp))]
        if offer and inserted != 1:
            return self._json(401, {"error": "login required"})
        return self._json(200, {"peers": peers, "account": uid})

    def _post(self, path, body) -> None:
        if path == "/api/devices/heartbeat":
            # A publish-only ticket cannot list devices, start a session or authorize an action.
            ticket, online = body.get("ticket"), body.get("online")
            if (not isinstance(ticket, str) or not re.fullmatch(r"[a-f0-9-]{36}", ticket)
                    or not isinstance(online, bool) or len(body) != 2):
                return self._json(400, {"error": "invalid heartbeat"})
            digest, now = hash_token(ticket), int(time.time())
            with _db_lock, DB:
                DB.execute("DELETE FROM host_presence WHERE expires<=?", (now,))
                if online:
                    DB.execute("""INSERT OR REPLACE INTO host_presence(ticket, session, expires)
                        SELECT d.presence_hash, d.timer_session, ? FROM devices d
                        JOIN sessions s ON s.token_hash=d.timer_session AND s.user_id=d.user_id
                        WHERE d.presence_hash=? AND s.expires_at>? LIMIT 1""", (now + 36, digest, now))
                else:
                    DB.execute("DELETE FROM host_presence WHERE ticket=?", (digest,))
            # Same response for an expired or unknown ticket. Never disclose control codes.
            return self._json(200, {"ok": True})
        if path == "/api/localsendup":
            return self._file_presence(body)
        if path in ("/api/timer/prepare", "/api/timer/consume", "/api/privacy/prepare", "/api/privacy/consume", "/api/access/prepare", "/api/access/consume"):
            return self._device_grant(path, body)
        if path in BIOMETRIC_PATHS:
            return self._biometric(path, body)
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
                with _db_lock, DB:
                    cur = DB.execute(
                        "INSERT INTO users(username, email, email_verified, pw_salt, pw_hash, created_at) VALUES (?, ?, 0, ?, ?, ?)",
                        (username, email, salt, pw_hash, now),
                    )
                    user_id = cur.lastrowid
                    DB.commit()
                    row = DB.execute("SELECT * FROM users WHERE id = ?", (user_id,)).fetchone()
            except sqlite3.IntegrityError:
                return self._json(409, {"error": "用户名或邮箱已被注册"})
            token = create_session(user_id, self.proof, pw_hash)
            if not token:
                return self._json(401, {"error": "请重新登录"})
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
            valid = verify_password(password, row["pw_salt"] if row else _DUMMY_SALT, row["pw_hash"] if row else _DUMMY_HASH)
            if not row or not valid:
                return self._json(401, {"error": "账号或密码错误"})
            token = create_session(row["id"], self.proof, row["pw_hash"])
            if not token:
                return self._json(401, {"error": "请重新登录"})
            return self._json(200, {"token": token, "user": public_user(row), "smtp": smtp_configured()})

        if path == "/api/auth/logout":
            token = self._bearer()
            if token and self._user():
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
                return self._json(503, {"error": "邮件验证暂不可用"})
            if purpose == "bind":
                user = self._user()
                if not user:
                    return self._json(401, {"error": "请先登录"})
                purpose = f"bind:{user['id']}"
            now = int(time.time())
            with _db_lock:
                if purpose == "reset":
                    exists = DB.execute("SELECT id FROM users WHERE email = ?", (email,)).fetchone()
                    if not exists:
                        return self._json(200, {"ok": True, "cooldown": CODE_COOLDOWN})
                DB.execute("DELETE FROM email_codes WHERE expires_at <= ?", (now,))
                DB.commit()
                recent = DB.execute(
                    "SELECT created_at FROM email_codes WHERE email = ? AND purpose = ? ORDER BY id DESC LIMIT 1",
                    (email, purpose),
                ).fetchone()
                if recent and now - recent["created_at"] < CODE_COOLDOWN:
                    return self._json(200, {"ok": True, "cooldown": CODE_COOLDOWN})
                code = f"{secrets.randbelow(900000) + 100000}"
                DB.execute(
                    "INSERT INTO email_codes(email, purpose, code_hash, attempts, expires_at, created_at) VALUES (?, ?, ?, 0, ?, ?)",
                    (email, purpose, hash_code(email, purpose, code), now + CODE_TTL, now),
                )
                DB.commit()
            try:
                send_email_code(email, code, purpose)
            except Exception:
                with _db_lock, DB:
                    DB.execute("DELETE FROM email_codes WHERE email=? AND purpose=?", (email, purpose))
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
            with _db_lock:
                row = DB.execute("SELECT id, pw_hash FROM users WHERE email = ?", (email,)).fetchone()
                ok, msg = verify_and_consume_code(email, "reset", code)
            if not ok or not row:
                return self._json(400, {"error": msg or "请重新获取验证码"})
            salt, pw_hash = hash_password(new_pw)
            with _db_lock, DB:
                current = DB.execute("SELECT id FROM users WHERE email=? AND id=? AND pw_hash=?",
                                     (email, row["id"], row["pw_hash"])).fetchone()
                if not current:
                    return self._json(400, {"error": "请重新获取验证码"})
                DB.execute("UPDATE users SET pw_salt = ?, pw_hash = ? WHERE id = ?", (salt, pw_hash, row["id"]))
                DB.execute("DELETE FROM sessions WHERE user_id = ?", (row["id"],))
                DB.commit()
            return self._json(200, {"ok": True})

        if path == "/api/account/email":
            user = self._user()
            if not user:
                return self._json(401, {"error": "未登录或登录已过期"})
            email = str(body.get("email", "")).strip().lower()
            code = str(body.get("code", "")).strip()
            if not validate_email(email):
                return self._json(400, {"error": "邮箱格式不正确"})
            if not verify_password(str(body.get("password", "")), user["pw_salt"], user["pw_hash"]):
                return self._json(400, {"error": "请使用最新版并输入当前密码"})
            verified = int(smtp_configured())
            if verified:
                ok, msg = verify_and_consume_code(email, f"bind:{user['id']}", code)
                if not ok:
                    return self._json(400, {"error": msg})
            try:
                with _db_lock, DB:
                    current = self._user()
                    if not current or current["pw_hash"] != user["pw_hash"]:
                        return self._json(401, {"error": "请重新登录"})
                    DB.execute("DELETE FROM email_codes WHERE email IN (?, ?)", (email, user["email"]))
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
            user = self._user()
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
            with _db_lock, DB:
                if not self._user() or not DB.execute(
                    "UPDATE users SET pw_salt=?, pw_hash=? WHERE id=? AND pw_hash=?",
                    (salt, pw_hash, user["id"], user["pw_hash"]),
                ).rowcount:
                    return self._json(401, {"error": "请重新登录"})
                DB.execute("DELETE FROM email_codes WHERE email=(SELECT email FROM users WHERE id=?)", (user["id"],))
                DB.execute("DELETE FROM sessions WHERE user_id=? AND token_hash!=?", (user["id"], hash_token(self._bearer())))
                DB.commit()
            return self._json(200, {"ok": True})

        if path == "/api/devices/sync":
            user = self._user()
            if not user:
                return self._json(401, {"error": "未登录或登录已过期"})
            items = body.get("devices")
            if not isinstance(items, list):
                return self._json(400, {"error": "devices 必须是数组"})
            now = int(time.time())
            with _db_lock, DB:
                for item in items[:100]:
                    if not isinstance(item, dict):
                        continue
                    server = str(item.get("server", "")).strip()
                    code = str(item.get("code", "")).strip()
                    if not server or not code or len(server) > 320 or len(code) > 32:
                        continue
                    name = str(item.get("name", "")).strip()[:80]
                    alias = item.get("alias")
                    alias_str = str(alias).strip()[:80] if isinstance(alias, str) and alias.strip() else None
                    os_name = str(item.get("os", "")).strip()[:80]
                    is_self = bool(item.get("isSelf"))
                    raw_wp = str(item.get("wallpaper", "")).strip()
                    wallpaper = raw_wp if (len(raw_wp) <= 180_000 and re.fullmatch(r"data:image/(?:jpeg|png|webp);base64,[A-Za-z0-9+/]+=*", raw_wp)) else ""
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
                    # 普通设备列表同步不覆盖电脑自己上报的公钥。
                    key = item.get("hostKey")
                    if is_self and self.proof and isinstance(key, str) and re.fullmatch("[0-9a-f]{64}", key):
                        digest = item.get("presenceHash")
                        if not isinstance(digest, str) or not re.fullmatch("[0-9a-f]{64}", digest):
                            digest = None
                        DB.execute("""UPDATE devices SET timer_key=?, timer_session=?, presence_hash=?
                                      WHERE user_id=? AND server=? AND code=?""",
                                   (key, hash_token(self._bearer()), digest, user["id"], server, code))
                count, total = DB.execute(
                    "SELECT count(*),sum(length(wallpaper)) FROM devices WHERE user_id=?", (user["id"],)
                ).fetchone()
                if count > 100 or (total or 0) > 3 * 1024 * 1024:
                    DB.rollback()
                    return self._json(413, {"error": "设备或封面数量超出限制"})
            return self._json(200, {"devices": list_devices(user["id"])})

        return self._json(404, {"error": "Not found"})


def main() -> None:
    init_db()
    host, _, port_str = LISTEN.rpartition(":")
    host = host or "127.0.0.1"
    port = int(port_str or "8795")
    server = AccountServer((host, port), Handler)
    print(f"Airhand account server listening on http://{host}:{port} (db={DB_PATH}, smtp={smtp_configured()})", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
