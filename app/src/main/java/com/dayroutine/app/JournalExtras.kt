package com.dayroutine.app

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.graphics.Typeface
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import coil.decode.VideoFrameDecoder
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

// ================================================================ images (photos, drawings, video frames)
object Img {
    @Volatile private var loader: ImageLoader? = null
    fun loader(c: Context): ImageLoader = loader ?: ImageLoader.Builder(c.applicationContext)
        .components { add(VideoFrameDecoder.Factory()) }.crossfade(true).build().also { loader = it }
}

// ================================================================ light markdown: rendering + toolbar edits
private val INLINE = Regex("\\*\\*(.+?)\\*\\*|==(.+?)==|(?<![\\w*])[_*](.+?)[_*](?![\\w*])")

fun inlineMd(s: String, hl: Color): AnnotatedString = buildAnnotatedString {
    var i = 0
    for (m in INLINE.findAll(s)) {
        append(s.substring(i, m.range.first))
        when {
            m.groups[1] != null -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
            m.groups[2] != null -> withStyle(SpanStyle(background = hl)) { append(m.groupValues[2]) }
            else -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(m.groupValues[3]) }
        }
        i = m.range.last + 1
    }
    append(s.substring(i))
}

private val CHECK = Regex("^- \\[([ xX])\\] ?(.*)$")

