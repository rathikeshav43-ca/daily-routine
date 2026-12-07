package com.dayroutine.app

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.provider.ContactsContract
import androidx.compose.runtime.mutableIntStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean

val DEFMSG = mapOf(
    "birthday" to "Happy birthday {name}! 🎂 Wishing you a wonderful year ahead. Have a great day!",
    "anniversary" to "Happy anniversary {name}! ❤️ Wishing you many more years of happiness together.",
)
val WISHABLE = setOf("birthday", "anniversary")

/**
 * Copies the phone's calendars (Google, Outlook, Samsung…) into the app's own events, so they show on
 * Today/Calendar and birthdays can carry automatic wishes once a contact is chosen.
 *
 * Rules: yearly events (birthdays, anniversaries) become one repeating event; everything else is copied
 * occurrence by occurrence for the next 120 days. Anything you edit in the app is never overwritten.
 * If an event disappears from the phone it's removed here too, unless you customised it.
 */
object CalSync {
    private const val PAST = 7L
    private const val AHEAD = 120L
    private val main = Handler(Looper.getMainLooper())
    private val running = AtomicBoolean(false)
    val tick = mutableIntStateOf(0)
    @Volatile var cals: List<PCal> = emptyList()

    data class PCal(val id: Long, val name: String, val account: String, val color: Int, val holiday: Boolean, val birthdays: Boolean)
    data class Item(val key: String, val calId: Long, val cal: String, val title: String, val date: String, val time: String?, val end: String,
                    val repeat: String, val until: String?, val type: String, val loc: String, val noYear: Boolean)
    class Pull(val cals: List<PCal>, val items: List<Item>, val ok: Boolean, val windowStart: String)

    private fun prefs(c: Context) = c.getSharedPreferences("calsync", Context.MODE_PRIVATE)
    fun lastAt(c: Context) = prefs(c).getLong("at", 0L)
    fun lastCount(c: Context) = prefs(c).getInt("n", 0)
    fun hasPerm(c: Context) = c.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    private fun settings(st: JSONObject) = st.optJSONObject("settings") ?: JSONObject().also { st.put("settings", it) }
    fun enabled(st: JSONObject) = settings(st).optBoolean("phoneSync", true) && Scheduler.mod(st, "calendar")
    fun offSet(st: JSONObject): Set<String> = (settings(st).optJSONArray("phoneCalsOff") ?: JSONArray()).let { a -> (0 until a.length()).map { a.optString(it) }.toSet() }

