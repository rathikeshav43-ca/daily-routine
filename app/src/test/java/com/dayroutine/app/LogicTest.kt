package com.dayroutine.app

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** Pure logic: money maths, statement parsing, calendar sync rules, recurrence, text helpers. */
class LogicTest {

    @Before fun resetMoney() {
        listOf("accounts", "txns", "loans", "assets", "people", "holdings", "rules", "goals").forEach { M.d.put(it, JSONArray()) }
        listOf("budgets", "targets", "snapshots", "settings", "catEdits").forEach { M.d.put(it, JSONObject()) }
    }

    // ---------------------------------------------------------------- formatting & input
    @Test fun indianGrouping() {
        assertEquals("₹0", inr(0.0))
        assertEquals("₹999", inr(999.0))
        assertEquals("₹1,000", inr(1000.0))
        assertEquals("₹1,23,456", inr(123456.0))
        assertEquals("₹12,34,567", inr(1234567.0))
        assertEquals("₹1,00,00,000", inr(1e7))
        assertEquals("−₹5,000", inr(-5000.0))
        assertEquals("₹1,234.50", inr(1234.5, true))
        assertEquals("₹1.5 L", inrShort(150000.0))
        assertEquals("₹2.35 Cr", inrShort(23500000.0))
        assertEquals("₹12k", inrShort(12000.0))
    }

    @Test fun amountInput() {
        assertEquals(1200.0, parseAmount("1,200")!!, 0.001)
        assertEquals(155.0, parseAmount("120+45-10")!!, 0.001)
        assertEquals(99.5, parseAmount("₹ 99.5")!!, 0.001)
        assertNull(parseAmount(""))
        assertNull(parseAmount("12a"))
    }

    @Test fun timeHelpers() {
        assertEquals(390, tm("06:30"))
        assertEquals("06:30", hhmm(390))
        assertEquals("00:15", hhmm(1455))
        assertEquals(90, dur("22:30", "00:00"))
        assertEquals("1h 30m", hm(90))
        assertEquals("45m", hm(45))
    }

    @Test fun categoryDetection() {
        assertEquals("routine", detect("Get ready"))     // used to be mistaken for "read" → Study
        assertEquals("study", detect("Reading"))
        assertEquals("health", detect("Gym"))
    }

    // ---------------------------------------------------------------- workout engine matches the original Rep Ledger JavaScript
    @Test fun rngMatchesJavaScript() {
        assertEquals(1335831723L, hashStr("hello"))
        assertEquals(2166136261L, hashStr(""))
        val r = Rng(hashStr("p123|1|0"))
        assertEquals(0.9123112517409027, r.next(), 1e-12)
        assertEquals(0.6405938633251935, r.next(), 1e-12)
        assertEquals(0.22390042687766254, r.next(), 1e-12)
        val r2 = Rng(42)
        assertEquals(0.6011037519201636, r2.next(), 1e-12)
    }

    // ---------------------------------------------------------------- loans
    private fun loan(prepay: Boolean = false) = JSONObject().put("kind", "home").put("principal", 1_000_000.0).put("rate", 9.0).put("tenure", 240)
        .put("start", "2025-01-10").put("payments", JSONArray().apply { if (prepay) put(JSONObject().put("date", "2025-07-01").put("amount", 100000.0)) })

    @Test fun emiFormula() { assertEquals(8997.26, MCalc.emiOf(1_000_000.0, 9.0, 240), 0.01) }

    @Test fun loanAfterOneYear() {
        val s = MCalc.loan(loan(), LocalDate.of(2026, 1, 10))
        assertEquals(12, s.paidEmis)
        assertEquals(981272.9, s.outstanding, 1.0)
        assertEquals(89240.01, s.interestPaid, 1.0)
        assertEquals(LocalDate.of(2026, 2, 10), s.nextDate)
    }

    @Test fun loanPrepaymentReducesBalance() {
        val s = MCalc.loan(loan(true), LocalDate.of(2026, 1, 10))
        assertEquals(875903.28, s.outstanding, 1.0)
        assertTrue("prepaying should end the loan earlier", s.endDate!!.isBefore(LocalDate.of(2045, 1, 10)))
    }

    @Test fun loanManualOutstandingOverride() {
        val l = loan().put("override", 500000.0).put("overrideAt", "2025-12-01")
        val s = MCalc.loan(l, LocalDate.of(2026, 1, 10))
        // ₹5,00,000 on 1 Dec, then the 10 Dec and 10 Jan EMIs come off it
        assertEquals(489466.13, s.outstanding, 1.0)
    }

