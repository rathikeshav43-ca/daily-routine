@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.dayroutine.app

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/**
 * Habits that aren't time blocks (meditate, read, drink water…), ticked off each day,
 * plus "things I actually did" that weren't in the schedule. Both feed the reports and the Review.
 * Habit: {id, name, emoji, kind: check|minutes|count, target, unit, days[1..7], link: ""|workout|cat:<key>, created, archived}
 */
object H {
    val version = mutableIntStateOf(0)
    private lateinit var file: File
    var d: JSONObject = JSONObject(); private set

    fun load(c: Context) {
        file = File(c.filesDir, "habits.json")
        d = try { if (file.exists()) JSONObject(file.readText()) else JSONObject() } catch (e: Exception) { JSONObject() }
        if (d.optJSONArray("habits") == null) d.put("habits", JSONArray())
        if (d.optJSONObject("log") == null) d.put("log", JSONObject())
        version.intValue++
    }
    fun ready(c: Context) { if (!this::file.isInitialized) load(c) }
    fun persist() { try { file.writeText(d.toString()) } catch (e: Exception) { }; version.intValue++; Widgets.refresh(Repo.app) }
    fun replaceAll(o: JSONObject) { d = o; persist(); load(Repo.app) }

    fun all(includeArchived: Boolean = false) = d.optJSONArray("habits")!!.objs().filter { includeArchived || !it.optBoolean("archived") }
    fun byId(id: String) = all(true).firstOrNull { it.str("id") == id }
    fun save(h: JSONObject) {
        val l = all(true).toMutableList(); val i = l.indexOfFirst { it.str("id") == h.str("id") }
        if (i >= 0) l[i] = h else l += h
        d.put("habits", JSONArray(l)); persist()
    }
    fun delete(id: String) { d.put("habits", JSONArray(all(true).filter { it.str("id") != id })); persist() }

    private fun dayLog(day: LocalDate): JSONObject? = d.optJSONObject("log")!!.optJSONObject(day.k())
    fun stored(h: JSONObject, day: LocalDate): Double = dayLog(day)?.optDouble(h.str("id"), 0.0) ?: 0.0
    fun set(hid: String, day: LocalDate, v: Double) {
        val log = d.optJSONObject("log")!!
        val dl = log.optJSONObject(day.k()) ?: JSONObject().also { log.put(day.k(), it) }
        if (v <= 0) dl.remove(hid) else dl.put(hid, v)
        if (dl.length() == 0) log.remove(day.k())
        persist()
    }

