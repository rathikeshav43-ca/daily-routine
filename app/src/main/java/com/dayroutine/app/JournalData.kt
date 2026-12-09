package com.dayroutine.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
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

data class JBook(val id: String, val name: String, val color: Long)
data class JTemplate(val id: String, val name: String, val body: String, val builtIn: Boolean = false)
data class JRem(val id: String, val time: String, val days: List<Int>, val text: String, val on: Boolean)

val JCOLORS = listOf(0xFF4F6BFF, 0xFFEC4899, 0xFF22C55E, 0xFFF59E0B, 0xFF7C3AED, 0xFF06B6D4, 0xFFEF4444, 0xFF64748B)

private val BUILTIN_TEMPLATES = listOf(
    JTemplate("t_daily", "Daily reflection", "## Highlights\n- \n\n## What I learned\n- \n\n## Tomorrow I will\n- [ ] ", true),
    JTemplate("t_grat", "Gratitude", "Three things I'm grateful for today:\n1. \n2. \n3. \n\nOne person who made my day better:\n", true),
    JTemplate("t_week", "Weekly review", "## Wins this week\n- \n\n## What didn't go well\n- \n\n## Focus for next week\n- [ ] \n- [ ] ", true),
    JTemplate("t_meet", "Meeting notes", "## Who & what\n\n\n## Decisions\n- \n\n## My actions\n- [ ] ", true),
)

/**
 * Journal 2.0: any number of entries per day, in separate journals, with tags, favourites, formatting,
 * media (photos, videos, voice notes, drawings), place and weather. Stored privately on the phone.
 * Entry: {id, journal, date, time, title, text, mood, energy, well, change, grateful, tags[], star,
 *         media[{t: photo|video|audio|drawing, f, dur?}], place{lat,lon,name}?, weather{temp,code,desc}?, created, updated}
 */
object Journal {
    private fun p(c: Context = Repo.app) = c.getSharedPreferences("journal", Context.MODE_PRIVATE)
    private var cache: JSONObject? = null

