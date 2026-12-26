"""Request protection for the account service behind the local HTTPS proxy."""

import base64
import hashlib
import ipaddress
import re
import threading
import time
from collections import deque
from http.server import ThreadingHTTPServer

from cryptography.exceptions import InvalidSignature, UnsupportedAlgorithm
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec, utils

PROOF_HEADERS = ("X-Airhand-Key", "X-Airhand-Time", "X-Airhand-Nonce", "X-Airhand-Proof")
CLOCK_WINDOW = 300
ALLOWED_ORIGINS = {
    "http://tauri.localhost", "https://tauri.localhost", "tauri://localhost",
    "http://localhost:1420", "http://127.0.0.1:1420",
}


class AccountServer(ThreadingHTTPServer):
    # Bound concurrent bodies and workers, including connections stalled in a read.
    workers = threading.BoundedSemaphore(12)

    def process_request(self, request, client_address):
        request.settimeout(15)
        if not self.workers.acquire(blocking=False):
            self.shutdown_request(request)
            return
        try:
            super().process_request(request, client_address)
        except Exception:
            self.workers.release()
            raise

    def process_request_thread(self, request, client_address):
        try:
            super().process_request_thread(request, client_address)
        finally:
            self.workers.release()


class RateLimits:
    def __init__(self):
        self.lock = threading.Lock()
        self.buckets = {}
        self.next_cleanup = 0

    def allow(self, key, limit):
        now = time.monotonic()
        with self.lock:
            if now >= self.next_cleanup:
                self.buckets = {k: q for k, q in self.buckets.items() if q[-1] > now - 60}
                self.next_cleanup = now + 30
            if len(self.buckets) >= 8192 and key not in self.buckets:
                return False
            times = self.buckets.setdefault(key, deque())
            while times and times[0] <= now - 60:
                times.popleft()
            if len(times) >= limit:
                return False
            times.append(now)
            return True


def source_ip(peer, headers):
    # Caddy appends its direct peer to X-Forwarded-For.
    if ipaddress.ip_address(peer).is_loopback:
        forwarded = headers.get("X-Forwarded-For", "").split(",")[-1].strip()
        try:
            return str(ipaddress.ip_address(forwarded))
        except ValueError:
            pass
    return peer


def digest(data):
    return base64.b64encode(hashlib.sha256(data).digest()).decode("ascii")


def verify_proof(headers, method, path, token, body, db, lock):
    """Return a verified public key fingerprint, or None for a legacy client."""
    if not any(name in headers for name in PROOF_HEADERS):
        return None
    if any(len(headers.get_all(name, [])) != 1 for name in PROOF_HEADERS):
        raise ValueError("incomplete proof")
    key, timestamp, nonce, proof = (headers[name] for name in PROOF_HEADERS)
    if len(key) > 160 or len(proof) > 128 or not re.fullmatch(r"[a-f0-9-]{32,36}", nonce):
        raise ValueError("invalid proof")
    now = int(time.time())
    if not re.fullmatch(r"[0-9]{10}", timestamp) or abs(now - int(timestamp)) > CLOCK_WINDOW:
        raise ValueError("stale proof")
    public_bytes = base64.b64decode(key, validate=True)
    public = serialization.load_der_public_key(public_bytes)
    if not isinstance(public, ec.EllipticCurvePublicKey) or not isinstance(public.curve, ec.SECP256R1):
        raise ValueError("invalid key")
    signature = base64.b64decode(proof.removeprefix("raw."), validate=True)
    if proof.startswith("raw."):  # WebCrypto uses P1363, Android emits DER.
        if len(signature) != 64:
            raise ValueError("invalid signature")
        signature = utils.encode_dss_signature(int.from_bytes(signature[:32], "big"), int.from_bytes(signature[32:], "big"))
    message = "\n".join((method, path, digest(token.encode()), timestamp, nonce, digest(body)))
    public.verify(signature, message.encode(), ec.ECDSA(hashes.SHA256()))
    fingerprint = digest(public.public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo))
    with lock, db:
        db.execute("DELETE FROM request_nonces WHERE expires_at < ?", (now,))
        result = db.execute(
            "INSERT OR IGNORE INTO request_nonces VALUES (?, ?, ?)",
            (fingerprint, nonce, int(timestamp) + CLOCK_WINDOW),
        )
        if not result.rowcount:
            raise ValueError("repeated proof")
    return fingerprint


PROOF_ERRORS = (ValueError, InvalidSignature, UnsupportedAlgorithm)
