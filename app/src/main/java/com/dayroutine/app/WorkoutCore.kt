package com.dayroutine.app

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.mutableIntStateOf
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate

// ================================================================ reference data (assets/workout_data.json, extracted from Rep Ledger)
data class Food(val id: String, val name: String, val unit: String, val kcal: Double, val p: Double, val c: Double, val f: Double,
                val type: String, val root: Boolean, val step: Double)
data class MealT(val id: String, val name: String, val slots: String, val cuisine: String, val items: List<Pair<String, Double>>, val custom: Boolean = false)
data class Ex(val name: String, val category: String, val equipment: String, val pat: String, val kind: String, val lvl: Int,
              val pri: List<String>, val sec: List<String>, val steps: List<String>, val cues: List<String>, val avoid: List<String>,
              val note: String, val custom: Boolean = false)
data class Diet(val label: String, val types: List<String>, val jain: Boolean)
data class Goal(val key: String, val label: String, val adj: Double, val prot: Double, val scheme: String)
/** Muscle-map shape: polygon (pts) or ellipse (cx,cy,rx,ry,rot); centre shapes are not mirrored. */
data class MShape(val m: String, val pts: List<Pair<Float, Float>>?, val ell: List<Float>?, val centre: Boolean)
data class BShape(val t: String, val v: List<Float>)

fun JSONArray.strs(): List<String> = (0 until length()).map { optString(it) }
fun JSONArray.nums(): List<Double> = (0 until length()).map { optDouble(it) }

object WD {
    var loaded = false
    val foods = LinkedHashMap<String, Food>()
    val meals = mutableListOf<MealT>()
    val diets = LinkedHashMap<String, Diet>()
    val cuisines = LinkedHashMap<String, String>()
    val slotLabel = HashMap<String, String>()
    val ex = mutableListOf<Ex>()
    val exBy = HashMap<String, Ex>()
    var libCats = listOf<String>(); var eqTypes = listOf<String>()
    val muscles = LinkedHashMap<String, String>()
    val focusGroups = LinkedHashMap<String, List<String>>()
    val focusPatterns = HashMap<String, List<String>>()
    val mapFront = mutableListOf<MShape>(); val mapBack = mutableListOf<MShape>()
    val mapFrontBody = mutableListOf<BShape>(); val mapBackBody = mutableListOf<BShape>()
    val activity = LinkedHashMap<String, Pair<Double, String>>()
    val goals = LinkedHashMap<String, Goal>()
    val exp = LinkedHashMap<String, String>(); val equip = LinkedHashMap<String, String>()
    val equipAllowed = HashMap<String, List<String>?>()
    val slotSplit = HashMap<Int, List<Pair<String, Double>>>()
    val dayTemplates = HashMap<String, Pair<String, List<String>>>()
    val trainWeekdays = HashMap<Int, List<Int>>()
    val patternFallback = HashMap<String, List<String>>()

    private fun shapes(a: JSONArray, out: MutableList<MShape>) = a.objs().forEach { s ->
        val p = s.optJSONArray("p")
        out += MShape(s.str("m"), p?.let { arr -> (0 until arr.length()).map { i -> arr.getJSONArray(i).let { it.getDouble(0).toFloat() to it.getDouble(1).toFloat() } } },
            s.optJSONArray("e")?.nums()?.map { it.toFloat() }, s.optInt("c", 0) == 1)
    }
    private fun bodies(a: JSONArray, out: MutableList<BShape>) = a.objs().forEach { s ->
        out += when (s.str("t")) {
            "c" -> BShape("c", listOf(s.optDouble("cx"), s.optDouble("cy"), s.optDouble("r")).map { it.toFloat() })
            "r" -> BShape("r", listOf(s.optDouble("x"), s.optDouble("y"), s.optDouble("w"), s.optDouble("h"), s.optDouble("rx")).map { it.toFloat() })
            else -> BShape("e", listOf(s.optDouble("cx"), s.optDouble("cy"), s.optDouble("rx"), s.optDouble("ry")).map { it.toFloat() })
        }
    }