/** Renders the entry text; tapping a checkbox calls onToggle with the line number. */
@Composable
fun MdView(text: String, onToggle: ((Int) -> Unit)? = null) {
    val p = LocalPal.current
    val hl = Color(0x55F59E0B)
    Column {
        text.lines().forEachIndexed { i, l ->
            val c = CHECK.find(l)
            when {
                l.startsWith("# ") -> Text(inlineMd(l.drop(2), hl), color = p.tx, fontSize = 21.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                l.startsWith("## ") -> Text(inlineMd(l.drop(3), hl), color = p.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                l.startsWith("### ") -> Text(inlineMd(l.drop(4), hl), color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                c != null -> {
                    val done = c.groupValues[1] != " "
                    Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
                        Text(if (done) "☑" else "☐", color = if (done) p.ok else p.mu, fontSize = 18.sp,
                            modifier = Modifier.clickable(enabled = onToggle != null) { onToggle?.invoke(i) }.padding(end = 8.dp))
                        Text(inlineMd(c.groupValues[2], hl), color = if (done) p.mu else p.tx, fontSize = 15.sp,
                            textDecoration = if (done) TextDecoration.LineThrough else null)
                    }
                }
                l.startsWith("- ") || l.startsWith("* ") -> Row(Modifier.padding(vertical = 1.dp)) {
                    Text("•", color = p.ac, fontSize = 15.sp, modifier = Modifier.width(18.dp)); Text(inlineMd(l.drop(2), hl), color = p.tx, fontSize = 15.sp)
                }
                Regex("^(\\d+)\\. (.*)").matches(l) -> {
                    val m = Regex("^(\\d+)\\. (.*)").find(l)!!
                    Row(Modifier.padding(vertical = 1.dp)) {
                        Text("${m.groupValues[1]}.", color = p.ac, fontSize = 15.sp, modifier = Modifier.width(24.dp)); Text(inlineMd(m.groupValues[2], hl), color = p.tx, fontSize = 15.sp)
                    }
                }
                l.startsWith("> ") || l == ">" -> Row(Modifier.padding(vertical = 2.dp)) {
                    Box(Modifier.width(3.dp).height(22.dp).background(p.ac.copy(alpha = 0.5f)))
                    Text(inlineMd(l.removePrefix(">").trimStart(), hl), color = p.mu, fontSize = 15.sp, fontStyle = FontStyle.Italic, modifier = Modifier.padding(start = 10.dp))
                }
                l.isBlank() -> Spacer(Modifier.height(8.dp))
                else -> Text(inlineMd(l, hl), color = p.tx, fontSize = 15.sp, lineHeight = 22.sp)
            }
        }
    }
}

fun toggleCheck(text: String, line: Int): String = text.lines().mapIndexed { i, l ->
    if (i != line) l else CHECK.find(l)?.let { m -> if (m.groupValues[1] == " ") "- [x] ${m.groupValues[2]}" else "- [ ] ${m.groupValues[2]}" } ?: l
}.joinToString("\n")

fun wrapSel(v: TextFieldValue, mark: String): TextFieldValue {
    val s = v.selection.min; val e = v.selection.max; val t = v.text
    return if (s == e) TextFieldValue(t.substring(0, s) + mark + mark + t.substring(s), TextRange(s + mark.length))
    else TextFieldValue(t.substring(0, s) + mark + t.substring(s, e) + mark + t.substring(e), TextRange(e + 2 * mark.length))
}

private val PREFIXES = Regex("^(#{1,3} |- \\[[ xX]\\] |- |\\* |> |\\d+\\. )")

/** Adds (or removes, if every selected line already has it) a line prefix such as "## " or "- [ ] ". */
fun linePrefix(v: TextFieldValue, prefix: String): TextFieldValue {
    val t = v.text
    val s = t.lastIndexOf('\n', maxOf(0, v.selection.min - 1)).let { if (it < 0 || v.selection.min == 0) 0 else it + 1 }
    val e = t.indexOf('\n', v.selection.max).let { if (it < 0) t.length else it }
    val lines = t.substring(s, e).split('\n')
    val allHave = lines.all { it.startsWith(prefix) }
    var n = 0
    val out = lines.map { l -> if (allHave) l.removePrefix(prefix) else { n++; (if (prefix.endsWith(". ")) "$n. " else prefix) + l.replace(PREFIXES, "") } }.joinToString("\n")
    return TextFieldValue(t.substring(0, s) + out + t.substring(e), TextRange(s + out.length))
}

/** Pressing Enter on a list line continues the list; Enter on an empty item ends it. */
fun autoList(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    if (new.text.length != old.text.length + 1 || new.selection.start != new.selection.end) return new
    val c = new.selection.start
    if (c == 0 || new.text[c - 1] != '\n') return new
    val ps = new.text.lastIndexOf('\n', c - 2).let { if (it < 0 || c < 2) 0 else it + 1 }
    val prev = new.text.substring(ps, c - 1)
    val m = Regex("^(- \\[[ xX]\\] |- |\\* |(\\d+)\\. )").find(prev) ?: return new
    if (prev == m.value) return TextFieldValue(new.text.substring(0, ps) + new.text.substring(c), TextRange(ps))
    val next = when { m.value.startsWith("- [") -> "- [ ] "; m.groupValues[2].isNotEmpty() -> "${m.groupValues[2].toInt() + 1}. "; else -> m.value }
    return TextFieldValue(new.text.substring(0, c) + next + new.text.substring(c), TextRange(c + next.length))
}

// ================================================================ reminders to write
object JournalReminders {
    const val ACT = "com.dayroutine.app.JREM"
    private const val BASE = 7000

    private fun pi(c: Context, i: Int, r: JRem?) = PendingIntent.getBroadcast(c, BASE + i,
        Intent(c, AlertReceiver::class.java).setAction("$ACT.$i").putExtra("text", r?.text ?: "").putExtra("rid", r?.id ?: ""),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun next(r: JRem): Long? {
        val now = LocalDateTime.now()
        val t = try { LocalTime.parse(r.time) } catch (e: Exception) { return null }
        for (k in 0..7) {
            val d = LocalDate.now().plusDays(k.toLong())
            if (d.dayOfWeek.value !in r.days) continue
            val at = d.atTime(t)
            if (at.isAfter(now)) return at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
        return null
    }

    @JvmStatic
    fun schedule(c: Context) {
        try {
            val am = c.getSystemService(AlarmManager::class.java) ?: return
            val st = try { JSONObject(Store.state(c) ?: "{}") } catch (e: Exception) { JSONObject() }
            val rems = if (Scheduler.mod(st, "journal")) Journal.reminders(c) else emptyList()
            val pr = c.getSharedPreferences("journal", Context.MODE_PRIVATE)
            val old = pr.getInt("remCount", 0)
            for (i in 0 until maxOf(old, rems.size)) am.cancel(pi(c, i, null))
            rems.forEachIndexed { i, r ->
                if (!r.on || r.days.isEmpty()) return@forEachIndexed
                val at = next(r) ?: return@forEachIndexed
                val exact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
                if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, i, r)) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c, i, r))
            }
            pr.edit().putInt("remCount", rems.size).apply()
        } catch (e: Exception) { }
    }

    @JvmStatic
    fun fire(c: Context, i: Intent) {
        Notifier.channels(c)
        val text = i.getStringExtra("text").orEmpty().ifBlank { "A few lines about today?" }
        val open = PendingIntent.getActivity(c, 71000, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("open", "jnew").putExtra("date", LocalDate.now().toString()), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(c, "checkins").setSmallIcon(R.drawable.ic_stat).setContentTitle("✍️ Time to journal")
            .setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true).setContentIntent(open).build()
        c.getSystemService(NotificationManager::class.java)?.notify(71000, n)
        schedule(c)
    }
}

