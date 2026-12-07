@file:OptIn(ExperimentalLayoutApi::class)

package com.dayroutine.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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

private val MOODS = listOf("😞", "😕", "😐", "🙂", "😄")
private val MOOD_COL = Color(0xFFEC4899)
private val ENERGY_COL = Color(0xFFF59E0B)

@Composable
fun JournalScreen(act: MainActivity, nav: Nav) {
    val v = Repo.version.intValue
    val lockOn = remember(v) { Journal.lockEnabled }
    if (lockOn && !Lock.unlocked.value) { LockGate(act); return }
    val d = nav.journalDate
    if (d != null) JournalEditor(act, nav, d) { nav.journalDate = null } else JournalList(act, nav)
}

@Composable
private fun LockGate(act: MainActivity) {
    val p = LocalPal.current
    LaunchedEffect(Unit) { Lock.prompt(act) }
    Column(Modifier.fillMaxSize().padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(p.acT), contentAlignment = Alignment.Center) {
            Icon(Ico.lock, null, tint = p.ac, modifier = Modifier.size(34.dp))
        }
        Text("Your journal is locked", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
        Text("Use your fingerprint, face or screen lock to open it.", color = p.mu, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 20.dp))
        Button(onClick = { Lock.prompt(act) }, colors = ButtonDefaults.buttonColors(containerColor = p.ac, contentColor = p.acTx)) { Text("Unlock") }
    }
}

private fun moodOf(e: JSONObject?): Int = e?.optInt("mood", 0) ?: 0

@Composable
private fun JournalList(act: MainActivity, nav: Nav) {
    val p = LocalPal.current
    val v = Repo.version.intValue
    val all = remember(v) { Journal.all() }
    val today = LocalDate.now()
    val dates = remember(v) { all.keys().asSequence().toList().sortedDescending() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 40.dp)) {
        Column(Modifier.padding(start = 4.dp, top = 18.dp, bottom = 6.dp)) {
            Text("Thoughts, photos & how you felt", color = p.mu, fontSize = 13.sp)
            Text("Journal", color = p.tx, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        }
        val te = all.optJSONObject(today.k())
        CardBox {
            if (te == null) {
                Text("How was today?", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("Write a few lines, add photos, rate your mood and energy.", color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
                Button(onClick = { nav.journalDate = today }, modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = p.ac, contentColor = p.acTx)) { Text("✍️  Write about today") }
            } else EntryPreview(today, te) { nav.journalDate = today }
        }
        Trend(all)
        val past = dates.filter { it != today.k() }
        if (past.isNotEmpty()) {
            SectionLabel("Past entries")
            CardBox(pad = 4) {
                past.forEach { k -> val e = all.optJSONObject(k); if (e != null) EntryPreview(LocalDate.parse(k), e) { nav.journalDate = LocalDate.parse(k) } }
            }
        }
        Row(Modifier.padding(top = 4.dp)) {
            OutlinedButton(onClick = { pickDate(act, today) { nav.journalDate = it } }) { Text("📅  Write for another day", color = p.tx) }
        }
        SectionLabel("Journal settings")
        CardBox(pad = 4) {
            Column(Modifier.padding(horizontal = 10.dp)) {
                SwitchRow("🔒 App lock", if (Lock.available(act)) "Fingerprint, face or screen lock to open the journal." else "Set a screen lock on your phone to use this.", Journal.lockEnabled) { on ->
                    if (on) Lock.prompt(act) { Journal.lockEnabled = true } else Journal.lockEnabled = false
                }
                SwitchRow("💡 Guided prompts", "What went well · What I'd change · Grateful for", Journal.prompts) { Journal.prompts = it }
            }
        }
        Text("Entries and photos stay on this phone only, in the app's private storage.", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
    }
}

@Composable
private fun EntryPreview(d: LocalDate, e: JSONObject, onClick: () -> Unit) {
    val p = LocalPal.current
    val photos = e.optJSONArray("photos") ?: JSONArray()
    val text = listOf(e.str("text"), e.str("well"), e.str("grateful")).firstOrNull { it.isNotBlank() } ?: "No text"
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (d == LocalDate.now()) "Today" else d.nice(), color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                val m = moodOf(e)
                if (m > 0) Text("  ${MOODS[m - 1]}", fontSize = 15.sp)
                val en = e.optInt("energy", 0)
                if (en > 0) Text("  ⚡$en", color = p.mu, fontSize = 12.sp)
            }
            Text(text, color = p.mu, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        if (photos.length() > 0) {
            Spacer(Modifier.width(10.dp))
            Box {
                AsyncImage(model = Journal.file(photos.optString(0)), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(54.dp).clip(RoundedCornerShape(12.dp)))
                if (photos.length() > 1) Text("+${photos.length() - 1}", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(3.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)).padding(horizontal = 4.dp))
            }
        }
    }
}

