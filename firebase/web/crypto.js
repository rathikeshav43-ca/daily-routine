// Life Manager emergency vault — the encryption format, shared by the contacts' page and the tests.
// The Android app (Emergency.kt, object VCrypto) implements exactly the same steps:
//
//   code      12 characters from ABCDEFGHJKLMNPQRSTUVWXYZ23456789, shown as XXXX-XXXX-XXXX
//   salt      first 16 bytes of SHA-256("lm-vault:" + vaultId + ":" + lowercase email)   (unique, not secret)
//   master    PBKDF2-HMAC-SHA256(code, salt, 200000) → 32 bytes
//   wrapKey   HKDF-SHA256(master, salt = none, info = "lm-vault-wrap") → 32 bytes   (never leaves the device/browser)
//   authKey   HKDF-SHA256(master, salt = none, info = "lm-vault-auth") → 32 bytes   (sent to the server)
//   verifier  hex(SHA-256(authKey))                                                (all the server keeps)
//   sealed    iv[12] ‖ AES-256-GCM ciphertext ‖ tag[16]
//   wrapped   sealed(wrapKey, vaultKey[32])
//   vault.bin sealed(vaultKey, gzip(JSON))
//   media     sealed(vaultKey, file bytes)
(function (root) {
  "use strict";
  const subtle = (root.crypto || globalThis.crypto).subtle;
  const enc = new TextEncoder();

  const ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
  function normCode(s) { return String(s || "").toUpperCase().replace(/[^A-Z0-9]/g, ""); }
  function prettyCode(s) { return normCode(s).replace(/(.{4})(?=.)/g, "$1-"); }

  function b64(bytes) {
    let s = ""; const a = new Uint8Array(bytes);
    for (let i = 0; i < a.length; i += 0x8000) s += String.fromCharCode.apply(null, a.subarray(i, i + 0x8000));
    return btoa(s);
  }
  function unb64(s) { const bin = atob(s); const a = new Uint8Array(bin.length); for (let i = 0; i < bin.length; i++) a[i] = bin.charCodeAt(i); return a; }
  function hex(bytes) { return Array.from(new Uint8Array(bytes), (b) => b.toString(16).padStart(2, "0")).join(""); }

  async function hkdf(master, info) {
    const k = await subtle.importKey("raw", master, "HKDF", false, ["deriveBits"]);
    return new Uint8Array(await subtle.deriveBits({ name: "HKDF", hash: "SHA-256", salt: new Uint8Array(0), info: enc.encode(info) }, k, 256));
  }

  /** From the access code: the key that unwraps the vault key, and the proof sent to the server. */
  async function derive(code, saltB64, iter) {
    const pw = await subtle.importKey("raw", enc.encode(normCode(code)), "PBKDF2", false, ["deriveBits"]);
    const master = new Uint8Array(await subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt: unb64(saltB64), iterations: iter }, pw, 256));
    const wrap = await hkdf(master, "lm-vault-wrap");
    const auth = await hkdf(master, "lm-vault-auth");
    return { wrap, auth, authB64: b64(auth), verifier: hex(await subtle.digest("SHA-256", auth)) };
  }

  async function aesKey(raw, use) { return subtle.importKey("raw", raw, "AES-GCM", false, use); }

  async function open(rawKey, sealed) {
    const s = sealed instanceof Uint8Array ? sealed : new Uint8Array(sealed);
    const k = await aesKey(rawKey, ["decrypt"]);
    return new Uint8Array(await subtle.decrypt({ name: "AES-GCM", iv: s.subarray(0, 12) }, k, s.subarray(12)));
  }

  /** Used by the tests (and handy for checks): seal with a given IV. */
  async function seal(rawKey, data, iv) {
    const k = await aesKey(rawKey, ["encrypt"]);
    const ct = new Uint8Array(await subtle.encrypt({ name: "AES-GCM", iv }, k, data));
    const out = new Uint8Array(12 + ct.length); out.set(iv, 0); out.set(ct, 12); return out;
  }

  async function gunzip(bytes) {
    const ds = new DecompressionStream("gzip");
    const out = new Blob([bytes]).stream().pipeThrough(ds);
    return new Uint8Array(await new Response(out).arrayBuffer());
  }
  async function gzip(bytes) {
    const out = new Blob([bytes]).stream().pipeThrough(new CompressionStream("gzip"));
    return new Uint8Array(await new Response(out).arrayBuffer());
  }

  async function unwrap(wrapKey, wrappedB64) { return open(wrapKey, unb64(wrappedB64)); }
  async function openVault(vaultKey, blobB64) {
    const json = await gunzip(await open(vaultKey, unb64(blobB64)));
    return JSON.parse(new TextDecoder().decode(json));
  }

  const api = { ALPHABET, normCode, prettyCode, b64, unb64, hex, derive, open, seal, gzip, gunzip, unwrap, openVault };
  root.VaultCrypto = api;
  if (typeof module !== "undefined" && module.exports) module.exports = api;
})(typeof window !== "undefined" ? window : globalThis);