// ================================================================ place & weather
object PlaceWeather {
    fun hasPerm(c: Context) = c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION", "MissingPermission")
    private fun location(c: Context): Location? {
        if (!hasPerm(c)) return null
        val lm = c.getSystemService(LocationManager::class.java) ?: return null
        val recent = lm.allProviders.mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }
            .filter { System.currentTimeMillis() - it.time < 30 * 60_000L }.maxByOrNull { it.time }
        if (recent != null) return recent
        val provider = when {
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            Build.VERSION.SDK_INT >= 31 && lm.allProviders.contains(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            else -> return lm.allProviders.mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }.maxByOrNull { it.time }
        }
        var got: Location? = null
        val latch = CountDownLatch(1)
        try {
            if (Build.VERSION.SDK_INT >= 30) lm.getCurrentLocation(provider, null, c.mainExecutor) { got = it; latch.countDown() }
            else lm.requestSingleUpdate(provider, { got = it; latch.countDown() }, Looper.getMainLooper())
            latch.await(12, TimeUnit.SECONDS)
        } catch (e: Exception) { }
        return got ?: lm.allProviders.mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }.maxByOrNull { it.time }
    }

    fun describe(code: Int): Pair<String, String> = when (code) {
        0 -> "☀️" to "Clear"; 1 -> "🌤️" to "Mostly clear"; 2 -> "⛅" to "Partly cloudy"; 3 -> "☁️" to "Overcast"
        45, 48 -> "🌫️" to "Fog"; in 51..57 -> "🌦️" to "Drizzle"; in 61..67 -> "🌧️" to "Rain"; in 71..77 -> "🌨️" to "Snow"
        in 80..82 -> "🌦️" to "Showers"; 85, 86 -> "🌨️" to "Snow showers"; in 95..99 -> "⛈️" to "Thunderstorm"; else -> "🌡️" to "Weather"
    }

    /** Blocking: run off the main thread. Returns {place, weather} with whatever could be found. */
    @Suppress("DEPRECATION")
    fun fetch(c: Context): JSONObject? {
        val loc = location(c) ?: return null
        val out = JSONObject()
        val name = try {
            Geocoder(c, Locale.getDefault()).getFromLocation(loc.latitude, loc.longitude, 1)?.firstOrNull()?.let { a ->
                listOfNotNull(a.subLocality, a.locality ?: a.subAdminArea).distinct().joinToString(", ").ifEmpty { a.adminArea ?: "" }
            }
        } catch (e: Exception) { null }
        out.put("place", JSONObject().put("lat", Math.round(loc.latitude * 1000) / 1000.0).put("lon", Math.round(loc.longitude * 1000) / 1000.0)
            .put("name", name ?: "%.3f, %.3f".format(Locale.US, loc.latitude, loc.longitude)))
        try {
            val url = URL("https://api.open-meteo.com/v1/forecast?latitude=${loc.latitude}&longitude=${loc.longitude}&current=temperature_2m,weather_code")
            val con = (url.openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
            val body = con.inputStream.bufferedReader().use { it.readText() }
            val cur = JSONObject(body).getJSONObject("current")
            val code = cur.optInt("weather_code", -1)
            out.put("weather", JSONObject().put("temp", Math.round(cur.optDouble("temperature_2m"))).put("code", code).put("desc", describe(code).second))
        } catch (e: Exception) { }
        return out
    }

    fun label(e: JSONObject): String = listOfNotNull(
        e.optJSONObject("place")?.str("name")?.takeIf { it.isNotEmpty() }?.let { "📍 $it" },
        e.optJSONObject("weather")?.let { w -> "${describe(w.optInt("code", -1)).first} ${w.optInt("temp")}°C" }).joinToString("   ")
}

