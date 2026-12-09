@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.dayroutine.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime

data class NowInfo(val cur: Act?, val pct: Int, val left: Int, val next: Act?, val nm: Int)

fun nowInfo(): NowInfo {
    val d = LocalDate.now(); val nm = nowMin(); val acts = Repo.acts(d)
    var best: Act? = null; var be = Int.MAX_VALUE
    for (a in acts) { val el = ((nm - tm(a.start)) % 1440 + 1440) % 1440; if (el < a.minutes && el < be) { be = el; best = a } }
    val next = acts.firstOrNull { tm(it.start) > nm } ?: Repo.acts(d.plusDays(1)).firstOrNull()
    val b = best
    return if (b == null) NowInfo(null, 0, 0, next, nm) else NowInfo(b, be * 100 / maxOf(1, b.minutes), b.minutes - be, next, nm)
}

sealed class TRow {
    class Block(val a: Act) : TRow()
    class Gap(val from: String, val to: String, val mins: Int, val overlap: Boolean) : TRow()
}

fun timelineRows(acts: List<Act>): List<TRow> {
    val out = mutableListOf<TRow>()
    acts.forEachIndexed { i, a ->
        out += TRow.Block(a)
        val nx = acts.getOrNull(i + 1); val end = tm(a.start) + a.minutes
        if (nx != null && end < 1440) {
            val g = tm(nx.start) - end
            if (g > 0) out += TRow.Gap(a.end, nx.start, g, false) else if (g < 0) out += TRow.Gap(a.end, nx.start, -g, true)
        }
    }
    return out
}

fun greet(): String { val h = LocalTime.now().hour; return if (h < 5) "Good night" else if (h < 12) "Good morning" else if (h < 17) "Good afternoon" else if (h < 21) "Good evening" else "Good night" }

@Composable
fun TodayScreen(act: MainActivity, nav: Nav) {
    val p = LocalPal.current
    val v = Repo.version.intValue
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); tick++ } }
    val sel = nav.day
    val now = LocalDate.now()
    val isToday = sel == now
    val info = remember(v, sel, tick) { Repo.dayInfo(sel) }
    val acts = remember(v, sel, tick) { Repo.acts(sel) }
    val rows = remember(acts) { timelineRows(acts) }
    val n = remember(v, tick) { nowInfo() }
    var editId by remember { mutableStateOf<String?>(null) }
    var prefill by remember { mutableStateOf<Pair<String, String>?>(null) }
    var logId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(nav.logReq) { nav.logReq?.let { (d, id) -> nav.day = d; logId = id; nav.logReq = null } }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 100.dp)) {
            item {
                Column(Modifier.padding(start = 4.dp, top = 12.dp, bottom = 8.dp)) {
                    Text(greet() + Mods.name.takeIf { it.isNotBlank() }?.let { ", ${it.substringBefore(' ')}" }.orEmpty(), color = p.mu, fontSize = 13.sp)
                    Text("${now.dowLong()}, ${now.dayOfMonth} ${now.mon()}", color = p.tx, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                }
            }
            item { Hero(n) }
            item { Banners(act, nav) }
            if (Mods.on("calendar")) item { TodayEvents(act, nav) }
            item { DayStrip(nav) }
            item { DayHead(sel, info, isToday) }
            item { Overview(acts, sel, if (isToday) n.nm else null, nav) }
            if (!sel.isAfter(now)) item { HabitsToday(sel) }
            item {
                val hint = (if (sel.isBefore(now)) "Tap “Log it” on a block to record what you actually did. " else "") +
                    (if (info.custom) "Changes on this date don't touch your template." else "Tap an activity to change it for this date only.")
                Text(hint, color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(6.dp))
            }
            items(rows) { r ->
                when (r) {
                    is TRow.Block -> BlockRow(r.a, sel, n, isToday, nav, onEdit = { prefill = null; editId = r.a.id }, onLog = { logId = r.a.id })
                    is TRow.Gap -> GapRow(r) { prefill = r.from to r.to; editId = "" }
                }
            }
            if (rows.isEmpty()) item { Text("No activities yet. Tap + to add one.", color = p.mu, modifier = Modifier.padding(30.dp)) }
            item { BottomActions(sel, info) }
        }
        FloatingActionButton(onClick = { prefill = null; editId = "" }, containerColor = p.ac, contentColor = p.acTx,
            shape = RoundedCornerShape(18.dp), modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp)) {
            Icon(Ico.plus, "Add activity")
        }
    }
    editId?.let { id -> ActivitySheet(sel, id, prefill) { editId = null } }
    logId?.let { id -> LogSheet(sel, id) { logId = null } }
}