    fun target(h: JSONObject) = if (h.str("kind") == "check") 1.0 else h.optDouble("target", 1.0).coerceAtLeast(1.0)
    fun days(h: JSONObject): List<Int> = (h.optJSONArray("days") ?: JSONArray()).let { a -> (0 until a.length()).map { a.optInt(it) } }.ifEmpty { (1..7).toList() }
    fun scheduled(h: JSONObject, day: LocalDate): Boolean {
        val created = h.str("created").takeIf { it.isNotEmpty() }?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } }
        return day.dayOfWeek.value in days(h) && (created == null || !day.isBefore(created))
    }

    /** What counts for the day: what you ticked, plus anything linked (a workout, a routine block, a logged activity). */
    fun workoutDays(): Set<String> = try { W.entries().map { it.str("date") }.toSet() } catch (e: Exception) { emptySet() }
    fun value(h: JSONObject, day: LocalDate, tl: JSONObject = Track.log(), wd: Set<String>? = null): Double {
        var v = stored(h, day)
        val link = h.str("link")
        val linked = when {
            link == "workout" -> day.k() in (wd ?: workoutDays())
            link.startsWith("cat:") -> {
                val c = link.removePrefix("cat:")
                tl.optJSONObject(day.k())?.let { dl -> dl.keys().asSequence().any { k -> dl.optJSONObject(k)?.let { e -> e.str("cat") == c && e.str("status") in setOf("done", "partial") } == true } } == true
            }
            else -> false
        }
        if (linked) v = maxOf(v, if (h.str("kind") == "minutes") {
            tl.optJSONObject(day.k())?.let { dl -> dl.keys().asSequence().mapNotNull { dl.optJSONObject(it) }.filter { e -> link == "cat:" + e.str("cat") }.sumOf { it.optInt("mins") }.toDouble() } ?: target(h)
        } else target(h))
        return v
    }
    fun done(h: JSONObject, day: LocalDate, tl: JSONObject = Track.log(), wd: Set<String>? = null) = value(h, day, tl, wd) >= target(h)

    data class Stat(val scheduled: Int, val done: Int) { val pct get() = if (scheduled > 0) Math.round(done * 100f / scheduled) else 0 }
    fun stat(h: JSONObject, from: LocalDate, to: LocalDate): Stat {
        var s = 0; var dn = 0; var day = from
        val end = minOf(to, LocalDate.now()); val tl = Track.log(); val wd = workoutDays()
        while (!day.isAfter(end)) { if (scheduled(h, day)) { s++; if (done(h, day, tl, wd)) dn++ }; day = day.plusDays(1) }
        return Stat(s, dn)
    }
    /** Consecutive scheduled days done, counting back from today (today still open doesn't break it). */
    fun streak(h: JSONObject): Int {
        var day = LocalDate.now(); var n = 0; var guard = 0; val tl = Track.log(); val wd = workoutDays()
        if (scheduled(h, day) && !done(h, day, tl, wd)) day = day.minusDays(1)
        while (guard++ < 1000) {
            if (scheduled(h, day)) { if (done(h, day, tl, wd)) n++ else break }
            day = day.minusDays(1)
            h.str("created").takeIf { it.isNotEmpty() }?.let { c -> if (day.k() < c) return n }
        }
        return n
    }
    fun bestStreak(h: JSONObject, from: LocalDate, to: LocalDate): Int {
        var best = 0; var run = 0; var day = from; val end = minOf(to, LocalDate.now()); val tl = Track.log(); val wd = workoutDays()
        while (!day.isAfter(end)) { if (scheduled(h, day)) { if (done(h, day, tl, wd)) { run++; best = maxOf(best, run) } else run = 0 }; day = day.plusDays(1) }
        return best
    }
    fun fmt(h: JSONObject, v: Double): String = when (h.str("kind")) {
        "check" -> if (v >= 1) "Done" else "Not yet"
        "minutes" -> "${Math.round(v)} / ${Math.round(target(h))} min"
        else -> "${Math.round(v)} / ${Math.round(target(h))} ${h.str("unit", "times")}"
    }
}

/** Unplanned activities live in the same done-vs-planned log as routine blocks, with planned = 0. */
object Extra {
    fun list(day: LocalDate): List<Pair<String, JSONObject>> = Track.log().optJSONObject(day.k())?.let { dl ->
        dl.keys().asSequence().filter { it.startsWith("u") }.mapNotNull { k -> dl.optJSONObject(k)?.let { k to it } }.toList()
    }?.sortedBy { it.second.str("as") } ?: emptyList()

    fun add(day: LocalDate, name: String, catKey: String, start: String, end: String, habitId: String?) {
        val mins = dur(start, end)
        val id = "u" + System.currentTimeMillis().toString(36)
        Track.set(day, id, JSONObject().put("status", "done").put("mins", mins).put("name", name).put("cat", catKey).put("ps", start).put("pe", end)
            .put("as", start).put("ae", end).put("planned", 0).put("unplanned", true).put("habit", habitId ?: "").put("at", System.currentTimeMillis()))
        if (!habitId.isNullOrEmpty()) H.byId(habitId)?.let { h ->
            H.set(habitId, day, H.stored(h, day) + when (h.str("kind")) { "minutes" -> mins.toDouble(); "count" -> 1.0; else -> 1.0 })
        }
    }
    fun remove(day: LocalDate, id: String) { Track.set(day, id, null) }
    fun minutes(day: LocalDate) = list(day).sumOf { it.second.optInt("mins") }
}

private val HABIT_IDEAS = listOf(
    Triple("🧘", "Meditate", "minutes" to 10.0), Triple("📖", "Read", "minutes" to 20.0), Triple("💧", "Drink water", "count" to 8.0),
    Triple("🚶", "Walk 8,000 steps", "check" to 1.0), Triple("✍️", "Write", "minutes" to 15.0), Triple("📞", "Call family", "check" to 1.0),
    Triple("🙏", "Gratitude", "check" to 1.0), Triple("📵", "No phone after 10 PM", "check" to 1.0), Triple("🤝", "Networking", "check" to 1.0),
)

