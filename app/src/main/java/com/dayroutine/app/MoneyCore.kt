package com.dayroutine.app

import android.content.Context
import android.net.Uri
import android.util.Xml
import androidx.compose.runtime.mutableIntStateOf
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.pow

// ================================================================ formatting (Indian style: ₹1,23,456)
fun inr(v: Double, decimals: Boolean = false): String {
    val neg = v < 0; val a = abs(v)
    val whole = if (decimals) Math.floor(a).toLong() else Math.round(a)
    val s = whole.toString()
    val grouped = if (s.length <= 3) s else {
        val last3 = s.takeLast(3); var rest = s.dropLast(3); val parts = mutableListOf<String>()
        while (rest.length > 2) { parts.add(0, rest.takeLast(2)); rest = rest.dropLast(2) }
        if (rest.isNotEmpty()) parts.add(0, rest)
        parts.joinToString(",") + "," + last3
    }
    val dec = if (decimals) "." + String.format(Locale.US, "%02d", Math.round((a - Math.floor(a)) * 100).coerceAtMost(99)) else ""
    return (if (neg) "−₹" else "₹") + grouped + dec
}
fun inrShort(v: Double): String {
    val a = abs(v); val sign = if (v < 0) "−" else ""
    return sign + when {
        a >= 1e7 -> "₹" + trimNum(a / 1e7) + " Cr"
        a >= 1e5 -> "₹" + trimNum(a / 1e5) + " L"
        a >= 1e3 -> "₹" + trimNum(a / 1e3) + "k"
        else -> "₹" + Math.round(a)
    }
}
private fun trimNum(x: Double) = if (x >= 100) Math.round(x).toString() else String.format(Locale.US, "%.2f", x).trimEnd('0').trimEnd('.')

/** Amount typed by the user: allows commas and simple sums like 120+45-10. */
fun parseAmount(s: String): Double? {
    val t = s.replace(",", "").replace("₹", "").replace(" ", "")
    if (t.isEmpty()) return null
    return try {
        var total = 0.0; var num = ""; var sign = 1.0
        for (ch in t + "+") {
            when {
                ch.isDigit() || ch == '.' -> num += ch
                ch == '+' || ch == '-' -> { if (num.isNotEmpty()) total += sign * num.toDouble(); num = ""; sign = if (ch == '-') -1.0 else 1.0 }
                else -> return null
            }
        }
        total
    } catch (e: Exception) { null }
}

// ================================================================ static lists
data class MCat(val id: String, val name: String, val emoji: String, val kind: String, val group: String)

val MGROUPS = linkedMapOf("needs" to "Needs", "wants" to "Wants", "savings" to "Savings & investing", "learning" to "Learning",
    "parents" to "Parents & family", "health" to "Health", "travel" to "Travel", "charity" to "Charity & gifts")

val DEFAULT_CATS = listOf(
    MCat("groceries", "Groceries", "🛒", "expense", "needs"), MCat("rent", "Rent & housing", "🏠", "expense", "needs"),
    MCat("bills", "Bills & utilities", "💡", "expense", "needs"), MCat("transport", "Transport", "🚌", "expense", "needs"),
    MCat("fuel", "Fuel", "⛽", "expense", "needs"), MCat("emi", "EMI & loan payments", "🏦", "expense", "needs"),
    MCat("tax", "Taxes", "🧾", "expense", "needs"), MCat("insurance", "Insurance", "🛡️", "expense", "needs"),
    MCat("dining", "Eating out & delivery", "🍽️", "expense", "wants"), MCat("shopping", "Shopping", "🛍️", "expense", "wants"),
    MCat("fun", "Entertainment", "🎬", "expense", "wants"), MCat("subs", "Subscriptions", "📱", "expense", "wants"),
    MCat("care", "Personal care", "💇", "expense", "wants"), MCat("invest", "Investments & SIPs", "📈", "expense", "savings"),
    MCat("learning", "Courses & books", "📚", "expense", "learning"), MCat("family", "Parents & family", "👪", "expense", "parents"),
    MCat("health", "Health & medicines", "💊", "expense", "health"), MCat("fitness", "Gym & fitness", "🏋️", "expense", "health"),
    MCat("travel", "Travel", "✈️", "expense", "travel"), MCat("gifts", "Gifts & charity", "🎁", "expense", "charity"),
    MCat("other", "Other expense", "🧩", "expense", "wants"),
    MCat("salary", "Salary", "💼", "income", "active"), MCat("business", "Business / practice", "🧑‍💼", "income", "active"),
    MCat("dividend", "Dividends", "📈", "income", "passive"), MCat("interest", "Interest", "🏦", "income", "passive"),
    MCat("rentin", "Rent received", "🏠", "income", "passive"), MCat("creative", "Royalty / creative", "✍️", "income", "creative"),
    MCat("refund", "Refunds & cashback", "↩️", "income", "other"), MCat("giftin", "Gifts received", "🎁", "income", "other"),
    MCat("otherin", "Other income", "🧩", "income", "other"),
)

val ACCT_TYPES = linkedMapOf("bank" to "🏦 Bank", "cash" to "💵 Cash", "wallet" to "👛 Wallet / UPI", "card" to "💳 Credit card")
val TXN_TYPES = linkedMapOf("expense" to "Expense", "income" to "Income", "transfer" to "Transfer", "lent" to "Lent",
    "gotback" to "Got back", "borrowed" to "Borrowed", "repaid" to "Paid back")
