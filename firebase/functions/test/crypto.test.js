"use strict";
// The contacts' page must open what the phone seals. These vectors are also pinned in the app's
// LogicTest (vaultCryptoMatchesTheWebPage), so the two sides can't drift apart.
const test = require("node:test");
const assert = require("node:assert");
const nodeCrypto = require("node:crypto");
const C = require("../../web/crypto.js");
const L = require("../logic");

const VAULT = "TestVault0123456789", EMAIL = "asha@example.com", CODE = "abcd-efgh-jklm";
const salt = () => C.b64(nodeCrypto.createHash("sha256").update(`lm-vault:${VAULT}:${EMAIL}`).digest().subarray(0, 16));
const vaultKey = Uint8Array.from({ length: 32 }, (_, i) => i);
const iv = new Uint8Array(12).fill(7);

const V = {
  salt: "", wrap: "", auth: "", verifier: "", wrapped: "", hello: "",
};

test("key derivation is fixed for a given code, vault and email", async () => {
  const k = await C.derive(CODE, salt(), 200000);
  V.salt = salt(); V.wrap = C.hex(k.wrap); V.auth = C.hex(k.auth); V.verifier = k.verifier;
  const again = await C.derive("ABCDEFGHJKLM", salt(), 200000);
  assert.strictEqual(C.hex(again.auth), V.auth, "dashes and case don't matter");
  assert.notStrictEqual(V.wrap, V.auth);
  assert.ok(L.verify(k.authB64, k.verifier), "server accepts the proof");
  const wrong = await C.derive("ABCDEFGHJKLN", salt(), 200000);
  assert.ok(!L.verify(wrong.authB64, k.verifier), "server rejects a wrong code");
});

test("wrapped key and vault file round-trip", async () => {
  const k = await C.derive(CODE, salt(), 200000);
  const wrapped = C.b64(await C.seal(k.wrap, vaultKey, iv));
  V.wrapped = wrapped;
  assert.deepStrictEqual(Array.from(await C.unwrap(k.wrap, wrapped)), Array.from(vaultKey));
  const json = JSON.stringify({ v: 1, message: "Hello ₹ नमस्ते", money: { netWorth: 123456 } });
  const blob = C.b64(await C.seal(vaultKey, await C.gzip(new TextEncoder().encode(json)), iv));
  const v = await C.openVault(vaultKey, blob);
  assert.strictEqual(v.message, "Hello ₹ नमस्ते");
  V.hello = C.b64(await C.seal(vaultKey, new TextEncoder().encode("hello"), iv));
  await assert.rejects(C.unwrap(new Uint8Array(32), wrapped), "a wrong key can't unwrap");
});

test("print vectors", () => { if (process.env.PRINT_VECTORS) console.log(JSON.stringify(V, null, 1)); });
