// Life Manager emergency vault — server side.
//
// The phone encrypts everything before upload; this code never sees an access code or a decryption key.
// It only decides *when* a vault opens (warnings, the 90-day rule, the 7-day window on early requests),
// checks a contact's proof (SHA-256 of a key derived from their code), and sends emails through Gmail.
"use strict";
const { onRequest } = require("firebase-functions/v2/https");
const { onSchedule } = require("firebase-functions/v2/scheduler");
const { setGlobalOptions } = require("firebase-functions/v2");
const { defineSecret } = require("firebase-functions/params");
const logger = require("firebase-functions/logger");
const admin = require("firebase-admin");
const nodemailer = require("nodemailer");
const L = require("./logic");

admin.initializeApp();
setGlobalOptions({ region: "asia-south1", maxInstances: 2 });

// Both live in Google Secret Manager (set by firebase/setup.sh from a hidden prompt), never in the repo or GitHub.
const GMAIL_APP_PASSWORD = defineSecret("GMAIL_APP_PASSWORD");
const GMAIL_USER = defineSecret("GMAIL_USER");
const MAIL = [GMAIL_APP_PASSWORD, GMAIL_USER];

const db = () => admin.firestore();
const bucket = () => admin.storage().bucket();
const ts = (ms) => admin.firestore.Timestamp.fromMillis(ms);
const projectId = () => process.env.GCLOUD_PROJECT || JSON.parse(process.env.FIREBASE_CONFIG || "{}").projectId;
const vaultLink = (vid) => `https://${projectId()}.web.app/v/${vid}`;

// ------------------------------------------------------------------ email
let transport = null;
// The deploy's self-test uses vault ids starting "E2eQuiet" so it can check everything except email without spamming you.
const quiet = (vid) => typeof vid === "string" && vid.startsWith("E2eQuiet");
async function send(to, m, vid) {
  if (!to) return false;
  if (quiet(vid)) return true;
  try {
    if (!transport) {
      transport = nodemailer.createTransport({
        service: "gmail",
        auth: { user: GMAIL_USER.value().trim(), pass: GMAIL_APP_PASSWORD.value().replace(/\s+/g, "") },
      });
    }
    await transport.sendMail({ from: `"Life Manager vault" <${GMAIL_USER.value().trim()}>`, to, subject: m.subject, text: m.text });
    return true;
  } catch (e) {
    logger.error("email failed", { to: to.replace(/(.).*@/, "$1…@"), err: e.message });
    return false;
  }
}

async function ownerEmail(uid, d) {
  try { const u = await admin.auth().getUser(uid); if (u.email) return u.email; } catch (e) { /* fall through */ }
  return d.owner && d.owner.email;
}
const ownerName = (d) => (d.owner && d.owner.name) || "Your friend";

// ------------------------------------------------------------------ release
async function release(ref, d, by, now) {
  await ref.update({ state: "released", releasedAt: ts(now), releasedBy: by, warned: 0 });
  const reason = by.startsWith("request") ? "request" : "inactivity";
  const cs = await ref.collection("contacts").get();
  for (const c of cs.docs) {
    const x = c.data();
    await send(x.email, L.releaseMail(ownerName(d), x.name, vaultLink(ref.id), reason), ref.id);
  }
  await send(await ownerEmail(ref.id, d), L.releasedOwnerMail(d.owner && d.owner.name, reason), ref.id);
  logger.info("vault released", { vault: ref.id, by, contacts: cs.size });
}

// ------------------------------------------------------------------ daily run
async function oneVault(doc, now) {
  const ref = doc.ref;
  const d = doc.data();
  // early requests: open the vault when the 7 days pass; tell the asker if the owner said no
  const rq = await ref.collection("requests").where("status", "in", ["pending", "denied"]).get();
  for (const r of rq.docs) {
    const x = r.data();
    if (x.status === "pending" && x.until && x.until.toMillis() <= now) {
      await r.ref.update({ status: "released", releasedAt: ts(now) });
      if (d.state !== "released") { await release(ref, d, "request:" + x.cid, now); d.state = "released"; }
    } else if (x.status === "denied" && !x.told) {
      await send(x.email, L.deniedMail(ownerName(d), x.name), ref.id);
      await r.ref.update({ told: true });
    }
  }
  const p = L.plan(d, now);
  if (p.action === "release") await release(ref, d, "inactivity", now);
  else if (p.action === "warn") {
    await send(await ownerEmail(ref.id, d), L.warnMail(d.owner && d.owner.name, p.left, p.level), ref.id);
    await ref.update({ warned: p.level });
  } else if (p.action === "reset") await ref.update({ warned: 0 });
}

