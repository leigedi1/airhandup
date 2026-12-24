import assert from "node:assert/strict";
import { test } from "node:test";
import { formatRelayShare, normalizeFingerprint, parseRelayInput, validServer } from "../src/lib/server-config.ts";

test("服务器地址：和 Rust 的 config::check_server 相同的规则", () => {
  // 与 client/src-tauri/src/config.rs 的 server_address_rules 相同
  for (const ok of ["relay.example.com:4433", "127.0.0.1:1", "[2001:db8::1]:65535", "中转.example:4433", " relay:4433 "]) {
    assert.ok(validServer(ok), ok);
  }
  for (const bad of [
    "",
    "relay.example.com",
    ":4433",
    "relay:",
    "relay:0",
    "relay:65536",
    "relay:+443",
    "relay:44a",
    "re lay:4433",
    "2001:db8::1:4433",
    "[2001:db8::1:4433",
  ]) {
    assert.ok(!validServer(bad), bad);
  }
});

test("证书指纹：整理成 64 位小写十六进制，空的是不固定", () => {
  const hex = "ab".repeat(32);
  assert.equal(normalizeFingerprint(hex), hex);
  assert.equal(normalizeFingerprint(Array(32).fill("AB").join(":")), hex);
  assert.equal(normalizeFingerprint(` ${hex.slice(0, 32)}\n${hex.slice(32)} `), hex);
  assert.equal(normalizeFingerprint(""), "");
  assert.equal(normalizeFingerprint("  "), "");
  assert.equal(normalizeFingerprint("ab".repeat(31)), null);
  assert.equal(normalizeFingerprint(`sha256: ${hex}`), null);
  assert.equal(normalizeFingerprint("é"), null);
});

test("智能中转解析：自动补 4433、去协议头、解析 #指纹 与日志格式", () => {
  const hex = "ab".repeat(32);
  assert.deepEqual(parseRelayInput("relay.example.com"), { server: "relay.example.com:4433", fingerprint: "" });
  assert.deepEqual(parseRelayInput("udp://1.2.3.4/"), { server: "1.2.3.4:4433", fingerprint: "" });
  assert.deepEqual(parseRelayInput("[2001:db8::1]"), { server: "[2001:db8::1]:4433", fingerprint: "" });
  assert.deepEqual(parseRelayInput(`https://relay.example.com:5000#${hex}`), {
    server: "relay.example.com:5000",
    fingerprint: hex,
  });
  assert.deepEqual(parseRelayInput(`relay.example.com:4433 ${Array(32).fill("AB").join(":")}`), {
    server: "relay.example.com:4433",
    fingerprint: hex,
  });
  assert.equal(parseRelayInput(""), null);
  assert.equal(parseRelayInput("relay.example.com#badfp"), null);
  assert.equal(formatRelayShare("1.2.3.4:4433", hex), `1.2.3.4:4433#${hex}`);
  assert.equal(formatRelayShare("1.2.3.4:4433", ""), "1.2.3.4:4433");
});