    @Test fun simpleLiability() {
        val l = JSONObject().put("kind", "card").put("principal", 20000.0).put("payments", JSONArray().put(JSONObject().put("date", "2026-01-01").put("amount", 5000.0)))
        assertEquals(15000.0, MCalc.loan(l).outstanding, 0.01)
    }

    // ---------------------------------------------------------------- investments
    @Test fun xirrOneYear() {
        val x = MCalc.xirr(listOf(LocalDate.of(2024, 1, 1) to -10000.0, LocalDate.of(2025, 1, 1) to 11000.0))
        assertEquals(9.97, x!!, 0.05)
    }

    @Test fun xirrNeedsBothSignsAndTime() {
        assertNull(MCalc.xirr(listOf(LocalDate.of(2024, 1, 1) to -10000.0)))
        assertNull(MCalc.xirr(listOf(LocalDate.now().minusDays(5) to -100.0, LocalDate.now() to 101.0)))
    }

    @Test fun holdingAverageCostAfterSale() {
        val h = JSONObject().put("price", 150.0).put("lots", JSONArray()
            .put(JSONObject().put("type", "buy").put("date", "2025-01-01").put("qty", 10.0).put("price", 100.0))
            .put(JSONObject().put("type", "buy").put("date", "2025-02-01").put("qty", 10.0).put("price", 120.0))
            .put(JSONObject().put("type", "sell").put("date", "2025-03-01").put("qty", 5.0).put("price", 130.0)))
        val s = MCalc.holding(h)
        assertEquals(15.0, s.units, 1e-9)
        assertEquals(1650.0, s.invested, 0.01)      // average cost 110 × 15 left
        assertEquals(2250.0, s.value, 0.01)
    }

    @Test fun goalMonthlySaving() {
        assertEquals(1000.0, MGoals.pmt(0.0, 12000.0, 12, 0.0), 0.01)
        assertEquals(0.0, MGoals.pmt(20000.0, 12000.0, 12, 0.0), 0.01)
        val m = MGoals.pmt(0.0, 1_000_000.0, 120, 12.0)   // ₹10 L in 10 years at 12%
        assertEquals(4347.0, m, 5.0)
    }

    // ---------------------------------------------------------------- accounts, months, people
    @Test fun netWorthSnapshotDoesNotLoop() {
        M.arr("accounts").put(JSONObject().put("id", "a1").put("type", "bank").put("opening", 10000.0).put("openingDate", LocalDate.now().minusDays(3).k()))
        val v0 = M.version.intValue
        MCalc.snapshot(); MCalc.snapshot()
        assertEquals("a snapshot must not bump the version the Money screen watches", v0, M.version.intValue)
        assertEquals(10000L, M.obj("snapshots").getJSONObject(YearMonth.now().toString()).getLong("net"))
    }

    @Test fun balancesMonthsAndPeople() {
        val today = LocalDate.now()
        M.arr("accounts").put(JSONObject().put("id", "a1").put("type", "bank").put("opening", 10000.0).put("openingDate", today.minusDays(10).k()))
        M.arr("accounts").put(JSONObject().put("id", "c1").put("type", "cash").put("opening", 0.0).put("openingDate", today.minusDays(10).k()))
        fun t(type: String, amt: Double, extra: JSONObject.() -> Unit = {}) = M.arr("txns").put(JSONObject().put("id", uid()).put("type", type).put("amount", amt)
            .put("account", "a1").put("date", today.k()).apply(extra))
        t("expense", 500.0) { put("cat", "dining") }
        t("income", 2000.0) { put("cat", "salary") }
        t("transfer", 1000.0) { put("to", "c1") }
        t("lent", 300.0) { put("person", "p1") }
        t("gotback", 100.0) { put("person", "p1") }
        // an entry before the opening date must not change the balance
        M.arr("txns").put(JSONObject().put("id", uid()).put("type", "expense").put("amount", 9999.0).put("account", "a1").put("date", today.minusDays(45).k()))
        assertEquals(10000.0 - 500 + 2000 - 1000 - 300 + 100, MCalc.balance(M.account("a1")!!), 0.01)
        assertEquals(1000.0, MCalc.balance(M.account("c1")!!), 0.01)
        assertEquals(200.0, MCalc.personBalance("p1"), 0.01)
        val m = MCalc.month(YearMonth.now())
        assertEquals(2000.0, m.income, 0.01)
        assertEquals(500.0, m.expense, 0.01)
        assertEquals(500.0, m.byGroup["wants"]!!, 0.01)
    }

