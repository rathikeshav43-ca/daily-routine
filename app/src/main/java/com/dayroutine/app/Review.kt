package com.dayroutine.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.Year
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

/** One review across every feature that's switched on, for a month or a year. */
object Review {
    data class Area(val key: String, val emoji: String, val name: String, val score: Int?, val lines: List<String>)
    data class Data(val label: String, val areas: List<Area>, val goals: List<Pair<JSONObject, MGoals.G>>) {
        val overall get() = areas.mapNotNull { it.score }.let { if (it.isEmpty()) null else Math.round(it.average()).toInt() }
    }
    private fun pct(a: Double, b: Double) = if (b > 0) Math.round(a / b * 100).toInt() else 0
    private fun arrow(now: Double, before: Double, unit: String = "%") = if (before <= 0) "" else {
        val d = now - before; if (abs(d) < 0.5) " (same as before)" else " (${if (d > 0) "▲" else "▼"} ${Math.round(abs(d))}$unit vs previous)"
    }

    fun build(from: LocalDate, to0: LocalDate, label: String): Data {
        val to = minOf(to0, LocalDate.now())
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.toList()
        val len = days.size.toLong().coerceAtLeast(1)
        val pFrom = from.minusDays(len); val pTo = from.minusDays(1)
        val areas = mutableListOf<Area>()
        val tl = try { Track.log() } catch (e: Exception) { JSONObject() }

        if (Mods.on("routine")) {
            fun routine(ds: List<LocalDate>): Triple<Track.Stats, Int, Map<String, Pair<Int, Int>>> {
                val all = ds.flatMap { Track.rows(it, tl) }
                val planned = all.filter { it.planned > 0 }
                val byCat = planned.groupBy { it.cat }.mapValues { (_, l) -> l.sumOf { minOf(it.actual, it.planned) } to l.sumOf { it.planned } }
                return Triple(Track.stats(planned), all.filter { it.planned == 0 && it.status == "done" }.sumOf { it.actual }, byCat)
            }
            val (st, extra, byCat) = routine(days)
            val prev = routine(generateSequence(pFrom) { it.plusDays(1) }.takeWhile { !it.isAfter(pTo) }.toList()).first
            val lines = mutableListOf<String>()
            if (st.planned > 0) {
                lines += "${st.pct}% of planned time done (${hm(st.credit)} of ${hm(st.planned)})" + arrow(st.pct.toDouble(), prev.pct.toDouble(), " pts")
                lines += "${st.done} block${if (st.done == 1) "" else "s"} done, ${st.partial} partly, ${st.skipped} skipped, ${st.none} not logged"
                byCat.entries.filter { it.value.second > 0 }.sortedByDescending { it.value.first.toDouble() / it.value.second }.let { l ->
                    l.firstOrNull()?.let { (k, v) -> lines += "Best: ${cat(k).emoji} ${cat(k).name} ${pct(v.first.toDouble(), v.second.toDouble())}%" }
                    if (l.size > 1) l.last().let { (k, v) -> lines += "Needs work: ${cat(k).emoji} ${cat(k).name} ${pct(v.first.toDouble(), v.second.toDouble())}%" }
                }
            } else lines += "No blocks logged in this period"
            if (extra > 0) lines += "Extra activities not in the plan: ${hm(extra)}"
            areas += Area("routine", "⏰", "Routine", if (st.planned > 0) st.pct else null, lines)

            val habits = H.all()
            if (habits.isNotEmpty()) {
                val stats = habits.map { it to H.stat(it, from, to) }.filter { it.second.scheduled > 0 }
                val avg = if (stats.isEmpty()) null else Math.round(stats.map { it.second.pct }.average()).toInt()
                areas += Area("habits", "✅", "Habits", avg, stats.sortedByDescending { it.second.pct }.map { (h, s) ->
                    "${h.str("emoji")} ${h.str("name")}: ${s.done}/${s.scheduled} days (${s.pct}%) · best streak ${H.bestStreak(h, from, to)}"
                })
            }
        }

        if (Mods.on("workout")) {
            val prof = W.active()
            if (prof != null) {
                val es = W.entries().filter { it.str("date") >= from.k() && it.str("date") <= to.k() }
                val sessions = es.map { it.str("date") }.distinct().size
                val target = Math.round(prof.optInt("days", 3) * len / 7.0).toInt().coerceAtLeast(1)
                val before = W.entries().filter { it.str("date") < from.k() }
                val prs = es.groupBy { it.str("exercise") }.mapNotNull { (ex, l) ->
                    val best = l.maxOf { WL.maxW(it) }; val old = before.filter { it.str("exercise") == ex }.maxOfOrNull { WL.maxW(it) } ?: 0.0
                    if (best > old && old > 0) "$ex ${num(old)}→${num(best)} kg" else null
                }
                val body = W.body().filter { it.str("date") >= from.k() && it.str("date") <= to.k() }
                val lines = mutableListOf("$sessions of about $target planned sessions · ${es.size} exercises logged",
                    "Volume lifted: ${num(Math.round(es.sumOf { WL.volume(it) }).toDouble())} kg")
                if (prs.isNotEmpty()) lines += "New personal bests: " + prs.take(4).joinToString(", ")
                if (body.size >= 2) { val ch = body.last().optDouble("kg") - body.first().optDouble("kg"); lines += "Body weight ${num(body.first().optDouble("kg"))} → ${num(body.last().optDouble("kg"))} kg (${if (ch >= 0) "+" else ""}${num(Math.round(ch * 10) / 10.0)})" }
                areas += Area("workout", "💪", "Fitness", pct(sessions.toDouble(), target.toDouble()).coerceAtMost(100), lines)
            }
        }

        if (Mods.on("journal")) {
            val all = Journal.all()
            val es = all.filter { it.str("date") >= from.k() && it.str("date") <= to.k() }
            val prevEs = all.filter { it.str("date") >= pFrom.k() && it.str("date") <= pTo.k() }
            val written = es.map { it.str("date") }.distinct().size
            val mood = es.map { it.optInt("mood") }.filter { it > 0 }; val pm = prevEs.map { it.optInt("mood") }.filter { it > 0 }
            val energy = es.map { it.optInt("energy") }.filter { it > 0 }
            val lines = mutableListOf("${es.size} entries on $written of $len days · ${es.sumOf { Journal.words(it) }} words")
            if (mood.isNotEmpty()) lines += "Average mood ${MOODS[(Math.round(mood.average()).toInt() - 1).coerceIn(0, 4)]} ${String.format(Locale.US, "%.1f", mood.average())}/5" +
                (if (pm.isNotEmpty()) arrow(mood.average() * 20, pm.average() * 20, " pts") else "")
            if (energy.isNotEmpty()) lines += "Average energy ${String.format(Locale.US, "%.1f", energy.average())}/5"
            es.flatMap { Journal.tags(it) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(5).takeIf { it.isNotEmpty() }?.let { t ->
                lines += "Most written about: " + t.joinToString(", ") { "#${it.key}" }
            }
            es.filter { it.optBoolean("star") }.take(3).forEach { lines += "★ " + it.str("title").ifBlank { stripMd(it.str("text")).take(60) } }
            areas += Area("journal", "📔", "Journal", pct(written.toDouble(), len.toDouble()), lines)
        }

        var goals: List<Pair<JSONObject, MGoals.G>> = emptyList()
        if (Mods.on("finance") && M.accounts(true).isNotEmpty()) {
            val months = generateSequence(YearMonth.from(from)) { it.plusMonths(1) }.takeWhile { !it.isAfter(YearMonth.from(to)) }.toList()
            val ms = months.map { MCalc.month(it) }
            val inc = ms.sumOf { it.income }; val ex = ms.sumOf { it.expense }
            val prevMs = months.map { MCalc.month(it.minusMonths(months.size.toLong())) }
            val pInc = prevMs.sumOf { it.income }; val pEx = prevMs.sumOf { it.expense }
            val rate = if (inc > 0) (inc - ex) / inc * 100 else 0.0
            val pRate = if (pInc > 0) (pInc - pEx) / pInc * 100 else 0.0
            val lines = mutableListOf("Earned ${inr(inc)} · spent ${inr(ex)} · saved ${Math.round(rate)}%" + arrow(rate, pRate, " pts"))
            if (pEx > 0) lines += "Spending ${if (ex >= pEx) "up" else "down"} ${Math.round(abs(ex - pEx) / pEx * 100)}% on the previous period"
            val byCat = ms.flatMap { it.byCat.entries }.groupBy { it.key }.mapValues { (_, l) -> l.sumOf { it.value } }
            byCat.entries.sortedByDescending { it.value }.take(3).takeIf { it.isNotEmpty() }?.let { l -> lines += "Biggest spends: " + l.joinToString(", ") { "${M.cat(it.key).name} ${inrShort(it.value)}" } }
            val groups = ms.flatMap { it.byGroup.entries }.groupBy { it.key }.mapValues { (_, l) -> l.sumOf { it.value } }
            if (inc > 0) lines += "Needs ${pct(groups["needs"] ?: 0.0, inc)}% · Wants ${pct(groups["wants"] ?: 0.0, inc)}% · Invested ${pct(groups["savings"] ?: 0.0, inc)}% of income"
            val budgets = M.obj("budgets")
            if (budgets.length() > 0 && months.size == 1) {
                val keys = budgets.keys().asSequence().toList()
                val kept = keys.count { (byCat[it] ?: 0.0) <= budgets.optDouble(it) }
                lines += "Budgets kept: $kept of ${keys.size}" + keys.filter { (byCat[it] ?: 0.0) > budgets.optDouble(it) }.take(3).let { o -> if (o.isEmpty()) "" else " (over: ${o.joinToString { M.cat(it).name }})" }
            }
            val snaps = M.obj("snapshots")
            val start = snaps.optJSONObject(YearMonth.from(from).minusMonths(1).toString())?.optDouble("net")
            val end = snaps.optJSONObject(YearMonth.from(to).toString())?.optDouble("net") ?: MCalc.worth().net
            lines += "Net worth ${inr(end)}" + (start?.let { s -> val d = end - s; " (${if (d >= 0) "+" else "−"}${inrShort(abs(d))} in this period)" } ?: "")
            val hs = M.list("holdings").map { MCalc.holding(it) }
            if (hs.isNotEmpty()) lines += "Investments ${inr(hs.sumOf { it.value })}, gain ${inrShort(hs.sumOf { it.gain })}"
            val loanOut = M.list("loans").sumOf { MCalc.loan(it).outstanding }
            if (loanOut > 0) lines += "Loans outstanding ${inr(loanOut)}"
            val owed = M.people().map { MCalc.personBalance(it.str("id")) }
            if (owed.any { abs(it) > 0.5 }) lines += "Friends & family: owed to you ${inrShort(owed.filter { it > 0 }.sum())}, you owe ${inrShort(-owed.filter { it < 0 }.sum())}"
            areas += Area("money", "💰", "Money", if (inc > 0) (rate / 20 * 100).toInt().coerceIn(0, 100) else null, lines)
            goals = M.list("goals").map { it to MGoals.eval(it) }
        }
        return Data(label, areas, goals)
    }

    fun text(d: Data): String = buildString {
        append("${d.label} review\n")
        d.overall?.let { append("At a glance: $it/100\n") }
        d.areas.forEach { a -> append("\n${a.emoji} ${a.name}${a.score?.let { " · $it/100" } ?: ""}\n"); a.lines.forEach { append("- $it\n") } }
        if (d.goals.isNotEmpty()) { append("\n🎯 Financial goals\n"); d.goals.forEach { (g, e) -> append("- ${g.str("name")}: ${Math.round(e.pct)}% (${inrShort(e.current)} of ${inrShort(e.target)})\n") } }
    }

    /** The reflection questions from the Personal OS plan, under the numbers. */
    fun journalBody(d: Data): String = text(d).lines().drop(1).joinToString("\n") +
        "\n\n## What did I learn?\n- \n\n## What mistakes did I make?\n- \n\n## What am I grateful for?\n- \n\n## Best and worst investment (money or time)?\n- \n\n" +
        "## Wins\n- \n\n## Losses\n- \n\n## Lessons\n- \n\n## What should change next ${if (d.label.length == 4) "year" else "month"}?\n- [ ] "
}

/** A nudge on the 1st of each month at 10 AM: "Your November review is ready". */
object ReviewReminder {
    const val ACT = "com.dayroutine.app.MREVIEW"
    private fun pi(c: Context) = PendingIntent.getBroadcast(c, 7600, Intent(c, AlertReceiver::class.java).setAction(ACT), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    @JvmStatic
    fun schedule(c: Context) {
        try {
            val am = c.getSystemService(AlarmManager::class.java) ?: return
            am.cancel(pi(c))
            if (c.getSharedPreferences("routine", Context.MODE_PRIVATE).getBoolean("reviewOff", false)) return
            var at = LocalDate.now().withDayOfMonth(1).atTime(10, 0)
            if (!at.isAfter(LocalDateTime.now())) at = at.plusMonths(1)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi(c))
        } catch (e: Exception) { }
    }
    @JvmStatic
    fun fire(c: Context) {
        Notifier.channels(c)
        val last = YearMonth.now().minusMonths(1)
        val open = PendingIntent.getActivity(c, 7601, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("open", "mreview"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, "checkins").setSmallIcon(R.drawable.ic_stat).setContentTitle("📋 Your ${last.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} review is ready")
            .setContentText("Routine, habits, workouts, journal and money in one place. Ten minutes to reflect?").setAutoCancel(true).setContentIntent(open).build()
        c.getSystemService(NotificationManager::class.java)?.notify(7601, n)
        schedule(c)
    }
}

@Composable
fun ReviewScreen(nav: Nav) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val today = LocalDate.now()
    var yearly by rememberSaveable { mutableStateOf(false) }
    var ym by rememberSaveable { mutableStateOf((if (today.dayOfMonth <= 7) YearMonth.now().minusMonths(1) else YearMonth.now()).toString()) }
    var yr by rememberSaveable { mutableStateOf(if (today.dayOfYear <= 15) today.year - 1 else today.year) }
    var data by remember { mutableStateOf<Review.Data?>(null) }
    val key = if (yearly) "y$yr" else ym
    LaunchedEffect(key, Repo.version.intValue, M.version.intValue, H.version.intValue) {
        data = null
        data = withContext(Dispatchers.Default) {
            try {
                if (yearly) Review.build(LocalDate.of(yr, 1, 1), LocalDate.of(yr, 12, 31), "$yr")
                else YearMonth.parse(ym).let { m -> Review.build(m.atDay(1), m.atEndOfMonth(), "${m.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${m.year}") }
            } catch (e: Exception) { Review.Data("—", emptyList(), emptyList()) }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 40.dp)) {
        Box(Modifier.padding(top = 8.dp)) { Seg(listOf("m" to "Monthly", "y" to "Yearly"), if (yearly) "y" else "m") { yearly = it == "y" } }
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val canNext = if (yearly) yr < today.year else YearMonth.parse(ym) < YearMonth.now()
            Text("‹", color = p.tx, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { if (yearly) yr-- else ym = YearMonth.parse(ym).minusMonths(1).toString() }.padding(horizontal = 14.dp))
            Text(if (yearly) "$yr" else YearMonth.parse(ym).let { "${it.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${it.year}" },
                color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text("›", color = if (canNext) p.tx else p.line, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable(enabled = canNext) {
                if (yearly) yr++ else ym = YearMonth.parse(ym).plusMonths(1).toString() }.padding(horizontal = 14.dp))
        }
        val d = data
        if (d == null) { Text("Putting your review together…", color = p.mu, modifier = Modifier.padding(20.dp)); return@Column }
        if (d.areas.isEmpty()) { Text("Nothing recorded for this period yet.", color = p.mu, modifier = Modifier.padding(20.dp)); return@Column }
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("AT A GLANCE", color = p.mu, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text(d.overall?.let { "$it / 100" } ?: "—", color = p.tx, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                d.areas.filter { it.score != null }.take(5).forEach { a ->
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(p.sf2).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(a.emoji, fontSize = 16.sp)
                        Text("${a.score}", color = scoreCol(a.score!!, p), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Text(a.name, color = p.mu, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Text("Routine = planned time done · Habits = days kept · Fitness = sessions vs plan · Journal = days written · Money = savings rate against a 20% target.",
                color = p.mu, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp))
        }
        d.areas.forEach { a ->
            SectionLabel("${a.emoji} ${a.name}" + (a.score?.let { " · $it" } ?: ""))
            CardBox { a.lines.forEach { l -> Text("• $l", color = p.tx, fontSize = 13.5.sp, modifier = Modifier.padding(vertical = 3.dp)) } }
        }
        if (d.goals.isNotEmpty()) {
            SectionLabel("🎯 Financial goals")
            CardBox { d.goals.forEach { (g, e) -> GoalLine(g, e) } }
        }
        SectionLabel("Reflect")
        CardBox {
            Text("What did you learn, what went wrong, what are you grateful for, and what should change?", color = p.mu, fontSize = 13.sp)
            BtnRow(Modifier.padding(top = 10.dp)) {
                if (Mods.on("journal")) PrimaryBtn("✍️ Write my review") {
                    val books = Journal.journals()
                    val rid = books.firstOrNull { it.name == "Reviews" }?.id ?: ("b" + System.currentTimeMillis()).also { id -> Journal.saveJournals(books + JBook(id, "Reviews", 0xFF7C3AED)) }
                    val e = Journal.newEntry(LocalDate.now(), rid).put("title", "${d.label} review").put("text", Review.journalBody(d)).put("tags", JSONArray(listOf("review")))
                    Journal.save(e); nav.tab = Tab.JOURNAL; nav.journalEntry = e.str("id")
                }
                GhostBtn("Share as text") {
                    try { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, Review.text(d)), "Share review")) } catch (e: Exception) { }
                }
            }
        }
    }
}

private fun scoreCol(s: Int, p: Pal): Color = when { s >= 75 -> p.ok; s >= 50 -> p.warn; else -> p.bad }