    fun load(c: Context) {
        if (loaded) return
        val j = JSONObject(c.assets.open("workout_data.json").bufferedReader().use { it.readText() })
        j.getJSONArray("foods").let { a -> for (i in 0 until a.length()) { val r = a.getJSONArray(i)
            foods[r.getString(0)] = Food(r.getString(0), r.getString(1), r.getString(2), r.getDouble(3), r.getDouble(4), r.getDouble(5), r.getDouble(6),
                r.getString(7), r.optInt(8) == 1, r.getDouble(9)) } }
        j.getJSONArray("meals").let { a -> for (i in 0 until a.length()) { val r = a.getJSONArray(i); val it = r.getJSONArray(4)
            meals += MealT(r.getString(0), r.getString(1), r.getString(2), r.getString(3), (0 until it.length()).map { k -> it.getJSONArray(k).let { x -> x.getString(0) to x.getDouble(1) } }) } }
        j.getJSONArray("diets").let { a -> for (i in 0 until a.length()) { val r = a.getJSONArray(i); diets[r.getString(0)] = Diet(r.getString(1), r.getJSONArray(2).strs(), r.getBoolean(3)) } }
        j.getJSONArray("cuisines").let { a -> for (i in 0 until a.length()) { val r = a.getJSONArray(i); cuisines[r.getString(0)] = r.getString(1) } }
        j.getJSONObject("slotLabel").let { o -> o.keys().forEach { slotLabel[it] = o.getString(it) } }
        j.getJSONArray("ex").objs().forEach { e ->
            val x = Ex(e.str("name"), e.str("category"), e.str("equipment"), e.str("pat"), e.str("kind"), e.optInt("lvl", 1),
                e.getJSONArray("pri").strs(), e.getJSONArray("sec").strs(), e.getJSONArray("steps").strs(), e.getJSONArray("cues").strs(),
                e.getJSONArray("avoid").strs(), e.str("note"))
            ex += x; exBy[x.name.lowercase()] = x
        }
        libCats = j.getJSONArray("libCats").strs(); eqTypes = j.getJSONArray("eqTypes").strs()
        j.getJSONArray("muscles").let { a -> for (i in 0 until a.length()) { val r = a.getJSONArray(i); muscles[r.getString(0)] = r.getString(1) } }
        j.getJSONArray("focusGroups").let { a -> for (i in 0 until a.length()) { val r = a.getJSONArray(i); focusGroups[r.getString(0)] = r.getJSONArray(1).strs() } }
        j.getJSONObject("focusPatterns").let { o -> o.keys().forEach { focusPatterns[it] = o.getJSONArray(it).strs() } }
        shapes(j.getJSONArray("mapFront"), mapFront); shapes(j.getJSONArray("mapBack"), mapBack)
        bodies(j.getJSONArray("mapFrontBody"), mapFrontBody); bodies(j.getJSONArray("mapBackBody"), mapBackBody)
        j.getJSONArray("activity").let { a -> for (i in 0 until a.length()) { val r = a.getJSONArray(i); activity[r.getString(0)] = r.getDouble(1) to r.getString(2) } }
        j.getJSONArray("goals").let { a -> for (i in 0 until a.length()) { val r = a.getJSONArray(i); goals[r.getString(0)] = Goal(r.getString(0), r.getString(1), r.getDouble(2), r.getDouble(3), r.getString(4)) } }
        j.getJSONArray("exp").let { a -> for (i in 0 until a.length()) { val r = a.getJSONArray(i); exp[r.getString(0)] = r.getString(1) } }
        j.getJSONArray("equip").let { a -> for (i in 0 until a.length()) { val r = a.getJSONArray(i); equip[r.getString(0)] = r.getString(1) } }
        j.getJSONObject("equipAllowed").let { o -> o.keys().forEach { equipAllowed[it] = o.optJSONArray(it)?.strs() } }
        j.getJSONObject("slotSplit").let { o -> o.keys().forEach { k -> val a = o.getJSONArray(k); slotSplit[k.toInt()] = (0 until a.length()).map { a.getJSONArray(it).let { x -> x.getString(0) to x.getDouble(1) } } } }
        j.getJSONObject("dayTemplates").let { o -> o.keys().forEach { k -> val a = o.getJSONArray(k); dayTemplates[k] = a.getString(0) to a.getJSONArray(1).strs() } }
        j.getJSONObject("trainWeekdays").let { o -> o.keys().forEach { k -> trainWeekdays[k.toInt()] = o.getJSONArray(k).nums().map { it.toInt() } } }
        j.getJSONObject("patternFallback").let { o -> o.keys().forEach { patternFallback[it] = o.getJSONArray(it).strs() } }
        loaded = true
    }
}

// ================================================================ storage: same "docs" format as Rep Ledger backups
object W {
    val version = mutableIntStateOf(0)
    private lateinit var file: File
    private lateinit var prefs: android.content.SharedPreferences
    var docs = JSONObject()

    fun load(c: Context) {
        WD.load(c)
        file = File(c.filesDir, "workout.json")
        prefs = c.getSharedPreferences("workout", Context.MODE_PRIVATE)
        docs = try { if (file.exists()) JSONObject(file.readText()) else JSONObject() } catch (e: Exception) { JSONObject() }
        version.intValue++
    }

    fun persist() { file.writeText(docs.toString()); version.intValue++; Widgets.refresh(Repo.app) }
    fun ready(c: Context) { if (!this::file.isInitialized) load(c) }
    var migrated: Boolean
        get() = prefs.getBoolean("migrated", false)
        set(v) { prefs.edit().putBoolean("migrated", v).apply() }