val ASSET_KINDS = linkedMapOf("property" to "🏠 Property", "vehicle" to "🚗 Vehicle", "gold" to "🪙 Gold (physical)", "fd" to "🏦 Fixed deposit",
    "ppf" to "🛡️ PPF", "epf" to "🏢 EPF / PF", "nps" to "👴 NPS", "bond" to "📜 Bond", "insurance" to "☂️ Insurance (cash value)", "other" to "🧩 Other")
val LOAN_KINDS = linkedMapOf("home" to "🏠 Home loan", "car" to "🚗 Vehicle loan", "personal" to "💳 Personal loan", "education" to "🎓 Education loan",
    "gold" to "🪙 Gold loan", "card" to "💳 Credit card dues", "other" to "🧩 Other liability")
val ASSET_CLASSES = linkedMapOf("equity" to "Equity", "debt" to "Debt", "gold" to "Gold", "realestate" to "Real estate", "cash" to "Cash")
val SECTORS = listOf("Banking", "IT", "Infrastructure", "Capital Goods", "Railways", "Defence", "Consumer", "Power", "Manufacturing", "Healthcare", "Energy", "Auto", "Metals", "Telecom", "Other")

// ================================================================ storage
object M {
    val version = mutableIntStateOf(0)
    private lateinit var file: File
    var d: JSONObject = JSONObject(); private set

    fun load(c: Context) {
        file = File(c.filesDir, "finance.json")
        d = try { if (file.exists()) JSONObject(file.readText()) else JSONObject() } catch (e: Exception) { JSONObject() }
        listOf("accounts", "txns", "loans", "assets", "people", "holdings", "rules", "goals").forEach { if (d.optJSONArray(it) == null) d.put(it, JSONArray()) }
        listOf("budgets", "targets", "snapshots", "settings", "catEdits").forEach { if (d.optJSONObject(it) == null) d.put(it, JSONObject()) }
        version.intValue++
    }
    fun ready(c: Context) { if (!this::file.isInitialized) load(c) }
    fun persist() { persistQuiet(); version.intValue++ }
    fun persistQuiet() { try { file.writeText(d.toString()) } catch (e: Exception) { } }
    fun replaceAll(o: JSONObject) { d = o; persist(); load(Repo.app) }

    fun arr(k: String): JSONArray = d.optJSONArray(k) ?: JSONArray().also { d.put(k, it) }
    fun obj(k: String): JSONObject = d.optJSONObject(k) ?: JSONObject().also { d.put(k, it) }
    fun list(k: String) = arr(k).objs()
    fun put(k: String, o: JSONObject) {
        val a = list(k).toMutableList(); val i = a.indexOfFirst { it.str("id") == o.str("id") }
        if (i >= 0) a[i] = o else a += o
        d.put(k, JSONArray(a)); persist()
    }
    fun remove(k: String, id: String) { d.put(k, JSONArray(list(k).filter { it.str("id") != id })); persist() }
    fun newId(p: String) = p + System.currentTimeMillis().toString(36) + uid().take(3)

    fun accounts(all: Boolean = false) = list("accounts").filter { all || !it.optBoolean("archived") }
    fun account(id: String) = list("accounts").firstOrNull { it.str("id") == id }
    fun txns() = list("txns")
    fun people() = list("people")
    fun person(id: String) = people().firstOrNull { it.str("id") == id }

    fun cats(): List<MCat> {
        val custom = list("customCats").map { MCat(it.str("id"), it.str("name"), it.str("emoji", "🧩"), it.str("kind", "expense"), it.str("group", "wants")) }
        val edits = obj("catEdits")
        return (DEFAULT_CATS + custom).map { c -> edits.optString(c.id).takeIf { it.isNotEmpty() && c.kind == "expense" }?.let { c.copy(group = it) } ?: c }
    }
    fun cat(id: String) = cats().firstOrNull { it.id == id } ?: DEFAULT_CATS.last { it.kind == "expense" }
    var lockOn: Boolean
        get() = obj("settings").optBoolean("lock", false)
        set(v) { obj("settings").put("lock", v); persist() }
}

// ================================================================ calculations
object MCalc {
    /** Effect of a transaction on one account's balance. */
    fun effect(t: JSONObject, accId: String): Double {
        val a = t.optDouble("amount", 0.0)
        return when (t.str("type")) {
            "expense", "lent", "repaid" -> if (t.str("account") == accId) -a else 0.0
            "income", "gotback", "borrowed" -> if (t.str("account") == accId) a else 0.0
            "transfer" -> (if (t.str("account") == accId) -a else 0.0) + (if (t.str("to") == accId) a else 0.0)
            else -> 0.0
        }
    }
    fun balance(acc: JSONObject, upTo: LocalDate = LocalDate.now()): Double {
        val id = acc.str("id"); val ds = upTo.k(); val from = acc.str("openingDate")
        // the opening balance is the balance at the start of its date; only entries from that day on move it
        return acc.optDouble("opening", 0.0) + M.txns().filter { it.str("date") <= ds && it.str("date") >= from }.sumOf { effect(it, id) }
    }

