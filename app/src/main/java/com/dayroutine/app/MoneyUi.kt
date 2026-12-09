@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.dayroutine.app

import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

private val GREEN = Color(0xFF16A34A)
private val RED = Color(0xFFDC2626)
private val GROUP_COL = mapOf("needs" to Color(0xFF4F6BFF), "wants" to Color(0xFFEC4899), "savings" to Color(0xFF16A34A), "learning" to Color(0xFF7C3AED),
    "parents" to Color(0xFFF59E0B), "health" to Color(0xFF06B6D4), "travel" to Color(0xFF0EA5E9), "charity" to Color(0xFFEF4444))
private fun ymLabel(ym: YearMonth) = "${ym.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${ym.year}"
private fun num0(v: Double) = if (v == Math.floor(v)) Math.round(v).toString() else v.toString()

/** Shared state for the money area: which sheet is open. */
class MUi {
    var sec by mutableStateOf("overview")
    var txn by mutableStateOf<String?>(null)        // id, or "new:<type>"
    var acct by mutableStateOf<String?>(null)       // id or "new"
    var loan by mutableStateOf<String?>(null)
    var asset by mutableStateOf<String?>(null)
    var person by mutableStateOf<String?>(null)
    var holding by mutableStateOf<String?>(null)    // id or "new"
    var goal by mutableStateOf<String?>(null)       // id or "new"
    var importing by mutableStateOf(false)
    var budgets by mutableStateOf(false)
}

@Composable
fun MoneyScreen(act: MainActivity, nav: Nav) {
    val p = LocalPal.current
    val v = M.version.intValue
    if (M.lockOn && !Lock.unlocked.value) {
        LaunchedEffect(Unit) { Lock.prompt(act) }
        Column(Modifier.fillMaxSize().padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("🔒", fontSize = 40.sp)
            Text("Money is locked", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Button(onClick = { Lock.prompt(act) }, modifier = Modifier.padding(top = 16.dp), colors = ButtonDefaults.buttonColors(containerColor = p.ac, contentColor = p.acTx)) { Text("Unlock") }
        }
        return
    }
    val ui = remember { MUi() }
    LaunchedEffect(v) { if (M.accounts(true).isNotEmpty()) MCalc.snapshot() }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Income · spending · net worth", color = p.mu, fontSize = 13.sp)
                    Text("Money", color = p.tx, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                Text(if (M.lockOn) "🔒" else "🔓", fontSize = 20.sp, modifier = Modifier.clip(CircleShape).clickable {
                    if (M.lockOn) M.lockOn = false else Lock.prompt(act) { M.lockOn = true }
                }.padding(10.dp))
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("overview" to "Overview", "goals" to "Goals", "txns" to "Transactions", "budgets" to "Budgets", "invest" to "Investments", "loans" to "Loans",
                    "assets" to "Assets", "people" to "Friends & family", "reports" to "Reports").forEach { (k, l) -> ChipToggle(l, ui.sec == k) { ui.sec = k } }
            }
            Box(Modifier.weight(1f)) {
                when (ui.sec) {
                    "overview" -> Overview(ui)
                    "goals" -> Goals(ui)
                    "txns" -> TxnList(ui)
                    "budgets" -> Budgets(ui)
                    "invest" -> Invest(ui)
                    "loans" -> Loans(ui)
                    "assets" -> Assets(ui)
                    "people" -> People(ui)
                    else -> Reports()
                }
            }
        }
        ExtendedFloatingActionButton(onClick = { if (M.accounts().isEmpty()) ui.acct = "new" else ui.txn = "new:expense" }, containerColor = p.ac, contentColor = p.acTx,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp), icon = { Icon(Ico.plus, "Add money entry") }, text = { Text("Add") })
    }
    ui.txn?.let { TxnSheet(it, ui) { ui.txn = null } }
    ui.acct?.let { AccountSheet(it) { ui.acct = null } }
    ui.loan?.let { LoanSheet(it) { ui.loan = null } }
    ui.asset?.let { AssetSheet(it) { ui.asset = null } }
    ui.person?.let { PersonSheet(it, ui) { ui.person = null } }
    ui.holding?.let { HoldingSheet(it) { ui.holding = null } }
    ui.goal?.let { GoalSheet(it) { ui.goal = null } }
    if (ui.importing) ImportSheet { ui.importing = false }
    if (ui.budgets) BudgetEditor { ui.budgets = false }
}

@Composable
private fun MonthPicker(ym: YearMonth, onChange: (YearMonth) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("‹", color = p.tx, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { onChange(ym.minusMonths(1)) }.padding(horizontal = 14.dp))
        Text(ym.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.year, color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
        Text("›", color = if (ym < YearMonth.now()) p.tx else p.line, fontSize = 26.sp,
            modifier = Modifier.clip(CircleShape).clickable(enabled = ym < YearMonth.now()) { onChange(ym.plusMonths(1)) }.padding(horizontal = 14.dp))
    }
}

/** A thin bar showing used vs limit; red when over. */
@Composable
private fun UseBar(frac: Float, color: Color) {
    val p = LocalPal.current
    Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(p.line)) {
        Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).height(7.dp).clip(RoundedCornerShape(4.dp)).background(if (frac > 1f) RED else color))
    }
}

@Composable
private fun TxnRow(t: JSONObject, onClick: () -> Unit) {
    val p = LocalPal.current
    val type = t.str("type")
    val c = M.cat(t.str("cat"))
    val title: String; val emoji: String
    when (type) {
        "expense", "income" -> { emoji = c.emoji; title = t.str("note").ifBlank { c.name } }
        "transfer" -> { emoji = "🔁"; title = "${M.account(t.str("account"))?.str("name") ?: "?"} → ${M.account(t.str("to"))?.str("name") ?: "?"}" }
        else -> { emoji = "🤝"; title = TXN_TYPES[type] + " · " + (M.person(t.str("person"))?.str("name") ?: "someone") }
    }
    val inflow = type in setOf("income", "gotback", "borrowed")
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(p.sf2), contentAlignment = Alignment.Center) { Text(emoji, fontSize = 18.sp) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(if (type == "expense" || type == "income") c.name else null, M.account(t.str("account"))?.str("name"),
                if (t.str("source") == "import") "imported" else null).joinToString(" · "), color = p.mu, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text((if (type == "transfer") "" else if (inflow) "+" else "−") + inr(t.optDouble("amount", 0.0)).removePrefix("−"),
            color = if (type == "transfer") p.mu else if (inflow) GREEN else p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
    }
}