    fun core(): JSONObject = docs.optJSONObject("core") ?: JSONObject().put("v", 4).put("profiles", JSONArray())
        .put("customExercises", JSONArray()).put("customMeals", JSONArray()).also { docs.put("core", it) }
    fun profiles(): List<JSONObject> = (core().optJSONArray("profiles") ?: JSONArray()).objs()
    fun active(): JSONObject? { val id = core().str("activeProfileId"); return profiles().firstOrNull { it.str("id") == id } ?: profiles().firstOrNull() }
    fun pid(): String = active()?.str("id").orEmpty()
    fun setActive(id: String) { core().put("activeProfileId", id); persist() }

    fun saveProfile(p: JSONObject) {
        val arr = core().optJSONArray("profiles") ?: JSONArray().also { core().put("profiles", it) }
        val i = arr.objs().indexOfFirst { it.str("id") == p.str("id") }
        if (i >= 0) arr.put(i, p) else arr.put(p)
        persist()
    }

    fun deleteProfile(id: String) {
        val arr = core().optJSONArray("profiles") ?: return
        core().put("profiles", JSONArray(arr.objs().filter { it.str("id") != id }))
        docs.keys().asSequence().toList().filter { it.endsWith("_$id") || it.contains("_${id}_") }.forEach { docs.remove(it) }
        if (core().str("activeProfileId") == id) core().put("activeProfileId", profiles().firstOrNull()?.str("id") ?: "")
        persist()
    }

    // ---- workout log
    fun entries(pid: String = pid()): List<JSONObject> = docs.keys().asSequence().filter { it.startsWith("log_${pid}_") }
        .flatMap { (docs.optJSONObject(it)?.optJSONArray("entries") ?: JSONArray()).objs() }.toList()

    fun addEntry(e: JSONObject) {
        val id = "log_${e.str("profileId")}_${e.str("date").take(4)}"
        val d = docs.optJSONObject(id) ?: JSONObject().put("entries", JSONArray()).also { docs.put(id, it) }
        d.getJSONArray("entries").put(e); persist()
    }

    fun deleteEntry(entryId: String) {
        docs.keys().asSequence().toList().filter { it.startsWith("log_") }.forEach { k ->
            val arr = docs.optJSONObject(k)?.optJSONArray("entries") ?: return@forEach
            val keep = arr.objs().filter { it.str("id") != entryId }
            if (keep.size != arr.length()) { if (keep.isEmpty()) docs.remove(k) else docs.put(k, JSONObject().put("entries", JSONArray(keep))) }
        }
        persist()
    }

    fun clearEntries(pid: String) { docs.keys().asSequence().toList().filter { it.startsWith("log_${pid}_") }.forEach { docs.remove(it) }; persist() }

    // ---- food diary
    fun diary(date: String, pid: String = pid()): MutableList<JSONObject> =
        (docs.optJSONObject("food_${pid}_${date.take(4)}")?.optJSONObject("days")?.optJSONArray(date) ?: JSONArray()).objs().toMutableList()

    fun setDiary(date: String, items: List<JSONObject>, pid: String = pid()) {
        val id = "food_${pid}_${date.take(4)}"
        val d = docs.optJSONObject(id) ?: JSONObject().put("days", JSONObject()).also { docs.put(id, it) }
        val days = d.optJSONObject("days") ?: JSONObject().also { d.put("days", it) }
        if (items.isEmpty()) days.remove(date) else days.put(date, JSONArray(items))
        persist()
    }

    // ---- body weight
    fun body(pid: String = pid()): List<JSONObject> = (docs.optJSONObject("body_$pid")?.optJSONArray("weights") ?: JSONArray()).objs().sortedBy { it.str("date") }
    fun setBody(list: List<JSONObject>, pid: String = pid()) { docs.put("body_$pid", JSONObject().put("weights", JSONArray(list.sortedBy { it.str("date") }))); persist() }

    fun addWeight(date: String, kg: Double, waist: Double?) {
        val list = body().filter { it.str("date") != date }.toMutableList()
        list += JSONObject().put("date", date).put("kg", kg).also { if (waist != null && waist > 0) it.put("waist", waist) }
        setBody(list)
        val p = active()
        if (p != null && body().lastOrNull()?.str("date") == date && p.optDouble("weight") != kg) { p.put("weight", kg); saveProfile(p) }
    }

    // ---- plan state (meal seed/swaps, training seed/swaps, any custom AI plans from claude.ai)
    fun plan(pid: String = pid()): JSONObject {
        val d = docs.optJSONObject("plan_$pid") ?: JSONObject()
        if (d.optInt("seed", 0) == 0) d.put("seed", 1)
        if (!d.has("swaps")) d.put("swaps", JSONObject())
        if (!d.has("aiDays")) d.put("aiDays", JSONObject())
        if (!d.has("trainSeed")) d.put("trainSeed", 0)
        if (!d.has("trainSwaps")) d.put("trainSwaps", JSONObject())
        return d
    }
    fun savePlan(plan: JSONObject, pid: String = pid()) { docs.put("plan_$pid", plan); persist() }