@Composable
private fun Hero(n: NowInfo) {
    val cu = n.cur
    val c = cu?.let { cat(it.cat) }
    val base = c?.color ?: Color(0xFF64748B)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(22.dp))
        .background(Brush.linearGradient(listOf(lerp(base, Color.White, 0.12f), lerp(base, Color.Black, 0.30f)))).padding(16.dp)) {
        Text(if (cu != null) "NOW · ${cu.start} – ${cu.end}" else "RIGHT NOW", color = Color.White.copy(alpha = 0.88f),
            fontSize = 11.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Row(Modifier.padding(top = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(c?.emoji ?: "☕", fontSize = 28.sp)
            Spacer(Modifier.width(10.dp))
            Text(cu?.name ?: "Unplanned time", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp)
        }
        if (cu != null) {
            Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.28f))) {
                Box(Modifier.fillMaxWidth(n.pct / 100f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(Color.White))
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("${n.pct}% done", color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("${hm(n.left)} left", color = Color.White, fontSize = 13.sp)
            }
        }
        n.next?.let { nx ->
            HorizontalDivider(Modifier.padding(top = 12.dp, bottom = 10.dp), color = Color.White.copy(alpha = 0.25f))
            val inMin = ((tm(nx.start) - n.nm) % 1440 + 1440) % 1440
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Next  ", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                Text("${cat(nx.cat).emoji} ${nx.name}", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${nx.start} · in ${hm(inMin)}", color = Color.White, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun Banner(title: String, sub: String, action: String, accent: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    val bg = if (accent) p.acT else Color(0x1FF59E0B)
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(16.dp)).background(bg).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = p.tx, fontSize = 12.5.sp)
        }
        Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = p.ac, contentColor = p.acTx),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) { Text(action, fontSize = 13.sp) }
    }
}

@Composable
private fun Banners(act: MainActivity, nav: Nav) {
    val v = Repo.version.intValue
    val s = Repo.settings()
    if (s.optBoolean("paused")) Banner("⏸ Alerts are paused", "No reminders or alarms will ring.", "Resume", accent = true) {
        s.put("paused", false); toast(act, Repo.save())
    }
    val miss = remember(v) { Perms.missing(act) }
    if (miss > 0) Banner("⚠ Alarms may not ring", "$miss setting${if (miss > 1) "s" else ""} still need${if (miss > 1) "" else "s"} your OK.", "Fix") {
        nav.tab = Tab.MORE; nav.more = "settings"
    }
    val smsWish = remember(v) { Repo.events().objs().any { it.optJSONObject("wish")?.let { w -> w.optBoolean("on") && w.str("channel") == "sms" } == true } }
    if (smsWish && !Perms.has(act, android.Manifest.permission.SEND_SMS)) Banner("💬 Wishes can't send", "SMS permission is off, so automatic wishes will fail.", "Fix") {
        nav.tab = Tab.MORE; nav.more = "settings"
    }
}

@Composable
private fun TodayEvents(act: MainActivity, nav: Nav) {
    val p = LocalPal.current
    val v = Repo.version.intValue
    val d = LocalDate.now()
    val evs = remember(v) { Repo.events().objs() }
    val today = evs.filter { Scheduler.occurs(it, d) }
    val tmr = evs.filter { Scheduler.occurs(it, d.plusDays(1)) && it.str("type") in setOf("birthday", "anniversary") }
    val phone = remember(v) { PhoneCal.on(act, d) }
    if (today.isEmpty() && tmr.isEmpty() && phone.isEmpty()) return
    SectionLabel("Today's events")
    CardBox(pad = 4) {
        today.forEach { EventRow(act, it, d, null) { nav.tab = Tab.CALENDAR } }
        phone.forEach { pe ->
            val t = if (pe.allDay) "All day" else "${hhmmOf(pe.begin)}–${hhmmOf(pe.end)}"
            ERow("📅", Color(0xFF64748B), pe.title, "$t${if (pe.cal.isNotEmpty()) " · " + pe.cal else ""}", null) {}
        }
        tmr.forEach { EventRow(act, it, d.plusDays(1), "Tomorrow") { nav.tab = Tab.CALENDAR } }
    }
}

