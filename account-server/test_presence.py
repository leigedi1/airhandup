"""Integration tests against an isolated account server. No production credentials."""
import sys
import unittest
import uuid

import test_server


class PresenceTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.fixture = test_server.AccountTests
        # server opens its SQLite file at import time. Keep this suite's instance private.
        previous = sys.modules.pop("server", None)
        try:
            cls.fixture.setUpClass()
            cls.addClassCleanup(cls.fixture.tearDownClass)
        finally:
            sys.modules.pop("server", None)
            if previous is not None:
                sys.modules["server"] = previous

    def setUp(self):
        self.api = self.fixture()
        self.api.setUp()
        self.host = self.api.register()
        self.viewer = self.api.send(self.api.request("/api/auth/login", {
            "account": self.api.username, "password": self.api.password,
        }))["token"]
        self.device = {"server": "relay", "code": "123456", "name": "PC"}
        self.ticket = str(uuid.uuid4())

    def bind(self):
        device = dict(self.device, isSelf=True, hostKey="ab"*32,
                      presenceHash=self.api.service.hash_token(self.ticket))
        result = self.api.send(self.api.request("/api/devices/sync", {"devices": [device]}, self.host))
        self.assertNotIn("presenceHash", result["devices"][0])

    def report(self, value, ticket=None):
        reply = self.api.send(self.api.request("/api/devices/heartbeat",
                               {"ticket": ticket or self.ticket, "online": value}, signed=False))
        self.assertEqual(reply, {"ok": True})

    def status(self, token=None):
        return self.api.send(self.api.request("/api/devices/presence", token=token or self.viewer))["devices"]

    def test_unpaired_device_and_offline(self):
        self.bind()
        self.report(True, str(uuid.uuid4()))
        self.assertFalse(self.status()[0]["online"])
        self.report(True)
        self.assertEqual(self.status(), [{"server": "relay", "code": "123456", "online": True}])
        self.api.send(self.api.request("/api/devices/sync", {"devices": [self.device]}, self.viewer))
        self.assertTrue(self.status()[0]["online"])
        self.report(False)
        self.assertFalse(self.status()[0]["online"])
        self.report(True)
        with self.api.service._db_lock, self.api.service.DB:
            self.api.service.DB.execute("UPDATE host_presence SET expires=1")
        self.assertFalse(self.status()[0]["online"])

    def test_revocation_and_isolation(self):
        self.bind()
        self.report(True)
        self.api.send(self.api.request("/api/devices/presence", signed=False), 401)
        self.api.username = uuid.uuid4().hex
        self.assertEqual(self.status(self.api.register()), [])
        old, self.ticket = self.ticket, str(uuid.uuid4())
        self.bind()
        self.report(True, old)
        self.assertFalse(self.status()[0]["online"])
        self.report(True)
        self.api.send(self.api.request("/api/auth/logout", {}, self.host))
        self.report(True)
        self.assertEqual(self.status(), [])

    def test_legacy_and_untrusted_registration(self):
        forged = dict(self.device, isSelf=False, hostKey="b"*64,
                      presenceHash=self.api.service.hash_token(self.ticket))
        self.api.send(self.api.request("/api/devices/sync", {"devices": [forged]}, self.viewer))
        self.report(True)
        self.assertEqual(self.status(), [])
        self.api.send(self.api.request("/api/devices/heartbeat",
                      {"ticket": self.ticket, "online": "False"}, signed=False), 400)
        self.api.send(self.api.request("/api/devices/sync", {"devices": [
            dict(self.device, isSelf=True, hostKey="a"*64)
        ]}, self.host))
        self.assertEqual(self.status(), [])