// ================================================================ Today: habits + "log something you did"
@Composable
fun HabitsToday(day: LocalDate) {
    val p = LocalPal.current
    val hv = H.version.intValue
    val rv = Repo.version.intValue
    val habits = remember(hv, rv, day) { H.all().filter { H.scheduled(it, day) } }
    val extra = remember(rv, day) { Extra.list(day) }
    var logOpen by remember { mutableStateOf(false) }
    var editHabit by remember { mutableStateOf<String?>(null) }
    SectionLabel(if (day == LocalDate.now()) "Habits & extra activities" else "Habits & extra activities · ${day.nice()}")
    CardBox(pad = 4) {
        if (habits.isEmpty()) Text("Add habits that aren't time blocks: meditation, reading, water, a walk. Tick them here each day.",
            color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
        habits.forEach { h -> HabitRow(h, day) { editHabit = h.str("id") } }
        if (extra.isNotEmpty()) {
            Text("ALSO DONE (not in the plan)", color = p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp, top = 10.dp, bottom = 2.dp))
            val ctx = LocalContext.current
            extra.forEach { (id, e) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(cat(e.str("cat")).emoji, fontSize = 18.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.str("name"), color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${e.str("as")}–${e.str("ae")} · ${hm(e.optInt("mins"))}", color = p.mu, fontSize = 12.sp)
                    }
                    Text("✕", color = p.mu, modifier = Modifier.clickable { confirm(ctx, "Remove “${e.str("name")}”?", "Remove") { Extra.remove(day, id) } }.padding(6.dp))
                }
            }
        }
        BtnRow(Modifier.padding(10.dp)) {
            GhostBtn("+ Log something you did") { logOpen = true }
            GhostBtn("+ New habit") { editHabit = "new" }
        }
    }
    if (logOpen) LogExtraSheet(day) { logOpen = false }
    editHabit?.let { HabitSheet(it) { editHabit = null } }
}