    fun customExercises(): JSONArray = core().optJSONArray("customExercises") ?: JSONArray().also { core().put("customExercises", it) }
    fun customMeals(): JSONArray = core().optJSONArray("customMeals") ?: JSONArray().also { core().put("customMeals", it) }

    // ---- backup
    fun exportJson(): String = JSONObject().put("app", "rep-ledger").put("version", 4).put("exportedAt", Instant.now().toString()).put("docs", docs).toString(1)

    /** Accepts a Rep Ledger backup (current or older shape) and returns its docs, or null. */
    fun parseBackup(text: String): JSONObject? = try {
        val j = JSONObject(text.trimStart('﻿'))
        val d = j.optJSONObject("docs")
        when {
            d != null && d.optJSONObject("core") != null -> d
            j.optJSONArray("profiles") != null -> {
                val profs = j.getJSONArray("profiles")
                val out = JSONObject().put("core", JSONObject().put("v", 4).put("profiles", profs)
                    .put("activeProfileId", profs.optJSONObject(0)?.str("id") ?: "").put("customExercises", j.optJSONArray("customExercises") ?: JSONArray())
                    .put("customMeals", JSONArray()))
                (j.optJSONArray("entries") ?: JSONArray()).objs().forEach { x ->
                    val id = "log_${x.str("profileId")}_${x.str("date").take(4)}"
                    (out.optJSONObject(id) ?: JSONObject().put("entries", JSONArray()).also { out.put(id, it) }).getJSONArray("entries").put(x)
                }
                out
            }
            else -> null
        }
    } catch (e: Exception) { null }

    fun replaceAll(newDocs: JSONObject) { docs = newDocs; persist() }
}

/** Saves a text file into Downloads (Android 10+) and offers to open/share it. */
fun saveToDownloads(c: Context, name: String, content: String, mime: String): String {
    return try {
        if (Build.VERSION.SDK_INT < 29) {
            c.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, name)
                .putExtra(Intent.EXTRA_TEXT, content), "Save $name").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            "Choose where to save $name"
        } else {
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri: Uri = c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return "Couldn't create the file"
            c.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray()) }
            "Saved to Downloads/$name"
        }
    } catch (e: Exception) { "Save failed: ${e.message}" }
}

// ================================================================ logic (ported 1:1 from Rep Ledger so plans come out the same)
data class Macro(val kcal: Double, val p: Double, val c: Double, val f: Double) {
    operator fun plus(o: Macro) = Macro(kcal + o.kcal, p + o.p, c + o.c, f + o.f)
}
data class Targets(val bmr: Int, val tdee: Int, val kcal: Int, val p: Int, val c: Int, val f: Int, val fiber: Int, val water: Double,
                   val bmi: Double, val weekly: Double, val goal: Goal, val refW: Int)

fun jround(x: Double): Long = Math.round(x)
fun roundTo(n: Double, step: Double): Double = Math.round(n / step) * step
fun clampD(n: Double, a: Double, b: Double) = maxOf(a, minOf(b, n))
fun num(d: Double): String = if (d == Math.floor(d) && !d.isInfinite()) d.toLong().toString() else ((Math.round(d * 10) / 10.0).toString())
fun shortDate(s: String): String = try { LocalDate.parse(s).let { "${it.mon()} ${it.dayOfMonth}" } } catch (e: Exception) { s }
fun weekdayIdx(d: LocalDate): Int = d.dayOfWeek.value - 1
fun dateOfWeekday(i: Int): LocalDate { val t = LocalDate.now(); return t.minusDays(weekdayIdx(t).toLong()).plusDays(i.toLong()) }
val WDS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")
val WDL = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")

fun hashStr(s: String): Long { var h = -2128831035; for (ch in s) { h = h xor ch.code; h *= 16777619 }; return h.toLong() and 0xffffffffL }
class Rng(seed: Long) {
    private var a = seed.toInt()
    fun next(): Double {
        a += 0x6D2B79F5
        var t = (a xor (a ushr 15)) * (1 or a)
        t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
        return ((t xor (t ushr 14)).toLong() and 0xffffffffL).toDouble() / 4294967296.0
    }
}

fun fmtQty(q: Double): String {
    val w = Math.floor(q + 1e-9).toLong(); val fr = Math.round((q - w) * 100) / 100.0
    val map = mapOf(0.25 to "¼", 0.5 to "½", 0.75 to "¾")
    if (fr == 0.0) return w.toString()
    map[fr]?.let { return (if (w > 0) w.toString() else "") + it }
    return num(Math.round(q * 10) / 10.0)
}
fun qtyUnit(q: Double, unit: String) = if (unit.firstOrNull()?.isDigit() == true) "${fmtQty(q)} × $unit" else "${fmtQty(q)} $unit"
fun initials(name: String) = name.trim().split(Regex("\\s+")).take(2).mapNotNull { it.firstOrNull()?.toString() }.joinToString("").uppercase().ifEmpty { "?" }