/** Last 14 days: routine adherence (bars) with mood and energy (lines). */
@Composable
private fun Trend(all: JSONObject) {
    val p = LocalPal.current
    val v = Repo.version.intValue
    val days = remember(v) { (13 downTo 0).map { LocalDate.now().minusDays(it.toLong()) } }
    val data = remember(v) {
        days.map { d ->
            val e = all.optJSONObject(d.k())
            val st = Track.stats(Track.rows(d))
            Triple(if (st.planned > 0) st.pct else -1, moodOf(e), e?.optInt("energy", 0) ?: 0)
        }
    }
    if (data.none { it.second > 0 || it.third > 0 }) return
    SectionLabel("Last 14 days")
    CardBox {
        Canvas(Modifier.fillMaxWidth().height(120.dp)) {
            val n = data.size; val w = size.width / n; val h = size.height
            data.forEachIndexed { i, (pct, _, _) ->
                if (pct >= 0) drawRect(p.ac.copy(alpha = 0.22f), topLeft = Offset(i * w + w * 0.18f, h * (1 - pct / 100f)), size = Size(w * 0.64f, h * pct / 100f))
            }
            fun line(sel: (Triple<Int, Int, Int>) -> Int, col: Color) {
                val path = Path(); var started = false
                data.forEachIndexed { i, t ->
                    val y = sel(t); if (y <= 0) return@forEachIndexed
                    val x = i * w + w / 2; val yy = h - (y - 1) / 4f * (h - 12f) - 6f
                    if (!started) { path.moveTo(x, yy); started = true } else path.lineTo(x, yy)
                    drawCircle(col, 4.dp.toPx(), Offset(x, yy))
                }
                drawPath(path, col, style = Stroke(width = 2.dp.toPx()))
            }
            line({ it.second }, MOOD_COL)
            line({ it.third }, ENERGY_COL)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(days.first().nice(), color = p.mu, fontSize = 10.sp); Text("Today", color = p.mu, fontSize = 10.sp)
        }
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) { Dot(MOOD_COL); Text(" Mood", color = p.mu, fontSize = 12.sp) }
            Row(verticalAlignment = Alignment.CenterVertically) { Dot(ENERGY_COL); Text(" Energy", color = p.mu, fontSize = 12.sp) }
            Row(verticalAlignment = Alignment.CenterVertically) { Dot(p.ac.copy(alpha = 0.4f)); Text(" Routine done %", color = p.mu, fontSize = 12.sp) }
        }
    }
}

