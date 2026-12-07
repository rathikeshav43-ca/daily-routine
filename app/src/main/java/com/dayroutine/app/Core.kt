package com.dayroutine.app

import android.app.AlertDialog
import android.app.NotificationManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import androidx.fragment.app.FragmentActivity
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

// ---------------------------------------------------------------- time helpers
fun tm(s: String): Int = try {
    val p = s.split(":"); p[0].trim().toInt() * 60 + p[1].trim().toInt()
} catch (e: Exception) { 0 }

fun dur(s: String, e: String): Int = ((tm(e) - tm(s)) % 1440 + 1440) % 1440
fun hm(m: Int): String { val h = m / 60; val r = m % 60; return if (h > 0) "${h}h" + (if (r > 0) " ${r}m" else "") else "${r}m" }
fun hhmm(m: Int): String { val t = ((m % 1440) + 1440) % 1440; return String.format(Locale.US, "%02d:%02d", t / 60, t % 60) }
fun nowMin(): Int { val t = LocalTime.now(); return t.hour * 60 + t.minute }
fun epochAt(d: LocalDate, minutes: Int): Long =
    d.atStartOfDay(ZoneId.systemDefault()).plusMinutes(minutes.toLong()).toInstant().toEpochMilli()
fun LocalDate.k(): String = toString()
fun LocalDate.dow(): String = dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
fun LocalDate.dowLong(): String = dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
fun LocalDate.mon(): String = month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
fun LocalDate.nice(): String = "${dow()} $dayOfMonth ${mon()}"
fun JSONArray.objs(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
fun uid(): String = java.util.UUID.randomUUID().toString().replace("-", "").take(8)
fun JSONObject.str(k: String, def: String = ""): String { val v = opt(k); return if (v == null || v == JSONObject.NULL) def else v.toString() }

fun toast(c: Context, m: String) { if (m.isNotBlank()) Toast.makeText(c, m, Toast.LENGTH_SHORT).show() }
fun confirm(c: Context, msg: String, yes: String = "OK", onYes: () -> Unit) {
    AlertDialog.Builder(c).setMessage(msg).setPositiveButton(yes) { _, _ -> onYes() }.setNegativeButton("Cancel", null).show()
}

// ---------------------------------------------------------------- categories
data class Cat(val key: String, val name: String, val emoji: String, val color: Color)

val CATS: LinkedHashMap<String, Cat> = linkedMapOf(
    "sleep" to Cat("sleep", "Sleep", "🌙", Color(0xFF7C3AED)),
    "routine" to Cat("routine", "Routine", "🚿", Color(0xFF14B8A6)),
    "health" to Cat("health", "Health", "💪", Color(0xFF22C55E)),
    "work" to Cat("work", "Work", "💼", Color(0xFF3B82F6)),
    "study" to Cat("study", "Study", "📚", Color(0xFFEAB308)),
    "creative" to Cat("creative", "Creative", "✍️", Color(0xFFD946EF)),
    "meals" to Cat("meals", "Meals", "🍽️", Color(0xFFF97316)),
    "leisure" to Cat("leisure", "Leisure", "🎧", Color(0xFFF43F5E)),
    "buffer" to Cat("buffer", "Buffer", "⏳", Color(0xFF94A3B8)),
)
fun cat(k: String): Cat = CATS[k] ?: CATS.getValue("buffer")

private val RULES: List<Pair<String, Regex>> = listOf(
    "sleep" to Regex("sleep|nap|\\bbed"),
    "routine" to Regex("wake"),
    "health" to Regex("gym|workout|exercise|\\brun|walk|yoga|sport|swim|cycl"),
    "work" to Regex("office|work|meeting|commute|job|client"),
    "meals" to Regex("breakfast|lunch|dinner|meal|snack|\\beat\\b"),
    "study" to Regex("study|\\bread(ing)?\\b|learn|course|class|revis|exam|practice"),
    "creative" to Regex("writ|creative|music|draw|paint|blog|journal"),
    "leisure" to Regex("entertain|relax|family|friend|tv|movie|game|social|fun|cool down|hobby"),
    "routine" to Regex("bath|ready|chore|cook|clean|shower|groom|laundry|errand"),
    "buffer" to Regex("buffer|free|misc"),
)
fun detect(name: String): String = RULES.firstOrNull { it.second.containsMatchIn(name.lowercase()) }?.first ?: "buffer"
val TRACK_DEF = setOf("health", "study", "work", "creative", "sleep")

data class EType(val name: String, val emoji: String, val color: Color)
val ETYPES = mapOf(
    "birthday" to EType("Birthday", "🎂", Color(0xFFEC4899)),
    "anniversary" to EType("Anniversary", "💍", Color(0xFFEF4444)),
    "meeting" to EType("Meeting", "💼", Color(0xFF3B82F6)),
    "reminder" to EType("Reminder", "🔔", Color(0xFFF59E0B)),
    "event" to EType("Event", "📌", Color(0xFF22C55E)),
)
fun etype(k: String): EType = ETYPES[k] ?: ETYPES.getValue("event")

/** One activity block, backed directly by its JSON so nothing written by other screens is lost. */
class Act(val o: JSONObject) {
    val id: String get() = o.str("id")
    val name: String get() = o.str("name", "Activity")
    val start: String get() = o.str("start", "00:00")
    val end: String get() = o.str("end", "00:00")
    val cat: String get() { val c = o.str("cat"); return if (CATS.containsKey(c)) c else detect(name) }
    val alert: String get() = o.str("alert", "off")
    val lead: Int get() = o.optInt("lead", 0)
    val track: Boolean get() = if (o.has("track") && !o.isNull("track")) o.optBoolean("track") else TRACK_DEF.contains(cat)
    val minutes: Int get() = dur(start, end)
}

// ---------------------------------------------------------------- routine data (same JSON the alarms use)
object Repo {
    lateinit var app: Context
    var st: JSONObject = JSONObject()
    private var lastJson: String? = null
    val version = mutableIntStateOf(0)

    fun load(c: Context) {
        app = c.applicationContext
        val raw = Store.state(app)
        lastJson = raw
        st = try { JSONObject(raw ?: "{}") } catch (e: Exception) { JSONObject() }
        val fresh = st.optJSONObject("schedules")?.length() ?: 0
        if (fresh == 0) seed()
        if (ensure() || fresh == 0) save(false)
        version.intValue++
    }

    /** Reload only if another part of the app (web screen, notification action) changed the data. */
    fun refresh() { if (Store.state(app) != lastJson) load(app) else version.intValue++ }

    fun save(reschedule: Boolean = true): String {
        val j = st.toString()
        Store.saveState(app, j)
        lastJson = j
        val r = if (reschedule) Scheduler.reschedule(app) else ""
        version.intValue++
        return r
    }

    fun obj(k: String): JSONObject = st.optJSONObject(k) ?: JSONObject().also { st.put(k, it) }
    fun settings() = obj("settings")
    fun schedules() = obj("schedules")
    fun overrides() = obj("overrides")
    fun weekMap() = obj("weekMap")
    fun events(): JSONArray = st.optJSONArray("events") ?: JSONArray().also { st.put("events", it) }

    data class DayInfo(val items: JSONArray, val custom: Boolean, val label: String)

    fun dayInfo(d: LocalDate): DayInfo {
        val ov = overrides().optJSONObject(d.k())
        if (ov != null) {
            val items = ov.optJSONArray("items") ?: JSONArray().also { ov.put("items", it) }
            return DayInfo(items, true, ov.str("label", "Customised"))
        }
        val sch = schedules()
        var sid = weekMap().str((d.dayOfWeek.value % 7).toString())
        if (!sch.has(sid)) sid = sch.keys().asSequence().firstOrNull() ?: ""
        val s = sch.optJSONObject(sid)
        return DayInfo(s?.optJSONArray("items") ?: JSONArray(), false, s?.str("name", "Plan") ?: "Plan")
    }

    fun acts(d: LocalDate): List<Act> = dayInfo(d).items.objs().map { Act(it) }.sortedBy { tm(it.start) }

    /** Items for one date, copying the template into a date-only edit the first time. */
    fun editableItems(d: LocalDate): JSONArray {
        overrides().optJSONObject(d.k())?.optJSONArray("items")?.let { return it }
        val info = dayInfo(d)
        val copy = JSONArray(info.items.toString())
        overrides().put(d.k(), JSONObject().put("label", "from " + info.label).put("items", copy))
        return copy
    }

    fun scheduleList(): List<Pair<String, String>> =
        schedules().keys().asSequence().map { it to (schedules().optJSONObject(it)?.str("name", it) ?: it) }.toList()

    fun applySchedule(d: LocalDate, sid: String) {
        val s = schedules().optJSONObject(sid) ?: return
        if (weekMap().str((d.dayOfWeek.value % 7).toString()) == sid) overrides().remove(d.k())
        else overrides().put(d.k(), JSONObject().put("label", "from " + s.str("name")).put("items", JSONArray(s.optJSONArray("items")?.toString() ?: "[]")))
    }

    private fun mk(rows: List<List<String>>): JSONArray = JSONArray().also { a ->
        rows.forEach { r ->
            a.put(JSONObject().put("id", uid()).put("name", r[0]).put("start", r[1]).put("end", r[2])
                .put("alert", r.getOrElse(3) { "off" }).put("lead", 0))
        }
    }

    private fun seed() {
        st.put("v", 2)
        st.put("schedules", JSONObject()
            .put("weekday", JSONObject().put("name", "Weekday").put("items", mk(listOf(
                listOf("Sleep", "23:00", "05:30", "notify"), listOf("Wake up & get ready for gym", "05:30", "06:00", "alarm"),
                listOf("Gym", "06:00", "07:30", "notify"), listOf("Bath & cooking & chores", "07:30", "08:45"),
                listOf("Reading", "08:45", "09:15"), listOf("Get ready / Light breakfast", "09:15", "09:45"),
                listOf("Office", "09:45", "18:45", "notify"), listOf("Cool down & relax / talk to family & friends", "18:45", "19:15"),
                listOf("Study", "19:15", "20:15", "notify"), listOf("Dinner", "20:15", "21:00"),
                listOf("Entertainment", "21:00", "22:00"), listOf("Buffer", "22:00", "23:00")))))
            .put("weekend", JSONObject().put("name", "Weekend").put("items", mk(listOf(
                listOf("Sleep", "00:00", "07:00", "notify"), listOf("Wake up & enjoy a slow morning", "07:00", "07:30", "alarm"),
                listOf("Bath & cooking & chores", "07:30", "08:45"), listOf("Reading", "08:45", "09:45"),
                listOf("Get ready / Light breakfast", "09:45", "10:00"), listOf("Study", "10:00", "13:30", "notify"),
                listOf("Lunch", "13:30", "14:30"), listOf("Study", "14:30", "18:30", "notify"),
                listOf("Writing & creative", "18:30", "20:30", "notify"), listOf("Dinner", "20:30", "21:00"),
                listOf("Entertainment", "21:00", "22:00"), listOf("Buffer", "22:00", "00:00"))))))
        st.put("weekMap", JSONObject().put("0", "weekend").put("1", "weekday").put("2", "weekday").put("3", "weekday")
            .put("4", "weekday").put("5", "weekday").put("6", "weekend"))
        st.put("overrides", JSONObject())
        st.put("events", JSONArray())
    }

    /** Fill in settings defaults and per-activity "track" flags; returns true if anything changed. */
    private fun ensure(): Boolean {
        var ch = false
        val s = settings()
        val defs = mapOf("theme" to "system", "snooze" to 5, "paused" to false, "onboarded" to false,
            "showPhoneCal" to false, "reviewAt" to "22:30", "phoneSync" to true, "phoneRemind" to false)
        for ((k, v) in defs) if (!s.has(k)) { s.put(k, v); ch = true }
        if (s.str("trackSince").isEmpty()) { s.put("trackSince", LocalDate.now().k()); ch = true }
        val all = schedules().keys().asSequence().flatMap { (schedules().optJSONObject(it)?.optJSONArray("items") ?: JSONArray()).objs() } +
            overrides().keys().asSequence().flatMap { (overrides().optJSONObject(it)?.optJSONArray("items") ?: JSONArray()).objs() }
        for (o in all) {
            if (!o.has("id")) { o.put("id", uid()); ch = true }
            if (!o.has("track")) { o.put("track", TRACK_DEF.contains(Act(o).cat)); ch = true }
        }
        return ch
    }
}

// ---------------------------------------------------------------- done vs planned
object Track {
    fun log(): JSONObject = Store.log(Repo.app)
    fun entry(d: LocalDate, id: String): JSONObject? = log().optJSONObject(d.k())?.optJSONObject(id)
    fun since(): LocalDate = try { LocalDate.parse(Repo.settings().str("trackSince")) } catch (e: Exception) { LocalDate.now() }

    fun set(d: LocalDate, id: String, e: JSONObject?) {
        Store.setLog(Repo.app, d.k(), id, e)
        Repo.app.getSystemService(NotificationManager::class.java)?.cancel(Notifier.checkId(d.k(), id))
        Scheduler.reschedule(Repo.app)
        Repo.version.intValue++
    }

    fun entryFor(a: Act, status: String, mins: Int, s: String?, e: String?): JSONObject {
        val o = JSONObject().put("status", status).put("mins", mins).put("name", a.name).put("cat", a.cat)
            .put("ps", a.start).put("pe", a.end).put("planned", a.minutes).put("at", System.currentTimeMillis())
        if (s != null) o.put("as", s)
        if (e != null) o.put("ae", e)
        return o
    }

    data class Row(val date: LocalDate, val id: String, val name: String, val cat: String, val planned: Int,
                   val status: String, val actual: Int, val ps: String, val pe: String)

    /** Tracked blocks on a day that have ended (or were logged). */
    fun rows(d: LocalDate): List<Row> {
        val dl = log().optJSONObject(d.k())
        val now = System.currentTimeMillis()
        val out = mutableListOf<Row>()
        val ids = mutableSetOf<String>()
        if (d.isBefore(since()) && dl == null) return out
        for (a in Repo.acts(d).filter { it.track }) {
            ids.add(a.id)
            val e = dl?.optJSONObject(a.id)
            val ended = epochAt(d, tm(a.start) + a.minutes) <= now
            if (e == null && (!ended || d.isBefore(since()))) continue
            out += Row(d, a.id, a.name, a.cat, a.minutes, e?.str("status", "none") ?: "none", e?.optInt("mins", 0) ?: 0, a.start, a.end)
        }
        dl?.keys()?.asSequence()?.filter { it !in ids }?.forEach { id ->
            val e = dl?.optJSONObject(id) ?: return@forEach
            out += Row(d, id, e.str("name", "Activity"), e.str("cat", "buffer"), e.optInt("planned", 0),
                e.str("status", "none"), e.optInt("mins", 0), e.str("ps"), e.str("pe"))
        }
        return out.sortedBy { tm(it.ps) }
    }

    data class Stats(val planned: Int, val actual: Int, val credit: Int, val done: Int, val partial: Int, val skipped: Int, val none: Int) {
        val pct: Int get() = if (planned > 0) Math.round(credit * 100f / planned) else 0
    }

    fun stats(rows: List<Row>) = Stats(
        rows.sumOf { it.planned }, rows.sumOf { it.actual }, rows.sumOf { minOf(it.actual, it.planned) },
        rows.count { it.status == "done" }, rows.count { it.status == "partial" },
        rows.count { it.status == "skipped" }, rows.count { it.status == "none" })

    /** Called when a workout is logged in Rep Ledger: tick the day's Gym/Health block as done. */
    fun markWorkoutDone(d: LocalDate): Boolean {
        val now = System.currentTimeMillis()
        val a = Repo.acts(d).firstOrNull { it.cat == "health" && it.track && entry(d, it.id) == null && epochAt(d, tm(it.start)) <= now }
            ?: return false
        set(d, a.id, entryFor(a, "done", a.minutes, a.start, a.end))
        return true
    }
}

// ---------------------------------------------------------------- journal
object Journal {
    private fun p() = Repo.app.getSharedPreferences("journal", Context.MODE_PRIVATE)
    fun all(): JSONObject = try { JSONObject(p().getString("entries", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }
    fun get(d: LocalDate): JSONObject? = all().optJSONObject(d.k())

    fun put(d: LocalDate, e: JSONObject?) {
        val a = all()
        if (e == null) a.remove(d.k()) else a.put(d.k(), e)
        p().edit().putString("entries", a.toString()).apply()
        Repo.version.intValue++
    }

    fun dir(): File = File(Repo.app.filesDir, "journal").apply { mkdirs() }
    fun file(name: String) = File(dir(), name)

    var lockEnabled: Boolean
        get() = p().getBoolean("lock", false)
        set(v) { p().edit().putBoolean("lock", v).apply(); Repo.version.intValue++ }
    var prompts: Boolean
        get() = p().getBoolean("prompts", true)
        set(v) { p().edit().putBoolean("prompts", v).apply(); Repo.version.intValue++ }

    /** Copies a picked/camera photo into private storage: resized to 1600px, rotated upright, JPEG. */
    fun importPhoto(uri: Uri): String? {
        try {
            val cr = Repo.app.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1600 || bounds.outHeight / (sample * 2) >= 1600) sample *= 2
            val bmp = cr.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            val rot = cr.openInputStream(uri)?.use {
                when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } ?: 0f
            val scale = minOf(1f, 1600f / maxOf(bmp.width, bmp.height))
            val m = Matrix().apply { if (scale < 1f) postScale(scale, scale); postRotate(rot) }
            val out = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            val name = "${System.currentTimeMillis()}_${uid()}.jpg"
            FileOutputStream(file(name)).use { out.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            return name
        } catch (e: Exception) {
            return null
        }
    }
}

/** Fingerprint / face / screen-lock gate for the journal. Re-locks after 2 minutes in the background. */
object Lock {
    val unlocked = mutableStateOf(false)
    private val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    fun available(c: Context) = BiometricManager.from(c).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(act: FragmentActivity, onOk: () -> Unit = {}) {
        if (!available(act)) { toast(act, "Set a screen lock (PIN, pattern or fingerprint) on your phone first."); return }
        val bp = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlocked.value = true
                onOk()
            }
        })
        bp.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle("Unlock your journal")
            .setSubtitle("Fingerprint, face or screen lock").setAllowedAuthenticators(AUTH).build())
    }
}