    data class Month(val income: Double, val expense: Double, val byCat: Map<String, Double>, val byGroup: Map<String, Double>, val incomeByCat: Map<String, Double>) {
        val saved get() = income - expense
        val rate get() = if (income > 0) (saved / income * 100) else 0.0
    }
    fun month(ym: YearMonth): Month {
        val p = ym.toString()
        val ts = M.txns().filter { it.str("date").startsWith(p) }
        val ex = ts.filter { it.str("type") == "expense" }; val inc = ts.filter { it.str("type") == "income" }
        val byCat = ex.groupBy { it.str("cat") }.mapValues { (_, l) -> l.sumOf { it.optDouble("amount", 0.0) } }
        val byGroup = ex.groupBy { M.cat(it.str("cat")).group }.mapValues { (_, l) -> l.sumOf { it.optDouble("amount", 0.0) } }
        val incByCat = inc.groupBy { it.str("cat") }.mapValues { (_, l) -> l.sumOf { it.optDouble("amount", 0.0) } }
        return Month(inc.sumOf { it.optDouble("amount", 0.0) }, ex.sumOf { it.optDouble("amount", 0.0) }, byCat, byGroup, incByCat)
    }

    // ---- people (advances to friends & family): positive = they owe you
    fun personBalance(pid: String): Double = M.txns().filter { it.str("person") == pid }.sumOf {
        val a = it.optDouble("amount", 0.0)
        when (it.str("type")) { "lent" -> a; "gotback" -> -a; "borrowed" -> -a; "repaid" -> a; else -> 0.0 }
    }

    // ---- loans
    fun emiOf(p: Double, ratePct: Double, n: Int): Double {
        if (n <= 0) return 0.0
        val r = ratePct / 1200.0
        return if (r == 0.0) p / n else p * r * (1 + r).pow(n) / ((1 + r).pow(n) - 1)
    }
    data class LoanState(val outstanding: Double, val paidEmis: Int, val totalEmis: Int, val emi: Double, val interestPaid: Double, val nextDate: LocalDate?, val endDate: LocalDate?, val totalInterest: Double)