fun hhmmOf(ms: Long): String { val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime(); return hhmm(t.hour * 60 + t.minute) }

@Composable
private fun EventRow(act: MainActivity, e: JSONObject, d: LocalDate, tag: String?, onClick: () -> Unit) {
    val t = etype(e.str("type"))
    var sub = e.str("time").ifEmpty { "All day" }
    e.str("end").takeIf { Regex("^\\d{2}:\\d{2}$").matches(it) && sub != "All day" }?.let { sub += "–$it" }
    if (e.str("repeat") == "yearly" && !e.optBoolean("noYear")) {
        val age = try { d.year - LocalDate.parse(e.str("date")).year } catch (x: Exception) { 0 }
        if (age > 0) sub += if (e.str("type") == "birthday") " · turns $age" else " · ${age} years"
    }
    val w = e.optJSONObject("wish")
    val badge = tag ?: if (w != null && w.optBoolean("on")) {
        when (Wishes.status(act, e.str("id"), d.k())) {
            "sent" -> "✓ Wish sent"; "sending" -> "Sending…"; "failed" -> "⚠ Not sent"; "skipped" -> "Won't send"; "notified" -> "✓ Reminded"
            else -> (if (w.str("channel") == "sms") "💬 " else "🟢 ") + w.str("time", "00:05")
        }
    } else null
    ERow(t.emoji, t.color, e.str("title"), sub, badge, onClick)
}

@Composable
private fun ERow(emoji: String, color: Color, title: String, sub: String, badge: String?, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(color.copy(alpha = if (p.dark) 0.19f else 0.12f)), contentAlignment = Alignment.Center) {
            Text(emoji, fontSize = 19.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, color = p.mu, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (badge != null) Pill(badge)
    }
}

@Composable
private fun DayStrip(nav: Nav) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val t = LocalDate.now()
    val ov = Repo.overrides()
    val state = rememberLazyListState(initialFirstVisibleItemIndex = 2)
    LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
        items((-3..9).toList()) { i ->
            val d = t.plusDays(i.toLong())
            DayChip(when (i) { 0 -> "Today"; -1 -> "Yest."; else -> d.dow() }, d.dayOfMonth.toString(), d == nav.day, ov.has(d.k()), i < 0) { nav.day = d }
        }
        item {
            val far = nav.day.isAfter(t.plusDays(9)) || nav.day.isBefore(t.minusDays(3))
            DayChip(if (far) nav.day.mon() else "More", if (far) nav.day.dayOfMonth.toString() else "📅", far, false, false) {
                pickDate(ctx, nav.day) { nav.day = it }
            }
        }
    }
}

@Composable
private fun DayChip(label: String, num: String, on: Boolean, cust: Boolean, dim: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.width(52.dp).height(66.dp).alpha(if (dim && !on) 0.6f else 1f).clip(shape).background(if (on) p.ac else p.sf)
        .border(1.dp, if (on) p.ac else p.line, shape).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, color = if (on) p.acTx.copy(alpha = 0.85f) else p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(num, color = if (on) p.acTx else p.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
        if (cust) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 7.dp).size(5.dp).clip(CircleShape).background(if (on) p.acTx else p.warn))
    }
}

@Composable
private fun DayHead(sel: LocalDate, info: Repo.DayInfo, isToday: Boolean) {
    val p = LocalPal.current
    val now = LocalDate.now()
    val title = when (sel) { now -> "Today"; now.plusDays(1) -> "Tomorrow"; now.minusDays(1) -> "Yesterday"; else -> sel.dowLong() }
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = p.tx, fontSize = 19.sp, fontWeight = FontWeight.Bold)
        Text("  ${sel.dayOfMonth} ${sel.mon()}", color = p.mu, fontSize = 13.sp, modifier = Modifier.weight(1f))
        if (info.custom) Pill("✎ Edited · ${info.label}", fg = p.warn, bg = Color(0x22F59E0B)) else Pill("${info.label} plan")
    }
}

