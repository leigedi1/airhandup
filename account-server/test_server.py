"""Local HTTP regression tests using an isolated account database."""
import base64
import http.client
import json
import os
import tempfile
import threading
import time
import unittest
import uuid
from unittest.mock import patch

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec, utils

from security import AccountServer, RateLimits, digest


class AccountTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.folder = tempfile.TemporaryDirectory()
        with patch.dict(os.environ, {"ACCOUNT_DB": cls.folder.name + "/test.db", "SMTP_HOST": ""}):
            import server
        cls.service = server
        server.init_db()
        cls.http = AccountServer(("127.0.0.1", 0), server.Handler)
        threading.Thread(target=cls.http.serve_forever, daemon=True).start()

    @classmethod
    def tearDownClass(cls):
        cls.http.shutdown()
        cls.http.server_close()
        cls.service.DB.close()
        cls.folder.cleanup()

    def setUp(self):
        self.service._limits = RateLimits()
        self.key = ec.generate_private_key(ec.SECP256R1())
        self.username = uuid.uuid4().hex
        self.password = "SampleTest1"

    def request(self, path, body=None, token="", signed=True, raw=False, offset=0):
        method = "GET" if body is None else "POST"
        data = b"" if body is None else json.dumps(body).encode()
        headers = {"Content-Type": "application/json", "Origin": "http://tauri.localhost"}
        if token:
            headers["Authorization"] = "Bearer " + token
        if signed:
            timestamp, nonce = str(int(time.time()) + offset), uuid.uuid4().hex
            message = "\n".join((method, path, digest(token.encode()), timestamp, nonce, digest(data)))
            sig = self.key.sign(message.encode(), ec.ECDSA(hashes.SHA256()))
            if raw:
                sig = b"".join(part.to_bytes(32, "big") for part in utils.decode_dss_signature(sig))
            pub = self.key.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
            headers.update({
                "X-Airhand-Key": base64.b64encode(pub).decode(),
                "X-Airhand-Time": timestamp,
                "X-Airhand-Nonce": nonce,
                "X-Airhand-Proof": ("raw." if raw else "") + base64.b64encode(sig).decode(),
            })
        return method, path, data, headers

    def send(self, request, expected=200):
        conn = http.client.HTTPConnection(*self.http.server_address, timeout=5)
        try:
            conn.request(*request)
            response = conn.getresponse()
            result = json.loads(response.read())
            self.assertEqual(response.status, expected, result.get("error"))
            self.assertEqual(response.getheader("Cache-Control"), "no-store")
            return result
        finally:
            conn.close()

    def register(self, signed=True):
        info = {"username": self.username, "password": self.password}
        return self.send(self.request("/api/auth/register", info, signed=signed))["token"]

    def test_localsendup_isolation(self):
        a = self.register()
        b = self.send(self.request("/api/auth/login", {"account": self.username, "password": self.password}))["token"]
        original = self.username
        self.username = uuid.uuid4().hex
        other = self.register()
        self.username = original
        def send(token, code, status=200, **kwargs):
            offer = dict(name="PC", addr="8.8.8.8:4321", cert=[code]*32, fingerprint=f"{code:064X}") if code else None
            if offer:
                offer.update(kwargs)
            return self.send(self.request("/api/localsendup", {"offer": offer}, token), status).get("peers")
        send("", 1, 401)
        self.assertEqual(send(a, 1), [])
        self.assertEqual(send(other, 2), [])
        self.assertEqual([p["cert"][0] for p in send(b, 3)], [1])
        send(b, 3, 400, addr="127.0.0.1:3333")
        send(a, None)
        self.assertEqual(send(b, 3), [])
        send(a, 1)
        self.send(self.request("/api/auth/logout", {}, a))
        self.assertEqual(send(b, 3), [])
        c = self.send(self.request("/api/auth/login", {"account": self.username, "password": self.password}))["token"]
        self.assertEqual([p["cert"][0] for p in send(c, 4)], [3])
        with self.service._db_lock, self.service.DB:
            self.service.DB.execute("UPDATE file_presence SET expires=0")
        self.assertEqual(send(c, 4), [])

    def test_file_presence_newest_device_and_dual_stack(self):
        a = self.register()
        def login():
            return self.send(self.request("/api/auth/login", {"account": self.username, "password": self.password}))["token"]
        b, c = login(), login()
        def post(token, tag, fingerprint, status=200, **kwargs):
            offer = dict(name="台式机\u3000👩‍💻", addr="8.8.8.8:3456", cert=[tag]*32, fingerprint=fingerprint*64)
            return self.send(self.request("/api/localsendup", {"offer": {**offer, **kwargs}}, token), status)
        post(a, 1, "A")
        other = "[2606:4700:4700::1111]:55000"
        post(b, 2, "A", alternate=other)
        peers = post(c, 3, "C")["peers"]
        self.assertEqual([p["cert"][0] for p in peers], [2])
        self.assertEqual(peers[0]["alternate"], other)
        for addr in ("1.1.1.1:4000", "[::1]:3500", "[fe80::1]:5000", None):
            post(b, 2, "A", 400, alternate=addr)
        post(b, 2, "A", 400, name="PC\u202eA")
        for token in (a, b, c):
            self.send(self.request("/api/localsendup", {"offer": None}, token))

    def test_file_presence_requires_signed_session_and_validates_metadata(self):
        token = self.register(signed=False)
        path = "/api/localsendup"
        self.send(self.request(path, {"offer": None}, token, signed=False), 401)
        offer = dict(name="电脑", addr="[2606:4700:4700::1111]:51000",
                     cert=[12]*32, fingerprint="A"*64)
        self.send(self.request(path, {"offer": offer}, token))
        self.send(self.request(path, {}, token), 400)
        for patch in [dict(cert=[True]*32), dict(name=" "), dict(name="A\nB"),
                      dict(file="unexpected"), dict(fingerprint="f"*64),
                      *(dict(addr=a) for a in ("[8.8.8.8]:5555", "[::1]:53317",
                         "10.0.0.1:53317", "8.8.8.8:443", "8.8.8.8:65536",
                         "224.0.0.1:53317", "[::ffff:7f00:1]:5000"))]:
            self.send(self.request(path, {"offer": {**offer, **patch}}, token), 400)
        with self.service._db_lock:
            self.assertEqual(self.service.DB.execute(
                "SELECT count(*) FROM file_presence WHERE fingerprint=?", (offer["fingerprint"],)
            ).fetchone()[0], 1)
        self.send(self.request(path, {"offer": None}, token))

    def test_access_is_bound_to_both_sessions_and_the_host_account(self):
        host = self.register()
        uid = self.send(self.request("/api/auth/me", token=host))["user"]["id"]
        controller = self.send(self.request("/api/auth/login", {
            "account": self.username, "password": self.password,
        }))["token"]
        self.username = uuid.uuid4().hex
        other = self.register()
        device = dict(server="relay", code="654321", isSelf=True, name="Screen", hostKey="a1"*32)
        request = dict(server="relay", code="654321", action="desktop", controllerKey="b2"*32)
        check = dict(accountId=str(uid), hostKey=device["hostKey"], **request)
        prepare, consume = "/api/access/prepare", "/api/access/consume"
        self.send(self.request("/api/devices/sync", {"devices": [device]}, host))
        self.send(self.request(prepare, request, other), 404)
        # Copying a device entry to another account does not authorize access to the original host.
        self.send(self.request("/api/devices/sync", {"devices": [device]}, other))
        self.send(self.request(prepare, request, other))
        self.assertFalse(self.send(self.request(consume, check, signed=False))["accepted"])
        self.send(self.request(prepare, request, controller))
        self.send(self.request("/api/auth/logout", {}, controller))
        self.assertFalse(self.send(self.request(consume, check, signed=False))["accepted"])
        self.send(self.request(prepare, request, host))
        self.send(self.request("/api/auth/logout", {}, host))
        self.assertFalse(self.send(self.request(consume, check, signed=False))["accepted"])

    def test_shutdown_timer_grants(self):
        host = self.register()
        uid = self.send(self.request("/api/auth/me", token=host))["user"]["id"]
        phone = self.send(self.request("/api/auth/login", {
            "account": self.username, "password": self.password,
        }))["token"]
        target = {"server": "relay", "code": "123456"}
        device = dict(target, isSelf=True, name="PC", hostKey="ab"*32)
        self.send(self.request("/api/devices/sync", {"devices": [device]}, host))
        self.send(self.request("/api/devices/sync", {"devices": [dict(target, isSelf=False)]}, phone))
        prepare, consume = "/api/timer/prepare", "/api/timer/consume"
        request = dict(target, controllerKey="cd"*32, minutes=30)
        check = dict(controllerKey=request["controllerKey"], hostKey=device["hostKey"],
                     minutes=30, accountId=str(uid))

        access = "/api/access/"
        for scope in ("desktop", "viewOnly", "application", "terminal", "extension",
                      "shutdown", "restart", "lockScreen", "powerMenu"):
            ask = dict(request, action=scope)
            verify_access = dict(check, action=scope)
            self.send(self.request(access + "prepare", ask, phone, signed=False), 401)
            self.assertEqual(self.send(self.request(access + "prepare", ask, phone))["hostKey"], device["hostKey"])
            for wrong in (dict(verify_access, takeover=True), dict(verify_access, accountId="0"),
                          dict(verify_access, controllerKey="f"*64), dict(verify_access, hostKey="e"*64)):
                self.assertFalse(self.send(self.request(access + "consume", wrong, signed=False))["accepted"])
            for expected in (True, False):
                self.assertEqual(self.send(self.request(access + "consume", verify_access, signed=False))["accepted"], expected)
        self.send(self.request(access + "prepare", dict(request, action="privacyOn"), phone), 400)
        self.send(self.request(access + "prepare", dict(request, action="desktop", takeover=True), phone))
        self.assertFalse(self.send(self.request(access + "consume", dict(check, action="desktop"), signed=False))["accepted"])
        self.assertTrue(self.send(self.request(access + "consume", dict(check, action="desktop", takeover=True), signed=False))["accepted"])
        privacy = "/api/privacy/"
        def verify(action):
            return self.send(self.request(privacy + "consume", dict(check, action=action), signed=False))["accepted"]

        for action in ("privacyStatus", "privacyOn", "privacyOff"):
            grant = dict(request, action=action)
            self.send(self.request(privacy + "prepare", grant, phone, signed=False), 401)
            self.assertEqual(self.send(self.request(privacy + "prepare", grant, phone))["hostKey"], device["hostKey"])
            self.assertFalse(verify("privacyOff" if action != "privacyOff" else "privacyOn"))
            self.send(self.request(consume, dict(check, minutes=-1), signed=False), 400)
            self.assertTrue(verify(action))
            self.assertFalse(verify(action))
        self.send(self.request(privacy + "prepare", dict(request, action="shutdown"), phone), 400)

        def accepted(**changes):
            return self.send(self.request(consume, dict(check, **changes), signed=False))["accepted"]

        self.assertFalse(accepted())
        self.send(self.request(prepare, request, phone, signed=False), 401)
        self.send(self.request(prepare, dict(request, minutes=1441), phone), 400)
        self.send(self.request(prepare, dict(request, minutes=False), phone), 400)
        self.send(self.request(prepare, dict(request, server="other"), phone), 404)
        self.assertEqual(self.send(self.request(prepare, request, phone))["hostKey"], device["hostKey"])
        for mismatch in ({"accountId": "0"}, {"controllerKey": "ef"*32},
                         {"hostKey": "ed"*32}, {"minutes": 0}, {"minutes": 31}):
            self.assertFalse(accepted(**mismatch))
        self.assertTrue(accepted())
        self.assertFalse(accepted())
        self.send(self.request(prepare, dict(request, minutes=0), phone))
        self.assertTrue(accepted(minutes=0))
        self.send(self.request(prepare, request, phone))
        with self.service._db_lock, self.service.DB:
            self.service.DB.execute("UPDATE timer_requests SET expires=0 WHERE user_id=?", (uid,))
        self.assertFalse(accepted())
        self.send(self.request(prepare, request, phone))
        self.send(self.request("/api/auth/logout", {}, phone))
        self.assertFalse(accepted())
        self.username = uuid.uuid4().hex
        self.send(self.request(prepare, request, self.register()), 404)

    def enable_biometric(self):
        token = self.register()
        key = ec.generate_private_key(ec.SECP256R1())
        pub = key.public_key().public_bytes(serialization.Encoding.DER, serialization.PublicFormat.SubjectPublicKeyInfo)
        proof = key.sign(("Airhandup/enroll/v1\n" + self.username).encode(), ec.ECDSA(hashes.SHA256()))
        body = {"password": "wrong", "publicKey": base64.b64encode(pub).decode(), "signature": base64.b64encode(proof).decode()}
        self.send(self.request("/api/account/biometric", body, token), 400)
        body["password"] = self.password
        self.send(self.request("/api/account/biometric", body, token))
        return key, token

    def test_biometric_reset_is_bound_to_device_password_and_one_nonce(self):
        key, token = self.enable_biometric()
        user = {"username": self.username}
        challenge = "/api/auth/biometric/challenge"
        reset = "/api/auth/biometric/reset"
        self.send(self.request(challenge, user, signed=False), 403)
        old, self.key = self.key, ec.generate_private_key(ec.SECP256R1())
        self.send(self.request(challenge, user), 403)
        self.key = old
        nonce = self.send(self.request(challenge, user))["challenge"]
        password = "ChangedPwd18"
        message = f"Airhandup/reset/v1\n{self.username}\n{nonce}\n{digest(password.encode())}"
        proof = key.sign(message.encode(), ec.ECDSA(hashes.SHA256()))
        body = dict(user, newPassword=password, signature=base64.b64encode(proof).decode())
        self.send(self.request(reset, dict(body, newPassword="DifferentPwd1")), 403)
        self.send(self.request(reset, body))
        self.send(self.request(reset, body), 403)
        self.send(self.request("/api/auth/me", None, token), 401)
        self.send(self.request("/api/auth/login", {"account": self.username, "password": password}))

    def test_expired_or_superseded_recovery_challenge_fails(self):
        key, _ = self.enable_biometric()
        def challenge():
            return self.send(self.request("/api/auth/biometric/challenge", {"username": self.username}))["challenge"]

        def reset(nonce):
            password = "OtherPass99"
            msg = f"Airhandup/reset/v1\n{self.username}\n{nonce}\n{digest(password.encode())}"
            proof = key.sign(msg.encode(), ec.ECDSA(hashes.SHA256()))
            body = {"username": self.username, "newPassword": password, "signature": base64.b64encode(proof).decode()}
            self.send(self.request("/api/auth/biometric/reset", body), 403)

        old = challenge()
        latest = challenge()
        reset(old)
        with self.service._db_lock, self.service.DB:
            self.service.DB.execute("UPDATE recovery_keys SET expires_at=0 WHERE nonce=?", (latest,))
        reset(latest)
        self.send(self.request("/api/auth/login", {"account": self.username, "password": self.password}))

    def test_recovery_is_revoked_on_password_change_or_disable(self):
        for disable in (True, False):
            self.username = uuid.uuid4().hex
            _, token = self.enable_biometric()
            if disable:
                self.send(self.request("/api/account/biometric", {"disable": True}, token))
            else:
                self.send(self.request("/api/account/password", {"oldPassword": self.password, "newPassword": "ChangedPw19"}, token))
            self.send(self.request("/api/auth/biometric/challenge", {"username": self.username}), 403)

    def test_session_requires_key_and_fresh_proof(self):
        token = self.register()
        me = "/api/auth/me"
        request = self.request(me, token=token, raw=True)
        self.send(request)
        self.send(request, 403)
        self.send(self.request(me, token=token, offset=-600), 403)
        self.send(self.request(me, token=token, signed=False), 401)
        self.key = ec.generate_private_key(ec.SECP256R1())
        self.send(self.request(me, token=token), 401)

    def test_upgrade_and_sync(self):
        token = self.register(signed=False)
        self.send(self.request("/api/auth/me", token=token, signed=False))
        self.send(self.request("/api/auth/me", token=token))
        self.send(self.request("/api/auth/me", token=token, signed=False), 401)
        sync = self.request("/api/devices/sync", {"devices": [{"server": "local", "code": "123456"}]}, token)
        self.send((sync[0], sync[1], b"{}", sync[3]), 403)
        self.assertEqual(len(self.send(sync)["devices"]), 1)
        self.send(self.request("/api/auth/logout", {}, token))
        self.send(self.request("/api/auth/me", token=token), 401)

    def test_password_change_revokes_other_sessions(self):
        token = self.register()
        login = {"account": self.username, "password": self.password}
        other = self.send(self.request("/api/auth/login", login))["token"]
        self.send(self.request("/api/account/email", {"email": "test@example.org"}, token), 400)
        change = {"oldPassword": self.password, "newPassword": "SecondTest1"}
        self.send(self.request("/api/account/password", change, token))
        self.send(self.request("/api/auth/me", token=token))
        self.send(self.request("/api/auth/me", token=other), 401)

    def test_reset_requires_single_use_code(self):
        token = self.register()
        email = "user@example.org"
        with patch.object(self.service, "smtp_configured", return_value=True), patch.object(self.service, "send_email_code") as send:
            self.send(self.request("/api/auth/send-code", {"email": email, "purpose": "bind"}), 401)
            self.send(self.request("/api/auth/send-code", {"email": email, "purpose": "bind"}, token))
            bind = {"email": email, "password": self.password}
            self.send(self.request("/api/account/email", bind, token), 400)
            bind["code"] = send.call_args.args[1]
            self.send(self.request("/api/account/email", bind, token))
            self.send(self.request("/api/auth/send-code", {"email": email}))
            reset = {"email": email, "code": send.call_args.args[1], "newPassword": "AfterReset1"}
            self.send(self.request("/api/auth/reset-password", reset))
            self.send(self.request("/api/auth/reset-password", reset), 400)
            self.send(self.request("/api/auth/me", token=token), 401)

    def test_limits(self):
        self.send(self.request("/api/auth/login", {"account": "x" * 9000}), 413)
        for _ in range(10):
            self.send(self.request("/api/auth/login", {"account": "sample"}), 400)
        self.send(self.request("/api/auth/login", {"account": "sample"}), 429)


if __name__ == "__main__":
    unittest.main()