    /** Month-by-month amortisation with part-prepayments; a manual "outstanding on date X" resets the balance from then on. */
    fun loan(l: JSONObject, today: LocalDate = LocalDate.now()): LoanState {
        val payments = (l.optJSONArray("payments") ?: JSONArray()).objs()
        val n = l.optInt("tenure", 0)
        if (l.str("kind") == "card" || n <= 0) { // simple liability: amount owed minus repayments
            val o = l.optDouble("principal", 0.0) - payments.sumOf { it.optDouble("amount", 0.0) }
            return LoanState(maxOf(0.0, o), 0, 0, 0.0, 0.0, null, null, 0.0)
        }
        val p0 = l.optDouble("principal", 0.0); val rate = l.optDouble("rate", 0.0)
        val start = try { LocalDate.parse(l.str("start")) } catch (e: Exception) { today }
        val emi = l.optDouble("emi", 0.0).takeIf { it > 0 } ?: emiOf(p0, rate, n)
        val r = rate / 1200.0
        val ovAt = l.str("overrideAt").takeIf { it.isNotEmpty() }?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } }
        val ov = l.optDouble("override", -1.0)
        var bal = p0; var balToday = p0; var paid = 0; var intToDate = 0.0; var intTotal = 0.0
        var next: LocalDate? = null; var end: LocalDate? = null
        var prev = start; var d = start.plusMonths(1); var guard = 0
        while (bal > 0.5 && guard++ < 1200) {
            if (ovAt != null && ov >= 0 && ovAt.isAfter(prev) && !ovAt.isAfter(d)) bal = ov
            payments.filter { val pd = it.str("date"); pd > prev.k() && pd <= d.k() }.forEach { bal = maxOf(0.0, bal - it.optDouble("amount", 0.0)) }
            if (bal <= 0.5) { end = d; if (!d.isAfter(today)) balToday = 0.0; break }
            val i = bal * r; val pr = minOf(bal, emi - i)
            if (pr <= 0) break // EMI doesn't even cover the interest
            intTotal += i
            if (!d.isAfter(today)) { intToDate += i; paid++ } else if (next == null) next = d
            bal -= pr
            if (!d.isAfter(today)) balToday = bal
            if (bal <= 0.5) end = d
            prev = d; d = d.plusMonths(1)
        }
        return LoanState(maxOf(0.0, balToday), paid, n, emi, intToDate, if (balToday > 0.5) next else null, end, intTotal)
    }

    // ---- assets
    fun assetValue(a: JSONObject, today: LocalDate = LocalDate.now()): Double {
        return when (a.str("kind")) {
            "gold" -> a.optDouble("grams", 0.0).let { g -> if (g > 0 && goldPerGram() > 0) g * goldPerGram() else a.optDouble("value", 0.0) }
            "fd", "ppf", "epf", "bond", "nps" -> {
                val p = a.optDouble("principal", 0.0); val r = a.optDouble("rate", 0.0)
                val s = try { LocalDate.parse(a.str("start")) } catch (e: Exception) { null }
                if (p > 0 && r > 0 && s != null && a.optDouble("value", 0.0) <= 0) {
                    val mat = a.str("maturity").takeIf { it.isNotEmpty() }?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } }
                    val end = if (mat != null && mat.isBefore(today)) mat else today
                    val yrs = ChronoUnit.DAYS.between(s, end).coerceAtLeast(0) / 365.25
                    val n = if (a.str("kind") == "fd") 4.0 else 1.0
                    p * (1 + r / 100 / n).pow(n * yrs)
                } else a.optDouble("value", 0.0)
            }
            else -> a.optDouble("value", 0.0)
        }
    }
    fun assetClass(a: JSONObject) = when (a.str("kind")) { "property" -> "realestate"; "gold" -> "gold"; "fd", "ppf", "epf", "bond", "nps", "insurance" -> "debt"; else -> "other" }

    // ---- investments
    data class Hold(val units: Double, val invested: Double, val value: Double, val gain: Double, val xirr: Double?)
    fun holding(h: JSONObject): Hold {
        val lots = (h.optJSONArray("lots") ?: JSONArray()).objs().sortedBy { it.str("date") }
        var units = 0.0; var cost = 0.0
        for (l in lots) {
            val q = l.optDouble("qty", 0.0); val px = l.optDouble("price", 0.0)
            if (l.str("type") == "sell") { val avg = if (units > 0) cost / units else 0.0; units -= q; cost -= avg * q }
            else { units += q; cost += q * px }
        }
        val price = h.optDouble("price", 0.0).takeIf { it > 0 } ?: (if (units > 0) cost / units else 0.0)
        val value = maxOf(0.0, units) * price
        val flows = lots.map { l -> (try { LocalDate.parse(l.str("date")) } catch (e: Exception) { LocalDate.now() }) to
            (if (l.str("type") == "sell") 1.0 else -1.0) * l.optDouble("qty", 0.0) * l.optDouble("price", 0.0) } + (LocalDate.now() to value)
        return Hold(units, cost, value, value - cost, xirr(flows))
    }

    /** Annualised return for dated cash flows (negative = money in, positive = money out/value now). */
    fun xirr(flows: List<Pair<LocalDate, Double>>): Double? {
        if (flows.size < 2 || flows.none { it.second < 0 } || flows.none { it.second > 0 }) return null
        val t0 = flows.minOf { it.first }
        if (ChronoUnit.DAYS.between(t0, flows.maxOf { it.first }) < 30) return null
        fun npv(r: Double) = flows.sumOf { (d, v) -> v / (1 + r).pow(ChronoUnit.DAYS.between(t0, d) / 365.0) }
        var lo = -0.99; var hi = 10.0
        if (npv(lo) * npv(hi) > 0) return null
        repeat(200) { val mid = (lo + hi) / 2; if (npv(lo) * npv(mid) <= 0) hi = mid else lo = mid }
        return (lo + hi) / 2 * 100
    }

    fun goldPerGram(): Double = M.obj("settings").optDouble("goldPerGram", 0.0)

    // ---- net worth
    data class Worth(val cash: Double, val cardDues: Double, val assets: Double, val invest: Double, val receivable: Double, val payable: Double, val loans: Double) {
        val totalAssets get() = maxOf(0.0, cash) + assets + invest + receivable
        val totalLiab get() = cardDues + payable + loans + maxOf(0.0, -cash)
        val net get() = totalAssets - totalLiab
    }
    fun worth(): Worth {
        val accs = M.accounts()
        val bank = accs.filter { it.str("type") != "card" }.sumOf { balance(it) }
        val cards = accs.filter { it.str("type") == "card" }.sumOf { -balance(it) }.coerceAtLeast(0.0)
        val people = M.people().map { personBalance(it.str("id")) }
        return Worth(bank, cards, M.list("assets").sumOf { assetValue(it) }, M.list("holdings").sumOf { holding(it).value },
            people.filter { it > 0 }.sum(), -people.filter { it < 0 }.sum(), M.list("loans").sumOf { loan(it).outstanding })
    }
    /** Records this month's net worth. Writes quietly (no version bump) and only when it changed, so screens watching M.version don't loop. */
    fun snapshot() {
        val w = worth(); val k = YearMonth.now().toString()
        val n = JSONObject().put("assets", Math.round(w.totalAssets)).put("liab", Math.round(w.totalLiab)).put("net", Math.round(w.net))
        val old = M.obj("snapshots").optJSONObject(k)
        if (old != null && old.toString() == n.toString()) return
        M.obj("snapshots").put(k, n)
        M.persistQuiet()
    }

    fun allocation(): Map<String, Double> {
        val out = linkedMapOf<String, Double>(); ASSET_CLASSES.keys.forEach { out[it] = 0.0 }
        out["cash"] = M.accounts().filter { it.str("type") != "card" }.sumOf { balance(it) }.coerceAtLeast(0.0)
        M.list("holdings").forEach { h -> out[h.str("cls", "equity")] = (out[h.str("cls", "equity")] ?: 0.0) + holding(h).value }
        M.list("assets").forEach { a -> val c = assetClass(a); if (c in out) out[c] = (out[c] ?: 0.0) + assetValue(a) }
        return out
    }

    fun budgetUse(catId: String, ym: YearMonth = YearMonth.now()): Pair<Double, Double>? {
        val lim = M.obj("budgets").optDouble(catId, 0.0); if (lim <= 0) return null
        return month(ym).byCat[catId].orZero() to lim
    }
    private fun Double?.orZero() = this ?: 0.0
}

// ================================================================ financial goals
val GOAL_TYPES = linkedMapOf("networth" to "📈 Net worth", "save" to "🎯 Save up for", "emergency" to "🛟 Emergency fund", "debt" to "🏁 Debt-free")