object WL {
    fun complete(p: JSONObject?) = p != null && p.optDouble("age", 0.0) > 0 && p.optDouble("height", 0.0) > 0 && p.optDouble("weight", 0.0) > 0

    fun targets(p: JSONObject?): Targets? {
        if (!complete(p) || p == null) return null
        val w = p.optDouble("weight"); val h = p.optDouble("height"); val a = p.optDouble("age")
        val bmr = 10 * w + 6.25 * h - 5 * a + (if (p.str("sex") == "f") -161 else 5)
        val act = (WD.activity[p.str("activity")] ?: WD.activity.getValue("mod")).first
        val tdee = bmr * act
        val g = WD.goals[p.str("goal")] ?: WD.goals.getValue("maintain")
        val floor = if (p.str("sex") == "f") 1200L else 1500L
        var kcal = jround(tdee * (1 + g.adj) / 10) * 10
        kcal = maxOf(kcal, floor, jround(bmr / 10) * 10)
        val bmi = w / Math.pow(h / 100, 2.0)
        val refW = if (bmi > 30) 25 * Math.pow(h / 100, 2.0) else w
        val prot = jround(refW * g.prot)
        val fat = jround(maxOf(0.6 * refW, kcal * 0.25 / 9))
        val carbs = maxOf(50L, jround((kcal - prot * 4 - fat * 9) / 4.0))
        return Targets(jround(bmr).toInt(), jround(tdee).toInt(), kcal.toInt(), prot.toInt(), carbs.toInt(), fat.toInt(),
            jround(14.0 * kcal / 1000).toInt(), jround(w * 0.035 * 10) / 10.0, jround(bmi * 10) / 10.0,
            jround((kcal - tdee) * 7 / 7700 * 100) / 100.0, g, jround(refW).toInt())
    }

    fun bmiLabel(b: Double) = if (b < 18.5) "underweight" else if (b < 23) "healthy range (Asian cut-off)" else if (b < 25) "overweight by Asian cut-off" else if (b < 30) "overweight" else "obese range"

    // ---------------- meals
    private fun excludeList(p: JSONObject) = p.str("exclude").lowercase().split(Regex("[,;\\n]+")).map { it.trim() }.filter { it.isNotEmpty() }
    fun isExcluded(name: String, p: JSONObject) = excludeList(p).any { name.lowercase().contains(it) }
    fun foodOK(f: Food, p: JSONObject): Boolean {
        val d = WD.diets[p.str("diet")] ?: WD.diets.getValue("veg")
        if (f.type !in d.types) return false
        if (d.jain && f.root) return false
        if (p.str("supplements") == "no" && (f.id == "whey" || f.id == "pea")) return false
        return !isExcluded(f.name, p)
    }
    fun allMeals(): List<MealT> = WD.meals + W.customMeals().objs().map { m ->
        val it = m.optJSONArray("items") ?: JSONArray()
        MealT(m.str("id"), m.str("name"), m.str("slots"), m.str("cuisine", "both"),
            (0 until it.length()).mapNotNull { k -> it.optJSONArray(k)?.let { x -> x.optString(0) to x.optDouble(1, 1.0) } }, true)
    }
    fun mealById(id: String) = allMeals().firstOrNull { it.id == id }
    fun mealOK(m: MealT, p: JSONObject) = m.items.all { (fid, _) -> WD.foods[fid]?.let { foodOK(it, p) } == true } && !isExcluded(m.name, p)
    private fun cuisineOK(m: MealT, p: JSONObject): Boolean { val c = p.str("cuisine", "in"); return c == "mix" || m.cuisine == "both" || m.cuisine == c }
    fun candidates(type: String, p: JSONObject): List<MealT> {
        val list = allMeals().filter { it.slots.contains(type) && mealOK(it, p) }
        val pref = list.filter { cuisineOK(it, p) || it.custom }
        return if (pref.size >= 2) pref else list
    }
    fun macros(items: List<Pair<String, Double>>): Macro = items.fold(Macro(0.0, 0.0, 0.0, 0.0)) { t, (fid, q) ->
        val f = WD.foods[fid] ?: return@fold t
        t + Macro(f.kcal * q, f.p * q, f.c * q, f.f * q)
    }
    fun scale(items: List<Pair<String, Double>>, target: Double): List<Pair<String, Double>> {
        val base = macros(items)
        val k = if (base.kcal > 0) clampD(target / base.kcal, 0.6, 2.0) else 1.0
        return items.map { (fid, q) -> val st = WD.foods[fid]?.step ?: 1.0; fid to maxOf(st, roundTo(q * k, st)) }
    }
    private fun booster(p: JSONObject): Pair<String, Double>? {
        val order = if (p.str("supplements") == "no") (mapOf("nonveg" to listOf("chkb", "ewhite", "hung"), "egg" to listOf("ewhite", "hung"),
            "veg" to listOf("hung", "lfpaneer"), "jain" to listOf("hung", "lfpaneer"), "vegan" to listOf("soyap", "tofu"))[p.str("diet")] ?: listOf("hung"))
        else (mapOf("vegan" to listOf("pea", "soyap"))[p.str("diet")] ?: listOf("whey", "hung", "ewhite"))
        val fid = order.firstOrNull { id -> WD.foods[id]?.let { foodOK(it, p) } == true } ?: return null
        val max = mapOf("chkb" to 1.5, "ewhite" to 6.0, "hung" to 2.0, "lfpaneer" to 1.0, "soyap" to 2.0, "tofu" to 1.5, "whey" to 1.5, "pea" to 1.5)[fid] ?: 1.0
        return fid to max
    }