    // ------------------------------------------------------------ reading the phone
    fun calendars(c: Context): List<PCal>? {
        val proj = arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME, Calendars.OWNER_ACCOUNT, Calendars.CALENDAR_COLOR, Calendars.VISIBLE)
        val out = mutableListOf<PCal>()
        c.contentResolver.query(Calendars.CONTENT_URI, proj, null, null, null)?.use { cur ->
            while (cur.moveToNext()) {
                if (cur.getInt(5) != 1) continue
                val name = cur.getString(1) ?: "Calendar"
                val owner = cur.getString(3) ?: ""
                out += PCal(cur.getLong(0), name, cur.getString(2) ?: "", cur.getInt(4),
                    holiday = owner.contains("#holiday@") || name.contains("holiday", true),
                    birthdays = owner.contains("#contacts@") || owner.startsWith("addressbook#") || name.equals("Birthdays", true) || name.equals("Contacts", true))
            }
        } ?: return null
        return out
    }

    private val MEETING = Regex("\\b(meeting|meet|call|sync|stand-?up|review|interview|1:1|one[- ]on[- ]one|catch ?up|demo|webinar|zoom|teams|huddle|discussion)\\b")
    private val BDAY = Regex("\\b(birthday|bday|b'day|b-day|janmdin|janamdin)\\b")

    fun typeOf(title: String, cal: PCal?): String {
        val t = title.lowercase()
        return when {
            t.contains("anniversary") -> "anniversary"
            BDAY.containsMatchIn(t) -> "birthday"
            cal?.birthdays == true -> "birthday"
            MEETING.containsMatchIn(t) -> "meeting"
            t.startsWith("reminder") || t.contains("remind me") -> "reminder"
            else -> "event"
        }
    }

    /** Only plain "every year" rules become a repeating event; returns until-date ("" = forever) or null if not plain yearly. */
    private fun yearlyUntil(rrule: String, lastDate: Long, allDay: Boolean): String? {
        val m = rrule.split(';').mapNotNull { p -> p.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].uppercase() to it[1] } }.toMap()
        if (m["FREQ"]?.uppercase() != "YEARLY") return null
        if ((m["INTERVAL"] ?: "1") != "1") return null
        if (listOf("BYDAY", "BYSETPOS", "BYWEEKNO", "BYYEARDAY").any { m.containsKey(it) }) return null
        m["UNTIL"]?.let { u -> return try { LocalDate.parse(u.take(8), DateTimeFormatter.BASIC_ISO_DATE).toString() } catch (e: Exception) { "" } }
        if (m.containsKey("COUNT") && lastDate > 0) return dateOf(lastDate, allDay).minusDays(1).toString()
        return ""
    }

    private fun dateOf(ms: Long, allDay: Boolean): LocalDate =
        Instant.ofEpochMilli(ms).atZone(if (allDay) ZoneOffset.UTC else ZoneId.systemDefault()).toLocalDate()
    private fun timeOf(ms: Long): String = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalTime().let { hhmm(it.hour * 60 + it.minute) }

    fun pull(c: Context, off: Set<String>): Pull {
        val today = LocalDate.now()
        val ws = today.minusDays(PAST).toString()
        val fail = Pull(emptyList(), emptyList(), false, ws)
        if (!hasPerm(c)) return fail
        val all = calendars(c) ?: return fail
        val allowed = all.filter { it.id.toString() !in off }.associateBy { it.id }
        if (allowed.isEmpty()) return Pull(all, emptyList(), true, ws)
        val ids = allowed.keys.joinToString(",")
        val items = mutableListOf<Item>()
        val yearly = HashSet<Long>()

        // 1) yearly series (birthdays, anniversaries, any "every year" event) as one repeating event
        val ep = arrayOf(Events._ID, Events.CALENDAR_ID, Events.TITLE, Events.DTSTART, Events.ALL_DAY, Events.RRULE, Events.EVENT_LOCATION, Events.LAST_DATE)
        c.contentResolver.query(Events.CONTENT_URI, ep,
            "${Events.DELETED}=0 AND ${Events.RRULE} IS NOT NULL AND ${Events.ORIGINAL_ID} IS NULL AND ${Events.CALENDAR_ID} IN ($ids)", null, null)?.use { cur ->
            while (cur.moveToNext()) {
                val allDay = cur.getInt(4) == 1
                val until = yearlyUntil(cur.getString(5) ?: "", cur.getLong(7), allDay) ?: continue
                val id = cur.getLong(0); val cal = allowed[cur.getLong(1)]
                val title = cur.getString(2)?.trim().orEmpty().ifEmpty { "(No title)" }
                val start = cur.getLong(3)
                val d = dateOf(start, allDay)
                yearly += id
                if (until.isNotEmpty() && until < ws) continue
                items += Item("e$id", cur.getLong(1), cal?.name ?: "", title, d.toString(), if (allDay) null else timeOf(start), "",
                    "yearly", until.ifEmpty { null }, typeOf(title, cal), cur.getString(6) ?: "", noYear = d.year <= 1900)
            }
        } ?: return fail

        // 2) everything else, occurrence by occurrence, in a rolling window
        val zone = ZoneId.systemDefault()
        val from = today.minusDays(PAST).atStartOfDay(zone).toInstant().toEpochMilli()
        val to = today.plusDays(AHEAD).atStartOfDay(zone).toInstant().toEpochMilli()
        val b = Instances.CONTENT_URI.buildUpon(); ContentUris.appendId(b, from); ContentUris.appendId(b, to)
        val ip = arrayOf(Instances.EVENT_ID, Instances.CALENDAR_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY,
            Instances.EVENT_LOCATION, Instances.RRULE, Instances.ORIGINAL_ID, Instances.STATUS)
        c.contentResolver.query(b.build(), ip, "${Instances.CALENDAR_ID} IN ($ids)", null, "${Instances.BEGIN} ASC")?.use { cur ->
            while (cur.moveToNext() && items.size < 1500) {
                val eid = cur.getLong(0)
                if (eid in yearly) continue
                if (!cur.isNull(8) && cur.getLong(8) in yearly) continue   // moved occurrence of a yearly series
                if (!cur.isNull(9) && cur.getInt(9) == Events.STATUS_CANCELED) continue
                val allDay = cur.getInt(5) == 1
                val begin = cur.getLong(3); val end = cur.getLong(4)
                val repeating = !cur.getString(7).isNullOrEmpty() || !cur.isNull(8)
                val cal = allowed[cur.getLong(1)]
                val title = cur.getString(2)?.trim().orEmpty().ifEmpty { "(No title)" }
                val d = dateOf(begin, allDay)
                val endTxt = if (allDay) {
                    val last = dateOf(end, true).minusDays(1)
                    if (last.isAfter(d)) "until ${last.dayOfMonth} ${last.mon()}" else ""
                } else timeOf(end)
                items += Item(if (repeating) "i$eid@$begin" else "e$eid", cur.getLong(1), cal?.name ?: "", title, d.toString(),
                    if (allDay) null else timeOf(begin), endTxt, "none", null, typeOf(title, cal), cur.getString(6) ?: "", false)
            }
        } ?: return fail
        return Pull(all, items.distinctBy { it.key }, true, ws)
    }

    // ------------------------------------------------------------ merging into the app's events
    private fun sig(i: Item) = listOf(i.title, i.date, i.time, i.end, i.repeat, i.until, i.type, i.loc, i.cal, i.noYear).joinToString("|")

    private fun apply(o: JSONObject, i: Item) {
        o.put("title", i.title).put("type", i.type).put("date", i.date).put("time", i.time ?: JSONObject.NULL).put("end", i.end)
            .put("repeat", i.repeat).put("noYear", i.noYear).put("loc", i.loc).put("phoneCal", i.cal).put("phoneCalId", i.calId).put("phoneSig", sig(i))
        if (i.until != null) o.put("until", i.until) else o.remove("until")
        if (i.type in WISHABLE && o.optJSONObject("wish") == null)
            o.put("wish", JSONObject().put("on", false).put("channel", "sms").put("message", DEFMSG[i.type]).put("time", "00:05"))
    }

    fun nameTokens(s: String): List<String> = s.lowercase().replace(Regex("['’]s\\b"), " ")
        .replace(Regex("\\b(happy|birthday|bday|b'day|anniversary|wedding|marriage|of|the|and|day)\\b"), " ")
        .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length > 1 }

    /** Same person? Used only to avoid duplicates (the date must match as well), never to pick who gets a message. */
    fun sameName(o: JSONObject, title: String): Boolean {
        val a = nameTokens(title); if (a.isEmpty()) return false
        val b = nameTokens((o.optJSONObject("contact")?.str("name") ?: "") + " " + o.str("title"))
        return a.first() in b
    }

    fun customised(o: JSONObject) = o.optBoolean("edited") || o.optJSONObject("wish")?.optBoolean("on") == true ||
        !o.optJSONObject("contact")?.str("phone").isNullOrEmpty()

    /** Returns the number of changes made to st.events. */
    fun merge(st: JSONObject, pull: Pull): Int {
        val s = settings(st)
        val ignored = (s.optJSONArray("phoneIgnored") ?: JSONArray()).strs().toSet()
        val linked = s.optJSONObject("phoneLinked") ?: JSONObject().also { s.put("phoneLinked", it) }
        val remindDef = if (s.optBoolean("phoneRemind", false)) "at" else "none"
        var list = (st.optJSONArray("events") ?: JSONArray()).objs().toMutableList()
        val byKey = list.filter { it.str("source") == "phone" }.associateBy { it.str("phoneKey") }
        val ids = list.map { it.str("id") }.toSet()
        val seen = HashSet<String>()
        var n = 0
        val now = System.currentTimeMillis()
        for (i in pull.items) {
            seen += i.key
            if (i.key in ignored) continue
            val link = linked.optString(i.key, "")
            if (link.isNotEmpty()) { if (link in ids) continue else { linked.remove(i.key); n++ } }
            val ex = byKey[i.key]
            if (ex != null) {
                if (ex.optBoolean("phoneGone")) { ex.remove("phoneGone"); n++ }
                if (!ex.optBoolean("edited") && ex.str("phoneSig") != sig(i)) { apply(ex, i); n++ }
                continue
            }
            if (i.type in WISHABLE) {
                val dup = list.firstOrNull { o -> o.str("source") != "phone" && o.str("type") == i.type && o.str("repeat") == "yearly" &&
                    o.str("date").takeLast(5) == i.date.takeLast(5) && sameName(o, i.title) }
                if (dup != null) { linked.put(i.key, dup.str("id")); n++; continue }
            }
            val o = JSONObject().put("id", uid()).put("source", "phone").put("phoneKey", i.key).put("created", now)
                .put("remind", if (i.type in WISHABLE) "at" else remindDef)
            apply(o, i)
            list += o; n++
        }
        if (pull.ok) {
            list = list.filter { o ->
                if (o.str("source") != "phone" || o.str("phoneKey") in seen) return@filter true
                val past = o.str("repeat") == "none" && o.str("date") < pull.windowStart
                val keep = customised(o)
                if (keep && !past && !o.optBoolean("phoneGone")) { o.put("phoneGone", true); n++ }
                if (!keep) n++
                keep
            }.toMutableList()
            linked.keys().asSequence().toList().filter { it !in seen }.forEach { linked.remove(it); n++ }
        }
        if (n > 0) st.put("events", JSONArray(list))
        return n
    }

    /** Turning sync off: remove copied events you never touched; keep the ones you customised. */
    fun removeImported(st: JSONObject): Int {
        val list = (st.optJSONArray("events") ?: JSONArray()).objs()
        val keep = list.filter { it.str("source") != "phone" || customised(it) }
        st.put("events", JSONArray(keep))
        settings(st).put("phoneLinked", JSONObject())
        return list.size - keep.size
    }

    // ------------------------------------------------------------ running it
    /** In the app: read on a background thread, merge on the main thread. */
    fun syncAsync(c: Context, force: Boolean = false, minGapMs: Long = 15 * 60_000L, done: ((String) -> Unit)? = null) {
        val app = c.applicationContext
        if (!enabled(Repo.st)) { done?.invoke("Phone calendar sync is off"); return }
        if (!hasPerm(app)) { done?.invoke("Allow calendar access to sync"); return }
        if (!force && System.currentTimeMillis() - lastAt(app) < minGapMs) { done?.invoke(""); return }
        if (!running.compareAndSet(false, true)) { done?.invoke(""); return }
        val off = offSet(Repo.st)
        Thread {
            val pull = try { pull(app, off) } catch (e: Exception) { null }
            main.post {
                running.set(false)
                val msg = if (pull == null || !pull.ok) "Couldn't read your phone calendar" else {
                    cals = pull.cals
                    val n = merge(Repo.st, pull)
                    if (n > 0) Repo.save()
                    prefs(app).edit().putLong("at", System.currentTimeMillis()).putInt("n", pull.items.size).apply()
                    if (n > 0) "Synced ${pull.items.size} events from your phone" else "Already up to date"
                }
                tick.intValue++
                done?.invoke(msg)
            }
        }.start()
    }

    /** From the daily refresh / boot receivers, when the app may not be open. */
    @JvmStatic
    fun syncBackground(c: Context) {
        try {
            if (!hasPerm(c)) return
            val st = JSONObject(Store.state(c) ?: return)
            if (!enabled(st)) return
            val pull = pull(c, offSet(st))
            if (!pull.ok) return
            if (merge(st, pull) > 0) Store.saveState(c, st.toString())
            prefs(c).edit().putLong("at", System.currentTimeMillis()).putInt("n", pull.items.size).apply()
        } catch (e: Exception) { }
    }

    // ------------------------------------------------------------ contact birthdays & anniversaries
    private fun phoneFor(c: Context, contactId: String): String {
        c.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.IS_PRIMARY, ContactsContract.CommonDataKinds.Phone.TYPE),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID}=?", arrayOf(contactId), null)?.use { cur ->
            var best = ""; var score = -1
            while (cur.moveToNext()) {
                val num = cur.getString(0) ?: continue
                val sc = (if (cur.getInt(1) == 1) 2 else 0) + (if (cur.getInt(2) == ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE) 1 else 0)
                if (sc > score) { score = sc; best = num }
            }
            return best
        }
        return ""
    }

    private fun parseCDate(s: String): Pair<String, Boolean>? {
        val t = s.trim()
        Regex("^(\\d{4})-(\\d{2})-(\\d{2})").find(t)?.let { return "${it.groupValues[1]}-${it.groupValues[2]}-${it.groupValues[3]}" to false }
        Regex("^--(\\d{2})-?(\\d{2})$").find(t)?.let { return "2000-${it.groupValues[1]}-${it.groupValues[2]}" to true }
        Regex("^(\\d{4})(\\d{2})(\\d{2})$").find(t)?.let { return "${it.groupValues[1]}-${it.groupValues[2]}-${it.groupValues[3]}" to false }
        return null
    }

    /** Brings in every birthday/anniversary saved in Contacts, with the contact's number. Wishes stay off. */
    fun importContacts(c: Context, st: JSONObject): String {
        val list = mutableListOf<JSONObject>()
        c.contentResolver.query(ContactsContract.Data.CONTENT_URI,
            arrayOf(ContactsContract.Data.CONTACT_ID, ContactsContract.Data.DISPLAY_NAME, ContactsContract.CommonDataKinds.Event.START_DATE, ContactsContract.CommonDataKinds.Event.TYPE),
            "${ContactsContract.Data.MIMETYPE}=?", arrayOf(ContactsContract.CommonDataKinds.Event.CONTENT_ITEM_TYPE), null)?.use { cur ->
            while (cur.moveToNext()) {
                val type = when (cur.getInt(3)) {
                    ContactsContract.CommonDataKinds.Event.TYPE_BIRTHDAY -> "birthday"
                    ContactsContract.CommonDataKinds.Event.TYPE_ANNIVERSARY -> "anniversary"
                    else -> null
                } ?: continue
                list += JSONObject().put("contactId", cur.getLong(0).toString()).put("name", cur.getString(1) ?: "").put("date", cur.getString(2) ?: "").put("type", type)
            }
        }
        if (list.isEmpty()) return "No birthdays or anniversaries found in your contacts."
        val evs = (st.optJSONArray("events") ?: JSONArray()).objs().toMutableList()
        val linked = settings(st).optJSONObject("phoneLinked") ?: JSONObject().also { settings(st).put("phoneLinked", it) }
        var add = 0; var upd = 0; var skip = 0
        for (x in list) {
            val pd = parseCDate(x.str("date"))
            if (pd == null) { skip++; continue }
            val (date, noYear) = pd
            val type = x.str("type"); val name = x.str("name")
            val ex = evs.firstOrNull { it.str("source") == "contacts" && it.str("contactId") == x.str("contactId") && it.str("type") == type }
            if (ex != null) {
                ex.put("date", date).put("noYear", noYear)
                val ct = ex.optJSONObject("contact") ?: JSONObject().also { ex.put("contact", it) }
                ct.put("name", name)
                if (ct.str("phone").isEmpty()) ct.put("phone", phoneFor(c, x.str("contactId")))
                upd++; continue
            }
            // same person already copied from the phone calendar? replace the untouched copy, leave a customised one alone
            val dup = evs.firstOrNull { it.str("source") == "phone" && it.str("type") == type && it.str("date").takeLast(5) == date.takeLast(5) && sameName(it, name) }
            if (dup != null && customised(dup)) { upd++; continue }
            val o = JSONObject().put("id", uid()).put("type", type).put("title", if (type == "birthday") "$name's birthday" else "$name's anniversary")
                .put("date", date).put("noYear", noYear).put("time", JSONObject.NULL).put("repeat", "yearly").put("remind", "at")
                .put("contact", JSONObject().put("name", name).put("phone", phoneFor(c, x.str("contactId"))))
                .put("wish", JSONObject().put("on", false).put("channel", "sms").put("message", DEFMSG[type]).put("time", "00:05"))
                .put("source", "contacts").put("contactId", x.str("contactId")).put("created", System.currentTimeMillis())
            if (dup != null) { evs.remove(dup); linked.put(dup.str("phoneKey"), o.str("id")) }
            evs += o; add++
        }
        st.put("events", JSONArray(evs))
        return "Imported $add new, updated $upd" + (if (skip > 0) ", $skip skipped (odd date format)" else "") + ". Wishes are off until you switch them on."
    }
}
