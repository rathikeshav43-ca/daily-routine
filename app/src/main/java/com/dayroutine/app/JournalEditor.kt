@file:OptIn(ExperimentalLayoutApi::class)

package com.dayroutine.app

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

val MOODS = listOf("😞", "😕", "😐", "🙂", "😄")
val MOOD_COL = Color(0xFFEC4899)
val ENERGY_COL = Color(0xFFF59E0B)

@Composable
fun EntryEditor(act: MainActivity, nav: Nav, id: String, onBack: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val e0 = remember(id) { Journal.byId(id) }
    if (e0 == null) { LaunchedEffect(id) { onBack() }; return }

    var title by remember(id) { mutableStateOf(e0.str("title")) }
    var body by remember(id) { mutableStateOf(TextFieldValue(e0.str("text"))) }
    var reading by remember(id) { mutableStateOf(e0.str("text").isNotBlank()) }
    var mood by remember(id) { mutableIntStateOf(e0.optInt("mood")) }
    var energy by remember(id) { mutableIntStateOf(e0.optInt("energy")) }
    var well by remember(id) { mutableStateOf(e0.str("well")) }
    var change by remember(id) { mutableStateOf(e0.str("change")) }
    var grateful by remember(id) { mutableStateOf(e0.str("grateful")) }
    val tags = remember(id) { mutableStateListOf<String>().apply { addAll(Journal.tags(e0)) } }
    val media = remember(id) { mutableStateListOf<JSONObject>().apply { addAll(Journal.media(e0)) } }
    var star by remember(id) { mutableStateOf(e0.optBoolean("star")) }
    var journal by remember(id) { mutableStateOf(e0.str("journal")) }
    var date by remember(id) { mutableStateOf(try { LocalDate.parse(e0.str("date")) } catch (x: Exception) { LocalDate.now() }) }
    var time by remember(id) { mutableStateOf(e0.str("time", "21:00")) }
    var place by remember(id) { mutableStateOf(e0.optJSONObject("place")) }
    var weather by remember(id) { mutableStateOf(e0.optJSONObject("weather")) }
    var busy by remember { mutableStateOf("") }
    var viewing by remember { mutableStateOf<String?>(null) }
    var menu by remember { mutableStateOf(false) }
    var bookMenu by remember { mutableStateOf(false) }
    var drawing by remember { mutableStateOf(false) }
    var saveTpl by remember { mutableStateOf(false) }
    var partial by remember { mutableStateOf("") }
    var dictating by remember { mutableStateOf(false) }
    var recSecs by remember { mutableLongStateOf(-1L) }
    val recorder = remember { VoiceRecorder(ctx) }
    var gone by remember { mutableStateOf(false) } // deleted: never save again

    fun build(): JSONObject = JSONObject(e0.toString()).put("title", title.trim()).put("text", body.text).put("mood", mood).put("energy", energy)
        .put("well", well).put("change", change).put("grateful", grateful).put("tags", JSONArray(tags.toList())).put("media", JSONArray(media.toList()))
        .put("star", star).put("journal", journal).put("date", date.k()).put("time", time)
        .put("place", place ?: JSONObject.NULL).put("weather", weather ?: JSONObject.NULL)
    fun persist() { if (gone) return; val e = build(); if (!Journal.isEmpty(e)) Journal.save(e) }
    fun exit() {
        if (recorder.recording) recorder.stop()?.let { media.add(it) }
        AudioPlayer.stop()
        val e = build()
        if (Journal.isEmpty(e)) { gone = true; Journal.delete(id) } else Journal.save(e)
        onBack()
    }
    LaunchedEffect(title, body.text, mood, energy, well, change, grateful, tags.size, media.size, star, journal, date, time, place, weather) { delay(600); persist() }
    BackHandler { exit() }

    val dictation = remember {
        Dictation(ctx, onText = { t ->
            val cur = body.text
            val sep = if (cur.isEmpty() || cur.endsWith("\n") || cur.endsWith(" ")) "" else " "
            val nt = cur + sep + t.replaceFirstChar { it.uppercase() }
            body = TextFieldValue(nt, androidx.compose.ui.text.TextRange(nt.length)); reading = false
        }, onPartial = { partial = it }, onStop = { m -> dictating = false; partial = ""; if (m != null) toast(ctx, m) })
    }
    DisposableEffect(Unit) { onDispose { persist(); if (dictation.active) dictation.stop(); if (recorder.recording) recorder.stop()?.let { m -> Journal.byId(id)?.let { e -> (e.optJSONArray("media") ?: JSONArray().also { e.put("media", it) }).put(m); Journal.save(e) } } } }
    LaunchedEffect(recSecs >= 0) { while (recorder.recording) { recSecs = recorder.elapsed(); delay(500) } }

    fun fetchPlace() {
        busy = "Finding where you are…"
        scope.launch {
            val r = withContext(Dispatchers.IO) { try { PlaceWeather.fetch(ctx) } catch (x: Exception) { null } }
            busy = ""
            if (r == null) toast(ctx, "Couldn't get your location. Is location turned on?")
            else { place = r.optJSONObject("place"); weather = r.optJSONObject("weather"); if (weather == null) toast(ctx, "Added the place; weather needs the internet") }
        }
    }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) fetchPlace() else toast(ctx, "Location permission is needed for place & weather") }
    // a brand-new entry for today picks up place & weather by itself when that's switched on
    LaunchedEffect(id) {
        if (Journal.autoPlace && place == null && date == LocalDate.now() && System.currentTimeMillis() - e0.optLong("created") < 15_000 && PlaceWeather.hasPerm(ctx)) fetchPlace()
    }

    fun addMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        busy = "Adding…"
        scope.launch {
            val items = withContext(Dispatchers.IO) { uris.mapNotNull { Journal.importAny(ctx, it) } }
            media.addAll(items); busy = ""
            if (items.size < uris.size) toast(ctx, "Some items couldn't be added (videos over 300 MB are skipped)")
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { addMedia(it) }
    var camFile by remember { mutableStateOf<File?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = camFile
        if (ok && f != null) scope.launch {
            busy = "Adding…"
            val name = withContext(Dispatchers.IO) { Journal.importPhoto(Uri.fromFile(f)).also { f.delete() } }
            if (name != null) media.add(JSONObject().put("t", "photo").put("f", name)) else toast(ctx, "Couldn't save the photo")
            busy = ""
        }
    }
    var vidFile by remember { mutableStateOf<File?>(null) }
    val videoCam = rememberLauncherForActivityResult(ActivityResultContracts.CaptureVideo()) { _ ->
        val f = vidFile
        if (f != null && f.exists() && f.length() > 0) scope.launch {
            busy = "Adding…"
            val name = withContext(Dispatchers.IO) { Journal.importVideo(Uri.fromFile(f)).also { f.delete() } }
            if (name != null) media.add(JSONObject().put("t", "video").put("f", name)) else toast(ctx, "Couldn't save the video")
            busy = ""
        }
    }
    fun camUri(ext: String): Pair<File, Uri> {
        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "cap_${System.currentTimeMillis()}.$ext")
        return f to FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    }
    fun startRec() { if (recorder.start()) recSecs = 0 else toast(ctx, "Couldn't start recording") }
    val micForRec = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) startRec() else toast(ctx, "Microphone permission is needed") }
    val micForDict = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { dictating = true; dictation.start() } else toast(ctx, "Microphone permission is needed")
    }

    Column(Modifier.fillMaxSize()) {
        // ---- top bar
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { exit() }) { Icon(Ico.back, "Back", tint = p.tx) }
            Column(Modifier.weight(1f).clickable {
                pickDate(ctx, date) { d -> date = d; val m = tm(time); TimePickerDialog(ctx, { _, h, mi -> time = hhmm(h * 60 + mi) }, m / 60, m % 60, true).show() }
            }) {
                Text(if (date == LocalDate.now()) "Today · $time" else "${date.nice()} ${date.year} · $time", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Tap to change date & time", color = p.mu, fontSize = 11.sp)
            }
            Text(if (star) "★" else "☆", color = if (star) Color(0xFFF59E0B) else p.mu, fontSize = 24.sp, modifier = Modifier.clip(CircleShape).clickable { star = !star }.padding(8.dp))
            Box {
                Text("⋯", color = p.tx, fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(CircleShape).clickable { menu = true }.padding(horizontal = 12.dp, vertical = 4.dp))
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(if (place == null) "📍 Add place & weather" else "📍 Remove place & weather") }, onClick = {
                        menu = false
                        if (place != null) { place = null; weather = null } else if (PlaceWeather.hasPerm(ctx)) fetchPlace() else locPerm.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    })
                    DropdownMenuItem(text = { Text("🧩 Save as template") }, onClick = { menu = false; saveTpl = true })
                    DropdownMenuItem(text = { Text("📤 Share as text") }, onClick = {
                        menu = false
                        val txt = listOf(title, stripMd(body.text), tags.joinToString(" ") { "#$it" }).filter { it.isNotBlank() }.joinToString("\n\n")
                        try { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, txt), "Share entry")) } catch (x: Exception) { }
                    })
                    DropdownMenuItem(text = { Text("🗑 Delete entry", color = p.bad) }, onClick = {
                        menu = false
                        confirm(ctx, "Delete this entry and its photos, videos and voice notes?", "Delete") { AudioPlayer.stop(); gone = true; Journal.delete(id); onBack() }
                    })
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 14.dp).padding(bottom = 30.dp)) {
            // ---- journal + place/weather line
            Row(verticalAlignment = Alignment.CenterVertically) {
                val b = Journal.book(journal)
                Box {
                    Row(Modifier.clip(RoundedCornerShape(20.dp)).background(Color(b.color).copy(alpha = 0.14f)).clickable { bookMenu = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Dot(Color(b.color)); Text("  ${b.name} ▾", color = p.tx, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                    DropdownMenu(expanded = bookMenu, onDismissRequest = { bookMenu = false }) {
                        Journal.journals().forEach { j -> DropdownMenuItem(text = { Text((if (j.id == journal) "✓ " else "    ") + j.name) }, onClick = { journal = j.id; bookMenu = false }) }
                    }
                }
                Spacer(Modifier.width(10.dp))
                val pw = PlaceWeather.label(JSONObject().put("place", place ?: JSONObject.NULL).put("weather", weather ?: JSONObject.NULL))
                Text(busy.ifEmpty { pw }, color = p.mu, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                placeholder = { Text("Title (optional)") })

            // ---- text: read view or editor with formatting bar
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Entry", color = p.mu, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Seg(listOf("write" to "✏️ Write", "read" to "👁 Read"), if (reading) "read" else "write") { reading = it == "read" }
            }
            if (reading) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(p.sf).border(1.dp, p.line, RoundedCornerShape(12.dp))
                    .clickable { reading = false }.padding(12.dp)) {
                    if (body.text.isBlank()) Text("Nothing written yet. Tap to write.", color = p.mu, fontSize = 14.sp)
                    else MdView(body.text) { line -> body = TextFieldValue(toggleCheck(body.text, line)) }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf<Pair<String, () -> Unit>>(
                        "B" to { body = wrapSel(body, "**") }, "I" to { body = wrapSel(body, "_") }, "H" to { body = linePrefix(body, "## ") },
                        "• List" to { body = linePrefix(body, "- ") }, "1. List" to { body = linePrefix(body, "1. ") }, "☐ To-do" to { body = linePrefix(body, "- [ ] ") },
                        "❝ Quote" to { body = linePrefix(body, "> ") }, "Highlight" to { body = wrapSel(body, "==") },
                    ).forEach { (l, f) ->
                        Text(l, color = p.tx, fontSize = 13.sp, fontWeight = if (l == "B") FontWeight.Bold else FontWeight.SemiBold, fontStyle = if (l == "I") FontStyle.Italic else FontStyle.Normal,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(p.sf2).clickable(onClick = f).padding(horizontal = 11.dp, vertical = 7.dp))
                    }
                }
                OutlinedTextField(value = body, onValueChange = { body = autoList(body, it) }, minLines = 8, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    placeholder = { Text("What happened? What's on your mind?") })
            }
            if (dictating || partial.isNotEmpty()) Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(p.acT).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("🗣 " + partial.ifEmpty { "Listening… speak and your words are typed in" }, color = p.tx, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text("Stop", color = p.ac, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { dictation.stop() }.padding(6.dp))
            }
            if (recSecs >= 0 && recorder.recording) Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x22EF4444)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("● Recording ${mmss(recSecs)}", color = Color(0xFFEF4444), fontWeight = FontWeight.Bold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                Text("Stop", color = p.ac, fontWeight = FontWeight.Bold, modifier = Modifier.clickable { recorder.stop()?.let { media.add(it) }; recSecs = -1 }.padding(6.dp))
            }

            // ---- add things
            Row(Modifier.fillMaxWidth().padding(top = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AddBtn("📷", "Camera") { val (f, u) = camUri("jpg"); camFile = f; try { camera.launch(u) } catch (x: Exception) { toast(ctx, "No camera app found") } }
                AddBtn("🖼️", "Gallery") { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
                AddBtn("🎬", "Video") { val (f, u) = camUri("mp4"); vidFile = f; try { videoCam.launch(u) } catch (x: Exception) { toast(ctx, "No camera app found") } }
                AddBtn("🎙️", "Voice note") {
                    if (recorder.recording) return@AddBtn
                    if (Perms.has(ctx, Manifest.permission.RECORD_AUDIO)) startRec() else micForRec.launch(Manifest.permission.RECORD_AUDIO)
                }
                AddBtn("🗣️", "Dictate") {
                    if (dictating) return@AddBtn
                    if (!android.speech.SpeechRecognizer.isRecognitionAvailable(ctx)) { toast(ctx, "Speech typing isn't available on this phone"); return@AddBtn }
                    if (Perms.has(ctx, Manifest.permission.RECORD_AUDIO)) { dictating = true; dictation.start() } else micForDict.launch(Manifest.permission.RECORD_AUDIO)
                }
                AddBtn("✏️", "Draw") { drawing = true }
            }

            // ---- media
            val visual = media.filter { it.str("t") != "audio" }
            if (visual.isNotEmpty()) FlowRow(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                visual.forEach { m ->
                    val name = m.str("f")
                    Box {
                        AsyncImage(model = Journal.file(name), imageLoader = Img.loader(ctx), contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(104.dp).clip(RoundedCornerShape(14.dp)).background(p.sf2).clickable {
                                if (m.str("t") == "video") openFile(ctx, name) else viewing = name
                            })
                        if (m.str("t") == "video") Text("▶", color = Color.White, fontSize = 22.sp, modifier = Modifier.align(Alignment.Center))
                        Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp).clip(CircleShape).background(Color(0x99000000))
                            .clickable { confirm(ctx, "Remove this ${if (m.str("t") == "video") "video" else if (m.str("t") == "drawing") "drawing" else "photo"}?", "Remove") { Journal.file(name).delete(); media.remove(m) } },
                            contentAlignment = Alignment.Center) { Icon(Ico.close, "Remove", tint = Color.White, modifier = Modifier.size(16.dp)) }
                    }
                }
            }
            media.filter { it.str("t") == "audio" }.forEach { m ->
                val name = m.str("f"); val on = AudioPlayer.playing.value == name
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(p.sf).border(1.dp, p.line, RoundedCornerShape(12.dp)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(p.ac).clickable { AudioPlayer.toggle(name) }, contentAlignment = Alignment.Center) {
                        Text(if (on) "❚❚" else "▶", color = p.acTx, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("  🎙 Voice note · ${mmss(m.optLong("dur"))}", color = p.tx, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("✕", color = p.mu, modifier = Modifier.clickable { confirm(ctx, "Delete this voice note?", "Delete") { if (on) AudioPlayer.stop(); Journal.file(name).delete(); media.remove(m) } }.padding(6.dp))
                }
            }

            // ---- tags
            Lab("Tags")
            var tagIn by remember(id) { mutableStateOf("") }
            fun addTag(raw: String) { raw.split(',', ' ', '#').map { it.trim().lowercase() }.filter { it.isNotEmpty() && it !in tags }.forEach { tags.add(it) }; tagIn = "" }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { t -> Pill("#$t  ✕", fg = p.ac, bg = p.acT) { tags.remove(t) } }
            }
            OutlinedTextField(value = tagIn, onValueChange = { v -> if (v.endsWith(" ") || v.endsWith(",")) addTag(v) else tagIn = v }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp), placeholder = { Text("Add a tag, e.g. work, family, gym") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { addTag(tagIn) }))
            val sugg = remember(tagIn, tags.size) { Journal.allTags().map { it.first }.filter { it !in tags && (tagIn.isBlank() || it.startsWith(tagIn.lowercase())) }.take(8) }
            if (sugg.isNotEmpty()) FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                sugg.forEach { s -> Pill("+ #$s") { tags.add(s); tagIn = "" } }
            }

            // ---- mood & energy
            Lab("How did you feel?")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MOODS.forEachIndexed { i, m ->
                    val on = mood == i + 1
                    Box(Modifier.size(52.dp).clip(CircleShape).background(if (on) MOOD_COL.copy(alpha = 0.2f) else p.sf)
                        .border(if (on) 2.dp else 1.dp, if (on) MOOD_COL else p.line, CircleShape)
                        .clickable { mood = if (on) 0 else i + 1 }, contentAlignment = Alignment.Center) { Text(m, fontSize = 25.sp) }
                }
            }
            Lab("Energy")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..5).forEach { i ->
                    val on = energy >= i
                    Box(Modifier.weight(1f).height(40.dp).clip(RoundedCornerShape(10.dp)).background(if (on) ENERGY_COL.copy(alpha = 0.25f + i * 0.12f) else p.sf)
                        .border(1.dp, if (on) ENERGY_COL else p.line, RoundedCornerShape(10.dp))
                        .clickable { energy = if (energy == i) 0 else i }, contentAlignment = Alignment.Center) {
                        Text(if (i == 1) "⚡" else "$i", color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            if (Journal.prompts) {
                Lab("What went well?")
                OutlinedTextField(value = well, onValueChange = { well = it }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Lab("What would I do differently?")
                OutlinedTextField(value = change, onValueChange = { change = it }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Lab("Grateful for…")
                OutlinedTextField(value = grateful, onValueChange = { grateful = it }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(12.dp))
            DaySummary(date, nav)
            Text("Saved automatically.", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
        }
    }

    viewing?.let { name ->
        Dialog(onDismissRequest = { viewing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { viewing = null }, contentAlignment = Alignment.Center) {
                AsyncImage(model = Journal.file(name), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
    }
    if (drawing) DrawPad { bmp ->
        drawing = false
        if (bmp != null) scope.launch {
            val name = withContext(Dispatchers.IO) { Journal.saveDrawing(bmp) }
            if (name != null) media.add(JSONObject().put("t", "drawing").put("f", name)) else toast(ctx, "Couldn't save the drawing")
        }
    }
    if (saveTpl) {
        var name by remember { mutableStateOf(title) }
        AlertDialog(onDismissRequest = { saveTpl = false }, containerColor = p.sf, title = { Text("Save as template") },
            text = {
                Column {
                    Text("The entry's text becomes a template you can start new entries from.", color = p.mu, fontSize = 13.sp)
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = { Text("Template name") })
                }
            },
            confirmButton = { TextButton(onClick = {
                if (name.isBlank() || body.text.isBlank()) toast(ctx, "Needs a name and some text") else { Journal.addTemplate(name.trim(), body.text); saveTpl = false; toast(ctx, "Template saved") }
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { saveTpl = false }) { Text("Cancel") } })
    }
}

@Composable
private fun AddBtn(emoji: String, label: String, onClick: () -> Unit) {
    val p = LocalPal.current
    Column(Modifier.clip(RoundedCornerShape(14.dp)).background(p.sf).border(1.dp, p.line, RoundedCornerShape(14.dp)).clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 20.sp); Text(label, color = p.tx, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
    }
}

fun openFile(c: android.content.Context, name: String) {
    try {
        c.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Journal.uri(c, name), Journal.mimeOf(name)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (e: Exception) { toast(c, "No app found to open it") }
}

/** The day's routine at a glance, with one-tap jumps to log anything missed. */
@Composable
fun DaySummary(d: LocalDate, nav: Nav) {
    val p = LocalPal.current
    val v = Repo.version.intValue
    val rows = remember(v, d) { if (Mods.on("routine")) Track.rows(d) else emptyList() }
    val events = remember(v, d) { if (Mods.on("calendar")) Repo.events().objs().filter { Scheduler.occurs(it, d) } else emptyList() }
    val workouts = remember(v, d) { if (!Mods.on("workout")) emptyList() else try { W.entries().filter { it.str("date") == d.k() } } catch (e: Exception) { emptyList() } }
    if (rows.isEmpty() && events.isEmpty() && workouts.isEmpty()) return
    val st = Track.stats(rows)
    CardBox {
        if (rows.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("📊 Your day: ", color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("${st.pct}%", color = pctCol(st.pct, p), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(" of planned · ${hm(st.actual)} of ${hm(st.planned)}", color = p.mu, fontSize = 13.sp)
            }
            rows.forEach { r ->
                Row(Modifier.fillMaxWidth().padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(cat(r.cat).emoji + " " + r.name, color = p.tx, fontSize = 13.5.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    when (r.status) {
                        "done" -> Text("✓ ${hm(r.actual)}", color = p.ok, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        "partial" -> Text("½ ${hm(r.actual)} of ${hm(r.planned)}", color = p.warn, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        "skipped" -> Text("✗ Skipped", color = p.bad, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        else -> Text("Log it ›", color = p.ac, fontSize = 12.5.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { nav.tab = Tab.TODAY; nav.day = d; nav.logReq = d to r.id })
                    }
                }
            }
        }
        events.forEach { e -> Text("${etype(e.str("type")).emoji} ${e.str("title")}", color = p.tx, fontSize = 13.5.sp, modifier = Modifier.padding(top = 7.dp)) }
        if (workouts.isNotEmpty()) Text("💪 " + workouts.joinToString(" · ") { it.str("exercise") }, color = p.tx, fontSize = 13.5.sp, modifier = Modifier.padding(top = 7.dp))
    }
}
