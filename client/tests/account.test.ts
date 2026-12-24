import assert from "node:assert/strict";
import { test } from "node:test";
import { validatePassword, validEmail, validUsername } from "../src/lib/account.ts";

test("密码规则：8~32 位，必须含大小写字母，特殊符号可有可无", () => {
  assert.equal(validatePassword("Abcdef1").ok, false); // 7 chars
  assert.equal(validatePassword("Abcdefgh").ok, true); // 8 chars, upper+lower, no special
  assert.equal(validatePassword("abcdefgh").ok, false); // no upper
  assert.equal(validatePassword("ABCDEFGH").ok, false); // no lower
  assert.equal(validatePassword("Aa1!@#$$").ok, true); // with special chars
  assert.equal(validatePassword("A" + "a".repeat(31)).ok, true); // 32 chars
  assert.equal(validatePassword("A" + "a".repeat(32)).ok, false); // 33 chars
});

test("邮箱与用户名格式校验", () => {
  assert.equal(validEmail("user@example.com"), true);
  assert.equal(validEmail("bad-email"), false);
  assert.equal(validEmail("a@b"), false);
  assert.equal(validUsername("user_01.a"), true);
  assert.equal(validUsername("ab"), false);
  assert.equal(validUsername("bad name"), false);
});