object MGoals {
    data class G(val current: Double, val target: Double, val monthly: Double?, val monthsLeft: Int?, val note: String) {
        val pct get() = if (target > 0) (current / target * 100).coerceIn(0.0, 100.0) else 0.0
        val reached get() = target > 0 && current >= target
    }
    /** Average spending of the last 3 complete months (this month if there's no history yet). */
    fun avgExpense(): Double {
        val ms = (1..3).map { MCalc.month(YearMonth.now().minusMonths(it.toLong())).expense }.filter { it > 0 }
        return if (ms.isNotEmpty()) ms.average() else MCalc.month(YearMonth.now()).expense
    }
    fun linkedValue(links: List<String>): Double = links.sumOf { l ->
        val id = l.substringAfter(':')
        when (l.substringBefore(':')) {
            "a" -> M.account(id)?.let { MCalc.balance(it) } ?: 0.0
            "h" -> M.list("holdings").firstOrNull { it.str("id") == id }?.let { MCalc.holding(it).value } ?: 0.0
            "s" -> M.list("assets").firstOrNull { it.str("id") == id }?.let { MCalc.assetValue(it) } ?: 0.0
            else -> 0.0
        }
    }
    /** Monthly saving needed to grow `cur` into `tgt` in n months at an expected yearly return. */
    fun pmt(cur: Double, tgt: Double, n: Int, ratePct: Double): Double {
        if (n <= 0) return maxOf(0.0, tgt - cur)
        val i = ratePct / 1200.0
        if (i == 0.0) return maxOf(0.0, (tgt - cur) / n)
        val grow = (1 + i).pow(n)
        return maxOf(0.0, (tgt - cur * grow) * i / (grow - 1))
    }
    fun eval(g: JSONObject): G {
        val links = (g.optJSONArray("links") ?: JSONArray()).strs()
        val by = g.str("by").takeIf { it.isNotEmpty() }?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } }
        val months = by?.let { ChronoUnit.MONTHS.between(YearMonth.now(), YearMonth.from(it)).toInt().coerceAtLeast(0) }
        val rate = g.optDouble("ret", 0.0)
        return when (g.str("type")) {
            "networth" -> {
                val cur = MCalc.worth().net; val tgt = g.optDouble("target", 0.0)
                val snaps = M.obj("snapshots"); val past = snaps.optJSONObject(YearMonth.now().minusMonths(3).toString())?.optDouble("net")
                val pace = past?.let { (cur - it) / 3 }
                val need = months?.let { pmt(cur, tgt, it, rate) }
                val note = when {
                    cur >= tgt -> "Reached 🎉"
                    pace != null && need != null -> if (pace >= need) "On track: growing about ${inrShort(pace)} a month" else "Behind: growing about ${inrShort(pace)} a month"
                    else -> ""
                }
                G(cur, tgt, need, months, note)
            }
            "save" -> {
                val cur = if (links.isNotEmpty()) linkedValue(links) else g.optDouble("saved", 0.0)
                val tgt = g.optDouble("target", 0.0)
                G(cur, tgt, months?.let { pmt(cur, tgt, it, rate) }, months, if (cur >= tgt && tgt > 0) "Reached 🎉" else "")
            }
            "emergency" -> {
                val exp = avgExpense(); val tgt = exp * g.optDouble("months", 6.0)
                val cur = if (links.isNotEmpty()) linkedValue(links) else M.accounts().filter { it.str("type") in setOf("bank", "cash", "wallet") }.sumOf { MCalc.balance(it) }
                G(cur, tgt, months?.let { pmt(cur, tgt, it, 0.0) }, months,
                    if (exp <= 0) "Log a month of spending to size this fund" else "${num(g.optDouble("months", 6.0))} months × ${inrShort(exp)} average spending")
            }
            else -> { // debt-free
                val l = M.list("loans").firstOrNull { it.str("id") == g.str("loan") }
                if (l == null) G(0.0, 0.0, null, null, "Pick the loan") else {
                    val s = MCalc.loan(l); val p = l.optDouble("principal", 0.0)
                    val extra = if (by != null && s.endDate != null && s.endDate.isAfter(by) && months != null && months > 0) {
                        // extra each month on top of the EMI to finish by the target date
                        val i = l.optDouble("rate", 0.0) / 1200.0
                        val need = if (i == 0.0) s.outstanding / months else s.outstanding * i * (1 + i).pow(months) / ((1 + i).pow(months) - 1)
                        maxOf(0.0, need - s.emi)
                    } else null
                    G(p - s.outstanding, p, extra, months, if (s.outstanding <= 0.5) "Paid off 🎉" else s.endDate?.let { "At the current EMI it ends ${it.mon()} ${it.year}" } ?: "")
                }
            }
        }
    }
}