// ================================================================ moments: photos taken on a day
object Moments {
    fun permName() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
    fun hasPerm(c: Context) = c.checkSelfPermission(permName()) == PackageManager.PERMISSION_GRANTED ||
        (Build.VERSION.SDK_INT >= 34 && c.checkSelfPermission(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED)

    fun photosOn(c: Context, d: LocalDate, max: Int = 12): List<Uri> {
        if (!hasPerm(c)) return emptyList()
        val z = ZoneId.systemDefault()
        val s = d.atStartOfDay(z).toInstant().toEpochMilli(); val e = d.plusDays(1).atStartOfDay(z).toInstant().toEpochMilli()
        val out = mutableListOf<Uri>()
        try {
            c.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID),
                "(${MediaStore.Images.Media.DATE_TAKEN} >= ? AND ${MediaStore.Images.Media.DATE_TAKEN} < ?) OR (${MediaStore.Images.Media.DATE_TAKEN} IS NULL AND ${MediaStore.Images.Media.DATE_ADDED} >= ? AND ${MediaStore.Images.Media.DATE_ADDED} < ?)",
                arrayOf("$s", "$e", "${s / 1000}", "${e / 1000}"), "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { cur ->
                while (cur.moveToNext() && out.size < max) out += Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cur.getLong(0).toString())
            }
        } catch (x: Exception) { }
        return out
    }
}

// ================================================================ voice: dictation (typed as you speak) and voice notes (audio)
class Dictation(private val c: Context, private val onText: (String) -> Unit, private val onPartial: (String) -> Unit, private val onStop: (String?) -> Unit) {
    private var sr: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    var active = false
        private set

    fun start() { active = true; listen() }
    private fun listen() {
        sr?.destroy()
        sr = SpeechRecognizer.createSpeechRecognizer(c).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(b: Bundle?) {
                    b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let(onText)
                    onPartial("")
                    if (active) main.post { if (active) listen() }
                }
                override fun onPartialResults(b: Bundle?) { b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onPartial) }
                override fun onError(err: Int) {
                    if (!active) return
                    when (err) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> main.post { if (active) listen() }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> main.postDelayed({ if (active) listen() }, 400)
                        else -> { active = false; onStop(when (err) {
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed"
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech typing needs the internet on this phone"
                            else -> "Speech typing stopped (error $err)"
                        }) }
                    }
                }
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true))
        }
    }
    fun stop() { active = false; try { sr?.stopListening(); sr?.destroy() } catch (e: Exception) { }; sr = null; onStop(null) }
}

class VoiceRecorder(private val c: Context) {
    private var rec: android.media.MediaRecorder? = null
    private var file: File? = null
    private var started = 0L
    val recording get() = rec != null
    fun start(): Boolean = try {
        val f = Journal.file("a_${System.currentTimeMillis()}_${uid()}.m4a")
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) android.media.MediaRecorder(c) else android.media.MediaRecorder()
        r.setAudioSource(android.media.MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC)
        r.setAudioEncodingBitRate(96_000); r.setAudioSamplingRate(44_100)
        r.setOutputFile(f.path); r.prepare(); r.start()
        rec = r; file = f; started = System.currentTimeMillis(); true
    } catch (e: Exception) { rec = null; false }
    fun elapsed() = if (rec == null) 0L else (System.currentTimeMillis() - started) / 1000
    /** Returns the media item, or null if the recording failed or was too short. */
    fun stop(): JSONObject? {
        val r = rec ?: return null; val f = file
        rec = null
        val secs = (System.currentTimeMillis() - started) / 1000
        return try { r.stop(); r.release(); if (f != null && secs >= 1) JSONObject().put("t", "audio").put("f", f.name).put("dur", secs) else { f?.delete(); null } }
        catch (e: Exception) { try { r.release() } catch (x: Exception) { }; f?.delete(); null }
    }
}

object AudioPlayer {
    private var mp: MediaPlayer? = null
    val playing = mutableStateOf<String?>(null)
    fun toggle(name: String) {
        if (playing.value == name) { stop(); return }
        stop()
        try {
            mp = MediaPlayer().apply { setDataSource(Journal.file(name).path); setOnCompletionListener { AudioPlayer.stop() }; prepare(); start() }
            playing.value = name
        } catch (e: Exception) { stop() }
    }
    fun stop() { try { mp?.stop(); mp?.release() } catch (e: Exception) { }; mp = null; playing.value = null }
}

fun mmss(s: Long) = "%d:%02d".format(s / 60, s % 60)

// ================================================================ drawing pad
private class Ink(val pts: SnapshotStateList<Offset>, val color: Color, val width: Float)

