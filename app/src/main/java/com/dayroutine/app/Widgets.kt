package com.dayroutine.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate

/** Home-screen widgets: Routine (now/next + Done), Journal (streak, quick mood, Write), Workout (today's session + Log set). */
object Widgets {
    private const val ACT_DONE = "com.dayroutine.app.W_DONE"

    fun refresh(c: Context) {
        try {
            val mgr = AppWidgetManager.getInstance(c) ?: return
            fun ids(cls: Class<*>) = mgr.getAppWidgetIds(ComponentName(c, cls))
            ids(RoutineWidget::class.java).takeIf { it.isNotEmpty() }?.let { routine(c, mgr, it) }
            ids(JournalWidget::class.java).takeIf { it.isNotEmpty() }?.let { journal(c, mgr, it) }
            ids(GymWidget::class.java).takeIf { it.isNotEmpty() }?.let { gym(c, mgr, it) }
        } catch (e: Exception) { }
    }

    private fun open(c: Context, code: Int, open: String, date: String = "", id: String = ""): PendingIntent =
        PendingIntent.getActivity(c, code, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("open", open).putExtra("date", date).putExtra("id", id), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun off(c: Context, mgr: AppWidgetManager, ids: IntArray, layout: Int, what: String, open: String) {
        val rv = RemoteViews(c.packageName, layout)
        rv.setTextViewText(R.id.w_title, "$what is turned off")
        rv.setTextViewText(R.id.w_sub, "Turn it on in More › Profile & features")
        rv.setTextViewText(R.id.w_next, "")
        rv.setViewVisibility(R.id.w_btn, View.GONE)
        rv.setOnClickPendingIntent(R.id.w_root, open(c, 7800, open))
        mgr.updateAppWidget(ids, rv)
    }

    // ------------------------------------------------------------ routine
    fun routine(c: Context, mgr: AppWidgetManager, ids: IntArray) {
        Repo.ready(c)
        if (!Mods.on("routine")) { off(c, mgr, ids, R.layout.widget_routine, "Routine", "more"); return }
        val rv = RemoteViews(c.packageName, R.layout.widget_routine)
        val today = LocalDate.now()
        val n = nowInfo()
        val cur = n.cur
        if (cur != null) {
            rv.setTextViewText(R.id.w_title, "${cat(cur.cat).emoji} ${cur.name}")
            rv.setTextViewText(R.id.w_sub, "Now · until ${cur.end} · ${hm(n.left)} left")
        } else {
            rv.setTextViewText(R.id.w_title, "Free time")
            rv.setTextViewText(R.id.w_sub, "Nothing planned right now")
        }
        rv.setTextViewText(R.id.w_next, n.next?.let { "Next ${it.start}  ${cat(it.cat).emoji} ${it.name}" } ?: "Nothing else today")
        val rows = Track.rows(today)
        val st = Track.stats(rows)
        val logged = rows.count { it.status != "none" }
        rv.setProgressBar(R.id.w_bar, 100, if (st.planned > 0) st.pct else 0, false)
        rv.setTextViewText(R.id.w_stats, if (rows.isEmpty()) "Nothing to log yet today" else "Logged $logged/${rows.size} · ${st.pct}% of plan")
        val canDone = cur != null && cur.track && tm(cur.start) <= n.nm && Track.entry(today, cur.id) == null
        rv.setViewVisibility(R.id.w_btn, if (canDone) View.VISIBLE else View.GONE)
        if (canDone && cur != null) rv.setOnClickPendingIntent(R.id.w_btn, PendingIntent.getBroadcast(c, 7810,
            Intent(c, RoutineWidget::class.java).setAction(ACT_DONE).putExtra("date", today.k()).putExtra("id", cur.id),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        rv.setOnClickPendingIntent(R.id.w_root, open(c, 7801, "today"))
        mgr.updateAppWidget(ids, rv)
        // redraw when the current block ends or the next one starts
        val nextMin = listOfNotNull(cur?.let { n.nm + n.left }, n.next?.let { tm(it.start).let { s -> if (s > n.nm) s else s + 1440 } }).minOrNull() ?: (n.nm + 30)
        val at = epochAt(today, nextMin) + 2_000
        c.getSystemService(AlarmManager::class.java)?.set(AlarmManager.RTC, at, PendingIntent.getBroadcast(c, 7811,
            Intent(c, RoutineWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
    }

    fun done(c: Context, i: Intent) {
        Repo.ready(c)
        val d = try { LocalDate.parse(i.getStringExtra("date")) } catch (e: Exception) { return }
        val id = i.getStringExtra("id") ?: return
        val a = Repo.acts(d).firstOrNull { it.id == id } ?: return
        Track.set(d, a.id, Track.entryFor(a, "done", a.minutes, a.start, a.end))
        toast(c, "✓ ${a.name} marked done")
    }

    // ------------------------------------------------------------ journal
    fun journal(c: Context, mgr: AppWidgetManager, ids: IntArray) {
        Repo.ready(c)
        if (!Mods.on("journal")) { off(c, mgr, ids, R.layout.widget_journal, "Journal", "more"); return }
        val rv = RemoteViews(c.packageName, R.layout.widget_journal)
        val today = LocalDate.now()
        val streak = Journal.streak()
        val todays = Journal.onDate(today)
        rv.setTextViewText(R.id.w_title, if (streak > 0) "🔥 $streak-day streak" else "📔 Journal")
        rv.setTextViewText(R.id.w_sub, when {
            todays.isNotEmpty() -> "${todays.size} entr${if (todays.size == 1) "y" else "ies"} today"
            streak > 0 -> "Write today to keep your streak"
            else -> "Nothing written today"
        })
        val preview = if (Journal.lockEnabled) "🔒 Journal is locked" else {
            val md = today.k().substring(5)
            val otd = Journal.all().firstOrNull { it.str("date").length == 10 && it.str("date").substring(5) == md && it.str("date").take(4) < today.k().take(4) }
            if (otd != null) "On this day, ${today.year - otd.str("date").take(4).toInt()} yr ago: " + (otd.str("title").ifBlank { stripMd(otd.str("text")) }).replace('\n', ' ').take(90)
            else Journal.all().firstOrNull()?.let { e -> "Last: " + (e.str("title").ifBlank { stripMd(e.str("text")) }).replace('\n', ' ').take(90) } ?: "Tap a face to log your mood"
        }
        rv.setTextViewText(R.id.w_next, preview)
        listOf(R.id.w_m1, R.id.w_m2, R.id.w_m3, R.id.w_m4, R.id.w_m5).forEachIndexed { i, vid ->
            rv.setOnClickPendingIntent(vid, open(c, 7821 + i, "jnew", today.k(), "mood:${i + 1}"))
        }
        rv.setOnClickPendingIntent(R.id.w_btn, open(c, 7820, "jnew", today.k()))
        rv.setOnClickPendingIntent(R.id.w_root, open(c, 7826, "journal"))
        mgr.updateAppWidget(ids, rv)
    }

    // ------------------------------------------------------------ workout
    fun gym(c: Context, mgr: AppWidgetManager, ids: IntArray) {
        Repo.ready(c); W.ready(c)
        if (!Mods.on("workout")) { off(c, mgr, ids, R.layout.widget_gym, "Workout", "more"); return }
        val rv = RemoteViews(c.packageName, R.layout.widget_gym)
        rv.setOnClickPendingIntent(R.id.w_root, open(c, 7830, "workout"))
        val prof = W.active()
        if (prof == null || !WL.complete(prof)) {
            rv.setTextViewText(R.id.w_title, "💪 Workout")
            rv.setTextViewText(R.id.w_sub, "Add your body stats to get a plan")
            rv.setTextViewText(R.id.w_next, ""); rv.setTextViewText(R.id.w_stats, "")
            rv.setViewVisibility(R.id.w_btn, View.GONE)
            mgr.updateAppWidget(ids, rv); return
        }
        val today = LocalDate.now()
        val day = WL.generateWeek(prof, W.plan())[weekdayIdx(today)]
        val entries = W.entries()
        val loggedNames = entries.filter { it.str("date") == today.k() }.map { it.str("exercise").lowercase() }.toSet()
        val monday = today.minusDays(weekdayIdx(today).toLong()).k()
        val sessions = entries.map { it.str("date") }.filter { it >= monday && it <= today.k() }.distinct().size
        rv.setTextViewText(R.id.w_stats, "This week $sessions/${prof.optInt("days", 3)} sessions")
        if (day == null) {
            rv.setTextViewText(R.id.w_title, "😌 Rest day")
            rv.setTextViewText(R.id.w_sub, if (loggedNames.isNotEmpty()) "${loggedNames.size} exercise(s) logged anyway" else "Recover, walk, stretch")
            rv.setTextViewText(R.id.w_next, WL.restDayText(prof).take(80))
            rv.setTextViewText(R.id.w_btn, "+ Log set")
            rv.setOnClickPendingIntent(R.id.w_btn, open(c, 7831, "wlog", "", ""))
        } else {
            val done = day.exercises.count { it.ex.name.lowercase() in loggedNames }
            val next = day.exercises.firstOrNull { it.ex.name.lowercase() !in loggedNames }
            rv.setTextViewText(R.id.w_title, "💪 ${day.title}")
            rv.setTextViewText(R.id.w_sub, "$done of ${day.exercises.size} exercises logged")
            rv.setTextViewText(R.id.w_next, next?.let { "Next: ${it.ex.name} · ${it.sets} × ${it.reps}" } ?: "All done for today 🎉")
            rv.setTextViewText(R.id.w_btn, if (next != null) "+ Log ${next.ex.name.take(14)}" else "+ Log set")
            rv.setOnClickPendingIntent(R.id.w_btn, open(c, 7831, "wlog", "", next?.ex?.name ?: ""))
        }
        rv.setViewVisibility(R.id.w_btn, View.VISIBLE)
        mgr.updateAppWidget(ids, rv)
    }

    fun handles(i: Intent) = i.action == ACT_DONE
}

class RoutineWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, mgr: AppWidgetManager, ids: IntArray) { try { Widgets.routine(c, mgr, ids) } catch (e: Exception) { } }
    override fun onReceive(c: Context, i: Intent) {
        if (Widgets.handles(i)) { try { Widgets.done(c, i) } catch (e: Exception) { }; Widgets.refresh(c); return }
        super.onReceive(c, i)
    }
}

class JournalWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, mgr: AppWidgetManager, ids: IntArray) { try { Widgets.journal(c, mgr, ids) } catch (e: Exception) { } }
}

class GymWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, mgr: AppWidgetManager, ids: IntArray) { try { Widgets.gym(c, mgr, ids) } catch (e: Exception) { } }
}
