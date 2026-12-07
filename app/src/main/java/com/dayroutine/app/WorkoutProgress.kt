package com.dayroutine.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private val DIFF = mapOf("Easy" to 1, "Moderate" to 2, "Hard" to 3, "Max" to 4)

// ================================================================ PROGRESS
@Composable
fun WProgress(ui: WUi) {
    var sub by rememberSaveable { mutableStateOf("exercise") }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
            Seg(listOf("exercise" to "By exercise", "report" to "Reports", "body" to "Body weight"), sub) { sub = it }
        }
        when (sub) { "exercise" -> ByExercise(ui); "report" -> Reports(); else -> BodyWeight(ui) }
    }
}

@Composable
private fun ByExercise(ui: WUi) {
    val p = LocalPal.current
    val v = W.version.intValue
    val all = remember(v) { W.entries() }
    val names = remember(v) { all.groupBy { it.str("exercise") }.entries.sortedByDescending { e -> e.value.maxOf { it.str("date") } }.map { it.key } }
    var pick by rememberSaveable { mutableStateOf<String?>(null) }
    TabScroll {
        if (names.isEmpty()) {
            CardBox {
                Text("No workouts logged yet", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Log a set from Today or Train and your strength trend shows up here.", color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
            return@TabScroll
        }
        val name = pick?.takeIf { it in names } ?: names.first()
        SelectField("Exercise", names.map { it to it }, name) { pick = it }
        val rows = all.filter { it.str("exercise") == name }.groupBy { it.str("date") }.toSortedMap()
        val dates = rows.keys.toList()
        val maxW = dates.map { d -> rows.getValue(d).maxOf { WL.maxW(it) } }
        val vol = dates.map { d -> rows.getValue(d).sumOf { WL.volume(it) } }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("${num(maxW.maxOrNull() ?: 0.0)} kg", "Best weight", Modifier.weight(1f), p.ac)
            Stat("${dates.size}", "Sessions", Modifier.weight(1f))
            Stat(num(Math.round(vol.sum()).toDouble()), "Total kg moved", Modifier.weight(1f))
        }
        if (dates.size >= 2) {
            val first = maxW.first(); val last = maxW.last()
            val pct = if (first > 0) Math.round((last - first) / first * 100) else 0
            Text(if (last > first) "Up ${num(last - first)} kg (+$pct%) since ${shortDate(dates.first())}. Keep adding small jumps."
            else if (last < first) "Down ${num(first - last)} kg since ${shortDate(dates.first())}. Check sleep, food and form before pushing."
            else "Same top weight since ${shortDate(dates.first())}. Try one more rep per set before adding weight.",
                color = if (last >= first) p.ok else p.warn, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
        }
        SectionLabel("Trend")
        CardBox {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Legend(p.ac, "Top weight (kg)"); Legend(Color(0xFF7C3AED), "Volume (reps × kg)")
            }
            DualTrend(dates, maxW, vol, p.ac, Color(0xFF7C3AED))
        }
        SectionLabel("Sessions")
        CardBox(pad = 4) {
            dates.reversed().forEach { d ->
                rows.getValue(d).forEach { e ->
                    Column(Modifier.fillMaxWidth().padding(10.dp)) {
                        Row {
                            Text(LocalDate.parse(d).nice(), color = p.tx, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            Text(e.str("difficulty"), color = p.mu, fontSize = 12.sp)
                        }
                        Text(WL.sets(e).joinToString("  ·  ") { "${it.first} × ${num(it.second)} kg" }, color = p.mu, fontSize = 12.5.sp)
                    }
                    HorizontalDivider(color = p.line)
                }
            }
        }
        Text("Exercise guide ›", color = p.ac, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(10.dp).clickable { ui.exSheet = name })
    }
}

@Composable
fun Legend(c: Color, t: String) {
    Row(verticalAlignment = Alignment.CenterVertically) { Dot(c); Text("  $t", color = LocalPal.current.mu, fontSize = 11.5.sp) }
}

@Composable
private fun Reports() {
    val p = LocalPal.current
    val v = W.version.intValue
    var period by rememberSaveable { mutableStateOf("week") }
    val all = remember(v) { W.entries() }
    TabScroll {
        Seg(listOf("week" to "Weekly", "month" to "Monthly"), period) { period = it }
        val today = LocalDate.now()
        // buckets: last 8 weeks (Mon-start) or last 6 months
        val buckets: List<Pair<String, Pair<LocalDate, LocalDate>>> = if (period == "week") (7 downTo 0).map { k ->
            val start = today.minusDays(weekdayIdx(today).toLong()).minusWeeks(k.toLong())
            (if (k == 0) "This" else "${start.dayOfMonth}/${start.monthValue}") to (start to start.plusDays(6))
        } else (5 downTo 0).map { k ->
            val start = today.withDayOfMonth(1).minusMonths(k.toLong())
            start.mon() to (start to start.plusMonths(1).minusDays(1))
        }
        fun inB(e: JSONObject, r: Pair<LocalDate, LocalDate>) = try { LocalDate.parse(e.str("date")).let { !it.isBefore(r.first) && !it.isAfter(r.second) } } catch (x: Exception) { false }
        val cur = buckets.last().second; val prev = buckets[buckets.size - 2].second
        val ce = all.filter { inB(it, cur) }; val pe = all.filter { inB(it, prev) }
        fun days(l: List<JSONObject>) = l.map { it.str("date") }.distinct().size
        fun vol(l: List<JSONObject>) = l.sumOf { WL.volume(it) }
        fun sets(l: List<JSONObject>) = l.sumOf { WL.sets(it).size }
        val label = if (period == "week") "this week" else "this month"
        val plannedDays = W.active()?.optInt("days", 0) ?: 0
        CardBox(Modifier.padding(top = 10.dp)) {
            Text("So far $label", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("${days(ce)}" + if (period == "week" && plannedDays > 0) "/$plannedDays" else "", "Training days", Modifier.weight(1f), p.ac)
                Stat("${sets(ce)}", "Sets", Modifier.weight(1f))
                Stat(num(Math.round(vol(ce)).toDouble()), "kg moved", Modifier.weight(1f))
            }
            val dv = vol(ce) - vol(pe)
            val prevLabel = if (period == "week") "last week" else "last month"
            Text(when {
                pe.isEmpty() && ce.isEmpty() -> "Nothing logged $label or $prevLabel yet."
                pe.isEmpty() -> "Nothing logged $prevLabel to compare with."
                dv >= 0 -> "Volume is up ${num(Math.round(dv).toDouble())} kg on $prevLabel (${days(pe)} days, ${sets(pe)} sets)."
                else -> "Volume is ${num(Math.round(-dv).toDouble())} kg below $prevLabel so far (${days(pe)} days, ${sets(pe)} sets)."
            }, color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
            val avg = ce.mapNotNull { DIFF[it.str("difficulty")] }.let { if (it.isEmpty()) null else it.average() }
            avg?.let {
                Text("Average effort: " + when { it < 1.6 -> "easy, room to push"; it < 2.6 -> "moderate"; it < 3.4 -> "hard"; else -> "maximal, plan a lighter session" },
                    color = p.mu, fontSize = 13.sp)
            }
            val top = ce.groupBy { it.str("exercise") }.mapValues { (_, l) -> l.sumOf { WL.volume(it) } }.entries.sortedByDescending { it.value }.take(3)
            if (top.isNotEmpty()) Text("Most work: " + top.joinToString(", ") { it.key }, color = p.mu, fontSize = 13.sp)
        }
        SectionLabel("Training days")
        CardBox { Bars(buckets.map { it.first }, buckets.map { (_, r) -> days(all.filter { inB(it, r) }).toDouble() }, p.ac, 150) }
        SectionLabel("Volume (kg moved)")
        CardBox { Bars(buckets.map { it.first }, buckets.map { (_, r) -> vol(all.filter { inB(it, r) }) }, Color(0xFF7C3AED), 170) }
        val since = all.minOfOrNull { it.str("date") }
        if (since != null) {
            val weeks = maxOf(1L, ChronoUnit.WEEKS.between(LocalDate.parse(since), today) + 1)
            Text("Since ${shortDate(since)}: ${all.map { it.str("date") }.distinct().size} training days, about ${num(Math.round(all.map { it.str("date") }.distinct().size * 10.0 / weeks) / 10.0)} a week.",
                color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(8.dp))
        }
    }
}

@Composable
private fun BodyWeight(ui: WUi) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = W.version.intValue
    val prof = W.active() ?: return
    val ws = remember(v) { W.body() }
    var kg by remember { mutableStateOf("") }
    var waist by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    val tw = prof.optDouble("targetWeight", Double.NaN).takeIf { !it.isNaN() }
    TabScroll {
        CardBox {
            Text("Log a weigh-in", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Weigh at the same time each morning; the trend matters more than any single day.", color = p.mu, fontSize = 12.5.sp)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                NumField("Weight (kg)", kg, Modifier.weight(1f)) { kg = it }
                NumField("Waist (cm)", waist, Modifier.weight(1f), "optional") { waist = it }
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostBtn(if (date == LocalDate.now()) "Today" else date.nice()) { pickDate(ctx, date) { date = it } }
                PrimaryBtn("Save") {
                    val k = kg.toDoubleOrNull()
                    if (k == null || k < 30 || k > 250) toast(ctx, "Enter a weight in kg (30–250)")
                    else { W.addWeight(date.k(), k, waist.toDoubleOrNull()); kg = ""; waist = ""; toast(ctx, "Weigh-in saved") }
                }
            }
        }
        if (ws.isEmpty()) return@TabScroll
        val first = ws.first(); val last = ws.last()
        val change = last.optDouble("kg") - first.optDouble("kg")
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("${num(last.optDouble("kg"))} kg", "Latest", Modifier.weight(1f), Color(0xFF7C3AED))
            Stat((if (change > 0) "+" else "") + num(Math.round(change * 10) / 10.0) + " kg", "Since ${shortDate(first.str("date"))}", Modifier.weight(1f))
            if (tw != null) Stat("${num(Math.abs(Math.round((last.optDouble("kg") - tw) * 10) / 10.0))} kg", "To target", Modifier.weight(1f), p.ok)
        }
        if (ws.size >= 2) {
            SectionLabel("Trend")
            CardBox {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { Legend(Color(0xFF7C3AED), "Weight (kg)"); if (tw != null) Legend(p.ok, "Target") }
                WeightTrend(ws.map { it.str("date") to it.optDouble("kg") }, tw)
            }
        }
        SectionLabel("Weigh-ins")
        CardBox(pad = 4) {
            ws.reversed().forEach { w ->
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(LocalDate.parse(w.str("date")).nice(), color = p.tx, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("${num(w.optDouble("kg"))} kg" + (w.optDouble("waist", Double.NaN).takeIf { !it.isNaN() }?.let { " · waist ${num(it)} cm" } ?: ""), color = p.tx, fontSize = 13.5.sp)
                    Text("   ✕", color = p.mu, modifier = Modifier.clickable {
                        confirm(ctx, "Delete the ${shortDate(w.str("date"))} weigh-in?", "Delete") { W.setBody(ws.filter { it.str("date") != w.str("date") }) }
                    })
                }
            }
        }
    }
}

// ================================================================ HISTORY
@Composable
fun WHistory(act: MainActivity, ui: WUi) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = W.version.intValue
    val all = remember(v) { W.entries().sortedWith(compareByDescending<JSONObject> { it.str("date") }.thenByDescending { it.str("id") }) }
    var q by rememberSaveable { mutableStateOf("") }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = try { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } } catch (e: Exception) { null }
        val docs = text?.let { W.parseBackup(it) }
        if (docs == null) toast(ctx, "That file isn't a Rep Ledger or Daily Routine backup")
        else {
            val n = (docs.optJSONObject("core")?.optJSONArray("profiles")?.length() ?: 0)
            confirm(ctx, "Replace all workout data on this phone with this backup ($n profile${if (n == 1) "" else "s"})? Your routine and journal aren't touched.", "Restore") {
                W.replaceAll(docs); toast(ctx, "Workout data restored")
            }
        }
    }
    TabScroll {
        CardBox {
            Text("Backup", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Your workout data is also copied to the Daily Routine folder automatically (More › Data folder). Restore also accepts a backup downloaded from Rep Ledger on claude.ai.",
                color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(vertical = 6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostBtn("Download backup") { toast(ctx, saveToDownloads(ctx, "rep-ledger-backup-${LocalDate.now()}.json", W.exportJson(), "application/json")) }
                GhostBtn("Restore from file") { restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }
            }
        }
        if (all.isEmpty()) { Text("No entries yet. Tap “Log set” to add your first.", color = p.mu, modifier = Modifier.padding(16.dp)); return@TabScroll }
        androidx.compose.material3.OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            placeholder = { Text("Filter by exercise…") })
        val shown = if (q.isBlank()) all else all.filter { it.str("exercise").contains(q, true) }
        shown.groupBy { it.str("date") }.forEach { (d, list) ->
            SectionLabel(try { LocalDate.parse(d).nice() } catch (e: Exception) { d })
            CardBox(pad = 4) {
                list.forEach { e ->
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f).clickable { ui.exSheet = e.str("exercise") }) {
                            Text(e.str("exercise"), color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                            Text(WL.sets(e).joinToString("  ·  ") { "${it.first} × ${num(it.second)} kg" }, color = p.mu, fontSize = 12.5.sp)
                            val meta = listOfNotNull(e.str("difficulty").takeIf { it.isNotEmpty() },
                                e.optInt("duration", 0).takeIf { it > 0 }?.let { "$it min" }, "${num(Math.round(WL.volume(e)).toDouble())} kg volume")
                            Text(meta.joinToString(" · "), color = p.mu, fontSize = 12.sp)
                            e.str("remarks").takeIf { it.isNotEmpty() }?.let { Text("“$it”", color = p.tx, fontSize = 12.5.sp, modifier = Modifier.padding(top = 2.dp)) }
                        }
                        Text("Delete", color = p.bad, fontSize = 12.5.sp, modifier = Modifier.clickable {
                            confirm(ctx, "Delete this ${e.str("exercise")} entry?", "Delete") { W.deleteEntry(e.str("id")) }
                        })
                    }
                    HorizontalDivider(color = p.line)
                }
            }
        }
        Text("Clear this profile's workout log…", color = p.bad, fontSize = 13.sp, modifier = Modifier.padding(14.dp).clickable {
            confirm(ctx, "Delete every logged workout for ${W.active()?.str("name")}? Download a backup first if you might want it back.", "Clear log") {
                W.clearEntries(W.pid()); toast(ctx, "Workout log cleared")
            }
        })
    }
}