@Composable
private fun HabitRow(h: JSONObject, day: LocalDate, onEdit: () -> Unit) {
    val p = LocalPal.current
    val v = H.value(h, day); val t = H.target(h); val done = v >= t
    val col = Color(h.optLong("color", 0xFF16A34A))
    Row(Modifier.fillMaxWidth().clickable(onClick = onEdit).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(h.str("emoji", "✅"), fontSize = 20.sp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(h.str("name"), color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(H.fmt(h, v) + H.streak(h).takeIf { it > 1 }?.let { " · 🔥 $it" }.orEmpty() + if (h.str("link").isNotEmpty() && H.stored(h, day) < v) " · auto" else "",
                color = if (done) p.ok else p.mu, fontSize = 12.sp)
        }
        when (h.str("kind")) {
            "check" -> Box(Modifier.size(36.dp).clip(CircleShape).background(if (done) col else Color.Transparent).border(2.dp, if (done) col else p.line, CircleShape)
                .clickable { H.set(h.str("id"), day, if (H.stored(h, day) >= 1) 0.0 else 1.0) }, contentAlignment = Alignment.Center) {
                if (done) Text("✓", color = Color.White, fontWeight = FontWeight.Bold)
            }
            else -> Row(verticalAlignment = Alignment.CenterVertically) {
                val step = if (h.str("kind") == "minutes") 5.0 else 1.0
                Text("−", color = p.mu, fontSize = 20.sp, modifier = Modifier.clip(CircleShape).clickable { H.set(h.str("id"), day, (H.stored(h, day) - step).coerceAtLeast(0.0)) }.padding(horizontal = 10.dp))
                Box(Modifier.size(36.dp).clip(CircleShape).background(if (done) col else col.copy(alpha = 0.15f)).clickable { H.set(h.str("id"), day, H.stored(h, day) + step) },
                    contentAlignment = Alignment.Center) { Text(if (done) "✓" else "+${step.toInt()}", color = if (done) Color.White else col, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
            }
        }
    }
}

@Composable
private fun LogExtraSheet(day: LocalDate, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val now = java.time.LocalTime.now()
    var name by remember { mutableStateOf("") }
    var catKey by remember { mutableStateOf("leisure") }
    var start by remember { mutableStateOf(hhmm(((now.hour * 60 + now.minute - 30).coerceAtLeast(0) / 5) * 5)) }
    var end by remember { mutableStateOf(hhmm(((now.hour * 60 + now.minute) / 5) * 5)) }
    var habit by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text("Log something you did", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("For anything that wasn't in today's plan. It counts as extra time in your reports and Review.", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 4.dp))
            Lab("What")
            OutlinedTextField(value = name, onValueChange = { name = it; RULES_GUESS(it)?.let { k -> catKey = k } }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g. Evening walk, Read 30 pages") })
            val sugg = H.all().map { it.str("emoji") + " " + it.str("name") to it }
            if (sugg.isNotEmpty() && name.isEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sugg.forEach { (l, h) -> Pill(l) { name = h.str("name"); habit = h.str("id") } }
            }
            Lab("Category")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CATS.values.forEach { c -> ChipToggle("${c.emoji} ${c.name}", catKey == c.key, c.color) { catKey = c.key } }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TimeField("From", start, Modifier.weight(1f)) { start = it }
                TimeField("To", end, Modifier.weight(1f)) { end = it }
            }
            Text("${hm(dur(start, end))}", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            if (H.all().isNotEmpty()) {
                SelectField("Counts towards habit (optional)", listOf("" to "None") + H.all().map { it.str("id") to it.str("emoji") + " " + it.str("name") }, habit) { habit = it }
            }
            PrimaryBtn("Save", Modifier.padding(top = 16.dp)) {
                when {
                    name.isBlank() -> toast(ctx, "What did you do?")
                    dur(start, end) <= 0 -> toast(ctx, "End time must be after the start")
                    else -> { Extra.add(day, name.trim(), catKey, start, end, habit.ifEmpty { null }); toast(ctx, "Logged · ${hm(dur(start, end))}"); onClose() }
                }
            }
        }
    }
}

/** Guess a category from what was typed, using the same rules as new routine activities. */
private fun RULES_GUESS(s: String): String? = if (s.length < 3) null else try { detect(s).takeIf { it != "buffer" } } catch (e: Exception) { null }

@Composable
fun HabitSheet(key: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val orig = remember(key) { if (key == "new") null else H.byId(key) }
    var name by remember { mutableStateOf(orig?.str("name") ?: "") }
    var emoji by remember { mutableStateOf(orig?.str("emoji") ?: "✅") }
    var kind by remember { mutableStateOf(orig?.str("kind") ?: "check") }
    var target by remember { mutableStateOf(orig?.optDouble("target", 1.0)?.let { Math.round(it).toString() } ?: "1") }
    var unit by remember { mutableStateOf(orig?.str("unit") ?: "") }
    var link by remember { mutableStateOf(orig?.str("link") ?: "") }
    val days = remember { mutableStateListOf<Int>().apply { addAll(orig?.let { H.days(it) } ?: (1..7).toList()) } }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text(if (orig == null) "New habit" else name, color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (orig == null) {
                Lab("Ideas")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HABIT_IDEAS.forEach { (e, n, kt) -> Pill("$e $n") { emoji = e; name = n; kind = kt.first; target = Math.round(kt.second).toString(); if (kt.first == "count") unit = "glasses" } }
                }
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.width(72.dp)) { Lab("Icon"); OutlinedTextField(value = emoji, onValueChange = { emoji = it.take(2) }, singleLine = true) }
                Column(Modifier.weight(1f)) { Lab("Name"); OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
            }
            Lab("How you track it")
            Seg(listOf("check" to "Done / not", "minutes" to "Minutes", "count" to "Count"), kind) { kind = it }
            if (kind != "check") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumField(if (kind == "minutes") "Minutes a day" else "Target a day", target, Modifier.weight(1f)) { target = it }
                if (kind == "count") Column(Modifier.weight(1f)) { Lab("Unit"); OutlinedTextField(value = unit, onValueChange = { unit = it }, singleLine = true, placeholder = { Text("glasses, pages…") }) }
            }
            Lab("Days")
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { i, l ->
                    val dd = i + 1; val on = dd in days
                    Box(Modifier.size(36.dp).clip(CircleShape).background(if (on) p.ac else p.sf2).clickable { if (on) days.remove(dd) else days.add(dd) }, contentAlignment = Alignment.Center) {
                        Text(l, color = if (on) p.acTx else p.tx, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
            SelectField("Tick it automatically when…", listOf("" to "Never (I tick it myself)", "workout" to "I log a workout") +
                CATS.values.map { "cat:${it.key}" to "A ${it.name.lowercase()} block or activity is done" }, link) { link = it }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                if (orig != null) BtnRow(Modifier.weight(1f)) {
                    Text("Archive", color = p.mu, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { H.save(JSONObject(orig.toString()).put("archived", true)); onClose() }.padding(8.dp))
                    Text("Delete", color = p.bad, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { confirm(ctx, "Delete $name and its history?", "Delete") { H.delete(orig.str("id")); onClose() } }.padding(8.dp))
                } else Spacer(Modifier.weight(1f))
                PrimaryBtn("Save") {
                    if (name.isBlank()) { toast(ctx, "Name the habit"); return@PrimaryBtn }
                    if (days.isEmpty()) { toast(ctx, "Pick at least one day"); return@PrimaryBtn }
                    val h = (orig?.let { JSONObject(it.toString()) } ?: JSONObject().put("id", "h" + System.currentTimeMillis().toString(36)).put("created", LocalDate.now().k())
                        .put("color", listOf(0xFF16A34A, 0xFF4F6BFF, 0xFFEC4899, 0xFFF59E0B, 0xFF7C3AED, 0xFF06B6D4)[H.all(true).size % 6]))
                        .put("name", name.trim()).put("emoji", emoji.ifBlank { "✅" }).put("kind", kind).put("target", if (kind == "check") 1.0 else (target.toDoubleOrNull() ?: 1.0))
                        .put("unit", unit.trim()).put("days", JSONArray(days.sorted())).put("link", link)
                    H.save(h); onClose()
                }
            }
        }
    }
}

// ================================================================ More › Habits: history and consistency
@Composable
fun HabitsScreen() {
    val p = LocalPal.current
    val hv = H.version.intValue
    val rv = Repo.version.intValue
    var edit by remember { mutableStateOf<String?>(null) }
    val habits = remember(hv, rv) { H.all() }
    val month = YearMonth.now()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 30.dp)) {
        BtnRow(Modifier.padding(top = 10.dp)) { PrimaryBtn("+ New habit") { edit = "new" } }
        if (habits.isEmpty()) Text("No habits yet. Habits are daily things that aren't time blocks: meditation, reading, water, a walk, calling family.",
            color = p.mu, fontSize = 13.5.sp, modifier = Modifier.padding(12.dp))
        habits.forEach { h ->
            val st = H.stat(h, month.atDay(1), month.atEndOfMonth())
            val col = Color(h.optLong("color", 0xFF16A34A))
            Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(16.dp)).background(p.sf).border(1.dp, p.line, RoundedCornerShape(16.dp))
                .clickable { edit = h.str("id") }.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(h.str("emoji", "✅") + "  " + h.str("name"), color = p.tx, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${st.pct}%", color = col, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Text("This month ${st.done}/${st.scheduled} days · streak ${H.streak(h)} · best ${H.bestStreak(h, LocalDate.now().minusYears(1), LocalDate.now())} · ${daysLabel(H.days(h))}",
                    color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                // last 5 weeks, Monday-first
                val today = LocalDate.now()
                val start = today.minusDays((today.dayOfWeek.value - 1).toLong()).minusWeeks(4)
                Column(Modifier.padding(top = 10.dp)) {
                    (0 until 5).forEach { w ->
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(bottom = 5.dp)) {
                            (0 until 7).forEach { dd ->
                                val day = start.plusWeeks(w.toLong()).plusDays(dd.toLong())
                                val sch = H.scheduled(h, day); val dn = !day.isAfter(today) && H.done(h, day)
                                Box(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(4.dp)).background(when {
                                    day.isAfter(today) -> Color.Transparent; dn -> col; sch -> p.line; else -> p.sf2 }))
                            }
                        }
                    }
                }
            }
        }
    }
    edit?.let { HabitSheet(it) { edit = null } }
}