    class PlanMeal(val key: String, val share: Double, val meal: MealT?, var items: List<Pair<String, Double>>, var boost: Pair<String, Double>? = null,
                   val label: String? = null, val name: String? = null, val aiItems: List<JSONObject>? = null, val tip: String = "") {
        val title: String get() = name ?: meal?.name ?: "No matching meal"
        val slot: String get() = label ?: WD.slotLabel[key] ?: key
    }
    fun mealTotals(m: PlanMeal): Macro = if (m.aiItems != null)
        m.aiItems.fold(Macro(0.0, 0.0, 0.0, 0.0)) { t, i -> t + Macro(i.optDouble("kcal", 0.0), i.optDouble("p", 0.0), i.optDouble("c", 0.0), i.optDouble("f", 0.0)) }
    else macros(m.items + listOfNotNull(m.boost))
    fun dayTotals(ms: List<PlanMeal>) = ms.fold(Macro(0.0, 0.0, 0.0, 0.0)) { t, m -> t + mealTotals(m) }

    fun generateDay(p: JSONObject, t: Targets, plan: JSONObject, dayIdx: Int): List<PlanMeal> {
        val slots = WD.slotSplit[p.optInt("meals", 4)] ?: WD.slotSplit.getValue(4)
        val r = Rng(hashStr("${plan.optInt("seed", 1)}|${p.str("id")}|$dayIdx"))
        val used = mutableSetOf<String>()
        val swaps = plan.optJSONObject("swaps") ?: JSONObject()
        val meals = slots.map { (key, share) ->
            val type = if (key.startsWith("s")) "s" else key
            val cands = candidates(type, p)
            var meal = swaps.str("$dayIdx:$key").let { if (it.isEmpty()) null else mealById(it) }
            if (meal != null && !mealOK(meal, p)) meal = null
            if (meal == null && cands.isNotEmpty()) {
                var best: MealT? = null; var bestScore = -1.0
                for (m in cands) {
                    if (m.id in used && cands.size > 1) continue
                    val mm = macros(m.items)
                    val score = (mm.p / maxOf(mm.kcal, 1.0)) * (0.55 + r.next() * 0.9)
                    if (score > bestScore) { bestScore = score; best = m }
                }
                meal = best
            }
            meal?.let { used += it.id }
            PlanMeal(key, share, meal, meal?.let { scale(it.items, t.kcal * share) } ?: emptyList())
        }
        val gap = t.p - dayTotals(meals).p
        if (gap > 10) {
            val b = booster(p)
            if (b != null) {
                val f = WD.foods.getValue(b.first)
                val q = clampD(roundTo(gap / f.p, f.step), f.step, b.second)
                val host = meals.firstOrNull { it.key == "s" } ?: meals.firstOrNull { it.key == "s1" } ?: meals.firstOrNull { it.key == "l" } ?: meals.first()
                host.boost = b.first to q
                val rest = t.kcal - f.kcal * q
                meals.forEach { m -> m.meal?.let { m.items = scale(it.items, rest * m.share) } }
            }
        }
        return meals
    }

    data class DayPlan(val ai: Boolean, val notes: String, val meals: List<PlanMeal>)
    fun planForDay(p: JSONObject, t: Targets, plan: JSONObject, dayIdx: Int): DayPlan {
        val ai = plan.optJSONObject("aiDays")?.optJSONObject(dayIdx.toString())
        val am = ai?.optJSONArray("meals")
        if (ai != null && am != null) return DayPlan(true, ai.str("notes"), am.objs().mapIndexed { i, m ->
            PlanMeal("ai$i", 0.0, null, emptyList(), null, m.str("slot", "Meal ${i + 1}"), m.str("name"), (m.optJSONArray("items") ?: JSONArray()).objs(), m.str("tip"))
        })
        return DayPlan(false, "", generateDay(p, t, plan, dayIdx))
    }