exports.daily = onSchedule(
  { schedule: "every day 09:00", timeZone: "Asia/Kolkata", secrets: MAIL, timeoutSeconds: 540 },
  async () => {
    const now = Date.now();
    const snap = await db().collection("vaults").get();
    for (const doc of snap.docs) {
      try { await oneVault(doc, now); } catch (e) { logger.error("vault check failed", { vault: doc.id, err: e.message }); }
    }
  });

/** Belt and braces: whenever a contact visits, apply the same rules the daily job would, so a vault that should be
    open is open even if the daily job ever failed to run. Returns the vault data as it stands afterwards. */
async function settle(ref, d, now) {
  if (d.state === "released") return d;
  const rq = await ref.collection("requests").where("status", "==", "pending").get();
  const due = rq.docs.find((r) => r.data().until && r.data().until.toMillis() <= now);
  if (due) {
    await due.ref.update({ status: "released", releasedAt: ts(now) });
    await release(ref, d, "request:" + due.data().cid, now);
    return { ...d, state: "released", releasedAt: ts(now) };
  }
  if (L.plan(d, now).action === "release") {
    await release(ref, d, "inactivity", now);
    return { ...d, state: "released", releasedAt: ts(now) };
  }
  return d;
}

// ------------------------------------------------------------------ API (through Hosting at /api/*)
class Http extends Error { constructor(code, msg) { super(msg); this.code = code; } }
const NO_MATCH = () => new Http(403, "That email and access code don't match this vault.");

/** A contact proves themselves with their email and a key derived (in their browser) from their access code. */
async function contact(b, now) {
  if (!L.validVaultId(b.v)) throw NO_MATCH();
  const ref = db().collection("vaults").doc(b.v);
  const vs = await ref.get();
  if (!vs.exists) throw NO_MATCH();
  const d = vs.data();
  if (!L.rateOk(d.fails, now)) throw new Http(429, "Too many wrong tries today. Please try again tomorrow.");
  const email = L.normEmail(b.email);
  const cs = email ? await ref.collection("contacts").where("email", "==", email).limit(1).get() : null;
  const c = cs && cs.docs[0];
  if (!c || !L.verify(b.auth, c.data().verifier)) {
    await ref.update({ fails: L.bump(d.fails, now) });
    throw NO_MATCH();
  }
  return { ref, d, c: c.data(), cid: c.id };
}

/** The owner, from the app, with their Firebase ID token. */
async function owner(req) {
  const m = /^Bearer (.+)$/.exec(req.get("Authorization") || "");
  if (!m) throw new Http(401, "Sign in first.");
  try { return (await admin.auth().verifyIdToken(m[1])).uid; } catch (e) { throw new Http(401, "Sign in again."); }
}

async function routeOpen(b, now) {
  const { ref, d: d0, c, cid } = await contact(b, now);
  const d = await settle(ref, d0, now);
  const base = { owner: { name: ownerName(d) }, contact: { name: c.name } };
  if (d.state !== "released") {
    const p = await ref.collection("requests").where("cid", "==", cid).where("status", "==", "pending").limit(1).get();
    return { ...base, status: "locked", pending: p.empty ? null : { until: p.docs[0].data().until.toMillis() } };
  }
  const f = bucket().file(`vaults/${ref.id}/vault.bin`);
  const [exists] = await f.exists();
  const blob = exists ? (await f.download())[0].toString("base64") : null;
  const [files] = await bucket().getFiles({ prefix: `vaults/${ref.id}/media/` });
  const media = files.map((x) => ({ id: x.name.split("/").pop().replace(/\.bin$/, ""), size: Number(x.metadata.size || 0) }));
  return {
    ...base, status: "released", releasedAt: d.releasedAt ? d.releasedAt.toMillis() : null,
    contact: { name: c.name, salt: c.salt, iter: c.iter, wrapped: c.wrapped }, blob, media,
  };
}