// ================================================================ live prices
object Prices {
    private fun get(url: String): String {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10000; readTimeout = 10000
            setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) LifeManager/11")
        }
        return c.inputStream.bufferedReader().use { it.readText() }
    }
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    data class Hit(val code: String, val name: String, val kind: String, val exch: String = "")

    fun searchMf(q: String): List<Hit> = try {
        JSONArray(get("https://api.mfapi.in/mf/search?q=" + enc(q))).objs().take(25).map { Hit(it.optLong("schemeCode").toString(), it.str("schemeName"), "mf") }
    } catch (e: Exception) { emptyList() }

    fun searchStock(q: String): List<Hit> = try {
        JSONObject(get("https://query2.finance.yahoo.com/v1/finance/search?quotesCount=15&newsCount=0&q=" + enc(q))).optJSONArray("quotes")!!.objs()
            .filter { it.str("symbol").endsWith(".NS") || it.str("symbol").endsWith(".BO") }
            .map { Hit(it.str("symbol"), it.str("longname").ifEmpty { it.str("shortname") }, "stock", it.str("exchDisp")) }
    } catch (e: Exception) { emptyList() }

    fun mfNav(code: String): Double? = try {
        val o = JSONObject(get("https://api.mfapi.in/mf/$code/latest"))
        o.optJSONArray("data")?.optJSONObject(0)?.optString("nav")?.toDoubleOrNull()
    } catch (e: Exception) { null }

    fun quote(symbol: String): Double? = try {
        JSONObject(get("https://query1.finance.yahoo.com/v8/finance/chart/" + enc(symbol) + "?range=1d&interval=1d"))
            .getJSONObject("chart").getJSONArray("result").getJSONObject(0).getJSONObject("meta").optDouble("regularMarketPrice").takeIf { !it.isNaN() && it > 0 }
    } catch (e: Exception) { null }

    /** International gold in ₹/gram (Indian shop prices are higher by duty + GST). */
    fun gold(): Double? {
        val usdOz = quote("GC=F") ?: return null; val fx = quote("USDINR=X") ?: return null
        return usdOz * fx / 31.1035
    }

    /** Blocking: refreshes every holding's price and the gold rate. Returns how many were updated. */
    fun refreshAll(): Int {
        var n = 0
        val hs = M.list("holdings")
        for (h in hs) {
            val p = if (h.str("kind") == "mf") mfNav(h.str("code")) else quote(h.str("code"))
            if (p != null) { h.put("price", p).put("priceAt", System.currentTimeMillis()); n++ }
        }
        M.d.put("holdings", JSONArray(hs))
        gold()?.let { g -> val prem = M.obj("settings").optDouble("goldPremium", 0.0); M.obj("settings").put("goldPerGram", g * (1 + prem / 100)).put("goldAt", System.currentTimeMillis()) }
        M.obj("settings").put("pricesAt", System.currentTimeMillis())
        return n
    }
}

// ================================================================ bank statement import (CSV / XLSX)
object StatementImport {
    data class Table(val rows: List<List<String>>)
    data class Map(val header: Int, val date: Int, val desc: Int, val debit: Int, val credit: Int, val amount: Int, val drcr: Int)
    data class Line(val date: LocalDate, val desc: String, val amount: Double, val income: Boolean, val key: String, var cat: String, var type: String, var skip: Boolean = false)

    /** null = unsupported (old .xls); empty table = nothing readable. */
    fun read(c: Context, uri: Uri): Table? {
        val bytes = c.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        return when {
            bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() -> xlsx(bytes)
            bytes.size > 8 && bytes[0] == 0xD0.toByte() && bytes[1] == 0xCF.toByte() -> null
            else -> csv(String(bytes, Charsets.UTF_8).removePrefix("\uFEFF"))
        }
    }

