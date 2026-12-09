"use strict";
const test = require("node:test");
const assert = require("node:assert");
const crypto = require("node:crypto");
const L = require("../logic");

const DAY = L.DAY, now = Date.UTC(2026, 11, 9, 4, 0);
const v = (idleDays, extra = {}) => ({ lastSeen: now - idleDays * DAY, days: 90, ...extra });

test("quiet until the first warning", () => {
  assert.deepStrictEqual(L.plan(v(10), now), { action: null });
  assert.deepStrictEqual(L.plan(v(75.9), now), { action: null });
});
test("warns at day 76 and day 86, once each", () => {
  assert.deepStrictEqual(L.plan(v(76), now), { action: "warn", level: 1, left: 14 });
  assert.deepStrictEqual(L.plan(v(77, { warned: 1 }), now), { action: null });
  assert.deepStrictEqual(L.plan(v(86, { warned: 1 }), now), { action: "warn", level: 2, left: 4 });
  assert.deepStrictEqual(L.plan(v(87, { warned: 2 }), now), { action: null });
});
test("releases at 90 days, never twice", () => {
  assert.strictEqual(L.plan(v(90, { warned: 2 }), now).action, "release");
  assert.strictEqual(L.plan(v(400, { state: "released" }), now).action, null);
});
test("opening the app clears old warnings", () => {
  assert.strictEqual(L.plan(v(1, { warned: 2 }), now).action, "reset");
});
test("custom period is clamped to 30–365 days", () => {
  assert.strictEqual(L.plan(v(31, { days: 30 }), now).action, "release");
  assert.strictEqual(L.plan(v(31, { days: 5 }), now).action, "release");
  assert.strictEqual(L.plan(v(364, { days: 9999, warned: 2 }), now).action, null);
});
test("no last-seen means nothing happens", () => {
  assert.strictEqual(L.plan({ days: 90 }, now).action, null);
});
test("verifier is SHA-256 of the auth key", () => {
  const key = crypto.randomBytes(32);
  const hex = crypto.createHash("sha256").update(key).digest("hex");
  assert.ok(L.verify(key.toString("base64"), hex));
  assert.ok(!L.verify(crypto.randomBytes(32).toString("base64"), hex));
  assert.ok(!L.verify("short", hex));
  assert.ok(!L.verify(undefined, hex));
  assert.ok(!L.verify(key.toString("base64"), "nothex"));
});
test("wrong-code limit resets each India day", () => {
  let f = null;
  for (let i = 0; i < L.MAX_FAILS_A_DAY; i++) { assert.ok(L.rateOk(f, now)); f = L.bump(f, now); }
  assert.ok(!L.rateOk(f, now));
  assert.ok(L.rateOk(f, now + DAY));
});
test("ids and emails are checked", () => {
  assert.ok(L.validVaultId("AbC123def456GHI"));
  assert.ok(!L.validVaultId("../etc"));
  assert.ok(!L.validMediaId("../../x"));
  assert.strictEqual(L.normEmail("  Asha@Gmail.COM "), "asha@gmail.com");
});
test("emails read naturally", () => {
  const m = L.releaseMail("Keshav", "Asha", "https://x.web.app/v/abc", "inactivity");
  assert.match(m.subject, /Keshav's emergency vault/);
  assert.match(m.text, /https:\/\/x\.web\.app\/v\/abc/);
  assert.match(L.warnMail("Keshav", 1, 2).subject, /in 1 day$/);
  assert.match(L.requestOwnerMail("Keshav", "Asha", now + 7 * DAY).text, /Deny/);
});