    // ---------------------------------------------------------------- bank statements
    private val hdfc = """
        HDFC BANK Ltd.,,,,,,
        Statement of account,,,,,,
        Date,Narration,Chq./Ref.No.,Value Dt,Withdrawal Amt.,Deposit Amt.,Closing Balance
        01/12/26,UPI-SWIGGY-SWIGGY8@ICICI-123456,0000123,01/12/26,"1,250.00",,"48,750.00"
        02/12/26,SALARY DEC 2026 ACME LTD,0000124,02/12/26,,"85,000.00","1,33,750.00"
        03/12/26,ATM CASH WDL MG ROAD,0000125,03/12/26,"5,000.00",,"1,28,750.00"
        03/12/26,UPI-ZOMATO-ZOMATO@HDFC,0000126,03/12/26,450.00,,"1,28,300.00"
        ,,,,,,
        STATEMENT SUMMARY,,,,,,
    """.trimIndent()

    @Test fun parsesHdfcCsv() {
        val t = StatementImport.csv(hdfc)
        val m = StatementImport.detect(t)!!
        assertEquals(2, m.header); assertEquals(0, m.date); assertEquals(1, m.desc); assertEquals(4, m.debit); assertEquals(5, m.credit)
        val lines = StatementImport.lines(t, m, "a1")
        assertEquals(4, lines.size)
        assertEquals(LocalDate.of(2026, 12, 1), lines[0].date)
        assertEquals(1250.0, lines[0].amount, 0.001); assertFalse(lines[0].income); assertEquals("dining", lines[0].cat)
        assertTrue(lines[1].income); assertEquals("salary", lines[1].cat); assertEquals(85000.0, lines[1].amount, 0.001)
        assertEquals("expense", lines[2].type)  // no cash account yet, so ATM stays an expense
        assertEquals("SWIGGY", StatementImport.payee(lines[0].desc))
    }

    @Test fun atmBecomesTransferWhenCashAccountExists() {
        M.arr("accounts").put(JSONObject().put("id", "c1").put("type", "cash"))
        val t = StatementImport.csv(hdfc)
        val lines = StatementImport.lines(t, StatementImport.detect(t)!!, "a1")
        assertEquals("transfer", lines[2].type)
    }

    @Test fun reimportSkipsExistingRows() {
        val t = StatementImport.csv(hdfc); val m = StatementImport.detect(t)!!
        val first = StatementImport.lines(t, m, "a1")
        M.arr("txns").put(JSONObject().put("id", "x").put("importKey", first[1].key))
        val again = StatementImport.lines(t, m, "a1")
        assertTrue(again[1].skip); assertFalse(again[0].skip)
    }

    @Test fun singleAmountColumnWithDrCr() {
        val csv = "Sl. No.,Transaction Date,Value Date,Description,Chq / Ref No.,Amount,Dr / Cr,Balance\n" +
            "1,05-Dec-2026,05-Dec-2026,NEFT CR ACME,R1,\"10,000.00\",CR,\"20,000.00\"\n" +
            "2,06 DEC 2026,06 DEC 2026,AMAZON PAY,R2,999.00,DR,\"19,001.00\""
        val t = StatementImport.csv(csv); val m = StatementImport.detect(t)!!
        val l = StatementImport.lines(t, m, "a1")
        assertEquals(2, l.size)
        assertTrue(l[0].income); assertEquals(10000.0, l[0].amount, 0.01)
        assertFalse(l[1].income); assertEquals(LocalDate.of(2026, 12, 6), l[1].date); assertEquals("shopping", l[1].cat)
    }

    @Test fun dateAndMoneyFormats() {
        assertEquals(LocalDate.of(2026, 12, 5), StatementImport.date("05/12/2026"))
        assertEquals(LocalDate.of(2026, 12, 5), StatementImport.date("05-DEC-2026"))
        assertEquals(LocalDate.of(2026, 12, 5), StatementImport.date("2026-12-05 00:00:00"))
        assertEquals(LocalDate.of(2026, 12, 5), StatementImport.date("46361"))        // Excel serial
        assertNull(StatementImport.date("Opening balance"))
        assertEquals(1234.5, StatementImport.money("1,234.50 Cr")!!, 0.001)
        assertEquals(-200.0, StatementImport.money("(200.00)")!!, 0.001)
        assertNull(StatementImport.money("-"))
    }