@Composable
fun DrawPad(onDone: (Bitmap?) -> Unit) {
    val p = LocalPal.current
    val strokes = remember { mutableStateListOf<Ink>() }
    val colors = listOf(Color(0xFF111111), Color(0xFF2563EB), Color(0xFFDC2626), Color(0xFF16A34A), Color(0xFFF59E0B), Color(0xFF7C3AED))
    var color by remember { mutableStateOf(colors[0]) }
    var width by remember { mutableFloatStateOf(8f) }
    var w by remember { mutableStateOf(0) }; var h by remember { mutableStateOf(0) }
    Dialog(onDismissRequest = { onDone(null) }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(p.bg).padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Cancel", color = p.mu, modifier = Modifier.clickable { onDone(null) }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                Text("Undo", color = p.tx, modifier = Modifier.clickable { if (strokes.isNotEmpty()) strokes.removeAt(strokes.size - 1) }.padding(8.dp))
                Text("Clear", color = p.tx, modifier = Modifier.clickable { strokes.clear() }.padding(8.dp))
                Text("Done", color = p.ac, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                    if (strokes.isEmpty() || w == 0) { onDone(null); return@clickable }
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    val cv = android.graphics.Canvas(bmp); cv.drawColor(android.graphics.Color.WHITE)
                    strokes.forEach { s ->
                        val paint = android.graphics.Paint().apply { isAntiAlias = true; style = android.graphics.Paint.Style.STROKE; strokeWidth = s.width
                            strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND; this.color = s.color.toArgb() }
                        val path = android.graphics.Path()
                        s.pts.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
                        if (s.pts.size == 1) path.lineTo(s.pts[0].x + 0.1f, s.pts[0].y)
                        cv.drawPath(path, paint)
                    }
                    onDone(bmp)
                }.padding(8.dp))
            }
            Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).onSizeChanged { w = it.width; h = it.height }
                .pointerInput(color, width) {
                    detectTapGestures { o -> strokes.add(Ink(mutableStateListOf(o), color, width)) }
                }
                .pointerInput(color, width) {
                    detectDragGestures(onDragStart = { o -> strokes.add(Ink(mutableStateListOf(o), color, width)) }) { ch, _ -> strokes.lastOrNull()?.pts?.add(ch.position) }
                }) {
                Canvas(Modifier.fillMaxSize()) {
                    strokes.forEach { s ->
                        val path = Path()
                        s.pts.forEachIndexed { i, o -> if (i == 0) path.moveTo(o.x, o.y) else path.lineTo(o.x, o.y) }
                        if (s.pts.size == 1) drawCircle(s.color, s.width / 2, s.pts[0])
                        else drawPath(path, s.color, style = Stroke(s.width, cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                }
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                colors.forEach { c ->
                    Box(Modifier.size(32.dp).clip(CircleShape).background(c).border(if (c == color) 3.dp else 0.dp, p.ac, CircleShape).clickable { color = c })
                }
                Spacer(Modifier.weight(1f))
                listOf(4f, 8f, 18f).forEach { sz ->
                    Box(Modifier.size(34.dp).clip(CircleShape).background(if (width == sz) p.acT else p.sf).clickable { width = sz }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size((sz / 1.6f + 3).dp).clip(CircleShape).background(p.tx))
                    }
                }
            }
        }
    }
}

// ================================================================ PDF export
object JournalPdf {
    private const val W = 595; private const val H = 842; private const val M = 48f

    private fun bitmapFor(c: Context, m: JSONObject, maxW: Int): Bitmap? = try {
        val f = Journal.file(m.str("f"))
        when (m.str("t")) {
            "video" -> MediaMetadataRetriever().run { try { setDataSource(f.path); getFrameAtTime(0) } finally { release() } }
            "photo", "drawing" -> {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeFile(f.path, o)
                var s = 1; while (o.outWidth / (s * 2) >= maxW) s *= 2
                BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
            }
            else -> null
        }
    } catch (e: Exception) { null }