@Composable
private fun JournalEditor(act: MainActivity, nav: Nav, d: LocalDate, onBack: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val e0 = remember(d) { Journal.get(d) }
    var text by remember(d) { mutableStateOf(e0?.str("text").orEmpty()) }
    var mood by remember(d) { mutableIntStateOf(moodOf(e0)) }
    var energy by remember(d) { mutableIntStateOf(e0?.optInt("energy", 0) ?: 0) }
    var well by remember(d) { mutableStateOf(e0?.str("well").orEmpty()) }
    var change by remember(d) { mutableStateOf(e0?.str("change").orEmpty()) }
    var grateful by remember(d) { mutableStateOf(e0?.str("grateful").orEmpty()) }
    val photos = remember(d) { mutableStateListOf<String>().apply { (e0?.optJSONArray("photos") ?: JSONArray()).let { a -> for (i in 0 until a.length()) add(a.optString(i)) } } }
    var viewing by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun persist() {
        val empty = text.isBlank() && mood == 0 && energy == 0 && well.isBlank() && change.isBlank() && grateful.isBlank() && photos.isEmpty()
        if (empty) { if (Journal.get(d) != null) Journal.put(d, null); return }
        Journal.put(d, JSONObject().put("text", text).put("mood", mood).put("energy", energy).put("well", well)
            .put("change", change).put("grateful", grateful).put("photos", JSONArray(photos.toList())).put("updated", System.currentTimeMillis()))
    }
    LaunchedEffect(text, mood, energy, well, change, grateful, photos.size) { delay(500); persist() }
    DisposableEffect(d) { onDispose { persist() } }
    BackHandler { persist(); onBack() }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(6)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            busy = true
            val names = withContext(Dispatchers.IO) { uris.mapNotNull { Journal.importPhoto(it) } }
            photos.addAll(names); busy = false
            if (names.size < uris.size) toast(ctx, "Some photos couldn't be added")
        }
    }
    var camFile by remember { mutableStateOf<File?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = camFile
        if (ok && f != null) scope.launch {
            busy = true
            val name = withContext(Dispatchers.IO) { Journal.importPhoto(Uri.fromFile(f)).also { f.delete() } }
            if (name != null) photos.add(name) else toast(ctx, "Couldn't save the photo")
            busy = false
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(if (d == LocalDate.now()) "Today · ${d.nice()}" else d.nice(), onBack = { persist(); onBack() }) {
            if (Journal.get(d) != null) IconButton(onClick = {
                confirm(ctx, "Delete this journal entry and its photos?", "Delete") {
                    photos.forEach { Journal.file(it).delete() }
                    photos.clear(); text = ""; mood = 0; energy = 0; well = ""; change = ""; grateful = ""
                    Journal.put(d, null); onBack()
                }
            }) { Icon(Ico.trash, "Delete entry", tint = p.mu) }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 14.dp).padding(bottom = 40.dp)) {
            DaySummary(d, nav)
            Lab("How did you feel?")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MOODS.forEachIndexed { i, m ->
                    val on = mood == i + 1
                    Box(Modifier.size(54.dp).clip(CircleShape).background(if (on) MOOD_COL.copy(alpha = 0.2f) else p.sf)
                        .border(if (on) 2.dp else 1.dp, if (on) MOOD_COL else p.line, CircleShape)
                        .clickable { mood = if (on) 0 else i + 1 }, contentAlignment = Alignment.Center) { Text(m, fontSize = 26.sp) }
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
            Lab("Thoughts")
            OutlinedTextField(value = text, onValueChange = { text = it }, minLines = 5, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("What happened today? What's on your mind?") })
            if (Journal.prompts) {
                Lab("What went well?")
                OutlinedTextField(value = well, onValueChange = { well = it }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Lab("What would I do differently?")
                OutlinedTextField(value = change, onValueChange = { change = it }, minLines = 2, modifier = Modifier.fillMaxWidth())
                Lab("Grateful for…")
                OutlinedTextField(value = grateful, onValueChange = { grateful = it }, minLines = 2, modifier = Modifier.fillMaxWidth())
            }
            Lab("Photos")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                photos.forEach { name ->
                    Box {
                        AsyncImage(model = Journal.file(name), contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(100.dp).clip(RoundedCornerShape(14.dp)).clickable { viewing = name })
                        Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(26.dp).clip(CircleShape).background(Color(0x99000000))
                            .clickable {
                                confirm(ctx, "Remove this photo?", "Remove") { Journal.file(name).delete(); photos.remove(name) }
                            }, contentAlignment = Alignment.Center) { Icon(Ico.close, "Remove photo", tint = Color.White, modifier = Modifier.size(16.dp)) }
                    }
                }
                if (busy) Box(Modifier.size(100.dp).clip(RoundedCornerShape(14.dp)).background(p.sf2), contentAlignment = Alignment.Center) {
                    Text("Adding…", color = p.mu, fontSize = 12.sp)
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = {
                    val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
                    val f = File(dir, "shot_${System.currentTimeMillis()}.jpg")
                    camFile = f
                    try { camera.launch(FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)) }
                    catch (x: Exception) { toast(ctx, "No camera app found") }
                }) { Icon(Ico.camera, null, tint = p.tx); Spacer(Modifier.width(6.dp)); Text("Camera", color = p.tx) }
                OutlinedButton(onClick = {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Icon(Ico.image, null, tint = p.tx); Spacer(Modifier.width(6.dp)); Text("Gallery", color = p.tx) }
            }
            Text("Saved automatically.", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 16.dp))
        }
    }
    viewing?.let { name ->
        Dialog(onDismissRequest = { viewing = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { viewing = null }, contentAlignment = Alignment.Center) {
                AsyncImage(model = Journal.file(name), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/** The day's routine at a glance, with one-tap jumps to log anything missed. */
@Composable
private fun DaySummary(d: LocalDate, nav: Nav) {
    val p = LocalPal.current
    val v = Repo.version.intValue
    val rows = remember(v, d) { Track.rows(d) }
    val events = remember(v, d) { Repo.events().objs().filter { Scheduler.occurs(it, d) } }
    if (rows.isEmpty() && events.isEmpty()) return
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
        events.forEach { e ->
            val t = etype(e.str("type"))
            Text("${t.emoji} ${e.str("title")}", color = p.tx, fontSize = 13.5.sp, modifier = Modifier.padding(top = 7.dp))
        }
    }
}