    @Test fun categoryRulesLearn() {
        StatementImport.learn("UPI-CHAIWALA RAJU-raju@ybl-998", "expense", "dining")
        assertEquals("dining", StatementImport.guess("UPI-CHAIWALA RAJU-raju@ybl-112", false))
    }

    // ---------------------------------------------------------------- phone calendar sync rules
    private fun item(key: String, title: String, date: String, type: String = CalSync.typeOf(title, null), repeat: String = "none") =
        CalSync.Item(key, 1L, "Personal", title, date, if (type in WISHABLE) null else "10:00", "", repeat, null, type, "", false)

    private fun state(vararg events: JSONObject) = JSONObject().put("settings", JSONObject()).put("events", JSONArray(events.toList()))

    @Test fun calendarTypes() {
        assertEquals("birthday", CalSync.typeOf("Rahul's Birthday", null))
        assertEquals("anniversary", CalSync.typeOf("Mom & Dad anniversary", null))
        assertEquals("meeting", CalSync.typeOf("Weekly sync with team", null))
        assertEquals("event", CalSync.typeOf("Dentist", null))
    }

    @Test fun syncAddsWithWishesOffAndRemindersSensible() {
        val st = state()
        val n = CalSync.merge(st, CalSync.Pull(emptyList(), listOf(
            item("e1", "Rahul's birthday", "1990-05-10", repeat = "yearly"),
            item("i5@1", "Weekly sync", LocalDate.now().plusDays(1).k())), true, LocalDate.now().minusDays(7).k()))
        assertEquals(2, n)
        val ev = st.getJSONArray("events").objs()
        val b = ev.first { it.str("phoneKey") == "e1" }
        assertFalse(b.getJSONObject("wish").getBoolean("on"))
        assertEquals("at", b.str("remind"))
        assertEquals("none", ev.first { it.str("phoneKey") == "i5@1" }.str("remind"))
    }

    @Test fun syncNeverOverwritesYourEdits() {
        val st = state()
        CalSync.merge(st, CalSync.Pull(emptyList(), listOf(item("e2", "Dentist", "2027-01-05")), true, "2026-01-01"))
        st.getJSONArray("events").getJSONObject(0).put("title", "Dentist (bring report)").put("edited", true)
        CalSync.merge(st, CalSync.Pull(emptyList(), listOf(item("e2", "Dentist – moved", "2027-01-06")), true, "2026-01-01"))
        val e = st.getJSONArray("events").getJSONObject(0)
        assertEquals("Dentist (bring report)", e.str("title")); assertEquals("2027-01-05", e.str("date"))
    }

    @Test fun syncFollowsPhoneUntilEdited() {
        val st = state()
        CalSync.merge(st, CalSync.Pull(emptyList(), listOf(item("e3", "Dentist", "2027-01-05")), true, "2026-01-01"))
        CalSync.merge(st, CalSync.Pull(emptyList(), listOf(item("e3", "Dentist", "2027-01-09")), true, "2026-01-01"))
        assertEquals("2027-01-09", st.getJSONArray("events").getJSONObject(0).str("date"))
    }

    @Test fun deletedOnPhoneRemovedUnlessCustomised() {
        val st = state()
        CalSync.merge(st, CalSync.Pull(emptyList(), listOf(item("e4", "Party", "2027-02-01"), item("e5", "Asha's birthday", "1995-03-03", repeat = "yearly")), true, "2026-01-01"))
        st.getJSONArray("events").objs().first { it.str("phoneKey") == "e5" }.getJSONObject("wish").put("on", true)
        CalSync.merge(st, CalSync.Pull(emptyList(), emptyList(), true, "2026-01-01"))
        val ev = st.getJSONArray("events").objs()
        assertEquals(1, ev.size)
        assertTrue(ev[0].optBoolean("phoneGone"))
    }

    @Test fun failedReadDeletesNothing() {
        val st = state()
        CalSync.merge(st, CalSync.Pull(emptyList(), listOf(item("e6", "Party", "2027-02-01")), true, "2026-01-01"))
        CalSync.merge(st, CalSync.Pull(emptyList(), emptyList(), false, "2026-01-01"))
        assertEquals(1, st.getJSONArray("events").length())
    }