// ================================================================ OVERVIEW
@Composable
private fun Overview(ui: MUi) {
    val p = LocalPal.current
    val v = M.version.intValue
    val accs = remember(v) { M.accounts() }
    if (accs.isEmpty()) {
        TabScroll {
            CardBox(Modifier.padding(top = 8.dp)) {
                Text("💰 Set up your money", color = p.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Start with where your money sits: a cash wallet and your bank accounts. Add opening balances, then log spending or import a bank statement.",
                    color = p.mu, fontSize = 13.5.sp, modifier = Modifier.padding(vertical = 8.dp))
                BtnRow {
                    PrimaryBtn("+ Bank account") { ui.acct = "new:bank" }
                    GhostBtn("+ Cash") { M.put("accounts", JSONObject().put("id", M.newId("a")).put("name", "Cash").put("type", "cash").put("opening", 0.0).put("openingDate", LocalDate.now().k())) }
                }
            }
        }
        return
    }
    val w = remember(v) { MCalc.worth() }
    val m = remember(v) { MCalc.month(YearMonth.now()) }
    val prevNet = remember(v) { M.obj("snapshots").optJSONObject(YearMonth.now().minusMonths(1).toString())?.optDouble("net") }
    TabScroll {
        CardBox(Modifier.padding(top = 6.dp)) {
            Text("NET WORTH", color = p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
            Text(inr(w.net), color = if (w.net >= 0) p.tx else RED, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            prevNet?.let { pn -> val ch = w.net - pn
                Text((if (ch >= 0) "▲ " else "▼ ") + inrShort(abs(ch)) + " since last month", color = if (ch >= 0) GREEN else RED, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold) }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(inrShort(w.totalAssets), "Assets", Modifier.weight(1f), GREEN)
                Stat(inrShort(w.totalLiab), "Liabilities", Modifier.weight(1f), if (w.totalLiab > 0) RED else p.tx)
            }
            Text("Cash & bank ${inrShort(w.cash)} · Investments ${inrShort(w.invest)} · Assets ${inrShort(w.assets)}" +
                (if (w.receivable > 0) " · Owed to you ${inrShort(w.receivable)}" else "") + (if (w.loans > 0) " · Loans ${inrShort(w.loans)}" else ""),
                color = p.mu, fontSize = 11.5.sp, modifier = Modifier.padding(top = 8.dp))
        }
        SectionLabel("This month")
        CardBox {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(inrShort(m.income), "Income", Modifier.weight(1f), GREEN)
                Stat(inrShort(m.expense), "Spent", Modifier.weight(1f))
                Stat(if (m.income > 0) "${Math.round(m.rate)}%" else "—", "Saved", Modifier.weight(1f), if (m.rate >= 20) GREEN else p.warn)
            }
            if (m.income > 0 || m.expense > 0) {
                val base = maxOf(m.income, m.expense)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(p.line)) {
                    MGROUPS.keys.forEach { g -> val x = (m.byGroup[g] ?: 0.0); if (x > 0) Box(Modifier.weight((x / base).toFloat().coerceAtLeast(0.001f)).height(12.dp).background(GROUP_COL[g] ?: p.ac)) }
                    val rest = (base - m.expense).coerceAtLeast(0.0); if (rest > 0) Box(Modifier.weight((rest / base).toFloat()).height(12.dp))
                }
                FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MGROUPS.forEach { (g, l) -> m.byGroup[g]?.let { x -> Legend(GROUP_COL[g] ?: p.ac, "$l ${if (m.income > 0) "${Math.round(x / m.income * 100)}%" else inrShort(x)}") } }
                }
            }
            val over = remember(v) { M.obj("budgets").keys().asSequence().toList().mapNotNull { k -> MCalc.budgetUse(k)?.let { k to it } }.filter { it.second.first >= it.second.second * 0.8 } }
            over.forEach { (k, u) ->
                val c = M.cat(k)
                Text("${c.emoji} ${c.name}: ${inrShort(u.first)} of ${inrShort(u.second)}" + if (u.first > u.second) " · over budget" else " · ${Math.round(u.first / u.second * 100)}% used",
                    color = if (u.first > u.second) RED else p.warn, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        val goals = remember(v) { M.list("goals").map { it to MGoals.eval(it) } }
        if (goals.isNotEmpty()) {
            SectionLabel("Goals")
            CardBox {
                goals.take(3).forEach { (g, e) -> GoalLine(g, e) }
                Text("All goals ›", color = p.ac, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp).clickable { ui.sec = "goals" })
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickBtn("➖", "Expense", Modifier.weight(1f)) { ui.txn = "new:expense" }
            QuickBtn("➕", "Income", Modifier.weight(1f)) { ui.txn = "new:income" }
            QuickBtn("🔁", "Transfer", Modifier.weight(1f)) { ui.txn = "new:transfer" }
            QuickBtn("📄", "Import", Modifier.weight(1f)) { ui.importing = true }
        }
        SectionLabel("Accounts")
        CardBox(pad = 4) {
            accs.forEach { a ->
                val bal = MCalc.balance(a)
                Row(Modifier.fillMaxWidth().clickable { ui.acct = a.str("id") }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text((ACCT_TYPES[a.str("type")] ?: "🏦").take(2), fontSize = 18.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.str("name"), color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                        if (a.str("last4").isNotEmpty()) Text("•••• ${a.str("last4")}", color = p.mu, fontSize = 11.5.sp)
                    }
                    Text(if (a.str("type") == "card") (if (bal < 0) "${inr(-bal)} due" else inr(bal)) else inr(bal),
                        color = if (a.str("type") == "card" && bal < 0 || bal < 0) RED else p.tx, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                }
            }
            Text("+ Add account", color = p.ac, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().clickable { ui.acct = "new" }.padding(12.dp))
        }
        val recent = remember(v) { M.txns().sortedWith(compareByDescending<JSONObject> { it.str("date") }.thenByDescending { it.str("id") }).take(6) }
        if (recent.isNotEmpty()) {
            SectionLabel("Recent")
            CardBox(pad = 4) {
                recent.forEach { t -> TxnRow(t) { ui.txn = t.str("id") } }
                Text("See all transactions ›", color = p.ac, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().clickable { ui.sec = "txns" }.padding(12.dp))
            }
        }
    }
}

@Composable
private fun QuickBtn(emoji: String, label: String, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPal.current
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(p.sf).border(1.dp, p.line, RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 18.sp); Text(label, color = p.tx, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

// ================================================================ GOALS
@Composable
fun GoalLine(g: JSONObject, e: MGoals.G) {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((GOAL_TYPES[g.str("type")] ?: "🎯").take(2) + " " + g.str("name"), color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text("${Math.round(e.pct)}%", color = if (e.reached) GREEN else p.ac, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Spacer(Modifier.height(5.dp)); UseBar((e.pct / 100).toFloat(), if (e.reached) GREEN else p.ac)
        Text("${inrShort(e.current)} of ${inrShort(e.target)}" + (e.monthly?.takeIf { !e.reached && it > 0 }?.let { m ->
            " · ${if (g.str("type") == "debt") "pay ${inrShort(m)} extra" else "save ${inrShort(m)}"}/month" + (e.monthsLeft?.let { " for $it months" } ?: "") } ?: ""),
            color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
        if (e.note.isNotEmpty()) Text(e.note, color = if (e.note.startsWith("Behind")) p.warn else p.mu, fontSize = 11.5.sp)
    }
}

@Composable
private fun Goals(ui: MUi) {
    val p = LocalPal.current
    val v = M.version.intValue
    val goals = remember(v) { M.list("goals").map { it to MGoals.eval(it) } }
    TabScroll {
        CardBox(Modifier.padding(top = 6.dp)) {
            Text("Financial goals", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Net worth targets, things you're saving for, an emergency fund and becoming debt-free. Progress updates itself from your accounts, investments, assets and loans.",
                color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(vertical = 6.dp))
            PrimaryBtn("+ Add goal") { ui.goal = "new" }
        }
        goals.forEach { (g, e) ->
            Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(p.sf).border(1.dp, p.line, RoundedCornerShape(16.dp))
                .clickable { ui.goal = g.str("id") }.padding(14.dp)) {
                GoalLine(g, e)
                g.str("by").takeIf { it.isNotEmpty() }?.let { Text("Target date ${shortDate(it)} ${it.take(4)}", color = p.mu, fontSize = 11.5.sp) }
            }
        }
        if (goals.isEmpty()) Text("Example: Net worth ₹5 Cr by 2040 at 11% return tells you what to invest each month.", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(12.dp))
    }
}

@Composable
private fun GoalSheet(key: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val orig = remember(key) { M.list("goals").firstOrNull { it.str("id") == key } }
    var type by remember { mutableStateOf(orig?.str("type") ?: "networth") }
    var name by remember { mutableStateOf(orig?.str("name") ?: "") }
    var target by remember { mutableStateOf(orig?.optDouble("target", 0.0)?.takeIf { it > 0 }?.let { num0(it) } ?: "") }
    var by by remember { mutableStateOf(orig?.str("by")?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } }) }
    var ret by remember { mutableStateOf(orig?.optDouble("ret", -1.0)?.takeIf { it >= 0 }?.let { num0(it) } ?: "10") }
    var months by remember { mutableStateOf(orig?.optDouble("months", 6.0)?.let { num0(it) } ?: "6") }
    var saved by remember { mutableStateOf(orig?.optDouble("saved", 0.0)?.takeIf { it > 0 }?.let { num0(it) } ?: "") }
    var loan by remember { mutableStateOf(orig?.str("loan") ?: (M.list("loans").firstOrNull()?.str("id") ?: "")) }
    val links = remember { mutableStateListOf<String>().apply { orig?.optJSONArray("links")?.strs()?.let { addAll(it) } } }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text(if (orig == null) "Add goal" else name, color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                GOAL_TYPES.forEach { (k, l) -> ChipToggle(l, type == k) { type = k; if (k == "emergency") ret = "0" } }
            }
            Lab("Name"); OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(when (type) { "networth" -> "e.g. ₹5 Cr by 50"; "save" -> "e.g. House down payment"; "emergency" -> "Emergency fund"; else -> "e.g. Home loan free" }) })
            when (type) {
                "networth", "save" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Target ₹", target, Modifier.weight(1f)) { target = it }
                    NumField("Expected return % a year", ret, Modifier.weight(1f)) { ret = it }
                }
                "emergency" -> NumField("Months of spending to keep aside", months) { months = it }
                else -> if (M.list("loans").isEmpty()) Text("Add the loan in Loans first.", color = p.warn, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                    else SelectField("Loan", M.list("loans").map { it.str("id") to it.str("name") }, loan) { loan = it }
            }
            Lab(if (type == "debt") "Want it closed by" else "Target date")
            GhostBtn(by?.let { "${it.dayOfMonth} ${it.mon()} ${it.year}" } ?: "Pick a date (optional)") { pickDate(ctx, by ?: LocalDate.now().plusYears(if (type == "networth") 10 else 2)) { by = it } }
            if (type == "save" || type == "emergency") {
                Lab(if (type == "save") "Counts money in (leave empty to type the amount saved)" else "Counts money in (empty = all bank, cash and wallets)")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    (M.accounts().filter { it.str("type") != "card" }.map { "a:" + it.str("id") to it.str("name") } +
                        M.list("holdings").map { "h:" + it.str("id") to it.str("name").take(24) } + M.list("assets").map { "s:" + it.str("id") to it.str("name") }).forEach { (k, l) ->
                        ChipToggle(l, k in links) { if (k in links) links.remove(k) else links.add(k) }
                    }
                }
                if (type == "save" && links.isEmpty()) NumField("Saved so far ₹", saved) { saved = it }
            }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (orig != null) Text("Delete", color = p.bad, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { confirm(ctx, "Delete this goal?", "Delete") { M.remove("goals", orig.str("id")); onClose() } }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                PrimaryBtn("Save") {
                    val t = parseAmount(target)
                    when {
                        name.isBlank() -> { toast(ctx, "Name the goal"); return@PrimaryBtn }
                        (type == "networth" || type == "save") && (t == null || t <= 0) -> { toast(ctx, "Enter the target amount"); return@PrimaryBtn }
                        type == "debt" && loan.isEmpty() -> { toast(ctx, "Pick a loan"); return@PrimaryBtn }
                    }
                    val o = (orig?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", M.newId("g"))).put("type", type).put("name", name.trim())
                        .put("target", t ?: 0.0).put("by", by?.k() ?: "").put("ret", ret.toDoubleOrNull() ?: 0.0).put("months", months.toDoubleOrNull() ?: 6.0)
                        .put("saved", parseAmount(saved) ?: 0.0).put("loan", loan).put("links", JSONArray(links.toList()))
                    M.put("goals", o); onClose()
                }
            }
        }
    }
}

