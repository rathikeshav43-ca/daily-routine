// End-to-end check of the live vault, run by the deploy workflow right after a deploy.
// Builds a throwaway vault exactly as the phone would (same crypto as the contacts' page), then drives the
// public API the way a contact's browser does: wrong code, open, memories, locked state, early request.
// Quiet by default (vault id "E2eQuiet…": the server skips email). With E2E_EMAIL=1 the early request sends two real
// emails to the vault's own Gmail ("Vault self-test …"), proving mail works.
// Everything it creates is deleted at the end, pass or fail.
"use strict";
const nodeCrypto = require("node:crypto");
const admin = require("firebase-admin");
const { GoogleAuth } = require("google-auth-library");
const C = require("../../web/crypto.js");

const P = process.env.PROJECT;
const SITE = `https://${P}.web.app`;
const VID = (process.env.E2E_EMAIL === "1" ? "E2eSelfTest" : "E2eQuiet") + Date.now();
admin.initializeApp({ projectId: P, storageBucket: `${P}.firebasestorage.app` });
const db = admin.firestore();
const bucket = admin.storage().bucket();
const results = [];
const check = (name, ok, extra = "") => { results.push([ok, name]); console.log(`${ok ? "PASS" : "FAIL"}  ${name}${extra ? " — " + extra : ""}`); };

async function secret(name) {
  const client = await new GoogleAuth({ scopes: "https://www.googleapis.com/auth/cloud-platform" }).getClient();
  const r = await client.request({ url: `https://secretmanager.googleapis.com/v1/projects/${P}/secrets/${name}/versions/latest:access` });
  return Buffer.from(r.data.payload.data, "base64").toString().trim();
}
async function post(path, body) {
  const r = await fetch(`${SITE}/api/${path}`, { method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body) });
  if (path === "media" && r.ok) return { status: r.status, bytes: new Uint8Array(await r.arrayBuffer()) };
  return { status: r.status, body: await r.json().catch(() => ({})) };
}

(async () => {
  const email = (await secret("GMAIL_USER")).toLowerCase();
  const code = C.prettyCode(Array.from({ length: 12 }, () => C.ALPHABET[nodeCrypto.randomInt(C.ALPHABET.length)]).join(""));
  const salt = C.b64(nodeCrypto.createHash("sha256").update(`lm-vault:${VID}:${email}`).digest().subarray(0, 16));
  const keys = await C.derive(code, salt, 200000);
  const vaultKey = new Uint8Array(nodeCrypto.randomBytes(32));
  const iv = () => new Uint8Array(nodeCrypto.randomBytes(12));
  const ref = db.doc(`vaults/${VID}`);
  try {
    await ref.set({ owner: { name: "Vault self-test", email }, state: "released", lastSeen: admin.firestore.Timestamp.now(), days: 90 });
    await ref.collection("contacts").doc("c1").set({ name: "Vault self-test", email, verifier: keys.verifier, salt, iter: 200000,
      wrapped: C.b64(await C.seal(keys.wrap, vaultKey, iv())) });
    const vault = { v: 1, message: "Self-test ✓ नमस्ते", memories: [{ id: "m1selftest", name: "note.txt", type: "text/plain" }] };
    await bucket.file(`vaults/${VID}/vault.bin`).save(Buffer.from(await C.seal(vaultKey, await C.gzip(new TextEncoder().encode(JSON.stringify(vault))), iv())));
    await bucket.file(`vaults/${VID}/media/m1selftest.bin`).save(Buffer.from(await C.seal(vaultKey, new TextEncoder().encode("a memory"), iv())));

    const wrong = await C.derive("ZZZZ-ZZZZ-ZZZZ", salt, 200000);
    let r = await post("open", { v: VID, email, auth: wrong.authB64 });
    check("a wrong code is refused", r.status === 403, `HTTP ${r.status}`);

    r = await post("open", { v: VID, email: email.toUpperCase(), auth: keys.authB64 });
    let opened = null;
    if (r.status === 200 && r.body.status === "released") {
      const vk = await C.unwrap(keys.wrap, r.body.contact.wrapped);
      opened = await C.openVault(vk, r.body.blob);
    }
    check("a released vault opens and decrypts in the browser's way", opened && opened.message === vault.message, `HTTP ${r.status} ${r.body.status || r.body.error || ""}`);
    check("memories are listed", r.body.media && r.body.media.some((m) => m.id === "m1selftest"));

    r = await post("media", { v: VID, email, auth: keys.authB64, id: "m1selftest" });
    const mem = r.bytes ? new TextDecoder().decode(await C.open(vaultKey, r.bytes)) : null;
    check("a memory downloads and decrypts", mem === "a memory", `HTTP ${r.status}`);

    await ref.update({ state: "active" });
    r = await post("open", { v: VID, email, auth: keys.authB64 });
    check("a locked vault gives nothing away", r.status === 200 && r.body.status === "locked" && !r.body.blob, r.body.status);
    r = await post("media", { v: VID, email, auth: keys.authB64, id: "m1selftest" });
    check("memories stay locked too", r.status === 403, `HTTP ${r.status}`);

    r = await post("request", { v: VID, email, auth: keys.authB64 });
    const until = r.body.until;
    check("an early request starts the 7-day window (emails sent)", r.status === 200 && r.body.status === "pending" && until - Date.now() > 6.9 * 86400000, JSON.stringify(r.body));
    r = await post("request", { v: VID, email, auth: keys.authB64 });
    check("asking twice doesn't start a second window", r.body.status === "pending" && r.body.until === until);
    const rq = await ref.collection("requests").get();
    check("the owner can see the request", rq.size === 1 && rq.docs[0].data().status === "pending");

    // if the 7 days pass and nobody denied it, a contact's next visit opens it even without the daily job
    await rq.docs[0].ref.update({ until: admin.firestore.Timestamp.fromMillis(Date.now() - 1000) });
    r = await post("open", { v: VID, email, auth: keys.authB64 });
    check("an undenied request opens the vault on the next visit", r.body.status === "released" && !!r.body.blob, r.body.status);
    check("…and is marked released", (await rq.docs[0].ref.get()).data().status === "released");

    // 90+ days without opening the app: same
    await ref.update({ state: "active", lastSeen: admin.firestore.Timestamp.fromMillis(Date.now() - 91 * 86400000) });
    r = await post("open", { v: VID, email, auth: keys.authB64 });
    check("91 days without the app opens the vault on the next visit", r.body.status === "released", r.body.status);
    await ref.update({ state: "active", lastSeen: admin.firestore.Timestamp.now() });
    r = await post("open", { v: VID, email, auth: keys.authB64 });
    check("re-locked with a fresh check-in stays locked", r.body.status === "locked", r.body.status);
  } catch (e) {
    check("no unexpected error", false, e.stack || e.message);
  } finally {
    for (const sub of ["requests", "contacts"]) for (const d of (await ref.collection(sub).get()).docs) await d.ref.delete();
    await ref.delete();
    const [files] = await bucket.getFiles({ prefix: `vaults/${VID}/` });
    for (const f of files) await f.delete();
    console.log("cleaned up the self-test vault");
  }
  const failed = results.filter(([ok]) => !ok).length;
  console.log(`\n${results.length - failed}/${results.length} passed`);
  process.exit(failed ? 1 : 0);
})();