    @Test fun removedInAppNeverComesBack() {
        val st = state(); st.getJSONObject("settings").put("phoneIgnored", JSONArray().put("e7"))
        CalSync.merge(st, CalSync.Pull(emptyList(), listOf(item("e7", "Spam event", "2027-02-01")), true, "2026-01-01"))
        assertEquals(0, st.getJSONArray("events").length())
    }

    @Test fun contactBirthdayIsNotDuplicated() {
        val contact = JSONObject().put("id", "c1").put("type", "birthday").put("title", "Rahul Sharma's birthday").put("date", "2000-05-10")
            .put("repeat", "yearly").put("source", "contacts").put("contact", JSONObject().put("name", "Rahul Sharma").put("phone", "999"))
        val st = state(contact)
        CalSync.merge(st, CalSync.Pull(emptyList(), listOf(item("e8", "Rahul's birthday", "1990-05-10", repeat = "yearly")), true, "2026-01-01"))
        assertEquals(1, st.getJSONArray("events").length())
    }

    // ---------------------------------------------------------------- recurrence
    @Test fun recurrenceRules() {
        val bday = JSONObject().put("date", "1992-02-29").put("repeat", "yearly")
        assertTrue(Scheduler.occurs(bday, LocalDate.of(2027, 2, 28)))     // leap-day birthdays show on 28 Feb
        assertTrue(Ev(bday).on(LocalDate.of(2027, 2, 28)))
        val monthly = JSONObject().put("date", "2026-01-31").put("repeat", "monthly")
        assertTrue(Ev(monthly).on(LocalDate.of(2026, 2, 28)))
        assertFalse(Ev(monthly).on(LocalDate.of(2025, 12, 31)))           // not before it starts
        val until = JSONObject().put("date", "2026-01-05").put("repeat", "weekly").put("until", "2026-01-31")
        assertTrue(Scheduler.occurs(until, LocalDate.of(2026, 1, 26)))
        assertFalse(Scheduler.occurs(until, LocalDate.of(2026, 2, 2)))
        assertFalse(Ev(until).on(LocalDate.of(2026, 2, 2)))
    }

    @Test fun wishText() {
        val e = JSONObject().put("date", "1996-06-01").put("repeat", "yearly").put("contact", JSONObject().put("name", "Priya Mehta"))
        assertEquals("Happy 30th, Priya!", renderWish("Happy {nth}, {name}!", e, LocalDate.of(2026, 6, 1)))
        e.put("noYear", true)
        assertEquals("Happy , Priya!", renderWish("Happy {nth}, {name}!", e, LocalDate.of(2026, 6, 1)))
        assertEquals("st", ordSuffix(21)); assertEquals("th", ordSuffix(11)); assertEquals("nd", ordSuffix(102))
    }

    // ---------------------------------------------------------------- journal formatting helpers
    @Test fun markdownHelpers() {
        assertEquals("Title\n• one\n☐ todo\n☑ done\nbold and italic", stripMd("## Title\n- one\n- [ ] todo\n- [x] done\n**bold** and _italic_"))
        assertEquals("- [x] buy milk\n- [ ] call", toggleCheck("- [ ] buy milk\n- [ ] call", 0))
        val w = wrapSel(TextFieldValue("hello world", TextRange(0, 5)), "**")
        assertEquals("**hello** world", w.text)
        val lp = linePrefix(TextFieldValue("a\nb", TextRange(0, 3)), "- ")
        assertEquals("- a\n- b", lp.text)
        assertEquals("a\nb", linePrefix(TextFieldValue(lp.text, TextRange(0, lp.text.length)), "- ").text) // second tap removes it
        val before = TextFieldValue("- milk", TextRange(6))
        val after = autoList(before, TextFieldValue("- milk\n", TextRange(7)))
        assertEquals("- milk\n- ", after.text)
        val ended = autoList(after, TextFieldValue("- milk\n- \n", TextRange(10)))
        assertEquals("- milk\n", ended.text)                                 // Enter on an empty bullet ends the list
    }

