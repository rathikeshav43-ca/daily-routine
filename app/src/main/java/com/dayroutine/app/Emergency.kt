package com.dayroutine.app

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Emergency vault — what lives on the phone and what gets sealed into the vault file.
 * Codes and the vault key never leave the phone in readable form; EmergencyCloud uploads only sealed bytes,
 * contact emails and verifiers. No Firebase classes here, so the logic tests can use it.
 */
object Emergency {
    const val DAYS_DEFAULT = 90
    val DAY_CHOICES = listOf(30, 60, 90, 180)
    const val MAX_MEDIA_BYTES = 300L * 1024 * 1024
    val version = mutableIntStateOf(0)

    private fun p(c: Context) = c.getSharedPreferences("emergency", Context.MODE_PRIVATE)
    private fun bump() { version.intValue++ }

    // ------------------------------------------------------------------ the vault key (made once per phone)
    fun vaultKey(c: Context): ByteArray {
        val s = p(c).getString("key", null)
        if (s != null) return VCrypto.unb64(s)
        val k = VCrypto.newKey()
        p(c).edit().putString("key", VCrypto.b64(k)).apply()
        return k
    }
    fun hasKey(c: Context) = p(c).contains("key")

    // ------------------------------------------------------------------ settings and texts
    fun message(c: Context) = p(c).getString("message", "")!!
    fun info(c: Context) = p(c).getString("info", "")!!
    fun setText(c: Context, k: String, v: String) { p(c).edit().putString(k, v).putBoolean("dirty", true).apply(); bump() }
    fun flag(c: Context, k: String, def: Boolean) = p(c).getBoolean(k, def)
    fun setFlag(c: Context, k: String, v: Boolean) { p(c).edit().putBoolean(k, v).putBoolean("dirty", true).apply(); bump() }
    fun includeMoney(c: Context) = flag(c, "incMoney", true)
    fun includeBackup(c: Context) = flag(c, "incBackup", true)
    fun includeJournal(c: Context) = flag(c, "incJournal", false)
    fun days(c: Context) = p(c).getInt("days", DAYS_DEFAULT)
    fun setDays(c: Context, d: Int) { p(c).edit().putInt("days", d).putBoolean("dirty", true).apply(); bump() }
    fun dirty(c: Context) = p(c).getBoolean("dirty", true)
    fun markClean(c: Context, at: Long) { p(c).edit().putBoolean("dirty", false).putLong("uploaded", at).apply(); bump() }
    fun uploadedAt(c: Context) = p(c).getLong("uploaded", 0L)
    fun stamp(c: Context, k: String) = p(c).getLong(k, 0L)
    fun setStamp(c: Context, k: String, v: Long = System.currentTimeMillis()) { p(c).edit().putLong(k, v).apply() }

    // ------------------------------------------------------------------ contacts (codes are kept so you can re-share a card)
    fun contacts(c: Context): List<JSONObject> = arr(c, "contacts")
    fun contact(c: Context, id: String) = contacts(c).firstOrNull { it.str("id") == id }
    fun putContact(c: Context, o: JSONObject) {
        val l = contacts(c).filter { it.str("id") != o.str("id") } + o
        p(c).edit().putString("contacts", JSONArray(l).toString()).putBoolean("dirty", true).apply(); bump()
    }
    fun removeContact(c: Context, id: String) {
        p(c).edit().putString("contacts", JSONArray(contacts(c).filter { it.str("id") != id }).toString()).putBoolean("dirty", true).apply(); bump()
    }
    fun newContact(name: String, email: String, phone: String) = JSONObject().put("id", "c" + uid() + uid().take(4)).put("name", name.trim())
        .put("email", email.trim().lowercase()).put("phone", phone.trim()).put("code", VCrypto.newCode()).put("added", System.currentTimeMillis())