@Composable
private fun Overview(acts: List<Act>, sel: LocalDate, nm: Int?, nav: Nav) {
    val p = LocalPal.current
    val v = Repo.version.intValue
    CardBox {
        Canvas(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp)).background(p.sf2)) {
            acts.forEach { a ->
                val s = tm(a.start); val d = a.minutes; val col = cat(a.cat).color
                fun seg(x0: Int, w: Int) = drawRect(col, topLeft = Offset(size.width * x0 / 1440f, 0f), size = Size(size.width * w / 1440f, size.height))
                if (s + d <= 1440) seg(s, d) else { seg(s, 1440 - s); seg(0, s + d - 1440) }
            }
            if (nm != null) drawRect(p.tx, topLeft = Offset(size.width * nm / 1440f - 1.5f, 0f), size = Size(3f, size.height))
        }
        Row(Modifier.fillMaxWidth().padding(top = 5.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("00:00", "06:00", "12:00", "18:00", "24:00").forEach { Text(it, color = p.mu, fontSize = 10.sp) }
        }
        val totals = acts.groupBy { it.cat }.mapValues { e -> e.value.sumOf { it.minutes } }.entries.sortedByDescending { it.value }
        FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            totals.forEach { (k, m) ->
                val c = cat(k)
                Row(Modifier.clip(RoundedCornerShape(20.dp)).background(c.color.copy(alpha = if (p.dark) 0.19f else 0.12f))
                    .padding(start = 7.dp, end = 9.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(c.color); Spacer(Modifier.width(5.dp))
                    Text("${c.name} ", color = p.tx, fontSize = 12.sp)
                    Text(hm(m), color = p.tx, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        val total = acts.sumOf { it.minutes }
        Text(if (total == 1440) "✓ Full 24 hours planned" else "${hm(total)} of 24h planned — ${if (total < 1440) "some gaps" else "some overlap"}",
            color = if (total == 1440) p.ok else p.warn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
        if (!sel.isAfter(LocalDate.now()) && acts.any { it.track }) {
            val st = remember(v, sel) { Track.stats(Track.rows(sel)) }
            HorizontalDivider(Modifier.padding(top = 10.dp, bottom = 8.dp), color = p.line)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📊 ${if (sel == LocalDate.now()) "So far" else "Logged"}: ", color = p.tx, fontSize = 12.5.sp)
                Text(if (st.planned > 0) "${st.pct}%" else "–", color = pctCol(st.pct, p), fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                Text(" · ${hm(st.actual)} of ${hm(st.planned)}" + (if (st.none > 0) " · ${st.none} to log" else ""), color = p.tx, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                Text("Report ›", color = p.ac, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { nav.tab = Tab.MORE; nav.more = "rep" })
            }
        }
    }
}

fun pctCol(pct: Int, p: Pal): Color = if (pct >= 80) p.ok else if (pct >= 50) p.warn else p.bad

@Composable
private fun BlockRow(a: Act, sel: LocalDate, n: NowInfo, isToday: Boolean, nav: Nav, onEdit: () -> Unit, onLog: () -> Unit) {
    val p = LocalPal.current
    val c = cat(a.cat)
    val isCur = isToday && n.cur?.id == a.id
    val st = tm(a.start); val d = a.minutes
    val past = isToday && !isCur && st + d <= n.nm
    val tint = c.color.copy(alpha = if (p.dark) 0.19f else 0.12f)
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Column(Modifier.width(44.dp).padding(top = 11.dp).alpha(if (past) 0.5f else 1f), horizontalAlignment = Alignment.End) {
            Text(a.start, color = p.tx, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(a.end, color = p.mu, fontSize = 11.5.sp)
        }
        Box(Modifier.width(22.dp).fillMaxHeight()) {
            Box(Modifier.align(Alignment.TopCenter).width(2.dp).fillMaxHeight().background(p.line))
            Box(Modifier.align(Alignment.TopCenter).padding(top = if (isCur) 13.dp else 15.dp).size(if (isCur) 16.dp else 12.dp)
                .clip(CircleShape).background(c.color).border(3.dp, p.bg, CircleShape))
        }
        Box(Modifier.weight(1f).padding(vertical = 4.dp).heightIn(min = (58 + minOf(d, 600) * 0.2f).dp).alpha(if (past) 0.5f else 1f)
            .clip(shape).background(tint).then(if (isCur) Modifier.border(2.dp, c.color, shape) else Modifier)
            .drawBehind { drawRect(c.color, size = Size(4.dp.toPx(), size.height)) }.clickable(onClick = onEdit)) {
            Row(Modifier.padding(start = 14.dp, end = 10.dp, top = 11.dp, bottom = 12.dp)) {
                Text(c.emoji, fontSize = 21.sp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(a.name, color = p.tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp)
                    Text("${hm(d)} · ${c.name}", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                    if (isCur) Text("● Now · ${hm(n.left)} left", color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 7.dp).clip(RoundedCornerShape(9.dp)).background(c.color).padding(horizontal = 9.dp, vertical = 3.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LogChip(a, sel, onLog)
                        if (a.cat == "health" && Mods.on("workout") && !sel.isAfter(LocalDate.now())) Chip("💪 Workout ›", p.ac) { nav.tab = Tab.WORKOUT }
                    }
                }
                if (a.alert != "off") Text((if (a.alert == "alarm") "⏰ " else "🔔 ") + (if (a.lead > 0) "${a.lead}m before" else if (a.alert == "alarm") "Alarm" else "Reminder"),
                    color = p.tx, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(p.sf).padding(horizontal = 8.dp, vertical = 4.dp))
            }
            if (isCur) Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.Gray.copy(alpha = 0.18f))) {
                Box(Modifier.fillMaxWidth(n.pct / 100f).fillMaxHeight().background(c.color))
            }
        }
    }
}

@Composable
private fun Chip(t: String, color: Color, dashed: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    Text(t, color = color, fontSize = 11.5.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(9.dp)).background(p.sf)
            .border(1.dp, if (dashed) color else p.line, RoundedCornerShape(9.dp)).clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp))
}

@Composable
private fun LogChip(a: Act, sel: LocalDate, onLog: () -> Unit) {
    if (!a.track) return
    val p = LocalPal.current
    val e = Track.entry(sel, a.id)
    if (e != null) {
        val st = e.str("status"); val m = e.optInt("mins")
        val (t, col) = when (st) {
            "done" -> "✓ ${hm(m)}" to p.ok
            "partial" -> "½ ${hm(m)} of ${hm(e.optInt("planned", a.minutes))}" to p.warn
            else -> "✗ Skipped" to p.bad
        }
        Chip(t, col, onClick = onLog)
        return
    }
    if (sel.isBefore(Track.since()) || epochAt(sel, tm(a.start)) > System.currentTimeMillis()) return
    Chip(if (epochAt(sel, tm(a.start) + a.minutes) <= System.currentTimeMillis()) "Log it" else "Log", p.ac, dashed = true, onClick = onLog)
}

@Composable
private fun GapRow(g: TRow.Gap, onAdd: () -> Unit) {
    val p = LocalPal.current
    val col = if (g.overlap) p.bad else p.line
    Row(Modifier.fillMaxWidth()) {
        Spacer(Modifier.width(66.dp))
        Row(Modifier.weight(1f).padding(vertical = 4.dp).drawBehind {
            drawRoundRect(col, style = Stroke(width = 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                cornerRadius = CornerRadius(12.dp.toPx()))
        }.then(if (g.overlap) Modifier else Modifier.clickable(onClick = onAdd)).padding(horizontal = 12.dp, vertical = 8.dp)) {
            if (g.overlap) Text("⚠ Overlaps the next activity by ${hm(g.mins)}", color = p.bad, fontSize = 12.sp)
            else {
                Text("Free · ${hm(g.mins)}", color = p.mu, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text("+ Add", color = p.ac, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun BottomActions(sel: LocalDate, info: Repo.DayInfo) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            OutlinedButton(onClick = { open = true }) { Text("Use another schedule…", color = p.tx) }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                Repo.scheduleList().forEach { (id, name) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { open = false; Repo.applySchedule(sel, id); toast(ctx, Repo.save()) })
                }
            }
        }
        if (info.custom) TextButton(onClick = {
            confirm(ctx, "Discard changes for this date and go back to the template?", "Reset") {
                Repo.overrides().remove(sel.k()); toast(ctx, Repo.save())
            }
        }) { Text("Reset day", color = p.bad) }
    }
}

// ---------------------------------------------------------------- sheets
@Composable
fun ActivitySheet(sel: LocalDate, id: String, prefill: Pair<String, String>?, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val existing = remember(id) { if (id.isEmpty()) null else Repo.dayInfo(sel).items.objs().firstOrNull { it.str("id") == id }?.let { Act(it) } }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var catK by remember { mutableStateOf(existing?.cat ?: "buffer") }
    var catTouched by remember { mutableStateOf(existing?.o?.has("cat") == true) }
    var start by remember { mutableStateOf(existing?.start ?: prefill?.first ?: "09:00") }
    var end by remember { mutableStateOf(existing?.end ?: prefill?.second ?: "10:00") }
    var alert by remember { mutableStateOf(existing?.alert ?: "off") }
    var lead by remember { mutableIntStateOf(existing?.lead ?: 0) }
    var track by remember { mutableStateOf(existing?.track ?: false) }
    var trackTouched by remember { mutableStateOf(existing != null) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun commit() {
        val items = Repo.editableItems(sel)
        val o = items.objs().firstOrNull { it.str("id") == id } ?: JSONObject().put("id", uid()).also { items.put(it) }
        o.put("name", name.trim()).put("start", start).put("end", end).put("cat", catK).put("alert", alert).put("lead", lead).put("track", track)
        toast(ctx, Repo.save()); onClose()
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp).imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (existing == null) "Add activity" else "Edit activity", color = p.tx, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Pill("${sel.nice()} only")
            }
            Lab("Activity")
            OutlinedTextField(value = name, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g. Gym, Study, Dinner") },
                onValueChange = {
                    name = it
                    if (!catTouched) { catK = detect(it); if (!trackTouched) track = catK in TRACK_DEF }
                })
            Lab("Category")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                CATS.values.forEach { c ->
                    val on = c.key == catK
                    Text("${c.emoji} ${c.name}", color = p.tx, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(if (on) c.color.copy(alpha = 0.18f) else p.sf)
                            .border(1.5.dp, if (on) c.color else p.line, RoundedCornerShape(12.dp))
                            .clickable { catK = c.key; catTouched = true; if (!trackTouched) track = c.key in TRACK_DEF }
                            .padding(horizontal = 12.dp, vertical = 9.dp))
                }
            }
            Row {
                TimeField("Starts", start, Modifier.weight(1f)) { start = it }
                Spacer(Modifier.width(10.dp))
                TimeField("Ends", end, Modifier.weight(1f)) { end = it }
            }
            Lab("Alert")
            Seg(listOf("off" to "None", "notify" to "🔔 Reminder", "alarm" to "⏰ Alarm"), alert) { alert = it }
            if (alert != "off") {
                Lab("When")
                Seg(listOf("0" to "At start", "5" to "5m", "10" to "10m", "15" to "15m", "30" to "30m"), lead.toString()) { lead = it.toInt() }
            }
            Spacer(Modifier.height(8.dp))
            SwitchRow("📊 Track actual vs planned", "Asks at the end whether you did it, and counts it in Insights.", track) { track = it; trackTouched = true }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (existing != null) TextButton(onClick = {
                    confirm(ctx, "Delete “${existing.name}” for ${sel.nice()}?", "Delete") {
                        val items = Repo.editableItems(sel)
                        val idx = items.objs().indexOfFirst { it.str("id") == id }
                        if (idx >= 0) items.remove(idx)
                        toast(ctx, Repo.save()); onClose()
                    }
                }) { Text("Delete", color = p.bad) }
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = onClose) { Text("Cancel", color = p.tx) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    when {
                        name.isBlank() -> toast(ctx, "Give the activity a name")
                        start == end -> toast(ctx, "Start and end can't be the same")
                        dur(start, end) > 16 * 60 -> confirm(ctx, "This runs ${hm(dur(start, end))} and crosses midnight (end is before start). Is that right?", "Yes, save") { commit() }
                        else -> commit()
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = p.ac, contentColor = p.acTx)) { Text("Save") }
            }
        }
    }
}