async function routeRequest(b, now) {
  const { ref, d: d0, c, cid } = await contact(b, now);
  const d = await settle(ref, d0, now);
  if (d.state === "released") return { status: "released" };
  const mine = await ref.collection("requests").where("cid", "==", cid).get();
  const pending = mine.docs.find((r) => r.data().status === "pending");
  if (pending) return { status: "pending", until: pending.data().until.toMillis() };
  const recent = mine.docs.some((r) => r.data().at && now - r.data().at.toMillis() < L.REQUEST_GAP_DAYS * L.DAY);
  if (recent) throw new Http(429, `A request was made in the last ${L.REQUEST_GAP_DAYS} days. Please wait before asking again.`);
  const until = now + L.DENY_DAYS * L.DAY;
  await ref.collection("requests").add({ cid, name: c.name || "", email: c.email, at: ts(now), until: ts(until), status: "pending" });
  await send(await ownerEmail(ref.id, d), L.requestOwnerMail(d.owner && d.owner.name, c.name || c.email, until), ref.id);
  await send(c.email, L.requestContactMail(ownerName(d), c.name, until), ref.id);
  logger.info("early request", { vault: ref.id, cid });
  return { status: "pending", until };
}

async function routeMedia(b, now, res) {
  if (!L.validMediaId(b.id)) throw new Http(400, "Unknown file.");
  const { ref, d } = await contact(b, now);
  if (d.state !== "released") throw new Http(403, "The vault isn't open yet.");
  const f = bucket().file(`vaults/${ref.id}/media/${b.id}.bin`);
  const [exists] = await f.exists();
  if (!exists) throw new Http(404, "That file is gone.");
  const [buf] = await f.download();
  res.set("Content-Type", "application/octet-stream").send(buf);
}

async function routeIntro(req, b, now) {
  const uid = await owner(req);
  const ref = db().collection("vaults").doc(uid);
  const [vs, cs] = await Promise.all([ref.get(), ref.collection("contacts").doc(String(b.cid || "x")).get()]);
  if (!vs.exists || !cs.exists) throw new Http(404, "Save the contact first.");
  const c = cs.data();
  if (c.introAt && now - c.introAt.toMillis() < L.DAY) throw new Http(429, "An email already went to them today.");
  const ok = await send(c.email, L.introMail(ownerName(vs.data()), c.name, vaultLink(uid)));
  if (!ok) throw new Http(502, "The email couldn't be sent. Check the Gmail settings.");
  await cs.ref.update({ introAt: ts(now) });
  return { ok: true };
}

async function routeTest(req, now) {
  const uid = await owner(req);
  const ref = db().collection("vaults").doc(uid);
  const vs = await ref.get();
  const d = vs.exists ? vs.data() : {};
  if (d.testAt && now - d.testAt.toMillis() < 10 * 60000) throw new Http(429, "Wait a few minutes before another test.");
  const ok = await send(await ownerEmail(uid, d), L.testMail(d.owner && d.owner.name));
  if (vs.exists) await ref.update({ testAt: ts(now) });
  if (!ok) throw new Http(502, "The email couldn't be sent. Check the Gmail settings.");
  return { ok: true };
}

exports.api = onRequest(
  { secrets: MAIL, timeoutSeconds: 120, memory: "512MiB", invoker: "public" },
  async (req, res) => {
    res.set("Cache-Control", "no-store");
    const route = req.path.replace(/^\/api/, "");
    const now = Date.now();
    try {
      if (req.method === "GET" && route === "/ping") return void res.json({ ok: true });
      if (req.method !== "POST") throw new Http(405, "Use POST.");
      const b = typeof req.body === "object" && req.body ? req.body : {};
      switch (route) {
        case "/open": return void res.json(await routeOpen(b, now));
        case "/request": return void res.json(await routeRequest(b, now));
        case "/media": return void (await routeMedia(b, now, res));
        case "/intro": return void res.json(await routeIntro(req, b, now));
        case "/test": return void res.json(await routeTest(req, now));
        default: throw new Http(404, "Not found.");
      }
    } catch (e) {
      if (e instanceof Http) return void res.status(e.code).json({ error: e.message });
      logger.error("api error", { route, err: e.message });
      res.status(500).json({ error: "Something went wrong. Please try again in a minute." });
    }
  });