    // ------------------------------------------------------------------ memories (files are sealed and uploaded as they're added)
    fun memories(c: Context): List<JSONObject> = arr(c, "memories")
    fun putMemory(c: Context, o: JSONObject) {
        val l = memories(c).filter { it.str("id") != o.str("id") } + o
        p(c).edit().putString("memories", JSONArray(l).toString()).putBoolean("dirty", true).apply(); bump()
    }
    fun removeMemory(c: Context, id: String) {
        p(c).edit().putString("memories", JSONArray(memories(c).filter { it.str("id") != id }).toString()).putBoolean("dirty", true).apply(); bump()
    }
    fun mediaBytes(c: Context) = memories(c).sumOf { it.optLong("size", 0L) }

    private fun arr(c: Context, k: String): List<JSONObject> =
        try { JSONArray(p(c).getString(k, "[]")).objs() } catch (e: Exception) { emptyList() }

    // ------------------------------------------------------------------ moving to a new phone (via the Data folder backup)
    /** Goes into the local backup only (never into the vault file), so a restored phone keeps the same key and access cards. */
    fun exportLocal(c: Context): JSONObject? {
        if (!hasKey(c)) return null
        val pr = p(c)
        return JSONObject().put("key", pr.getString("key", "")).put("contacts", JSONArray(contacts(c))).put("memories", JSONArray(memories(c)))
            .put("message", message(c)).put("info", info(c)).put("days", days(c))
            .put("incMoney", includeMoney(c)).put("incBackup", includeBackup(c)).put("incJournal", includeJournal(c))
    }
    /** Restores the vault set-up unless this phone already has its own. */
    fun importLocal(c: Context, o: JSONObject) {
        if (o.str("key").isEmpty() || contacts(c).isNotEmpty()) return
        p(c).edit().putString("key", o.str("key")).putString("contacts", (o.optJSONArray("contacts") ?: JSONArray()).toString())
            .putString("memories", (o.optJSONArray("memories") ?: JSONArray()).toString())
            .putString("message", o.str("message")).putString("info", o.str("info")).putInt("days", o.optInt("days", DAYS_DEFAULT))
            .putBoolean("incMoney", o.optBoolean("incMoney", true)).putBoolean("incBackup", o.optBoolean("incBackup", true))
            .putBoolean("incJournal", o.optBoolean("incJournal", false)).putBoolean("dirty", true).apply()
        bump()
    }

    // ------------------------------------------------------------------ the sealed vault file
    /** Everything a contact sees after release. Plain JSON here; it's gzipped and sealed before upload. */
    fun buildVault(c: Context, ownerName: String): JSONObject {
        val o = JSONObject().put("v", 1).put("made", System.currentTimeMillis())
            .put("owner", JSONObject().put("name", ownerName))
            .put("message", message(c)).put("info", info(c))
            .put("contacts", JSONArray(contacts(c).map { JSONObject().put("name", it.str("name")).put("email", it.str("email")).put("phone", it.str("phone")) }))
            .put("memories", JSONArray(memories(c).filter { it.optBoolean("uploaded") }.map {
                JSONObject().put("id", it.str("id")).put("name", it.str("name")).put("type", it.str("type")).put("size", it.optLong("size")).put("caption", it.str("caption"))
            }))
        if (includeMoney(c)) { M.ready(c); o.put("money", moneySummary(ownerName)) }
        if (includeBackup(c)) {
            val b = try { Vault.snapshot(c) } catch (e: Exception) { null }
            if (b != null) {
                if (!includeJournal(c)) b.put("journal", JSONObject.NULL)
                if (!includeMoney(c)) b.put("money", JSONObject.NULL)
                b.remove("emergency") // the key and everyone's codes never go into the vault itself
                o.put("backup", b).put("backupNote", listOfNotNull("routine", "workouts", "habits",
                    if (includeMoney(c)) "money" else null, if (includeJournal(c)) "journal" else null).joinToString(", "))
            }
        }
        return o
    }