    // ------------------------------------------------------------ entries
    private fun store(): JSONObject {
        cache?.let { return it }
        migrate(Repo.app)
        val o = try { JSONObject(p().getString("entries2", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }
        cache = o
        return o
    }
    private fun write() { p().edit().putString("entries2", store().toString()).apply(); Repo.version.intValue++; Widgets.refresh(Repo.app) }

    fun all(): List<JSONObject> = store().let { o -> o.keys().asSequence().mapNotNull { o.optJSONObject(it) }.toList() }
        .sortedWith(compareByDescending<JSONObject> { it.str("date") }.thenByDescending { it.str("time") })
    fun byId(id: String): JSONObject? = store().optJSONObject(id)
    fun onDate(d: LocalDate): List<JSONObject> = all().filter { it.str("date") == d.k() }.sortedBy { it.str("time") }
    fun save(e: JSONObject) { e.put("updated", System.currentTimeMillis()); store().put(e.str("id"), e); write() }
    fun delete(id: String) {
        store().optJSONObject(id)?.let { e -> media(e).forEach { m -> file(m.str("f")).delete() } }
        store().remove(id); write()
    }
    fun media(e: JSONObject): List<JSONObject> = (e.optJSONArray("media") ?: JSONArray()).objs()

    fun newEntry(d: LocalDate, journal: String? = null): JSONObject {
        val now = LocalTime.now()
        val t = if (d == LocalDate.now()) hhmm(now.hour * 60 + now.minute) else "21:00"
        val j = journal ?: current.takeIf { it != "all" && journals().any { b -> b.id == it } } ?: journals().first().id
        return JSONObject().put("id", "j${System.currentTimeMillis()}${uid().take(4)}").put("journal", j).put("date", d.k()).put("time", t)
            .put("title", "").put("text", "").put("mood", 0).put("energy", 0).put("tags", JSONArray()).put("media", JSONArray())
            .put("star", false).put("created", System.currentTimeMillis())
    }

    fun isEmpty(e: JSONObject) = e.str("title").isBlank() && e.str("text").isBlank() && e.optInt("mood") == 0 && e.optInt("energy") == 0 &&
        listOf("well", "change", "grateful").all { e.str(it).isBlank() } && media(e).isEmpty()

    /** One-per-day entries from Release 5–7 become normal entries in the Personal journal. The old data is kept as a fallback. */
    private fun migrate(c: Context) {
        val pr = p(c)
        if (pr.contains("entries2")) return
        val old = try { JSONObject(pr.getString("entries", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }
        val out = JSONObject()
        for (k in old.keys()) {
            val e = old.optJSONObject(k) ?: continue
            val media = JSONArray()
            (e.optJSONArray("photos") ?: JSONArray()).strs().forEach { media.put(JSONObject().put("t", "photo").put("f", it)) }
            val upd = e.optLong("updated", 0L)
            val time = if (upd > 0) Instant.ofEpochMilli(upd).atZone(ZoneId.systemDefault()).let { z -> if (z.toLocalDate().k() == k) hhmm(z.hour * 60 + z.minute) else "21:00" } else "21:00"
            out.put("m$k", JSONObject().put("id", "m$k").put("journal", "personal").put("date", k).put("time", time).put("title", "")
                .put("text", e.str("text")).put("mood", e.optInt("mood")).put("energy", e.optInt("energy"))
                .put("well", e.str("well")).put("change", e.str("change")).put("grateful", e.str("grateful"))
                .put("media", media).put("tags", JSONArray()).put("star", false).put("created", upd).put("updated", upd))
        }
        pr.edit().putString("entries2", out.toString()).apply()
    }

    // ------------------------------------------------------------ journals, templates, reminders, settings
    fun journals(): List<JBook> {
        val a = try { JSONArray(p().getString("journals", "[]")) } catch (e: Exception) { JSONArray() }
        val l = a.objs().map { JBook(it.str("id"), it.str("name"), it.optLong("color", 0xFF4F6BFF)) }
        return l.ifEmpty { listOf(JBook("personal", "Personal", 0xFF4F6BFF)) }
    }
    fun saveJournals(l: List<JBook>) {
        p().edit().putString("journals", JSONArray(l.map { JSONObject().put("id", it.id).put("name", it.name).put("color", it.color) }).toString()).apply()
        Repo.version.intValue++
    }
    fun book(id: String) = journals().firstOrNull { it.id == id } ?: journals().first()
    fun deleteJournal(id: String) {
        val rest = journals().filter { it.id != id }
        if (rest.isEmpty()) return
        all().filter { it.str("journal") == id }.forEach { it.put("journal", rest.first().id); store().put(it.str("id"), it) }
        saveJournals(rest); write()
        if (current == id) current = "all"
    }
    var current: String
        get() = p().getString("current", "all") ?: "all"
        set(v) { p().edit().putString("current", v).apply(); Repo.version.intValue++ }

    fun templates(): List<JTemplate> {
        val a = try { JSONArray(p().getString("templates", "[]")) } catch (e: Exception) { JSONArray() }
        val hidden = (try { JSONArray(p().getString("hiddenTemplates", "[]")) } catch (e: Exception) { JSONArray() }).strs().toSet()
        return BUILTIN_TEMPLATES.filter { it.id !in hidden } + a.objs().map { JTemplate(it.str("id"), it.str("name"), it.str("body")) }
    }
    fun addTemplate(name: String, body: String) {
        val a = try { JSONArray(p().getString("templates", "[]")) } catch (e: Exception) { JSONArray() }
        a.put(JSONObject().put("id", "t${System.currentTimeMillis()}").put("name", name).put("body", body))
        p().edit().putString("templates", a.toString()).apply(); Repo.version.intValue++
    }
    fun deleteTemplate(t: JTemplate) {
        if (t.builtIn) {
            val h = try { JSONArray(p().getString("hiddenTemplates", "[]")) } catch (e: Exception) { JSONArray() }
            h.put(t.id); p().edit().putString("hiddenTemplates", h.toString()).apply()
        } else {
            val a = try { JSONArray(p().getString("templates", "[]")) } catch (e: Exception) { JSONArray() }
            p().edit().putString("templates", JSONArray(a.objs().filter { it.str("id") != t.id }).toString()).apply()
        }
        Repo.version.intValue++
    }

    fun reminders(c: Context = Repo.app): List<JRem> {
        val a = try { JSONArray(p(c).getString("reminders", "[]")) } catch (e: Exception) { JSONArray() }
        return a.objs().map { JRem(it.str("id"), it.str("time", "21:30"), (it.optJSONArray("days") ?: JSONArray()).let { d -> (0 until d.length()).map { i -> d.optInt(i) } },
            it.str("text"), it.optBoolean("on", true)) }
    }
    fun saveReminders(l: List<JRem>) {
        p().edit().putString("reminders", JSONArray(l.map { JSONObject().put("id", it.id).put("time", it.time).put("days", JSONArray(it.days)).put("text", it.text).put("on", it.on) }).toString()).apply()
        JournalReminders.schedule(Repo.app)
        Repo.version.intValue++
    }

    var lockEnabled: Boolean
        get() = p().getBoolean("lock", false)
        set(v) { p().edit().putBoolean("lock", v).apply(); Repo.version.intValue++ }
    var prompts: Boolean
        get() = p().getBoolean("prompts", true)
        set(v) { p().edit().putBoolean("prompts", v).apply(); Repo.version.intValue++ }
    var autoPlace: Boolean
        get() = p().getBoolean("autoPlace", false)
        set(v) { p().edit().putBoolean("autoPlace", v).apply(); Repo.version.intValue++ }

    // ------------------------------------------------------------ insights
    fun dayMood(list: List<JSONObject>, key: String): Int = list.map { it.optInt(key) }.filter { it > 0 }.let { if (it.isEmpty()) 0 else Math.round(it.average()).toInt() }
    fun dates(): Set<String> = all().map { it.str("date") }.toSet()
    fun streak(): Int {
        val ds = dates(); var d = LocalDate.now()
        if (d.k() !in ds) d = d.minusDays(1)
        var n = 0
        while (d.k() in ds) { n++; d = d.minusDays(1) }
        return n
    }
    fun longestStreak(): Int {
        val ds = dates().mapNotNull { try { LocalDate.parse(it) } catch (e: Exception) { null } }.sorted()
        var best = 0; var run = 0; var prev: LocalDate? = null
        for (d in ds) { run = if (prev != null && d == prev.plusDays(1)) run + 1 else 1; best = maxOf(best, run); prev = d }
        return best
    }
    fun plain(e: JSONObject): String = listOf(e.str("title"), stripMd(e.str("text")), e.str("well"), e.str("change"), e.str("grateful"))
        .filter { it.isNotBlank() }.joinToString("\n")
    fun words(e: JSONObject) = plain(e).split(Regex("\\s+")).count { it.isNotBlank() }
    fun tags(e: JSONObject): List<String> = (e.optJSONArray("tags") ?: JSONArray()).strs()
    fun allTags(): List<Pair<String, Int>> = all().flatMap { tags(it) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key to it.value }

    fun matches(e: JSONObject, q: String): Boolean {
        if (q.isBlank()) return true
        val hay = (plain(e) + " " + tags(e).joinToString(" ") { "#$it" } + " " + (e.optJSONObject("place")?.str("name") ?: "")).lowercase()
        return q.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }.all { hay.contains(it) }
    }

    // ------------------------------------------------------------ files
    fun dir(): File = File(Repo.app.filesDir, "journal").apply { mkdirs() }
    fun file(name: String) = File(dir(), name)
    fun uri(c: Context, name: String): Uri = FileProvider.getUriForFile(c, c.packageName + ".files", file(name))
    fun mimeOf(name: String) = when (name.substringAfterLast('.').lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"; "png" -> "image/png"; "mp4" -> "video/mp4"; "m4a" -> "audio/mp4"; "3gp" -> "video/3gpp"; else -> "application/octet-stream"
    }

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

    /** Videos are copied as-is (up to 300 MB each). */
    fun importVideo(uri: Uri): String? = try {
        val cr = Repo.app.contentResolver
        val size = cr.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        if (size > 300L * 1024 * 1024) null else {
            val name = "v_${System.currentTimeMillis()}_${uid()}.mp4"
            cr.openInputStream(uri)?.use { i -> FileOutputStream(file(name)).use { i.copyTo(it) } } ?: throw IllegalStateException()
            name
        }
    } catch (e: Exception) { null }

    fun importAny(c: Context, uri: Uri): JSONObject? {
        val type = c.contentResolver.getType(uri) ?: ""
        return if (type.startsWith("video")) importVideo(uri)?.let { JSONObject().put("t", "video").put("f", it) }
        else importPhoto(uri)?.let { JSONObject().put("t", "photo").put("f", it) }
    }

    fun saveDrawing(b: Bitmap): String? = try {
        val name = "d_${System.currentTimeMillis()}_${uid()}.png"
        FileOutputStream(file(name)).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        name
    } catch (e: Exception) { null }

    // ------------------------------------------------------------ backup (used by the data folder)
    fun exportJson(c: Context): JSONObject {
        migrate(c)
        val pr = p(c)
        fun arr(k: String) = try { JSONArray(pr.getString(k, "[]")) } catch (e: Exception) { JSONArray() }
        return JSONObject().put("v", 2)
            .put("entries", try { JSONObject(pr.getString("entries2", "{}") ?: "{}") } catch (e: Exception) { JSONObject() })
            .put("journals", arr("journals")).put("templates", arr("templates")).put("hiddenTemplates", arr("hiddenTemplates")).put("reminders", arr("reminders"))
    }

    fun importJson(c: Context, o: JSONObject) {
        val ed = p(c).edit()
        if (o.optInt("v") == 2) {
            ed.putString("entries2", (o.optJSONObject("entries") ?: JSONObject()).toString())
            listOf("journals", "templates", "hiddenTemplates", "reminders").forEach { k -> o.optJSONArray(k)?.let { ed.putString(k, it.toString()) } }
        } else {
            ed.putString("entries", o.toString()).remove("entries2") // old one-per-day backup: converted on next open
        }
        ed.commit()
        cache = null
    }
}

/** Fingerprint / face / screen-lock gate for the journal. Re-locks after 2 minutes in the background. */
object Lock {
    val unlocked = mutableStateOf(false)
    private val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL
    fun available(c: Context) = BiometricManager.from(c).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(act: FragmentActivity, title: String = "Unlock your journal", onOk: () -> Unit = {}) {
        if (!available(act)) { toast(act, "Set a screen lock (PIN, pattern or fingerprint) on your phone first."); return }
        val bp = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                unlocked.value = true
                onOk()
            }
        })
        bp.authenticate(BiometricPrompt.PromptInfo.Builder().setTitle(title)
            .setSubtitle("Fingerprint, face or screen lock").setAllowedAuthenticators(AUTH).build())
    }
}

/** Plain text from the light markdown the editor writes (for previews, search, PDF). */
fun stripMd(s: String): String = s.lines().joinToString("\n") { l ->
    l.replace(Regex("^#{1,3}\\s+"), "").replace(Regex("^- \\[[xX]\\]\\s?"), "☑ ").replace(Regex("^- \\[ \\]\\s?"), "☐ ").replace(Regex("^[-*]\\s+"), "• ").replace(Regex("^>\\s?"), "")
        .replace(Regex("\\*\\*(.+?)\\*\\*"), "$1").replace(Regex("(?<![\\w*])[_*](.+?)[_*](?![\\w*])"), "$1").replace(Regex("==(.+?)=="), "$1")
}.trim()