@Composable
fun LogSheet(sel: LocalDate, id: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val a = remember(id) { Repo.acts(sel).firstOrNull { it.id == id } }
    val e = remember(id) { Track.entry(sel, id) }
    if (a == null && e == null) { LaunchedEffect(Unit) { onClose() }; return }
    val name = a?.name ?: e?.str("name").orEmpty()
    val ps = a?.start ?: e?.str("ps").orEmpty()
    val pe = a?.end ?: e?.str("pe").orEmpty()
    val planned = dur(ps, pe)
    var status by remember { mutableStateOf(e?.str("status", "done") ?: "done") }
    var s by remember { mutableStateOf(e?.str("as")?.ifEmpty { null } ?: ps) }
    var en by remember { mutableStateOf(e?.str("ae")?.ifEmpty { null } ?: pe) }
    var mins by remember { mutableIntStateOf(e?.optInt("mins", planned) ?: planned) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun setMins(m: Int) { mins = m; s = ps; en = hhmm(tm(ps) + m); status = if (m >= planned) "done" else "partial" }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = sheet, containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 28.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = p.tx, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Pill(sel.nice())
            }
            Text("Planned $ps – $pe · ${hm(planned)}", color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Lab("How did it go?")
            Seg(listOf("done" to "✓ Done", "partial" to "½ Partly", "skipped" to "✗ Skipped"), status) { k ->
                status = k
                if (k == "done" && mins < planned) { mins = planned; s = ps; en = pe }
                if (k == "partial" && mins >= planned) setMins(maxOf(15, Math.round(planned / 2f / 15f) * 15)).also { status = "partial" }
            }
            if (status != "skipped") {
                Row {
                    TimeField("Actually started", s, Modifier.weight(1f)) { s = it; mins = dur(s, en); status = if (mins >= planned) "done" else "partial" }
                    Spacer(Modifier.width(10.dp))
                    TimeField("Actually ended", en, Modifier.weight(1f)) { en = it; mins = dur(s, en); status = if (mins >= planned) "done" else "partial" }
                }
                Lab("Or just the time spent")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15, 30, 45, 60, 90, 120, planned).distinct().filter { it in 1..maxOf(planned * 2, 60) }.sorted().forEach { m ->
                        Text(hm(m), color = p.mu, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, p.line, RoundedCornerShape(10.dp))
                                .clickable { setMins(m) }.padding(horizontal = 11.dp, vertical = 6.dp))
                    }
                }
            }
            val actual = if (status == "skipped") 0 else mins
            val pc = if (planned > 0) Math.round(minOf(actual, planned) * 100f / planned) else 0
            Column(Modifier.fillMaxWidth().padding(top = 14.dp).clip(RoundedCornerShape(12.dp)).background(p.sf2).padding(12.dp)) {
                if (status == "skipped") Text("Logged as skipped. 0 of ${hm(planned)}.", color = p.bad, fontSize = 14.sp)
                else Row {
                    Text("Actual ${hm(actual)} of ${hm(planned)} · ", color = p.tx, fontSize = 14.sp)
                    Text("$pc%", color = pctCol(pc, p), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    val diff = actual - planned
                    if (diff != 0) Text(if (diff > 0) " · +${hm(diff)} extra" else " · ${hm(-diff)} short", color = if (diff > 0) p.ok else p.mu, fontSize = 14.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (e != null) TextButton(onClick = { Track.set(sel, id, null); toast(ctx, "Log cleared"); onClose() }) { Text("Clear", color = p.bad) }
                Spacer(Modifier.weight(1f))
                OutlinedButton(onClick = onClose) { Text("Cancel", color = p.tx) }
                Spacer(Modifier.width(8.dp))
                Button(onClick = {
                    if (status != "skipped" && mins <= 0) toast(ctx, "Enter the time you spent")
                    else {
                        val src = a ?: Act(JSONObject().put("id", id).put("name", name).put("start", ps).put("end", pe).put("cat", e?.str("cat", "buffer") ?: "buffer"))
                        Track.set(sel, id, Track.entryFor(src, status, actual, if (status == "skipped") null else s, if (status == "skipped") null else en))
                        toast(ctx, if (status == "skipped") "Logged as skipped" else "Logged ${hm(actual)}")
                        onClose()
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = p.ac, contentColor = p.acTx)) { Text("Save") }
            }
        }
    }
}