    /** Accounts, investments, property, loans and money with people — values worked out now, so the page needs no maths. */
    fun moneySummary(ownerName: String, today: LocalDate = LocalDate.now()): JSONObject {
        val w = MCalc.worth()
        val acc = M.accounts().map { a ->
            JSONObject().put("name", a.str("name")).put("type", (ACCT_TYPES[a.str("type")] ?: a.str("type")).dropWhile { !it.isLetter() })
                .put("last4", a.str("last4")).put("balance", Math.round(MCalc.balance(a, today)).toDouble()).put("nominee", a.str("nominee"))
        }
        val hold = M.list("holdings").map { h -> val x = MCalc.holding(h)
            JSONObject().put("name", h.str("name")).put("cls", ASSET_CLASSES[h.str("cls", "equity")] ?: "").put("units", x.units).put("value", Math.round(x.value).toDouble())
        }.filter { it.optDouble("value") > 0 || it.optDouble("units") > 0 }
        val assets = M.list("assets").map { a ->
            val details = listOf(a.str("notes"), a.str("maturity").takeIf { it.isNotEmpty() }?.let { "matures $it" }.orEmpty()).filter { it.isNotEmpty() }.joinToString(" · ")
            JSONObject().put("name", a.str("name")).put("kind", (ASSET_KINDS[a.str("kind")] ?: a.str("kind")).dropWhile { !it.isLetter() })
                .put("value", Math.round(MCalc.assetValue(a, today)).toDouble()).put("details", details).put("nominee", a.str("nominee"))
        }
        val loans = M.list("loans").map { l -> val s = MCalc.loan(l, today)
            JSONObject().put("name", l.str("name").ifEmpty { (LOAN_KINDS[l.str("kind")] ?: "Loan").dropWhile { !it.isLetter() } })
                .put("lender", l.str("lender")).put("outstanding", Math.round(s.outstanding).toDouble()).put("emi", Math.round(s.emi).toDouble())
        }.filter { it.optDouble("outstanding") > 0.5 }
        val people = M.people().map { pp -> JSONObject().put("name", pp.str("name")).put("balance", Math.round(MCalc.personBalance(pp.str("id"))).toDouble()) }
            .filter { Math.abs(it.optDouble("balance")) > 0.5 }
        return JSONObject().put("asOf", System.currentTimeMillis()).put("ownerShort", ownerName.ifEmpty { "them" })
            .put("netWorth", Math.round(w.net).toDouble()).put("assets", Math.round(w.totalAssets).toDouble()).put("liabilities", Math.round(w.totalLiab).toDouble())
            .put("accounts", JSONArray(acc)).put("holdings", JSONArray(hold)).put("assets", JSONArray(assets)).put("loans", JSONArray(loans)).put("people", JSONArray(people))
    }

    fun seal(c: Context, vault: JSONObject): ByteArray = VCrypto.seal(vaultKey(c), VCrypto.gzip(vault.toString().toByteArray()))

    /** What a contact needs: the link, their code, and what to do. Meant to be printed or handed over in person. */
    fun cardText(owner: String, link: String, contact: JSONObject): String =
        "Emergency vault — ${owner.ifEmpty { "Life Manager" }}\n\n" +
            "${contact.str("name")}, you're one of my emergency contacts. If something happens to me, or I stop using my app for a long time, " +
            "this opens a message and important information I've left for you.\n\n" +
            "Link: $link\nYour email: ${contact.str("email")}\nYour access code: ${VCrypto.pretty(contact.str("code"))}\n\n" +
            "Keep this safe and private. Nothing opens before then, and if you ask early I'm told and can decline."

    /** Sealed key for one contact: what goes to the server, keyed by the vault id (the owner's account id). */
    fun contactDoc(c: Context, vaultId: String, contact: JSONObject): JSONObject {
        val salt = VCrypto.salt(vaultId, contact.str("email"))
        val k = VCrypto.derive(contact.str("code"), salt)
        return JSONObject().put("name", contact.str("name")).put("email", contact.str("email"))
            .put("verifier", k.verifier).put("salt", VCrypto.b64(salt)).put("iter", VCrypto.ITER)
            .put("wrapped", VCrypto.b64(VCrypto.seal(k.wrap, vaultKey(c)))).put("added", contact.optLong("added"))
    }
}