// ================================================================ TRANSACTIONS
@Composable
private fun TxnList(ui: MUi) {
    val p = LocalPal.current
    val v = M.version.intValue
    var ym by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var acc by rememberSaveable { mutableStateOf("all") }
    var q by rememberSaveable { mutableStateOf("") }
    val month = YearMonth.parse(ym)
    val list = remember(v, ym, acc, q) {
        M.txns().filter { it.str("date").startsWith(ym) && (acc == "all" || it.str("account") == acc || it.str("to") == acc) &&
            (q.isBlank() || (it.str("note") + " " + it.str("desc") + " " + M.cat(it.str("cat")).name).contains(q, true)) }
            .sortedWith(compareByDescending<JSONObject> { it.str("date") }.thenByDescending { it.str("id") })
    }
    TabScroll {
        MonthPicker(month) { ym = it.toString() }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ChipToggle("All accounts", acc == "all") { acc = "all" }
            M.accounts().forEach { a -> ChipToggle(a.str("name"), acc == a.str("id")) { acc = a.str("id") } }
        }
        OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = { Text("Search notes, payees, categories") })
        val inc = list.filter { it.str("type") == "income" }.sumOf { it.optDouble("amount", 0.0) }
        val ex = list.filter { it.str("type") == "expense" }.sumOf { it.optDouble("amount", 0.0) }
        Text("${list.size} transactions · in ${inr(inc)} · out ${inr(ex)}", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(8.dp))
        if (list.isEmpty()) Text("Nothing here yet. Tap Add, or import a bank statement from Overview.", color = p.mu, modifier = Modifier.padding(12.dp))
        list.groupBy { it.str("date") }.forEach { (d, ts) ->
            val dd = try { LocalDate.parse(d) } catch (e: Exception) { LocalDate.now() }
            Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 12.dp, bottom = 4.dp)) {
                Text("${dd.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${dd.dayOfMonth} ${dd.mon()}", color = p.mu, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                val dayOut = ts.filter { it.str("type") == "expense" }.sumOf { it.optDouble("amount", 0.0) }
                if (dayOut > 0) Text("−" + inr(dayOut).removePrefix("−"), color = p.mu, fontSize = 12.sp)
            }
            CardBox(pad = 4) { ts.forEach { t -> TxnRow(t) { ui.txn = t.str("id") } } }
        }
    }
}

