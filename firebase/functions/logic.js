// Pure rules and texts for the emergency vault, kept free of Firebase so they can be unit-tested.
"use strict";
const crypto = require("crypto");

const DAY = 86400000;
const WARN_FIRST = 14;   // first warning this many days before release (day 76 of 90)
const WARN_LAST = 4;     // last warning (day 86 of 90)
const DENY_DAYS = 7;     // an early request opens the vault after this many days unless the owner denies it
const MAX_FAILS_A_DAY = 20;
const REQUEST_GAP_DAYS = 3;

/** What the daily run should do for one vault: release, warn (level 1/2), reset old warnings, or nothing. */
function plan(v, now) {
  if (!v || v.state === "released" || !v.lastSeen) return { action: null };
  const days = clampDays(v.days);
  const seen = typeof v.lastSeen === "number" ? v.lastSeen : v.lastSeen.toMillis();
  const idle = (now - seen) / DAY;
  const warned = v.warned || 0;
  if (idle >= days) return { action: "release" };
  const left = Math.max(1, Math.ceil(days - idle));
  if (idle >= days - WARN_LAST && warned < 2) return { action: "warn", level: 2, left };
  if (idle >= days - WARN_FIRST && warned < 1) return { action: "warn", level: 1, left };
  if (idle < days - WARN_FIRST && warned > 0) return { action: "reset" };
  return { action: null };
}

function clampDays(d) {
  const n = Number.isInteger(d) ? d : 90;
  return Math.min(365, Math.max(30, n));
}

/** The browser sends authKey (derived from the access code); we keep only SHA-256(authKey). */
function verify(authB64, verifierHex) {
  if (typeof authB64 !== "string" || typeof verifierHex !== "string" || !/^[0-9a-f]{64}$/.test(verifierHex)) return false;
  let key;
  try { key = Buffer.from(authB64, "base64"); } catch (e) { return false; }
  if (key.length !== 32) return false;
  const got = crypto.createHash("sha256").update(key).digest();
  return crypto.timingSafeEqual(got, Buffer.from(verifierHex, "hex"));
}

function normEmail(e) { return String(e || "").trim().toLowerCase(); }
function validVaultId(v) { return typeof v === "string" && /^[A-Za-z0-9]{10,64}$/.test(v); }
function validMediaId(id) { return typeof id === "string" && /^[A-Za-z0-9_-]{4,64}$/.test(id); }

/** India date (YYYY-MM-DD) used for the daily limit on wrong codes. */
function dayKey(now) { return new Date(now + 5.5 * 3600000).toISOString().slice(0, 10); }
function rateOk(fails, now) { return !fails || fails.day !== dayKey(now) || (fails.n || 0) < MAX_FAILS_A_DAY; }
function bump(fails, now) {
  const day = dayKey(now);
  return { day, n: fails && fails.day === day ? (fails.n || 0) + 1 : 1 };
}

function niceDate(ms) {
  return new Date(ms).toLocaleDateString("en-IN", { weekday: "short", day: "numeric", month: "long", year: "numeric", timeZone: "Asia/Kolkata" });
}

// ------------------------------------------------------------------ emails (plain text: they arrive everywhere)
const sign = "\n\n— Life Manager emergency vault\nThis is an automatic message.";

function warnMail(owner, left, level) {
  return {
    subject: level >= 2 ? `Your emergency vault opens in ${left} day${left === 1 ? "" : "s"}` : "Please open Life Manager",
    text: `Hi ${owner || "there"},\n\nYou haven't opened Life Manager for a while. If you don't open it in the next ${left} day${left === 1 ? "" : "s"}, ` +
      `your emergency vault will be released to the emergency contacts you chose.\n\nTo stop this, just open the app on your phone — that's all.` + sign,
  };
}

function releaseMail(owner, contactName, link, reason) {
  const why = reason === "request"
    ? `An early request for the vault was made and wasn't declined within ${DENY_DAYS} days.`
    : `${owner} hasn't opened the app for a long time, so the vault has opened automatically.`;
  return {
    subject: `${owner}'s emergency vault is now open to you`,
    text: `Dear ${contactName || "friend"},\n\n${owner} chose you as an emergency contact in their Life Manager app. ${why}\n\n` +
      `Open it here:\n${link}\n\nYou'll need the email address this message came to and the access code ${owner} gave you ` +
      `(12 letters and numbers, like ABCD-EFGH-JKLM). The contents are encrypted; only that code can open them.\n\n` +
      `If this arrived by mistake, please ignore it.` + sign,
  };
}

function releasedOwnerMail(owner, by) {
  return {
    subject: "Your emergency vault was released",
    text: `Hi ${owner || "there"},\n\nYour emergency vault was released to your contacts (${by === "inactivity" ? "the app wasn't opened in time" : "an early request wasn't declined"}).\n\n` +
      `If you're reading this and all is well, open Life Manager › Emergency vault and tap "Lock it again".` + sign,
  };
}

function requestOwnerMail(owner, contactName, untilMs) {
  return {
    subject: `${contactName} asked to open your emergency vault`,
    text: `Hi ${owner || "there"},\n\n${contactName} has asked to open your emergency vault early.\n\n` +
      `If that's wrong, open Life Manager › Emergency vault and tap "Deny" before ${niceDate(untilMs)}.\n` +
      `If nobody denies it, the vault opens to your contacts on ${niceDate(untilMs)}.` + sign,
  };
}

function requestContactMail(owner, contactName, untilMs) {
  return {
    subject: `Your request for ${owner}'s emergency vault`,
    text: `Dear ${contactName || "friend"},\n\nWe've received your request to open ${owner}'s emergency vault. ` +
      `${owner} has until ${niceDate(untilMs)} to decline it. If nothing happens by then, you'll get an email with the link to open it.` + sign,
  };
}

function deniedMail(owner, contactName) {
  return {
    subject: `Your request for ${owner}'s emergency vault was declined`,
    text: `Dear ${contactName || "friend"},\n\n${owner} declined the request to open their emergency vault, so it stays locked.` + sign,
  };
}

function introMail(owner, contactName, link) {
  return {
    subject: `${owner} chose you as an emergency contact`,
    text: `Dear ${contactName || "friend"},\n\n${owner} has chosen you as an emergency contact in their Life Manager app.\n\n` +
      `There's nothing to do now. If ${owner} stops using the app for a long time, you'll get an email and will be able to open a message ` +
      `and important information they left for you. Please keep the access card ${owner} gave you somewhere safe.\n\n` +
      `The vault's page, for later: ${link}` + sign,
  };
}

function testMail(owner) {
  return { subject: "Your emergency vault can send email", text: `Hi ${owner || "there"},\n\nThis test shows your vault's emails work. Nothing else to do.` + sign };
}

module.exports = {
  DAY, DENY_DAYS, REQUEST_GAP_DAYS, WARN_FIRST, WARN_LAST, MAX_FAILS_A_DAY,
  plan, clampDays, verify, normEmail, validVaultId, validMediaId, dayKey, rateOk, bump, niceDate,
  warnMail, releaseMail, releasedOwnerMail, requestOwnerMail, requestContactMail, deniedMail, introMail, testMail,
};