    /** Builds the PDF in the app's cache; returns the file. Blocking. */
    fun build(c: Context, entries: List<JSONObject>, heading: String): File {
        val doc = android.graphics.pdf.PdfDocument()
        var pageNo = 0
        var page: android.graphics.pdf.PdfDocument.Page? = null
        var y = M
        val foot = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 8f; color = 0xFF8E95A7.toInt() }
        fun finish() { page?.let { pg -> pg.canvas.drawText("Daily Routine journal · $pageNo", M, H - 24f, foot); doc.finishPage(pg) }; page = null }
        fun newPage() { finish(); pageNo++; page = doc.startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(W, H, pageNo).create()); y = M }
        fun ensure(hh: Float) { if (page == null || y + hh > H - M) newPage() }
        fun text(t: String, size: Float, bold: Boolean = false, color: Int = 0xFF141826.toInt(), indent: Float = 0f, after: Float = 4f) {
            if (t.isEmpty()) return
            val tp = TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
            val sl = StaticLayout.Builder.obtain(t, 0, t.length, tp, (W - 2 * M - indent).toInt()).setLineSpacing(0f, 1.15f).build()
            for (i in 0 until sl.lineCount) {
                val lh = (sl.getLineBottom(i) - sl.getLineTop(i)).toFloat()
                ensure(lh)
                page!!.canvas.drawText(t, sl.getLineStart(i), sl.getLineEnd(i), M + indent, y + (sl.getLineBaseline(i) - sl.getLineTop(i)), tp)
                y += lh
            }
            y += after
        }
        newPage()
        text(heading, 22f, true, after = 6f)
        text("${entries.size} entries · exported ${LocalDate.now().nice()} ${LocalDate.now().year}", 10f, color = 0xFF6B7385.toInt(), after = 18f)
        for (e in entries.sortedWith(compareBy<JSONObject> { it.str("date") }.thenBy { it.str("time") })) {
            ensure(60f)
            val d = try { LocalDate.parse(e.str("date")) } catch (x: Exception) { LocalDate.now() }
            text("${d.nice()} ${d.year} · ${e.str("time")} · ${Journal.book(e.str("journal")).name}" + if (e.optBoolean("star")) " · ★" else "", 9.5f, true, 0xFF4F6BFF.toInt(), after = 2f)
            if (e.str("title").isNotBlank()) text(e.str("title"), 15f, true, after = 2f)
            val meta = listOfNotNull(e.optInt("mood").takeIf { it > 0 }?.let { "Mood ${listOf("😞", "😕", "😐", "🙂", "😄")[it - 1]}" },
                e.optInt("energy").takeIf { it > 0 }?.let { "Energy $it/5" }, PlaceWeather.label(e).takeIf { it.isNotEmpty() },
                Journal.tags(e).takeIf { it.isNotEmpty() }?.joinToString(" ") { "#$it" })
            if (meta.isNotEmpty()) text(meta.joinToString("   "), 9.5f, color = 0xFF6B7385.toInt())
            text(stripMd(e.str("text")), 11f, after = 6f)
            listOf("well" to "What went well", "change" to "What I'd do differently", "grateful" to "Grateful for").forEach { (k, l) ->
                if (e.str(k).isNotBlank()) { text(l, 9.5f, true, 0xFF6B7385.toInt(), after = 0f); text(e.str(k), 11f, after = 6f) }
            }
            for (m in Journal.media(e)) {
                when (m.str("t")) {
                    "audio" -> text("🎙 Voice note (${mmss(m.optLong("dur"))})", 10f, color = 0xFF6B7385.toInt())
                    else -> bitmapFor(c, m, 1000)?.let { b ->
                        val maxW = W - 2 * M; val maxH = 300f
                        val sc = minOf(maxW / b.width, maxH / b.height)
                        val bw = b.width * sc; val bh = b.height * sc
                        ensure(bh + 8f)
                        page!!.canvas.drawBitmap(b, null, RectF(M, y, M + bw, y + bh), null)
                        if (m.str("t") == "video") text("▶ Video", 9f, color = 0xFF6B7385.toInt())
                        y += bh + 8f
                        b.recycle()
                    }
                }
            }
            ensure(20f)
            page!!.canvas.drawLine(M, y + 6f, W - M, y + 6f, android.graphics.Paint().apply { color = 0xFFE3E6EE.toInt(); strokeWidth = 1f })
            y += 18f
        }
        finish()
        val dir = File(c.cacheDir, "exports").apply { mkdirs() }
        val f = File(dir, heading.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(' ', '-') + ".pdf")
        FileOutputStream(f).use { doc.writeTo(it) }
        doc.close()
        return f
    }

    /** Copies the PDF to Downloads (Android 10+) and returns a line for the user. */
    fun saveToDownloads(c: Context, f: File): String {
        if (Build.VERSION.SDK_INT < 29) return "PDF ready"
        return try {
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, f.name); put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val u = c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return "PDF ready"
            c.contentResolver.openOutputStream(u)?.use { o -> f.inputStream().use { it.copyTo(o) } }
            "Saved to Downloads/${f.name}"
        } catch (e: Exception) { "PDF ready" }
    }

    fun open(c: Context, f: File) {
        val u = androidx.core.content.FileProvider.getUriForFile(c, c.packageName + ".files", f)
        try {
            c.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/pdf").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Open PDF")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { toast(c, "Install a PDF viewer to open it") }
    }
}