    fun csv(text: String): Table {
        val sep = listOf(',', ';', '\t', '|').maxByOrNull { s -> text.lineSequence().take(40).sumOf { l -> l.count { it == s } } } ?: ','
        val rows = mutableListOf<List<String>>(); var cur = mutableListOf<String>(); val f = StringBuilder(); var q = false; var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                q && ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> { f.append('"'); i++ }
                ch == '"' -> q = !q
                !q && ch == sep -> { cur.add(f.toString().trim()); f.clear() }
                !q && (ch == '\n' || ch == '\r') -> {
                    if (ch == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    cur.add(f.toString().trim()); f.clear(); if (cur.any { it.isNotEmpty() }) rows += cur; cur = mutableListOf()
                }
                else -> f.append(ch)
            }
            i++
        }
        cur.add(f.toString().trim()); if (cur.any { it.isNotEmpty() }) rows += cur
        return Table(rows)
    }

    private fun colIndex(ref: String): Int { var n = 0; for (ch in ref) { if (!ch.isLetter()) break; n = n * 26 + (ch.uppercaseChar() - 'A' + 1) }; return n - 1 }

    fun xlsx(bytes: ByteArray): Table? {
        val files = HashMap<String, ByteArray>()
        ZipInputStream(bytes.inputStream()).use { z -> var e = z.nextEntry; while (e != null) { if (e.name.endsWith(".xml")) files[e.name] = z.readBytes(); e = z.nextEntry } }
        val shared = mutableListOf<String>()
        files["xl/sharedStrings.xml"]?.let { b ->
            val p = Xml.newPullParser(); p.setInput(b.inputStream(), "UTF-8"); var sb: StringBuilder? = null; var inT = false
            while (p.next() != XmlPullParser.END_DOCUMENT) {
                when (p.eventType) {
                    XmlPullParser.START_TAG -> when (p.name) { "si" -> sb = StringBuilder(); "t" -> inT = true }
                    XmlPullParser.TEXT -> if (inT) sb?.append(p.text)
                    XmlPullParser.END_TAG -> when (p.name) { "si" -> { shared += sb?.toString() ?: ""; sb = null }; "t" -> inT = false }
                }
            }
        }
        val sheet = files["xl/worksheets/sheet1.xml"] ?: files.keys.filter { it.startsWith("xl/worksheets/sheet") }.minOrNull()?.let { files[it] } ?: return null
        val rows = mutableListOf<List<String>>()
        val p = Xml.newPullParser(); p.setInput(sheet.inputStream(), "UTF-8")
        var row: MutableList<String>? = null; var col = 0; var type = ""; var style = ""; var v = StringBuilder(); var inV = false
        while (p.next() != XmlPullParser.END_DOCUMENT) {
            when (p.eventType) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> row = mutableListOf()
                    "c" -> { col = colIndex(p.getAttributeValue(null, "r") ?: ""); type = p.getAttributeValue(null, "t") ?: ""; style = p.getAttributeValue(null, "s") ?: ""; v = StringBuilder() }
                    "v", "t" -> inV = true
                }
                XmlPullParser.TEXT -> if (inV) v.append(p.text)
                XmlPullParser.END_TAG -> when (p.name) {
                    "v", "t" -> inV = false
                    "c" -> row?.let { r ->
                        while (r.size < col) r.add("")
                        val raw = v.toString()
                        r.add(if (type == "s") shared.getOrElse(raw.toIntOrNull() ?: -1) { "" } else raw)
                    }
                    "row" -> { row?.let { r -> if (r.any { it.isNotBlank() }) rows += r.map { it.trim() } }; row = null }
                }
            }
        }
        return Table(rows)
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z]"), "")
    fun detect(t: Table): Map? {
        for ((i, r) in t.rows.withIndex().take(60)) {
            val h = r.map { norm(it) }
            fun find(vararg keys: String, not: List<String> = emptyList()) = h.indexOfFirst { c -> keys.any { c.contains(it) } && not.none { c.contains(it) } }
            val date = find("txndate", "transactiondate", "trandate", "postdate", "valuedate", "date")
            val desc = find("narration", "description", "particulars", "remarks", "details", "transactiondetails")
            val debit = find("withdrawal", "debit", "dramount", "paidout").let { if (it < 0) h.indexOfFirst { it == "dr" } else it }
            val credit = find("deposit", "credit", "cramount", "paidin").let { if (it < 0) h.indexOfFirst { it == "cr" } else it }
            val amount = find("amount", not = listOf("withdrawal", "deposit", "debit", "credit", "balance"))
            val drcr = h.indexOfFirst { it == "crdr" || it == "drcr" || it == "type" || it == "transactiontype" }
            if (date >= 0 && desc >= 0 && ((debit >= 0 && credit >= 0) || amount >= 0)) return Map(i, date, desc, debit, credit, amount, drcr)
        }
        return null
    }

    private val FMTS = listOf("dd/MM/yyyy", "dd/MM/yy", "dd-MM-yyyy", "dd-MM-yy", "dd-MMM-yyyy", "dd-MMM-yy", "dd MMM yyyy", "dd MMM yy",
        "yyyy-MM-dd", "dd.MM.yyyy", "d/M/yyyy", "d/M/yy", "MM/dd/yyyy", "d MMM yyyy", "dd/MMM/yyyy").map { DateTimeFormatter.ofPattern(it, Locale.ENGLISH) }
    fun date(s: String): LocalDate? {
        val raw = s.trim()
        raw.toDoubleOrNull()?.let { n -> if (n > 20000 && n < 80000) return LocalDate.of(1899, 12, 30).plusDays(n.toLong()) } // Excel date serial
        val fixCase = { x: String -> x.replace(Regex("[A-Za-z]+")) { m -> m.value.lowercase().replaceFirstChar { it.uppercase() } } }
        for (x in listOf(raw, raw.substringBefore(' '), raw.take(11).trim(), raw.take(10)).map(fixCase).distinct())
            for (f in FMTS) { try { return LocalDate.parse(x, f) } catch (e: Exception) { } }
        return null
    }
    fun money(s: String): Double? {
        val t = s.replace(",", "").replace("₹", "").replace("INR", "", true).replace("Rs.", "", true).replace(" ", "").trim()
        if (t.isEmpty() || t == "-") return null
        val neg = t.startsWith("(") && t.endsWith(")")
        val v = t.trim('(', ')').removeSuffix("Cr").removeSuffix("CR").removeSuffix("Dr").removeSuffix("DR").toDoubleOrNull() ?: return null
        return if (neg) -v else v
    }

    /** Who the money went to/came from, pulled out of UPI / NEFT narrations. */
    fun payee(desc: String): String {
        val parts = desc.split('/', '-', '*', ':').map { it.trim() }.filter { it.isNotEmpty() }
        val skip = setOf("upi", "neft", "imps", "rtgs", "pos", "ach", "nach", "ecs", "mb", "ib", "dr", "cr", "p2a", "p2m", "transfer", "payment", "to", "from", "by", "txn")
        return parts.firstOrNull { p -> p.any { it.isLetter() } && p.lowercase() !in skip && p.count { it.isLetter() } >= 3 && !p.contains('@') }?.take(40) ?: desc.take(40)
    }

    private val RULES = listOf(
        "swiggy|zomato|dominos|pizza|restaurant|cafe|eatsure|starbucks|mcdonald|kfc|burger" to "dining",
        "bigbasket|blinkit|zepto|grofers|dmart|grocery|jiomart|more retail|instamart|kirana" to "groceries",
        "uber|ola|rapido|metro|irctc|redbus|bus|cab|auto" to "transport",
        "petrol|fuel|hpcl|iocl|bpcl|indian oil|shell" to "fuel",
        "amazon|flipkart|myntra|ajio|nykaa|meesho|decathlon|croma|reliance digital" to "shopping",
        "netflix|spotify|hotstar|prime video|youtube premium|zee5|sonyliv|apple.com|google play" to "subs",
        "bookmyshow|pvr|inox|movie" to "fun",
        "electricity|bescom|msedcl|tata power|adani|water bill|gas|broadband|airtel|jio|vodafone|vi |bsnl|recharge|dth" to "bills",
        "rent|maintenance|society" to "rent",
        "pharmacy|apollo|medplus|1mg|pharmeasy|hospital|clinic|diagnostic|lab" to "health",
        "gym|cult|fitness" to "fitness",
        "lic|insurance|policybazaar|hdfc life|icici pru|max life|star health" to "insurance",
        "emi|loan|nach|ach d" to "emi",
        "zerodha|groww|upstox|kuvera|coin|mutual fund|sip|bse star|nse clearing|indmoney|angel" to "invest",
        "makemytrip|goibibo|cleartrip|indigo|air india|vistara|akasa|hotel|oyo|airbnb|booking.com" to "travel",
        "udemy|coursera|unacademy|byju|book|kindle|icai|exam fee" to "learning",
        "salon|parlour|urban company" to "care",
        "income tax|gst|tds|advance tax" to "tax",
    )
    private val INCOME_RULES = listOf("salary|sal cr|payroll" to "salary", "interest|int pd|int.pd|int cr" to "interest", "dividend|div " to "dividend",
        "refund|cashback|reversal" to "refund")

    fun guess(desc: String, income: Boolean): String {
        val d = desc.lowercase()
        M.list("rules").firstOrNull { r -> r.str("key").isNotEmpty() && d.contains(r.str("key")) && (r.str("kind") == if (income) "income" else "expense") }?.let { return it.str("cat") }
        val rules = if (income) INCOME_RULES else RULES
        rules.firstOrNull { (pat, _) -> Regex(pat).containsMatchIn(d) }?.let { return it.second }
        return if (income) "otherin" else "other"
    }

    /** Remember "this payee → this category" for future imports. */
    fun learn(desc: String, kind: String, cat: String) {
        val key = payee(desc).lowercase().take(24).trim(); if (key.length < 3) return
        val rules = M.list("rules").filter { it.str("key") != key || it.str("kind") != kind }
        M.d.put("rules", JSONArray(rules + JSONObject().put("key", key).put("kind", kind).put("cat", cat)))
    }

    fun sha(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }.take(16)

    fun lines(t: Table, m: Map, accId: String): List<Line> {
        val existing = M.txns().map { it.str("importKey") }.filter { it.isNotEmpty() }.toSet()
        val out = mutableListOf<Line>()
        val seen = HashMap<String, Int>()
        val hasCash = M.accounts().any { it.str("type") == "cash" }
        for (r in t.rows.drop(m.header + 1)) {
            val d = date(r.getOrElse(m.date) { "" }) ?: continue
            val desc = r.getOrElse(m.desc) { "" }.replace(Regex("\\s+"), " ").trim()
            var amt: Double; var inc: Boolean
            if (m.debit >= 0 && m.credit >= 0) {
                val dr = money(r.getOrElse(m.debit) { "" }) ?: 0.0; val cr = money(r.getOrElse(m.credit) { "" }) ?: 0.0
                if (dr == 0.0 && cr == 0.0) continue
                inc = cr > 0 && dr == 0.0; amt = if (inc) cr else abs(dr)
            } else {
                val a = money(r.getOrElse(m.amount) { "" }) ?: continue
                val flag = if (m.drcr >= 0) r.getOrElse(m.drcr) { "" }.lowercase() else ""
                inc = if (flag.isNotEmpty()) flag.startsWith("c") else a > 0
                amt = abs(a); if (amt == 0.0) continue
            }
            val base = "$accId|$d|${Math.round(amt * 100)}|${desc.lowercase()}"
            val n = (seen[base] ?: 0) + 1; seen[base] = n          // two identical rows on one day stay two rows
            val key = sha("$base#$n")
            val atm = !inc && Regex("atm|cash wd|cash wdl|cash withdrawal|nwd|awb").containsMatchIn(desc.lowercase())
            out += Line(d, desc, amt, inc, key, guess(desc, inc), if (atm && hasCash) "transfer" else if (inc) "income" else "expense", key in existing)
        }
        return out
    }

    fun commit(lines: List<Line>, accId: String): Int {
        val cash = M.accounts().firstOrNull { it.str("type") == "cash" }?.str("id")
        val add = lines.filter { !it.skip }.map { l ->
            JSONObject().put("id", M.newId("t")).put("date", l.date.k()).put("type", l.type).put("amount", l.amount).put("account", accId)
                .put("to", if (l.type == "transfer") cash ?: "" else "").put("cat", if (l.type == "transfer") "" else l.cat)
                .put("note", StatementImport.payee(l.desc)).put("desc", l.desc).put("importKey", l.key).put("source", "import")
        }
        M.d.put("txns", JSONArray(M.txns() + add)); M.persist()
        return add.size
    }
}