// ================================================================ BUDGETS
@Composable
private fun Budgets(ui: MUi) {
    val p = LocalPal.current
    val v = M.version.intValue
    var ym by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val month = YearMonth.parse(ym)
    val m = remember(v, ym) { MCalc.month(month) }
    val budgets = M.obj("budgets")
    TabScroll {
        MonthPicker(month) { ym = it.toString() }
        CardBox {
            Text("Spending quality", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("A common guide: needs about 50% of income, wants about 30%, and at least 20% saved or invested.", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(vertical = 6.dp))
            val inc = m.income
            listOf("needs" to 50.0, "wants" to 30.0).forEach { (g, tgt) ->
                val x = m.byGroup[g] ?: 0.0; val pct = if (inc > 0) x / inc * 100 else 0.0
                Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text(MGROUPS[g] ?: g, color = p.tx, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    Text("${inrShort(x)} · ${Math.round(pct)}% of income (aim ≤ ${tgt.toInt()}%)", color = if (pct > tgt) RED else p.mu, fontSize = 12.5.sp)
                }
                UseBar((pct / tgt).toFloat(), GROUP_COL[g] ?: p.ac)
            }
            val saved = inc - m.expense + (m.byGroup["savings"] ?: 0.0)
            val sp = if (inc > 0) saved / inc * 100 else 0.0
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Saved + invested", color = p.tx, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                Text("${inrShort(saved)} · ${Math.round(sp)}% (aim ≥ 20%)", color = if (sp >= 20) GREEN else p.warn, fontSize = 12.5.sp)
            }
            UseBar((sp / 20).toFloat().coerceAtMost(1f), GREEN)
            if (inc <= 0) Text("Add this month's income to see percentages.", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Category budgets", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            GhostBtn("Set budgets") { ui.budgets = true }
        }
        val cats = M.cats().filter { it.kind == "expense" }
        val withBudget = cats.filter { budgets.optDouble(it.id, 0.0) > 0 }
        if (withBudget.isEmpty()) Text("No budgets yet. Tap Set budgets to give categories a monthly limit; you'll see a warning at 80% and when you go over.",
            color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
        CardBox(pad = 4) {
            (withBudget + cats.filter { it !in withBudget && (m.byCat[it.id] ?: 0.0) > 0 }).forEach { c ->
                val used = m.byCat[c.id] ?: 0.0; val lim = budgets.optDouble(c.id, 0.0)
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Row {
                        Text("${c.emoji} ${c.name}", color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text(if (lim > 0) "${inrShort(used)} / ${inrShort(lim)}" else inrShort(used), color = if (lim > 0 && used > lim) RED else p.mu, fontSize = 12.5.sp)
                    }
                    if (lim > 0) { Spacer(Modifier.height(6.dp)); UseBar((used / lim).toFloat(), GROUP_COL[c.group] ?: p.ac)
                        Text(if (used > lim) "${inr(used - lim)} over" else "${inr(lim - used)} left", color = if (used > lim) RED else p.mu, fontSize = 11.5.sp, modifier = Modifier.padding(top = 3.dp)) }
                }
            }
        }
    }
}

@Composable
private fun BudgetEditor(onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val cats = M.cats().filter { it.kind == "expense" }
    val vals = remember { mutableStateListOf<String>().apply { cats.forEach { add(M.obj("budgets").optDouble(it.id, 0.0).let { b -> if (b > 0) num0(b) else "" }) } } }
    val groups = remember { mutableStateListOf<String>().apply { cats.forEach { add(it.group) } } }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text("Monthly budgets", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Leave blank for no limit. The group decides whether a category counts as a need, a want, saving and so on.", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(vertical = 6.dp))
            cats.forEachIndexed { i, c ->
                Text("${c.emoji} ${c.name}", color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SelectField("", MGROUPS.map { it.key to it.value }, groups[i], Modifier.weight(1.3f)) { groups[i] = it }
                    OutlinedTextField(value = vals[i], onValueChange = { vals[i] = it }, singleLine = true, modifier = Modifier.weight(1f),
                        placeholder = { Text("No limit") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                }
            }
            PrimaryBtn("Save budgets", Modifier.padding(top = 14.dp)) {
                val b = JSONObject(); val edits = JSONObject()
                cats.forEachIndexed { i, c -> parseAmount(vals[i])?.takeIf { it > 0 }?.let { b.put(c.id, it) }; if (groups[i] != DEFAULT_CATS.firstOrNull { it.id == c.id }?.group) edits.put(c.id, groups[i]) }
                M.d.put("budgets", b).put("catEdits", edits); M.persist(); toast(ctx, "Budgets saved"); onClose()
            }
        }
    }
}

// ================================================================ INVESTMENTS
@Composable
private fun Invest(ui: MUi) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val v = M.version.intValue
    var busy by remember { mutableStateOf(false) }
    fun refresh() {
        if (busy) return; busy = true
        scope.launch {
            val n = withContext(Dispatchers.IO) { try { Prices.refreshAll() } catch (e: Exception) { -1 } }
            M.persist(); busy = false
            toast(ctx, if (n < 0) "Couldn't reach the price servers" else "Updated $n price${if (n == 1) "" else "s"}")
        }
    }
    LaunchedEffect(Unit) { if (M.list("holdings").isNotEmpty() && System.currentTimeMillis() - M.obj("settings").optLong("pricesAt") > 60 * 60_000L) refresh() }
    val hs = remember(v) { M.list("holdings").map { it to MCalc.holding(it) } }
    val invested = hs.sumOf { it.second.invested }; val value = hs.sumOf { it.second.value }
    val allFlows = remember(v) {
        M.list("holdings").flatMap { h -> (h.optJSONArray("lots") ?: JSONArray()).objs().map { l -> (try { LocalDate.parse(l.str("date")) } catch (e: Exception) { LocalDate.now() }) to
            (if (l.str("type") == "sell") 1.0 else -1.0) * l.optDouble("qty", 0.0) * l.optDouble("price", 0.0) } }
    }
    val xirr = remember(v) { MCalc.xirr(allFlows + (LocalDate.now() to value)) }
    TabScroll {
        CardBox(Modifier.padding(top = 6.dp)) {
            Text("PORTFOLIO", color = p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(inr(value), color = p.tx, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            val g = value - invested
            Text("Invested ${inr(invested)} · ${if (g >= 0) "+" else "−"}${inr(abs(g)).removePrefix("−")}" + (if (invested > 0) " (${String.format(Locale.US, "%.1f", g / invested * 100)}%)" else "") +
                (xirr?.let { " · XIRR ${String.format(Locale.US, "%.1f", it)}%" } ?: ""), color = if (g >= 0) GREEN else RED, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            val at = M.obj("settings").optLong("pricesAt")
            BtnRow(Modifier.padding(top = 10.dp)) {
                PrimaryBtn("+ Add investment") { ui.holding = "new" }
                GhostBtn(if (busy) "Updating…" else "↻ Prices") { refresh() }
            }
            Text(if (at == 0L) "Prices: Yahoo Finance (NSE/BSE) and MFapi (mutual fund NAVs)" else "Prices updated ${java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).let { "${it.dayOfMonth} ${it.toLocalDate().mon()}, ${hhmm(it.hour * 60 + it.minute)}" }}",
                color = p.mu, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp))
        }
        // allocation vs target
        val alloc = remember(v) { MCalc.allocation() }
        val total = alloc.values.sum()
        if (total > 0) {
            SectionLabel("Asset allocation vs target")
            CardBox {
                val tg = M.obj("targets")
                alloc.forEach { (k, x) ->
                    val cur = x / total * 100; val t = tg.optDouble(k, -1.0)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        Text(ASSET_CLASSES[k] ?: k, color = p.tx, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                        Text("${Math.round(cur)}%" + if (t >= 0) " · target ${Math.round(t)}%" else "", fontSize = 12.5.sp,
                            color = if (t < 0) p.mu else if (cur > t + 2) RED else if (cur < t - 2) GREEN else p.mu)
                    }
                    UseBar((cur / 100).toFloat(), p.ac)
                }
                var edit by remember { mutableStateOf(false) }
                Text(if (edit) "Done" else "Set targets", color = p.ac, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp).clickable { edit = !edit })
                if (edit) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ASSET_CLASSES.forEach { (k, l) ->
                        var s by remember(k) { mutableStateOf(tg.optDouble(k, -1.0).let { if (it < 0) "" else num0(it) }) }
                        NumField("$l %", s, Modifier.width(92.dp)) { s = it; it.toDoubleOrNull()?.let { d -> tg.put(k, d) } ?: tg.remove(k); M.persist() }
                    }
                }
                Text("Red = above target (consider trimming), green = below target (where new money could go).", color = p.mu, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (hs.isEmpty()) Text("Add stocks, ETFs, mutual funds or gold ETFs. Physical gold, FDs, PPF and property go under Assets.", color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
        listOf("stock" to "Stocks & ETFs", "mf" to "Mutual funds").forEach { (kind, label) ->
            val l = hs.filter { it.first.str("kind") == kind }
            if (l.isNotEmpty()) {
                SectionLabel("$label · ${inrShort(l.sumOf { it.second.value })}")
                CardBox(pad = 4) {
                    l.sortedByDescending { it.second.value }.forEach { (h, s) ->
                        Row(Modifier.fillMaxWidth().clickable { ui.holding = h.str("id") }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(h.str("name"), color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${String.format(Locale.US, "%.3f", s.units).trimEnd('0').trimEnd('.')} × ${inr(h.optDouble("price", 0.0), true)}" +
                                    (h.str("sector").takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""), color = p.mu, fontSize = 11.5.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(inr(s.value), color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                Text((if (s.gain >= 0) "+" else "") + (if (s.invested > 0) String.format(Locale.US, "%.1f%%", s.gain / s.invested * 100) else "") +
                                    (s.xirr?.let { " · XIRR " + String.format(Locale.US, "%.0f%%", it) } ?: ""), color = if (s.gain >= 0) GREEN else RED, fontSize = 11.5.sp)
                            }
                        }
                    }
                }
            }
        }
        // sector exposure (stocks)
        val sectors = hs.filter { it.first.str("kind") == "stock" }.groupBy { it.first.str("sector").ifEmpty { "Unassigned" } }.mapValues { (_, l) -> l.sumOf { it.second.value } }
        if (sectors.size > 1) {
            SectionLabel("Sector exposure")
            CardBox {
                val st = sectors.values.sum()
                sectors.entries.sortedByDescending { it.value }.forEach { (s, x) ->
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(s, color = p.tx, fontSize = 13.sp, modifier = Modifier.weight(1f)); Text("${Math.round(x / st * 100)}%", color = p.mu, fontSize = 12.5.sp) }
                    UseBar((x / st).toFloat(), Color(0xFF7C3AED))
                }
            }
        }
        val gpg = MCalc.goldPerGram()
        if (gpg > 0) Text("Gold rate used for physical gold: ${inr(gpg)}/g (international price${M.obj("settings").optDouble("goldPremium", 0.0).let { if (it > 0) " + ${num0(it)}%" else "" }}). Indian shop prices include duty and GST, so set a premium in Assets › gold if you want them closer.",
            color = p.mu, fontSize = 11.5.sp, modifier = Modifier.padding(10.dp))
    }
}

@Composable
private fun HoldingSheet(key: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val orig = remember(key) { M.list("holdings").firstOrNull { it.str("id") == key } }
    var kind by remember { mutableStateOf(orig?.str("kind") ?: "mf") }
    var code by remember { mutableStateOf(orig?.str("code") ?: "") }
    var name by remember { mutableStateOf(orig?.str("name") ?: "") }
    var cls by remember { mutableStateOf(orig?.str("cls", "equity") ?: "equity") }
    var sector by remember { mutableStateOf(orig?.str("sector") ?: "") }
    var q by remember { mutableStateOf("") }
    var hits by remember { mutableStateOf<List<Prices.Hit>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    val lots = remember { mutableStateListOf<JSONObject>().apply { orig?.optJSONArray("lots")?.objs()?.let { addAll(it) } } }
    var lotType by remember { mutableStateOf("buy") }
    var lotDate by remember { mutableStateOf(LocalDate.now()) }
    var lotQty by remember { mutableStateOf("") }
    var lotPx by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text(if (orig == null) "Add investment" else name, color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (orig == null) {
                Seg(listOf("mf" to "Mutual fund", "stock" to "Stock / ETF"), kind) { kind = it; hits = emptyList(); code = ""; name = "" }
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, modifier = Modifier.weight(1f),
                        placeholder = { Text(if (kind == "mf") "Search fund, e.g. Parag Parikh Flexi" else "Search company, e.g. Reliance") })
                    Spacer(Modifier.width(8.dp))
                    GhostBtn(if (searching) "…" else "Search") {
                        if (q.length < 2) return@GhostBtn
                        searching = true
                        scope.launch { hits = withContext(Dispatchers.IO) { if (kind == "mf") Prices.searchMf(q) else Prices.searchStock(q) }; searching = false
                            if (hits.isEmpty()) toast(ctx, "No results. Check the internet, or type the symbol below.") }
                    }
                }
                hits.forEach { h ->
                    Text("${h.name}${if (h.exch.isNotEmpty()) " · ${h.exch}" else ""}", color = if (code == h.code) p.ac else p.tx, fontSize = 13.5.sp,
                        fontWeight = if (code == h.code) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.fillMaxWidth().clickable { code = h.code; name = h.name; hits = emptyList() }.padding(vertical = 8.dp))
                }
                if (kind == "stock") {
                    Lab("Or type the symbol (NSE ends in .NS, BSE in .BO)")
                    OutlinedTextField(value = code, onValueChange = { code = it.uppercase().trim(); if (name.isBlank()) name = it.uppercase().substringBefore('.') }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g. TCS.NS, GOLDBEES.NS") })
                }
                if (code.isNotEmpty()) Text("Selected: $name ($code)", color = p.ac, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectField("Asset class", ASSET_CLASSES.filterKeys { it != "cash" }.map { it.key to it.value }, cls, Modifier.weight(1f)) { cls = it }
                if (kind == "stock") SelectField("Sector", listOf("" to "—") + SECTORS.map { it to it }, sector, Modifier.weight(1f)) { sector = it }
            }
            SectionLabel("Purchases & sales")
            lots.sortedBy { it.str("date") }.forEach { l ->
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${if (l.str("type") == "sell") "Sold" else "Bought"} ${num0(l.optDouble("qty"))} @ ${inr(l.optDouble("price"), true)} · ${shortDate(l.str("date"))}",
                        color = p.tx, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("✕", color = p.mu, modifier = Modifier.clickable { lots.remove(l) }.padding(6.dp))
                }
            }
            Seg(listOf("buy" to "Buy / SIP", "sell" to "Sell"), lotType) { lotType = it }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                NumField(if (kind == "mf") "Units" else "Qty", lotQty, Modifier.weight(1f)) { lotQty = it }
                NumField(if (kind == "mf") "NAV ₹" else "Price ₹", lotPx, Modifier.weight(1f)) { lotPx = it }
                GhostBtn(if (lotDate == LocalDate.now()) "Today" else shortDate(lotDate.k())) { pickDate(ctx, lotDate) { lotDate = it } }
            }
            Text("Tip: for a SIP or amount-based buy, enter units from your statement, or put the amount as qty and 1 as price.", color = p.mu, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp))
            GhostBtn("+ Add this entry", Modifier.padding(top = 6.dp)) {
                val qn = parseAmount(lotQty); val px = parseAmount(lotPx)
                if (qn == null || qn <= 0 || px == null || px <= 0) toast(ctx, "Enter quantity and price")
                else { lots.add(JSONObject().put("type", lotType).put("date", lotDate.k()).put("qty", qn).put("price", px)); lotQty = ""; lotPx = "" }
            }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (orig != null) Text("Delete", color = p.bad, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                    confirm(ctx, "Delete $name and its history?", "Delete") { M.remove("holdings", orig.str("id")); onClose() }
                }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                PrimaryBtn("Save") {
                    if (code.isBlank() || name.isBlank()) { toast(ctx, "Pick a fund or stock first"); return@PrimaryBtn }
                    if (lots.isEmpty()) { toast(ctx, "Add at least one purchase"); return@PrimaryBtn }
                    val h = (orig?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", M.newId("h"))).put("kind", kind).put("code", code).put("name", name)
                        .put("cls", cls).put("sector", sector).put("lots", JSONArray(lots.toList()))
                    M.put("holdings", h); onClose()
                    scope.launch {
                        val px = withContext(Dispatchers.IO) { if (kind == "mf") Prices.mfNav(code) else Prices.quote(code) }
                        if (px != null) { M.list("holdings").firstOrNull { it.str("id") == h.str("id") }?.let { it.put("price", px); M.put("holdings", it) } }
                    }
                }
            }
        }
    }
}

// ================================================================ LOANS
@Composable
private fun Loans(ui: MUi) {
    val p = LocalPal.current
    val v = M.version.intValue
    val ls = remember(v) { M.list("loans").map { it to MCalc.loan(it) } }
    TabScroll {
        CardBox(Modifier.padding(top = 6.dp)) {
            Text("LOANS & LIABILITIES", color = p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(inr(ls.sumOf { it.second.outstanding }), color = if (ls.isEmpty()) p.tx else RED, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("EMIs ${inr(ls.filter { it.second.outstanding > 0 }.sumOf { it.second.emi })} a month", color = p.mu, fontSize = 13.sp)
            PrimaryBtn("+ Add loan or liability", Modifier.padding(top = 10.dp)) { ui.loan = "new" }
        }
        ls.forEach { (l, s) ->
            Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(16.dp)).background(p.sf).clickable { ui.loan = l.str("id") }.padding(14.dp)) {
                Row {
                    Text((LOAN_KINDS[l.str("kind")] ?: "🧩").take(2) + " " + l.str("name"), color = p.tx, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(inr(s.outstanding), color = if (s.outstanding > 0) RED else GREEN, fontWeight = FontWeight.Bold)
                }
                if (s.totalEmis > 0) {
                    Text("${l.str("lender").ifEmpty { "Lender" }} · ${num0(l.optDouble("rate"))}% · EMI ${inr(s.emi)} · ${s.paidEmis}/${s.totalEmis} paid", color = p.mu, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp)); UseBar(1f - (s.outstanding / maxOf(1.0, l.optDouble("principal", 1.0))).toFloat(), GREEN)
                    Text(listOfNotNull(s.nextDate?.let { "Next EMI ${it.dayOfMonth} ${it.mon()}" }, s.endDate?.let { "Ends ${it.mon()} ${it.year}" },
                        "Interest so far ${inrShort(s.interestPaid)} of ${inrShort(s.totalInterest)}").joinToString(" · "), color = p.mu, fontSize = 11.5.sp, modifier = Modifier.padding(top = 4.dp))
                } else Text(l.str("lender").ifEmpty { "Liability" }, color = p.mu, fontSize = 12.sp)
            }
        }
        Text("Money you borrowed from friends or family goes in Friends & family instead.", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
    }
}

@Composable
private fun LoanSheet(key: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val orig = remember(key) { M.list("loans").firstOrNull { it.str("id") == key } }
    var name by remember { mutableStateOf(orig?.str("name") ?: "") }
    var kind by remember { mutableStateOf(orig?.str("kind") ?: "home") }
    var lender by remember { mutableStateOf(orig?.str("lender") ?: "") }
    var principal by remember { mutableStateOf(orig?.optDouble("principal")?.let { num0(it) } ?: "") }
    var rate by remember { mutableStateOf(orig?.optDouble("rate")?.takeIf { !it.isNaN() }?.let { num0(it) } ?: "") }
    var tenure by remember { mutableStateOf(orig?.optInt("tenure")?.takeIf { it > 0 }?.toString() ?: "") }
    var emi by remember { mutableStateOf(orig?.optDouble("emi")?.takeIf { !it.isNaN() && it > 0 }?.let { num0(it) } ?: "") }
    var start by remember { mutableStateOf(orig?.str("start")?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } } ?: LocalDate.now()) }
    var nominee by remember { mutableStateOf(orig?.str("notes") ?: "") }
    val pays = remember { mutableStateListOf<JSONObject>().apply { orig?.optJSONArray("payments")?.objs()?.let { addAll(it) } } }
    var payAmt by remember { mutableStateOf("") }
    var payDate by remember { mutableStateOf(LocalDate.now()) }
    var ovAmt by remember { mutableStateOf(orig?.optDouble("override", -1.0)?.takeIf { it >= 0 }?.let { num0(it) } ?: "") }
    val simple = kind == "card" || kind == "other"
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text(if (orig == null) "Add loan or liability" else name, color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            SelectField("Type", LOAN_KINDS.map { it.key to it.value }, kind) { kind = it }
            Lab("Name"); OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g. Home loan – SBI") })
            Lab("Lender"); OutlinedTextField(value = lender, onValueChange = { lender = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Bank / NBFC") })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField(if (simple) "Amount owed ₹" else "Loan amount ₹", principal, Modifier.weight(1f)) { principal = it }
                if (!simple) NumField("Interest % p.a.", rate, Modifier.weight(1f)) { rate = it }
            }
            if (!simple) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                    NumField("Tenure (months)", tenure, Modifier.weight(1f)) { tenure = it }
                    NumField("EMI ₹ (optional)", emi, Modifier.weight(1f), hint = parseAmount(principal)?.let { pr -> MCalc.emiOf(pr, rate.toDoubleOrNull() ?: 0.0, tenure.toIntOrNull() ?: 0).takeIf { it > 0 }?.let { "≈ ${Math.round(it)}" } } ?: "") { emi = it }
                }
                Lab("Loan start (disbursal) date")
                GhostBtn(start.nice() + " " + start.year) { pickDate(ctx, start) { start = it } }
                Lab("Outstanding today, if it differs (e.g. from your loan statement)")
                NumField("Outstanding ₹", ovAmt, hint = "leave blank to calculate") { ovAmt = it }
            }
            SectionLabel(if (simple) "Repayments" else "Part-prepayments")
            pays.forEach { pm ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Text("${inr(pm.optDouble("amount"))} · ${shortDate(pm.str("date"))}", color = p.tx, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("✕", color = p.mu, modifier = Modifier.clickable { pays.remove(pm) })
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
                NumField("Amount ₹", payAmt, Modifier.weight(1f)) { payAmt = it }
                GhostBtn(shortDate(payDate.k())) { pickDate(ctx, payDate) { payDate = it } }
                GhostBtn("Add") { parseAmount(payAmt)?.takeIf { it > 0 }?.let { pays.add(JSONObject().put("date", payDate.k()).put("amount", it)); payAmt = "" } }
            }
            Lab("Notes for family (account no. last 4, insurance on the loan, documents)")
            OutlinedTextField(value = nominee, onValueChange = { nominee = it }, minLines = 2, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (orig != null) Text("Delete", color = p.bad, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { confirm(ctx, "Delete $name?", "Delete") { M.remove("loans", orig.str("id")); onClose() } }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                PrimaryBtn("Save") {
                    val pr = parseAmount(principal)
                    if (name.isBlank() || pr == null || pr <= 0) { toast(ctx, "Enter a name and amount"); return@PrimaryBtn }
                    if (!simple && (tenure.toIntOrNull() ?: 0) <= 0) { toast(ctx, "Enter the tenure in months"); return@PrimaryBtn }
                    val o = (orig?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", M.newId("l"))).put("name", name.trim()).put("kind", kind).put("lender", lender.trim())
                        .put("principal", pr).put("rate", rate.toDoubleOrNull() ?: 0.0).put("tenure", if (simple) 0 else tenure.toInt()).put("emi", parseAmount(emi) ?: 0.0)
                        .put("start", start.k()).put("notes", nominee).put("payments", JSONArray(pays.toList()))
                    parseAmount(ovAmt)?.let { o.put("override", it).put("overrideAt", LocalDate.now().k()) } ?: run { o.remove("override"); o.remove("overrideAt") }
                    M.put("loans", o); onClose()
                }
            }
        }
    }
}

// ================================================================ ASSETS
@Composable
private fun Assets(ui: MUi) {
    val p = LocalPal.current
    val v = M.version.intValue
    val al = remember(v) { M.list("assets").map { it to MCalc.assetValue(it) } }
    TabScroll {
        CardBox(Modifier.padding(top = 6.dp)) {
            Text("ASSETS", color = p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(inr(al.sumOf { it.second }), color = p.tx, fontSize = 28.sp, fontWeight = FontWeight.Bold)
            Text("Property, gold, FDs, PPF/EPF, NPS, bonds and anything else you own. Stocks and funds live in Investments.", color = p.mu, fontSize = 12.5.sp)
            PrimaryBtn("+ Add asset", Modifier.padding(top = 10.dp)) { ui.asset = "new" }
        }
        al.groupBy { it.first.str("kind") }.forEach { (k, l) ->
            SectionLabel("${ASSET_KINDS[k] ?: k} · ${inrShort(l.sumOf { it.second })}")
            CardBox(pad = 4) {
                l.forEach { (a, value) ->
                    Row(Modifier.fillMaxWidth().clickable { ui.asset = a.str("id") }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(a.str("name"), color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(listOfNotNull(a.str("nominee").takeIf { it.isNotEmpty() }?.let { "Nominee: $it" },
                                a.optDouble("grams", 0.0).takeIf { it > 0 }?.let { "${num0(it)} g" }, a.str("maturity").takeIf { it.isNotEmpty() }?.let { "Matures ${shortDate(it)}" })
                                .joinToString(" · ").ifEmpty { "Tap to add nominee and notes" }, color = p.mu, fontSize = 11.5.sp)
                        }
                        Text(inr(value), color = p.tx, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AssetSheet(key: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val orig = remember(key) { M.list("assets").firstOrNull { it.str("id") == key } }
    var kind by remember { mutableStateOf(orig?.str("kind") ?: "fd") }
    var name by remember { mutableStateOf(orig?.str("name") ?: "") }
    var value by remember { mutableStateOf(orig?.optDouble("value", 0.0)?.takeIf { it > 0 }?.let { num0(it) } ?: "") }
    var grams by remember { mutableStateOf(orig?.optDouble("grams", 0.0)?.takeIf { it > 0 }?.let { num0(it) } ?: "") }
    var principal by remember { mutableStateOf(orig?.optDouble("principal", 0.0)?.takeIf { it > 0 }?.let { num0(it) } ?: "") }
    var rate by remember { mutableStateOf(orig?.optDouble("rate", 0.0)?.takeIf { it > 0 }?.let { num0(it) } ?: "") }
    var start by remember { mutableStateOf(orig?.str("start")?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } }) }
    var maturity by remember { mutableStateOf(orig?.str("maturity")?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } }) }
    var nominee by remember { mutableStateOf(orig?.str("nominee") ?: "") }
    var notes by remember { mutableStateOf(orig?.str("notes") ?: "") }
    var premium by remember { mutableStateOf(M.obj("settings").optDouble("goldPremium", 0.0).let { if (it > 0) num0(it) else "" }) }
    val growth = kind in setOf("fd", "ppf", "epf", "bond", "nps")
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text(if (orig == null) "Add asset" else name, color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            SelectField("Type", ASSET_KINDS.map { it.key to it.value }, kind) { kind = it }
            Lab("Name"); OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(when (kind) { "fd" -> "e.g. HDFC FD ••4521"; "property" -> "e.g. Flat in Pune"; "gold" -> "e.g. Mom's jewellery"; else -> "Name" }) })
            if (kind == "gold") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Grams (24K equivalent)", grams, Modifier.weight(1f)) { grams = it }
                    NumField("Premium over intl. price %", premium, Modifier.weight(1f), hint = "e.g. 9") { premium = it }
                }
                Text(if (MCalc.goldPerGram() > 0) "Today's rate used: ${inr(MCalc.goldPerGram())}/g" else "The gold rate updates when you refresh prices in Investments.", color = p.mu, fontSize = 12.sp)
                GhostBtn("↻ Get today's gold rate", Modifier.padding(top = 6.dp)) {
                    scope.launch {
                        val g = withContext(Dispatchers.IO) { Prices.gold() }
                        if (g == null) toast(ctx, "Couldn't fetch the gold price") else {
                            val prem = premium.toDoubleOrNull() ?: 0.0
                            M.obj("settings").put("goldPremium", prem).put("goldPerGram", g * (1 + prem / 100)); M.persist(); toast(ctx, "Gold: ${inr(g * (1 + prem / 100))}/g")
                        }
                    }
                }
                Lab("Or a fixed value instead")
            }
            if (growth) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Amount invested ₹", principal, Modifier.weight(1f)) { principal = it }
                    NumField("Interest % p.a.", rate, Modifier.weight(1f)) { rate = it }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) { Lab("Start date"); GhostBtn(start?.let { shortDate(it.k()) + " " + it.year } ?: "Pick") { pickDate(ctx, start ?: LocalDate.now()) { start = it } } }
                    Column(Modifier.weight(1f)) { Lab("Maturity"); GhostBtn(maturity?.let { shortDate(it.k()) + " " + it.year } ?: "Optional") { pickDate(ctx, maturity ?: LocalDate.now().plusYears(1)) { maturity = it } } }
                }
                Text("Value grows from the amount, rate and dates (quarterly compounding for FDs). Or type the current value below to override.", color = p.mu, fontSize = 12.sp)
            }
            NumField("Current value ₹", value, hint = if (growth || kind == "gold") "optional" else "") { value = it }
            Lab("Nominee"); OutlinedTextField(value = nominee, onValueChange = { nominee = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Who it goes to") })
            Lab("Notes for family (where the documents are, contact person, account last 4)")
            OutlinedTextField(value = notes, onValueChange = { notes = it }, minLines = 2, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (orig != null) Text("Delete", color = p.bad, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { confirm(ctx, "Delete $name?", "Delete") { M.remove("assets", orig.str("id")); onClose() } }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                PrimaryBtn("Save") {
                    if (name.isBlank()) { toast(ctx, "Give it a name"); return@PrimaryBtn }
                    val vv = parseAmount(value) ?: 0.0; val gg = grams.toDoubleOrNull() ?: 0.0; val pp = parseAmount(principal) ?: 0.0
                    if (vv <= 0 && gg <= 0 && pp <= 0) { toast(ctx, "Enter a value"); return@PrimaryBtn }
                    if (kind == "gold") premium.toDoubleOrNull()?.let { M.obj("settings").put("goldPremium", it) }
                    val o = (orig?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", M.newId("s"))).put("kind", kind).put("name", name.trim()).put("value", vv)
                        .put("grams", gg).put("principal", pp).put("rate", rate.toDoubleOrNull() ?: 0.0).put("start", start?.k() ?: "").put("maturity", maturity?.k() ?: "")
                        .put("nominee", nominee.trim()).put("notes", notes).put("asOf", LocalDate.now().k())
                    M.put("assets", o); onClose()
                }
            }
        }
    }
}

// ================================================================ FRIENDS & FAMILY (advances)
@Composable
private fun People(ui: MUi) {
    val p = LocalPal.current
    val v = M.version.intValue
    val ps = remember(v) { M.people().map { it to MCalc.personBalance(it.str("id")) }.sortedByDescending { abs(it.second) } }
    TabScroll {
        CardBox(Modifier.padding(top = 6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat(inrShort(ps.filter { it.second > 0 }.sumOf { it.second }), "Owed to you", Modifier.weight(1f), GREEN)
                Stat(inrShort(-ps.filter { it.second < 0 }.sumOf { it.second }), "You owe", Modifier.weight(1f), RED)
            }
            Text("Money you lend to or borrow from friends and family. Linked to an account, it also moves that account's balance.", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp))
            PrimaryBtn("+ Add person", Modifier.padding(top = 10.dp)) { ui.person = "new" }
        }
        CardBox(Modifier.padding(top = 8.dp), pad = 4) {
            if (ps.isEmpty()) Text("No one yet.", color = p.mu, modifier = Modifier.padding(12.dp))
            ps.forEach { (pr, bal) ->
                Row(Modifier.fillMaxWidth().clickable { ui.person = pr.str("id") }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(pr.str("name"), 34)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(pr.str("name"), color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(pr.str("relation").ifEmpty { "Tap to see history" }, color = p.mu, fontSize = 11.5.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (abs(bal) < 0.5) "Settled" else inr(abs(bal)), color = if (bal > 0.5) GREEN else if (bal < -0.5) RED else p.mu, fontWeight = FontWeight.Bold)
                        if (abs(bal) >= 0.5) Text(if (bal > 0) "owes you" else "you owe", color = p.mu, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonSheet(key: String, ui: MUi, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = M.version.intValue
    val orig = remember(key, v) { M.person(key) }
    var name by remember { mutableStateOf(orig?.str("name") ?: "") }
    var phone by remember { mutableStateOf(orig?.str("phone") ?: "") }
    var relation by remember { mutableStateOf(orig?.str("relation") ?: "") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data ?: return@rememberLauncherForActivityResult
        try {
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
                if (c.moveToFirst()) { name = c.getString(0) ?: name; phone = c.getString(1) ?: phone }
            }
        } catch (e: Exception) { }
    }
    val history = remember(v, key) { M.txns().filter { it.str("person") == key }.sortedByDescending { it.str("date") } }
    val bal = if (orig != null) MCalc.personBalance(key) else 0.0
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text(if (orig == null) "Add person" else name, color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (orig != null) Text(if (abs(bal) < 0.5) "All settled" else if (bal > 0) "Owes you ${inr(bal)}" else "You owe ${inr(-bal)}",
                color = if (bal > 0.5) GREEN else if (bal < -0.5) RED else p.mu, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            GhostBtn("👤 Pick from contacts", Modifier.padding(top = 8.dp)) { try { pick.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) } catch (e: Exception) { } }
            Lab("Name"); OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) { Lab("Phone"); OutlinedTextField(value = phone, onValueChange = { phone = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)) }
                Column(Modifier.weight(1f)) { Lab("Relation"); OutlinedTextField(value = relation, onValueChange = { relation = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("friend, cousin…") }) }
            }
            BtnRow(Modifier.padding(top = 12.dp)) {
                PrimaryBtn("Save") {
                    if (name.isBlank()) { toast(ctx, "Enter a name"); return@PrimaryBtn }
                    val o = (orig?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", if (key == "new") M.newId("p") else key)).put("name", name.trim()).put("phone", phone.trim()).put("relation", relation.trim())
                    M.put("people", o); if (orig == null) onClose()
                }
                if (orig != null) {
                    GhostBtn("+ Lent / borrowed") { ui.txn = "new:lent:$key" }
                    if (bal > 0.5 && phone.isNotBlank()) GhostBtn("Remind on WhatsApp") {
                        val digits = phone.filter { it.isDigit() }.let { if (it.length == 10) "91$it" else it }
                        val msg = "Hi ${name.substringBefore(' ')}, a gentle reminder about the ${inr(bal)} from earlier. No rush, whenever it's convenient 🙂"
                        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$digits?text=" + Uri.encode(msg)))) } catch (e: Exception) { toast(ctx, "WhatsApp not found") }
                    }
                }
            }
            if (history.isNotEmpty()) {
                SectionLabel("History")
                history.forEach { t -> TxnRow(t) { ui.txn = t.str("id") } }
            }
            if (orig != null) Text("Delete person", color = p.bad, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp).clickable {
                confirm(ctx, "Delete $name? Their entries stay in your transactions.", "Delete") { M.remove("people", key); onClose() }
            })
        }
    }
}

// ================================================================ REPORTS
@Composable
private fun Reports() {
    val p = LocalPal.current
    val v = M.version.intValue
    var ym by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val month = YearMonth.parse(ym)
    val months = remember(v) { (11 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) } }
    val data = remember(v) { months.map { MCalc.month(it) } }
    val m = remember(v, ym) { MCalc.month(month) }
    TabScroll {
        SectionLabel("Income vs spending · 12 months")
        CardBox {
            val max = data.maxOf { maxOf(it.income, it.expense) }.coerceAtLeast(1.0)
            Canvas(Modifier.fillMaxWidth().height(160.dp)) {
                val n = data.size; val w = size.width / n; val h = size.height - 18.dp.toPx()
                data.forEachIndexed { i, d ->
                    val bw = w * 0.32f
                    val hi = (d.income / max * h).toFloat(); val he = (d.expense / max * h).toFloat()
                    drawRoundRect(GREEN, Offset(i * w + w * 0.14f, h - hi), Size(bw, hi), androidx.compose.ui.geometry.CornerRadius(3f, 3f))
                    drawRoundRect(p.ac, Offset(i * w + w * 0.14f + bw + 2f, h - he), Size(bw, he), androidx.compose.ui.geometry.CornerRadius(3f, 3f))
                    drawLabel(months[i].month.getDisplayName(TextStyle.NARROW, Locale.ENGLISH), i * w + w / 2, size.height - 2f, p.mu, 10.sp.toPx())
                }
            }
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) { Legend(GREEN, "Income"); Legend(p.ac, "Spending") }
            val totI = data.sumOf { it.income }; val totE = data.sumOf { it.expense }
            Text("12 months: earned ${inrShort(totI)}, spent ${inrShort(totE)}, saved ${if (totI > 0) Math.round((totI - totE) / totI * 100) else 0}%", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
        }
        SectionLabel("Savings rate")
        CardBox { Bars(months.map { it.month.getDisplayName(TextStyle.NARROW, Locale.ENGLISH) }, data.map { if (it.income > 0) maxOf(0.0, it.rate) else 0.0 }, GREEN, 130) }
        MonthPicker(month) { ym = it.toString() }
        SectionLabel("Where it went · ${ymLabel(month)}")
        CardBox {
            if (m.byCat.isEmpty()) Text("No spending recorded.", color = p.mu)
            val top = m.byCat.entries.sortedByDescending { it.value }
            top.forEach { (k, x) ->
                val c = M.cat(k)
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text("${c.emoji} ${c.name}", color = p.tx, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text("${inr(x)} · ${Math.round(x / m.expense * 100)}%", color = p.mu, fontSize = 12.5.sp)
                }
                UseBar((x / (top.firstOrNull()?.value ?: 1.0)).toFloat(), GROUP_COL[c.group] ?: p.ac)
            }
        }
        if (m.incomeByCat.isNotEmpty()) {
            SectionLabel("Income sources · ${ymLabel(month)}")
            CardBox {
                val passive = m.incomeByCat.filterKeys { M.cat(it).group == "passive" }.values.sum()
                Text("Passive income: ${if (m.income > 0) Math.round(passive / m.income * 100) else 0}% of total", color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                m.incomeByCat.entries.sortedByDescending { it.value }.forEach { (k, x) ->
                    val c = M.cat(k)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("${c.emoji} ${c.name}", color = p.tx, fontSize = 13.sp, modifier = Modifier.weight(1f)); Text(inr(x), color = p.mu, fontSize = 12.5.sp) }
                }
            }
        }
        val snaps = remember(v) { M.obj("snapshots").let { o -> o.keys().asSequence().toList().sorted().map { it to o.getJSONObject(it).optDouble("net") } } }
        if (snaps.size >= 2) {
            SectionLabel("Net worth history")
            CardBox { Bars(snaps.takeLast(12).map { it.first.substring(5) }, snaps.takeLast(12).map { maxOf(0.0, it.second / 100000.0) }, Color(0xFF7C3AED), 150)
                Text("In lakhs (₹). Recorded once a month when you open Money.", color = p.mu, fontSize = 11.5.sp) }
        }
    }
}

// ================================================================ editors: transaction, account, import
@Composable
private fun TxnSheet(key: String, ui: MUi, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val orig = remember(key) { if (key.startsWith("new")) null else M.txns().firstOrNull { it.str("id") == key } }
    val parts = key.split(':')
    var type by remember { mutableStateOf(orig?.str("type") ?: parts.getOrNull(1) ?: "expense") }
    var amount by remember { mutableStateOf(orig?.optDouble("amount")?.let { num0(it) } ?: "") }
    val accs = M.accounts()
    var account by remember { mutableStateOf(orig?.str("account") ?: accs.firstOrNull { it.str("type") == "bank" }?.str("id") ?: accs.firstOrNull()?.str("id") ?: "") }
    var to by remember { mutableStateOf(orig?.str("to") ?: accs.firstOrNull { it.str("id") != account }?.str("id") ?: "") }
    var cat by remember { mutableStateOf(orig?.str("cat") ?: if (type == "income") "salary" else "groceries") }
    var person by remember { mutableStateOf(orig?.str("person") ?: parts.getOrNull(2) ?: "") }
    var date by remember { mutableStateOf(orig?.str("date")?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } } ?: LocalDate.now()) }
    var note by remember { mutableStateOf(orig?.str("note") ?: "") }
    var newPerson by remember { mutableStateOf("") }
    val lend = type in setOf("lent", "gotback", "borrowed", "repaid")
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text(if (orig == null) "Add" else "Edit", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TXN_TYPES.forEach { (k, l) -> ChipToggle(l, type == k) { type = k; if (k == "income" && M.cat(cat).kind != "income") cat = "salary"; if (k == "expense" && M.cat(cat).kind != "expense") cat = "groceries" } }
            }
            OutlinedTextField(value = amount, onValueChange = { amount = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, color = p.tx), placeholder = { Text("₹0", fontSize = 26.sp) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            parseAmount(amount)?.takeIf { amount.contains('+') || amount.contains('-') }?.let { Text("= ${inr(it, true)}", color = p.mu, fontSize = 13.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectField(if (type == "transfer") "From" else if (lend) "Account (optional)" else "Account", (if (lend) listOf("" to "Not linked") else emptyList()) + accs.map { it.str("id") to it.str("name") }, account, Modifier.weight(1f)) { account = it }
                if (type == "transfer") SelectField("To", accs.map { it.str("id") to it.str("name") }, to, Modifier.weight(1f)) { to = it }
            }
            if (type == "expense" || type == "income") {
                Lab("Category")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    M.cats().filter { it.kind == type }.forEach { c -> ChipToggle("${c.emoji} ${c.name}", cat == c.id, GROUP_COL[c.group] ?: p.ac) { cat = c.id } }
                }
            }
            if (lend) {
                Lab(when (type) { "lent" -> "Lent to"; "gotback" -> "Got back from"; "borrowed" -> "Borrowed from"; else -> "Paid back to" })
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    M.people().forEach { pr -> ChipToggle(pr.str("name"), person == pr.str("id")) { person = pr.str("id") } }
                }
                Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = newPerson, onValueChange = { newPerson = it }, singleLine = true, modifier = Modifier.weight(1f), placeholder = { Text("or new person's name") })
                    Spacer(Modifier.width(6.dp))
                    GhostBtn("Add") { if (newPerson.isNotBlank()) { val id = M.newId("p"); M.put("people", JSONObject().put("id", id).put("name", newPerson.trim())); person = id; newPerson = "" } }
                }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) { Lab("Note / payee"); OutlinedTextField(value = note, onValueChange = { note = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                Column { Lab("Date"); GhostBtn(if (date == LocalDate.now()) "Today" else shortDate(date.k())) { pickDate(ctx, date) { date = it } } }
            }
            orig?.str("desc")?.takeIf { it.isNotEmpty() }?.let { Text("Bank: $it", color = p.mu, fontSize = 11.5.sp, modifier = Modifier.padding(top = 6.dp)) }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (orig != null) Text("Delete", color = p.bad, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { confirm(ctx, "Delete this entry?", "Delete") { M.remove("txns", orig.str("id")); onClose() } }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                PrimaryBtn("Save") {
                    val a = parseAmount(amount)
                    when {
                        a == null || a <= 0 -> { toast(ctx, "Enter an amount"); return@PrimaryBtn }
                        !lend && account.isEmpty() -> { toast(ctx, "Add an account first"); return@PrimaryBtn }
                        type == "transfer" && (to.isEmpty() || to == account) -> { toast(ctx, "Pick two different accounts"); return@PrimaryBtn }
                        lend && person.isEmpty() -> { toast(ctx, "Pick or add the person"); return@PrimaryBtn }
                    }
                    val o = (orig?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", M.newId("t")).put("source", "manual")).put("type", type).put("amount", a!!)
                        .put("account", account).put("to", if (type == "transfer") to else "").put("cat", if (type == "expense" || type == "income") cat else "")
                        .put("person", if (lend) person else "").put("date", date.k()).put("note", note.trim())
                    if (orig != null && orig.str("source") == "import" && orig.str("cat") != cat && (type == "expense" || type == "income")) StatementImport.learn(orig.str("desc"), type, cat)
                    M.put("txns", o)
                    if (type == "expense") MCalc.budgetUse(cat, YearMonth.from(date))?.let { (used, lim) ->
                        if (used > lim) toast(ctx, "⚠ ${M.cat(cat).name}: ${inr(used - lim)} over this month's budget")
                        else if (used >= lim * 0.8) toast(ctx, "${M.cat(cat).name}: ${Math.round(used / lim * 100)}% of budget used")
                    }
                    onClose()
                }
            }
        }
    }
}

@Composable
private fun AccountSheet(key: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val orig = remember(key) { if (key.startsWith("new")) null else M.account(key) }
    var name by remember { mutableStateOf(orig?.str("name") ?: "") }
    var type by remember { mutableStateOf(orig?.str("type") ?: key.split(':').getOrNull(1) ?: "bank") }
    var last4 by remember { mutableStateOf(orig?.str("last4") ?: "") }
    var opening by remember { mutableStateOf(orig?.optDouble("opening")?.let { num0(abs(it)) } ?: "") }
    var openDate by remember { mutableStateOf(orig?.str("openingDate")?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } } ?: LocalDate.now()) }
    var nominee by remember { mutableStateOf(orig?.str("nominee") ?: "") }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text(if (orig == null) "Add account" else name, color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ACCT_TYPES.forEach { (k, l) -> ChipToggle(l, type == k) { type = k } }
            }
            Lab("Name"); OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(when (type) { "cash" -> "Cash"; "card" -> "e.g. HDFC Regalia"; "wallet" -> "e.g. Paytm"; else -> "e.g. HDFC Savings" }) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (type != "cash") Column(Modifier.weight(1f)) { Lab("Last 4 digits"); OutlinedTextField(value = last4, onValueChange = { last4 = it.filter { c -> c.isDigit() }.take(4) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) }
                NumField(if (type == "card") "Amount due ₹" else "Balance ₹", opening, Modifier.weight(1f)) { opening = it }
            }
            Lab("Balance at the start of")
            GhostBtn(openDate.nice() + " " + openDate.year) { pickDate(ctx, openDate) { openDate = it } }
            Text("Entries from this day on move the balance. Importing an older statement? Set this to the statement's first day and enter its opening balance.", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            if (type == "bank") { Lab("Nominee"); OutlinedTextField(value = nominee, onValueChange = { nominee = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            Text("Only the last 4 digits are stored, never full account or card numbers.", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (orig != null) Text(if (M.txns().any { it.str("account") == key || it.str("to") == key }) "Archive" else "Delete", color = p.bad, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                    if (M.txns().any { it.str("account") == key || it.str("to") == key }) confirm(ctx, "Archive $name? It's hidden but its history stays.", "Archive") { M.put("accounts", JSONObject(orig.toString()).put("archived", true)); onClose() }
                    else confirm(ctx, "Delete $name?", "Delete") { M.remove("accounts", key); onClose() }
                }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                PrimaryBtn("Save") {
                    if (name.isBlank()) { toast(ctx, "Name the account"); return@PrimaryBtn }
                    val ob = (parseAmount(opening) ?: 0.0).let { if (type == "card") -abs(it) else it }
                    val o = (orig?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", M.newId("a"))).put("name", name.trim()).put("type", type).put("last4", last4)
                        .put("opening", ob).put("openingDate", openDate.k()).put("nominee", nominee.trim())
                    M.put("accounts", o); onClose()
                }
            }
        }
    }
}

@Composable
private fun ImportSheet(onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var table by remember { mutableStateOf<StatementImport.Table?>(null) }
    var map by remember { mutableStateOf<StatementImport.Map?>(null) }
    var account by remember { mutableStateOf(M.accounts().firstOrNull { it.str("type") == "bank" }?.str("id") ?: M.accounts().firstOrNull()?.str("id") ?: "") }
    val lines = remember { mutableStateListOf<StatementImport.Line>() }
    var tick by remember { mutableIntStateOf(0) }
    fun rebuild() { val t = table; val m = map; lines.clear(); if (t != null && m != null && account.isNotEmpty()) lines.addAll(StatementImport.lines(t, m, account)); tick++ }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val t = withContext(Dispatchers.IO) { try { StatementImport.read(ctx, uri) } catch (e: Exception) { StatementImport.Table(emptyList()) } }
            if (t == null) { toast(ctx, "Old .xls files can't be read. Open it in Excel or Google Sheets and save as CSV or .xlsx."); return@launch }
            table = t; map = StatementImport.detect(t)
            if (map == null) toast(ctx, "Couldn't find the date / description / amount columns. Pick them below.")
            rebuild()
        }
    }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp)) {
            Text("Import bank statement", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Download the statement from net banking as CSV or Excel (.xlsx). Password-protected PDFs and old .xls files aren't supported. Rows already imported are skipped.",
                color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(vertical = 6.dp))
            SelectField("Into account", M.accounts().map { it.str("id") to it.str("name") }, account) { account = it; rebuild() }
            PrimaryBtn(if (table == null) "Choose file" else "Choose another file", Modifier.padding(top = 10.dp)) {
                pickFile.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream", "*/*"))
            }
            val t = table
            if (t != null) {
                val hdr = map?.header ?: t.rows.indexOfFirst { it.size >= 4 }.coerceAtLeast(0)
                val cols = (t.rows.getOrNull(hdr) ?: emptyList()).mapIndexed { i, c -> i.toString() to (c.ifBlank { "Column ${i + 1}" }) }
                fun opt(label: String, cur: Int, set: (Int) -> Unit) = Triple(label, cur, set)
                SectionLabel("Columns")
                val m0 = map ?: StatementImport.Map(hdr, -1, -1, -1, -1, -1, -1)
                Text("Header row ${m0.header + 1} of ${t.rows.size}", color = p.mu, fontSize = 12.sp)
                listOf(opt("Date", m0.date) { map = m0.copy(date = it) }, opt("Description", m0.desc) { map = m0.copy(desc = it) },
                    opt("Withdrawal / debit", m0.debit) { map = m0.copy(debit = it) }, opt("Deposit / credit", m0.credit) { map = m0.copy(credit = it) },
                    opt("Single amount column", m0.amount) { map = m0.copy(amount = it) }, opt("Dr/Cr column", m0.drcr) { map = m0.copy(drcr = it) }).forEach { (l, c, set) ->
                    SelectField(l, listOf("-1" to "—") + cols, c.toString()) { set(it.toInt()); rebuild() }
                }
                if (lines.isNotEmpty()) {
                    val fresh = lines.count { !it.skip }
                    SectionLabel("$fresh new of ${lines.size} rows" + if (lines.size - fresh > 0) " · ${lines.size - fresh} already imported" else "")
                    lines.take(150).forEachIndexed { i, l ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(10.dp)).background(if (l.skip) p.sf2.copy(alpha = 0.5f) else p.sf2).padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${shortDate(l.date.k())} · ${StatementImport.payee(l.desc)}", color = if (l.skip) p.mu else p.tx, fontSize = 13.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text((if (l.income) "+" else "−") + inr(l.amount).removePrefix("−"), color = if (l.income) GREEN else p.tx, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                            if (!l.skip) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (l.type == "transfer") Text("🔁 Cash withdrawal → Cash", color = p.mu, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                else SelectField("", M.cats().filter { it.kind == (if (l.income) "income" else "expense") }.map { it.id to "${it.emoji} ${it.name}" }, l.cat, Modifier.weight(1f)) {
                                    lines[i] = l.copy(cat = it); StatementImport.learn(l.desc, if (l.income) "income" else "expense", it); tick++
                                }
                                Text("  Skip", color = p.mu, fontSize = 12.sp, modifier = Modifier.clickable { lines[i] = l.copy(skip = true); tick++ })
                            }
                        }
                    }
                    if (lines.size > 150) Text("Showing the first 150; all ${lines.size} will be imported.", color = p.mu, fontSize = 12.sp)
                    PrimaryBtn("Import $fresh transactions", Modifier.padding(top = 12.dp)) {
                        val n = StatementImport.commit(lines.toList(), account); M.persist(); toast(ctx, "Imported $n transactions"); onClose()
                    }
                } else if (map != null) Text("No transactions found with these columns.", color = p.warn, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
            if (tick < 0) Spacer(Modifier.height(0.dp))
        }
    }
}