// ---------------------------------------------------------------- phone status
object Perms {
    fun missing(c: Context): Int {
        var n = 0
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm != null && !nm.areNotificationsEnabled()) n++
        if (!Scheduler.canExact(c)) n++
        if (Build.VERSION.SDK_INT >= 34 && nm != null && !nm.canUseFullScreenIntent()) n++
        val pm = c.getSystemService(PowerManager::class.java)
        if (pm != null && !pm.isIgnoringBatteryOptimizations(c.packageName)) n++
        return n
    }
    fun has(c: Context, perm: String) = c.checkSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED
}

data class PhoneEvent(val title: String, val begin: Long, val end: Long, val allDay: Boolean, val cal: String)

object PhoneCal {
    fun on(c: Context, d: LocalDate): List<PhoneEvent> {
        if (!Repo.settings().optBoolean("showPhoneCal", false) || Repo.settings().optBoolean("phoneSync", true)) return emptyList()
        val s = epochAt(d, 0); val e = epochAt(d.plusDays(1), 0)
        val arr = try { JSONArray(WebBridge.calendarEventsJson(c, s - 86_400_000L, e + 86_400_000L)) } catch (x: Exception) { JSONArray() }
        return arr.objs().map { PhoneEvent(it.str("title"), it.optLong("begin"), it.optLong("end"), it.optBoolean("allDay"), it.str("cal")) }
            .filter { pe ->
                if (pe.allDay) {
                    val b = Instant.ofEpochMilli(pe.begin).atZone(ZoneId.of("UTC")).toLocalDate()
                    val en = Instant.ofEpochMilli(pe.end).atZone(ZoneId.of("UTC")).toLocalDate()
                    !d.isBefore(b) && d.isBefore(en)
                } else pe.begin < e && pe.end > s
            }
    }
}