    // ---------------- training
    class PlanEx(val ex: Ex, val pat: String, val slot: String?, val focus: Boolean, val sets: Int, val reps: String, val rest: String, val timed: Boolean, val note: String = "")
    class TDay(val title: String, val ai: Boolean, val exercises: List<PlanEx>)
    private class Gen(val key: String, val variant: Int, val title: String, val list: MutableList<Triple<Ex, String, Pair<String, Boolean>>>, val used: MutableSet<String>)

    private fun splitFor(p: JSONObject): List<String> = when (maxOf(2, minOf(6, p.optInt("days", 3)))) {
        2 -> listOf("fbA", "fbB")
        3 -> if (p.str("exp") == "beg") listOf("fbA", "fbB", "fbC") else listOf("push", "pull", "legs")
        4 -> listOf("upA", "loA", "upB", "loB")
        5 -> listOf("push", "pull", "legs", "upB", "loB")
        else -> listOf("push", "pull", "legs", "push", "pull", "legs")
    }
    fun exAllowed(e: Ex, p: JSONObject, boost: Int): Boolean {
        val allowed = WD.equipAllowed[p.str("equip", "gym")]
        if (allowed != null && e.equipment !in allowed) return false
        val maxLvl = (mapOf("beg" to 1, "int" to 2, "adv" to 3)[p.str("exp")] ?: 2) + boost
        return e.lvl <= maxLvl && e.pat != "olympic"
    }
    fun exercisesFor(pat: String, p: JSONObject): List<Ex> {
        for (b in 0..1) { val l = WD.ex.filter { it.pat == pat && exAllowed(it, p, b) }; if (l.isNotEmpty()) return l }
        for (fb in WD.patternFallback[pat] ?: emptyList()) { val l = WD.ex.filter { it.pat == fb && exAllowed(it, p, 1) }; if (l.isNotEmpty()) return l }
        return emptyList()
    }
    data class Scheme(val sets: Int, val reps: String, val rest: String, val timed: Boolean)
    fun scheme(p: JSONObject, e: Ex, focus: Boolean): Scheme {
        val s = (WD.goals[p.str("goal")] ?: WD.goals.getValue("maintain")).scheme
        val comp = e.kind == "c"
        val t: Triple<Int, String, String> = when (s) {
            "strength" -> if (comp) Triple(5, "3–5", "3 min") else Triple(3, "8–10", "90 s")
            "muscle" -> if (comp) Triple(4, "6–10", "2 min") else Triple(3, "10–15", "60–90 s")
            "fat" -> if (comp) Triple(3, "8–12", "90 s") else Triple(3, "12–15", "60 s")
            "endure" -> if (comp) Triple(3, "12–15", "60 s") else Triple(3, "15–20", "45 s")
            else -> if (comp) Triple(3, "8–12", "90 s") else Triple(3, "10–15", "60 s")
        }
        var sets = t.first
        if (p.str("exp") == "beg") sets = maxOf(2, sets - 1)
        if (focus) sets += 1
        if (e.kind == "t") return Scheme(maxOf(2, sets - 1), if (e.pat == "cardio") "10–20 min" else "30–45 s", "45 s", true)
        return Scheme(sets, t.second, t.third, false)
    }
    fun focusList(p: JSONObject): List<String> = (p.optJSONArray("focus") ?: JSONArray()).strs()