    // ---------------------------------------------------------------- emergency vault
    /** Same inputs and expected bytes as firebase/functions/test/crypto.test.js (Node's WebCrypto = the contacts' page). */
    @Test fun vaultCryptoMatchesTheWebPage() {
        val salt = VCrypto.salt("TestVault0123456789", "Asha@Example.com ")
        assertEquals("qtIGpZ9pkbKWMeUqpiaO4w==", VCrypto.b64(salt))
        val k = VCrypto.derive("abcd-efgh-jklm", salt)
        assertEquals("3f47827d92dadd5391c733eaaaf9552095942a23409067e6f102aa018d528f73", VCrypto.hex(k.wrap))
        assertEquals("6a4871d3fe5ce83b4d3755d5f70107b454fb91fb4ad3e36529e2e3930096fc30", VCrypto.hex(k.auth))
        assertEquals("953bab64f5cdb898f3d3d17cf60ae061038942ecb884fd6432e47d79c432c0fe", k.verifier)
        val vaultKey = ByteArray(32) { it.toByte() }
        val iv = ByteArray(12) { 7 }
        assertEquals("BwcHBwcHBwcHBwcHENw2bM9ufVit0WJT+5iNuo1VjbogZzGbauE30313RkDxzbMeSOcNSVQOzis/zYA6", VCrypto.b64(VCrypto.seal(k.wrap, vaultKey, iv)))
        assertEquals("BwcHBwcHBwcHBwcHZw/KMADChmNBd3kjPtvtflwkKTq/", VCrypto.b64(VCrypto.seal(vaultKey, "hello".toByteArray(), iv)))
        // a vault file gzipped and sealed by the page opens here, Indian scripts included
        val blob = VCrypto.unb64("BwcHBwcHBwcHBwcHEOGuXG8P1/TGnhKwgJ4L4IMqr0m526N0m8gtm2O7ECEFDJQS7S/UcIBHgR1mvzmCFagX8TUEjOs5TAFH6pr+S6utwwKJyCox93OzttKDo+oAuxTcdygB")
        assertEquals("Hello ₹ नमस्ते", JSONObject(String(VCrypto.gunzip(VCrypto.open(vaultKey, blob)))).getString("message"))
        // and the reverse trip with a random IV
        val sealed = VCrypto.seal(vaultKey, VCrypto.gzip("{\"a\":1}".toByteArray()))
        assertEquals(1, JSONObject(String(VCrypto.gunzip(VCrypto.open(vaultKey, sealed)))).getInt("a"))
        try { VCrypto.open(ByteArray(32), sealed); fail("a wrong key must not open the vault") } catch (e: Exception) { }
    }

    @Test fun accessCodesAreReadable() {
        repeat(50) {
            val c = VCrypto.newCode()
            assertEquals(12, c.length)
            assertTrue(c.all { it in VCrypto.ALPHABET })
        }
        assertEquals("ABCD-EFGH-JKLM", VCrypto.pretty("abcd efgh-jklm"))
        assertNotEquals(VCrypto.newCode(), VCrypto.newCode())
    }

    @Test fun vaultMoneySummary() {
        val today = LocalDate.now()
        M.arr("accounts").put(JSONObject().put("id", "a1").put("name", "HDFC Savings").put("type", "bank").put("last4", "4417")
            .put("nominee", "Asha").put("opening", 50000.0).put("openingDate", today.minusDays(5).k()))
        M.arr("assets").put(JSONObject().put("id", "s1").put("name", "Flat").put("kind", "property").put("value", 4_000_000.0).put("notes", "Papers in the blue file"))
        M.arr("people").put(JSONObject().put("id", "p1").put("name", "Ravi"))
        M.arr("txns").put(JSONObject().put("id", "t1").put("type", "lent").put("amount", 2000.0).put("account", "a1").put("person", "p1").put("date", today.k()))
        val m = Emergency.moneySummary("Keshav", today)
        val acc = m.getJSONArray("accounts").getJSONObject(0)
        assertEquals("Bank", acc.getString("type"))
        assertEquals("4417", acc.getString("last4"))
        assertEquals(48000.0, acc.getDouble("balance"), 0.5)
        assertEquals("Property", m.getJSONArray("assets").getJSONObject(0).getString("kind"))
        assertEquals(2000.0, m.getJSONArray("people").getJSONObject(0).getDouble("balance"), 0.5)
        assertEquals(4_050_000.0, m.getDouble("netWorth"), 1.0)
        assertFalse("no full account numbers anywhere", m.getJSONArray("accounts").toString().contains(Regex("\\d{9,}")))
    }
}