    fun generateWeek(p: JSONObject, plan: JSONObject): List<TDay?> {
        val week = MutableList<TDay?>(7) { null }
        val aiDays = plan.optJSONObject("aiTrain")?.optJSONArray("days")
        if (aiDays != null && aiDays.length() in 2..6) {
            val wds = WD.trainWeekdays.getValue(aiDays.length())
            aiDays.objs().forEachIndexed { i, d ->
                week[wds[i]] = TDay(d.str("title", "Day ${i + 1}"), true, (d.optJSONArray("exercises") ?: JSONArray()).objs().mapNotNull { x ->
                    WD.exBy[x.str("name").lowercase()]?.let { e -> PlanEx(e, e.pat, null, false, x.optInt("sets", 3), x.str("reps", "8–12"), x.str("rest", "90 s"), e.kind == "t", x.str("note")) }
                })
            }
            return week
        }
        val split = splitFor(p)
        val wds = WD.trainWeekdays.getValue(split.size)
        val swaps = plan.optJSONObject("trainSwaps") ?: JSONObject()
        val seed = plan.optInt("trainSeed", 0)
        val seen = HashMap<String, Int>()
        val days = split.map { key ->
            val variant = (seen[key] ?: 0).also { seen[key] = it + 1 }
            val (title, pats) = WD.dayTemplates.getValue(key)
            val used = mutableSetOf<String>()
            val list = mutableListOf<Triple<Ex, String, Pair<String, Boolean>>>()
            pats.forEachIndexed { pi, pat ->
                val cands = exercisesFor(pat, p).filter { it.name !in used }
                if (cands.isEmpty()) return@forEachIndexed
                val slot = "$key$variant:$pi"
                val pick = cands.firstOrNull { it.name == swaps.str(slot) } ?: cands[(variant + seed) % cands.size]
                used += pick.name; list += Triple(pick, pat, slot to false)
            }
            Gen(key, variant, if (split.count { it == key } > 1) "$title ${if (variant > 0) "B" else "A"}" else title, list, used)
        }
        val focus = focusList(p)
        focus.forEach { g ->
            val muscles = WD.focusGroups[g] ?: emptyList()
            val hit = days.filter { d -> d.list.any { x -> x.first.pri.any { it in muscles } } }
            val targets = (if (hit.isNotEmpty()) hit else days.sortedBy { it.list.size }).take(2)
            targets.forEachIndexed { ti, d ->
                if (d.list.size >= 7) return@forEachIndexed
                val pats = WD.focusPatterns[g] ?: emptyList()
                for (k in pats.indices) {
                    val pat = pats[(k + ti) % pats.size]
                    val c = exercisesFor(pat, p).filter { it.name !in d.used && it.pri.any { m -> m in muscles } }
                    if (c.isNotEmpty()) {
                        val slot = "${d.key}${d.variant}:f$g$ti"
                        val pick = c.firstOrNull { it.name == swaps.str(slot) } ?: c[(seed + ti) % c.size]
                        d.used += pick.name; d.list += Triple(pick, pat, slot to true); break
                    }
                }
            }
        }
        val focusMuscles = focus.flatMap { WD.focusGroups[it] ?: emptyList() }
        days.forEachIndexed { i, d ->
            week[wds[i]] = TDay(d.title, false, d.list.map { (e, pat, sf) ->
                val isFocus = sf.second || e.pri.any { it in focusMuscles }
                val s = scheme(p, e, isFocus && e.kind != "t")
                PlanEx(e, pat, sf.first, sf.second, s.sets, s.reps, s.rest, s.timed)
            })
        }
        return week
    }

    fun finisher(p: JSONObject): String = when ((WD.goals[p.str("goal")] ?: WD.goals.getValue("maintain")).scheme) {
        "fat" -> "Finisher: 15–20 min incline walk or bike at a pace you can talk at."
        "endure" -> "Finisher: 20–30 min steady cardio (row, bike or run)."
        "muscle" -> "Optional: 10 min easy cardio cool-down."
        "strength" -> ""
        else -> "Optional: 10–15 min cardio of your choice."
    }
    fun restDayText(p: JSONObject): String = when ((WD.goals[p.str("goal")] ?: WD.goals.getValue("maintain")).scheme) {
        "fat" -> "Recovery day: aim for 8,000–10,000 steps and 10 minutes of mobility."
        "endure" -> "Easy day: 30–40 min zone-2 walk or cycle, plus mobility."
        else -> "Recovery day: a walk and 10 minutes of stretching. Muscles grow on rest days."
    }

    // ---------------- log analysis
    fun sets(e: JSONObject): List<Pair<Int, Double>> = (e.optJSONArray("sets") ?: JSONArray()).objs().map { it.optInt("reps") to it.optDouble("weight", 0.0) }
    fun volume(e: JSONObject) = sets(e).sumOf { it.first * it.second }
    fun maxW(e: JSONObject) = sets(e).maxOfOrNull { it.second } ?: 0.0
    fun lastEntryFor(name: String): JSONObject? = W.entries().filter { it.str("exercise").equals(name, true) }.maxByOrNull { it.str("date") }

    /** "Last time" hint with a suggestion to add load or reps. Returns (isUp, text) or null for timed work. */
    fun hint(x: PlanEx): Pair<Boolean, String>? {
        if (x.timed) return null
        val last = lastEntryFor(x.ex.name) ?: return false to "No log yet. Start light and stop 2–3 reps short of failure."
        val top = x.reps.split(Regex("[–-]")).last().trim().toIntOrNull() ?: 10
        val ss = sets(last); val mw = ss.maxOfOrNull { it.second } ?: 0.0
        val summary = "${ss.size} sets, best ${ss.maxOfOrNull { it.first } ?: 0} reps" + (if (mw > 0) " @ ${num(mw)} kg" else "")
        val allTop = ss.isNotEmpty() && ss.all { it.first >= top }
        val pre = "Last (${shortDate(last.str("date"))}): $summary"
        if (mw == 0.0) return allTop to pre + (if (allTop) ". Add load or slow the tempo." else ". Aim for one more rep per set.")
        val inc = if (x.ex.equipment == "Dumbbell") 2.0 else if (x.ex.pat in setOf("squat", "hinge")) 5.0 else 2.5
        return if (allTop) true to "$pre. Hit the top of the range, so try ${num(mw + inc)} kg." else false to "$pre. Same weight; add a rep per set."
    }

    fun allExerciseNames(): List<String> = (WD.ex.map { it.name } + W.customExercises().objs().map { it.str("name") }).distinct()
}
