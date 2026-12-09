@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.dayroutine.app

import android.Manifest
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun JournalScreen(act: MainActivity, nav: Nav) {
    val v = Repo.version.intValue
    val ctx = LocalContext.current
    val lockOn = remember(v) { Journal.lockEnabled }
    if (lockOn && !Lock.unlocked.value) { LockGate(act); return }
    // a request for a new entry (reminder notification, "write today's journal")
    val req = nav.journalDate
    LaunchedEffect(req) {
        if (req != null) {
            val e = Journal.newEntry(req); nav.journalMood?.let { e.put("mood", it) }; nav.journalMood = null
            Journal.save(e); nav.journalDate = null; nav.journalEntry = e.str("id")
        }
    }
    // something shared into the app from another app
    val share = act.share.value
    LaunchedEffect(share) {
        if (share != null) {
            val media = withContext(Dispatchers.IO) { share.uris.mapNotNull { Journal.importAny(ctx, it) } }
            val e = Journal.newEntry(LocalDate.now()).put("text", share.text).put("media", JSONArray(media))
            Journal.save(e); act.share.value = null; nav.journalEntry = e.str("id")
            if (media.size < share.uris.size) toast(ctx, "Some shared items couldn't be added")
        }
    }
    val id = nav.journalEntry
    if (id != null) EntryEditor(act, nav, id) { nav.journalEntry = null } else JournalHome(act, nav)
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

private fun previewText(e: JSONObject): String = listOf(stripMd(e.str("text")), e.str("well"), e.str("grateful"), e.str("change"))
    .firstOrNull { it.isNotBlank() }?.replace('\n', ' ') ?: when {
        Journal.media(e).any { it.str("t") == "audio" } -> "Voice note"
        Journal.media(e).isNotEmpty() -> "Photos"
        else -> ""
    }

@Composable
private fun EntryRow(e: JSONObject, showDate: Boolean = true, onClick: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val d = try { LocalDate.parse(e.str("date")) } catch (x: Exception) { LocalDate.now() }
    val b = Journal.book(e.str("journal"))
    val media = Journal.media(e)
    val thumb = media.firstOrNull { it.str("t") != "audio" }
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 8.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.width(3.dp).height(46.dp).clip(RoundedCornerShape(2.dp)).background(Color(b.color)))
        if (showDate) Column(Modifier.width(48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).uppercase(), color = p.mu, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
            Text("${d.dayOfMonth}", color = p.tx, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        } else Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            val head = e.str("title").ifBlank { previewText(e).take(80) }.ifBlank { "Untitled" }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(head, color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (e.optBoolean("star")) Text(" ★", color = Color(0xFFF59E0B), fontSize = 14.sp)
            }
            if (e.str("title").isNotBlank() && previewText(e).isNotBlank()) Text(previewText(e), color = p.mu, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val meta = listOfNotNull(e.str("time"),
                e.optInt("mood").takeIf { it > 0 }?.let { MOODS[it - 1] },
                e.optInt("energy").takeIf { it > 0 }?.let { "⚡$it" },
                e.optJSONObject("place")?.str("name")?.takeIf { it.isNotEmpty() }?.let { "📍${it.substringBefore(',')}" },
                media.count { it.str("t") == "audio" }.takeIf { it > 0 }?.let { "🎙$it" },
                media.count { it.str("t") == "video" }.takeIf { it > 0 }?.let { "🎬$it" },
                Journal.tags(e).takeIf { it.isNotEmpty() }?.take(3)?.joinToString(" ") { "#$it" })
            Text(meta.joinToString("  ·  "), color = p.mu, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        }
        if (thumb != null) {
            Spacer(Modifier.width(8.dp))
            Box {
                AsyncImage(model = Journal.file(thumb.str("f")), imageLoader = Img.loader(ctx), contentDescription = null, contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(p.sf2))
                if (thumb.str("t") == "video") Text("▶", color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
private fun JournalHome(act: MainActivity, nav: Nav) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = Repo.version.intValue
    var tab by rememberSaveable { mutableStateOf("entries") }
    var q by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var tag by rememberSaveable { mutableStateOf<String?>(null) }
    var starred by rememberSaveable { mutableStateOf(false) }
    var tplFor by remember { mutableStateOf<LocalDate?>(null) }
    var settings by remember { mutableStateOf(false) }
    var limit by remember { mutableIntStateOf(40) }
    val today = LocalDate.now()

    // tidy up empty entries left behind by a crash, but never one that was just created
    LaunchedEffect(Unit) { Journal.all().filter { Journal.isEmpty(it) && System.currentTimeMillis() - it.optLong("created") > 120_000 }.forEach { Journal.delete(it.str("id")) } }
    val cur = remember(v) { Journal.current }
    val all = remember(v) { Journal.all() }
    val inBook = remember(v, cur) { all.filter { cur == "all" || it.str("journal") == cur } }
    val shown = remember(v, cur, q, tag, starred) { inBook.filter { (!starred || it.optBoolean("star")) && (tag == null || tag in Journal.tags(it)) && Journal.matches(it, q) } }

    fun newEntry(d: LocalDate, body: String = "", title: String = "", media: List<JSONObject> = emptyList()) {
        val e = Journal.newEntry(d).put("text", body).put("title", title).put("media", JSONArray(media))
        Journal.save(e); nav.journalEntry = e.str("id")
    }
    fun startNew(d: LocalDate) { if (Journal.templates().isEmpty()) newEntry(d) else tplFor = d }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 100.dp)) {
            item {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Thoughts, photos & how you felt", color = p.mu, fontSize = 13.sp)
                        Text("Journal", color = p.tx, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    }
                    Text("🔍", fontSize = 20.sp, modifier = Modifier.clip(CircleShape).clickable { searching = !searching; if (!searching) q = "" }.padding(10.dp))
                    Text("⚙️", fontSize = 20.sp, modifier = Modifier.clip(CircleShape).clickable { settings = true }.padding(10.dp))
                }
            }
            item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ChipToggle("All journals", cur == "all") { Journal.current = "all" }
                    Journal.journals().forEach { b -> ChipToggle(b.name, cur == b.id, Color(b.color)) { Journal.current = b.id } }
                    ChipToggle("★ Starred", starred, Color(0xFFF59E0B)) { starred = !starred }
                    tag?.let { t -> ChipToggle("#$t  ✕", true) { tag = null } }
                }
            }
            if (searching) item {
                OutlinedTextField(value = q, onValueChange = { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                    placeholder = { Text("Search words, #tags or places") })
            }
            item { Box(Modifier.padding(vertical = 4.dp)) { Seg(listOf("entries" to "Entries", "calendar" to "Calendar", "photos" to "Photos", "tags" to "Tags"), tab) { tab = it } } }
            when (tab) {
                "entries" -> {
                    val plain = !searching && q.isBlank() && tag == null && !starred
                    if (plain) {
                        item { WriteCard(all, onNew = { startNew(today) }, onOther = { pickDate(ctx, today) { startNew(it) } }) }
                        item { MomentsCard(today) { title, body, uris ->
                            if (uris.isEmpty()) { newEntry(today, body, title) } else { act.share.value = Share(listOf(title, body).filter { it.isNotBlank() }.joinToString("\n\n"), uris) } } }
                        item { OnThisDay(all) { nav.journalEntry = it } }
                        item { MoodTrend(all) }
                    }
                    if (shown.isEmpty()) item {
                        Text(if (plain) "No entries yet. Tap New entry to write your first." else "Nothing matches.", color = p.mu, modifier = Modifier.padding(16.dp))
                    }
                    val groups = shown.take(limit).groupBy { it.str("date").take(7) }
                    groups.forEach { (ym, list) ->
                        item(key = "h$ym") {
                            val y = try { YearMonth.parse(ym) } catch (x: Exception) { YearMonth.now() }
                            SectionLabel("${y.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${y.year} · ${list.size}")
                        }
                        items(list, key = { it.str("id") }) { e ->
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.sf)) { EntryRow(e) { nav.journalEntry = e.str("id") } }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                    if (shown.size > limit) item {
                        Text("Show more (${shown.size - limit})", color = p.ac, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().clickable { limit += 40 }.padding(14.dp))
                    }
                }
                "calendar" -> item { EntryCalendar(inBook, { nav.journalEntry = it }) { d -> startNew(d) } }
                "photos" -> {
                    val pics = inBook.flatMap { e -> Journal.media(e).filter { it.str("t") != "audio" }.map { e.str("id") to it } }
                    if (pics.isEmpty()) item { Text("Photos, videos and drawings you add to entries show up here.", color = p.mu, modifier = Modifier.padding(16.dp)) }
                    items(pics.take(limit * 3).chunked(3)) { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            row.forEach { (eid, m) ->
                                Box(Modifier.weight(1f).aspectRatio(1f)) {
                                    AsyncImage(model = Journal.file(m.str("f")), imageLoader = Img.loader(ctx), contentDescription = null, contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(p.sf2).clickable { nav.journalEntry = eid })
                                    if (m.str("t") == "video") Text("▶", color = Color.White, fontSize = 20.sp, modifier = Modifier.align(Alignment.Center))
                                }
                            }
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    if (pics.size > limit * 3) item { Text("Show more", color = p.ac, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().clickable { limit += 40 }.padding(14.dp)) }
                }
                else -> item {
                    val tags = inBook.flatMap { Journal.tags(it) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
                    if (tags.isEmpty()) Text("Add tags to entries (work, family, gym…) to group them here.", color = p.mu, modifier = Modifier.padding(16.dp))
                    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tags.forEach { (t, n) -> Pill("#$t  $n", fg = p.ac, bg = p.acT) { tag = t; tab = "entries" } }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(onClick = { startNew(today) }, containerColor = p.ac, contentColor = p.acTx,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp), icon = { Icon(Ico.plus, "New journal entry") }, text = { Text("Entry") })
    }

    tplFor?.let { d ->
        ModalBottomSheet(onDismissRequest = { tplFor = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
            Column(Modifier.padding(horizontal = 18.dp).padding(bottom = 30.dp)) {
                Text("New entry · ${if (d == today) "today" else d.nice()}", color = p.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                TemplateRow("📝", "Blank page", "Start from nothing") { tplFor = null; newEntry(d) }
                Journal.templates().forEach { t ->
                    TemplateRow("🧩", t.name, stripMd(t.body).replace('\n', ' ').take(70)) { tplFor = null; newEntry(d, t.body) }
                }
            }
        }
    }
    if (settings) JournalSettings(act, inBook) { settings = false }
}

@Composable
private fun TemplateRow(emoji: String, name: String, sub: String, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(top = 8.dp).clip(RoundedCornerShape(12.dp)).background(p.sf2).clickable(onClick = onClick).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 20.sp); Spacer(Modifier.width(12.dp))
        Column { Text(name, color = p.tx, fontWeight = FontWeight.SemiBold); Text(sub, color = p.mu, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

// ---------------------------------------------------------------- cards on the home page
@Composable
private fun WriteCard(all: List<JSONObject>, onNew: () -> Unit, onOther: () -> Unit) {
    val p = LocalPal.current
    val v = Repo.version.intValue
    val stats = remember(v) {
        val streak = Journal.streak(); val longest = Journal.longestStreak()
        val words = all.sumOf { Journal.words(it) }; val days = all.map { it.str("date") }.distinct().size
        listOf(streak, longest, all.size, days, words)
    }
    val todayN = all.count { it.str("date") == LocalDate.now().k() }
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(if (stats[0] > 0) "🔥 ${stats[0]}-day streak" else "Start a streak today", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(if (todayN > 0) "$todayN entr${if (todayN == 1) "y" else "ies"} today"
                    else if (stats[0] > 0) "Write today to keep it going" else "A few lines a day adds up", color = p.mu, fontSize = 13.sp)
            }
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Stat("${stats[2]}", "Entries", Modifier.weight(1f).fillMaxHeight())
            Stat("${stats[3]}", "Days", Modifier.weight(1f).fillMaxHeight())
            Stat(if (stats[4] >= 10_000) "${stats[4] / 1000}k" else "${stats[4]}", "Words", Modifier.weight(1f).fillMaxHeight())
            Stat("${stats[1]}", "Best streak", Modifier.weight(1f).fillMaxHeight())
        }
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryBtn("✍️  New entry", Modifier.weight(1f)) { onNew() }
            GhostBtn("📅 Another day") { onOther() }
        }
    }
}

@Composable
private fun MomentsCard(d: LocalDate, onPick: (String, String, List<Uri>) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = Repo.version.intValue
    var permTick by remember { mutableIntStateOf(0) }
    var photos by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { permTick++ }
    LaunchedEffect(permTick) { photos = withContext(Dispatchers.IO) { Moments.photosOn(ctx, d) } }
    val events = remember(v) { if (!Mods.on("calendar")) emptyList() else Repo.events().objs().filter { Scheduler.occurs(it, d) } }
    val workouts = remember(v) { if (!Mods.on("workout")) emptyList() else try { W.entries().filter { it.str("date") == d.k() } } catch (e: Exception) { emptyList() } }
    val hasPerm = remember(permTick) { Moments.hasPerm(ctx) }
    if (events.isEmpty() && workouts.isEmpty() && photos.isEmpty() && hasPerm) return
    SectionLabel("Moments to write about")
    CardBox {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            events.forEach { e -> Pill("${etype(e.str("type")).emoji} ${e.str("title")}", fg = p.tx, bg = p.sf2) { onPick(e.str("title"), "", emptyList()) } }
            if (workouts.isNotEmpty()) Pill("💪 Today's workout", fg = p.tx, bg = p.sf2) {
                onPick("Workout", workouts.joinToString("\n") { w -> "- ${w.str("exercise")}: " + WL.sets(w).joinToString(", ") { "${it.first}×${num(it.second)} kg" } } + "\n\nHow it felt: ", emptyList())
            }
        }
        if (photos.isNotEmpty()) {
            Text("Photos from today", color = p.mu, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                photos.forEach { u ->
                    AsyncImage(model = u, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.size(70.dp).clip(RoundedCornerShape(10.dp)).background(p.sf2).clickable { onPick("", "", listOf(u)) })
                }
            }
            if (photos.size > 1) Text("Write about all ${photos.size} photos ›", color = p.ac, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 8.dp).clickable { onPick("", "", photos) })
        } else if (!hasPerm) {
            Text("📸 Show photos you took today", color = p.ac, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp).clickable {
                perm.launch(if (android.os.Build.VERSION.SDK_INT >= 34) arrayOf(Moments.permName(), Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) else arrayOf(Moments.permName()))
            })
        }
    }
}

@Composable
private fun OnThisDay(all: List<JSONObject>, onOpen: (String) -> Unit) {
    val p = LocalPal.current
    val today = LocalDate.now()
    val md = today.k().substring(5)
    val past = all.filter { it.str("date").length == 10 && it.str("date").substring(5) == md && it.str("date").take(4).toIntOrNull()?.let { y -> y < today.year } == true }
    if (past.isEmpty()) return
    SectionLabel("On this day")
    CardBox(pad = 4) {
        past.forEach { e ->
            val yrs = today.year - e.str("date").take(4).toInt()
            Text("$yrs year${if (yrs == 1) "" else "s"} ago", color = p.ac, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp, top = 8.dp))
            EntryRow(e, showDate = false) { onOpen(e.str("id")) }
        }
    }
}

/** Last 14 days: routine adherence (bars) with average mood and energy (lines). */
@Composable
private fun MoodTrend(all: List<JSONObject>) {
    val p = LocalPal.current
    val v = Repo.version.intValue
    val days = remember(v) { (13 downTo 0).map { LocalDate.now().minusDays(it.toLong()) } }
    val data = remember(v) {
        days.map { d ->
            val es = all.filter { it.str("date") == d.k() }
            val st = Track.stats(Track.rows(d))
            Triple(if (st.planned > 0) st.pct else -1, Journal.dayMood(es, "mood"), Journal.dayMood(es, "energy"))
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
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Legend(MOOD_COL, "Mood"); Legend(ENERGY_COL, "Energy"); Legend(p.ac.copy(alpha = 0.4f), "Routine done %")
        }
    }
}

@Composable
private fun EntryCalendar(entries: List<JSONObject>, onOpen: (String) -> Unit, onNew: (LocalDate) -> Unit) {
    val p = LocalPal.current
    var ym by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var sel by rememberSaveable { mutableStateOf(LocalDate.now().k()) }
    val month = YearMonth.parse(ym)
    val byDate = entries.groupBy { it.str("date") }
    val first = month.atDay(1)
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val cells = (0 until 42).map { start.plusDays(it.toLong()) }.let { l -> if (l[35].month != month.month) l.take(35) else l }
    Column {
        CardBox(Modifier.padding(top = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("‹", color = p.tx, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { ym = month.minusMonths(1).toString() }.padding(horizontal = 14.dp))
                Text("${month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${month.year}", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                Text("›", color = p.tx, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { ym = month.plusMonths(1).toString() }.padding(horizontal = 14.dp))
            }
            Text("${cells.count { it.month == month.month && byDate.containsKey(it.k()) }} days with entries this month", color = p.mu, fontSize = 12.sp,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            cells.chunked(7).forEach { week ->
                Row(Modifier.padding(top = 4.dp)) {
                    week.forEach { d ->
                        val es = byDate[d.k()].orEmpty()
                        val m = Journal.dayMood(es, "mood")
                        val on = d.k() == sel
                        Column(Modifier.weight(1f).height(50.dp).padding(2.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (on) p.ac else if (es.isNotEmpty()) p.acT else Color.Transparent).clickable { sel = d.k() },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Text("${d.dayOfMonth}", color = when { on -> p.acTx; d.month != month.month -> p.mu.copy(alpha = 0.5f); else -> p.tx }, fontSize = 13.sp,
                                fontWeight = if (es.isNotEmpty()) FontWeight.Bold else FontWeight.Normal)
                            if (m > 0) Text(MOODS[m - 1], fontSize = 12.sp) else if (es.isNotEmpty()) Box(Modifier.size(5.dp).clip(CircleShape).background(if (on) p.acTx else p.ac))
                        }
                    }
                }
            }
        }
        val sd = LocalDate.parse(sel)
        SectionLabel(if (sd == LocalDate.now()) "Today" else sd.nice() + " " + sd.year)
        CardBox(pad = 4) {
            byDate[sel].orEmpty().sortedBy { it.str("time") }.forEach { e -> EntryRow(e, showDate = false) { onOpen(e.str("id")) } }
            Text("+ Write for this day", color = p.ac, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth().clickable { onNew(sd) }.padding(12.dp))
        }
    }
}

// ---------------------------------------------------------------- settings: journals, templates, reminders, export, privacy
@Composable
private fun JournalSettings(act: MainActivity, current: List<JSONObject>, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val v = Repo.version.intValue
    var editBook by remember { mutableStateOf<JBook?>(null) }
    var newBook by remember { mutableStateOf(false) }
    var newTpl by remember { mutableStateOf(false) }
    var editRem by remember { mutableStateOf<JRem?>(null) }
    var exporting by remember { mutableStateOf("") }
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        Journal.autoPlace = ok; if (!ok) toast(ctx, "Location permission is needed for place & weather")
    }

    fun export(range: String) {
        val now = LocalDate.now()
        val (from, to, label) = when (range) {
            "month" -> Triple(now.withDayOfMonth(1), now, "${now.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${now.year}")
            "last" -> now.minusMonths(1).let { m -> Triple(m.withDayOfMonth(1), m.withDayOfMonth(m.lengthOfMonth()), "${m.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${m.year}") }
            "year" -> Triple(now.withDayOfYear(1), now, "${now.year}")
            else -> Triple(LocalDate.of(1900, 1, 1), now.plusYears(5), "All entries")
        }
        val list = current.filter { it.str("date") >= from.k() && it.str("date") <= to.k() }
        if (list.isEmpty()) { toast(ctx, "No entries in that range"); return }
        val book = Journal.current.let { c -> if (c == "all") "Journal" else Journal.book(c).name }
        exporting = "Making your PDF (${list.size} entries)…"
        scope.launch {
            val res = withContext(Dispatchers.IO) { try { JournalPdf.build(ctx, list, "$book - $label").let { f -> f to JournalPdf.saveToDownloads(ctx, f) } } catch (e: Exception) { null } }
            exporting = ""
            if (res == null) toast(ctx, "Couldn't make the PDF") else { toast(ctx, res.second); JournalPdf.open(ctx, res.first) }
        }
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp)) {
            Text("Journal settings", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            SectionLabel("Privacy & writing")
            SwitchRow("🔒 App lock", if (Lock.available(act)) "Fingerprint, face or screen lock to open the journal." else "Set a screen lock on your phone to use this.", Journal.lockEnabled) { on ->
                if (on) Lock.prompt(act) { Journal.lockEnabled = true } else Journal.lockEnabled = false
            }
            SwitchRow("💡 Guided prompts", "What went well · What I'd change · Grateful for", Journal.prompts) { Journal.prompts = it }
            SwitchRow("📍 Add place & weather to new entries", "Uses your approximate location; weather comes from Open-Meteo over the internet.", Journal.autoPlace) { on ->
                if (on && !PlaceWeather.hasPerm(ctx)) locPerm.launch(Manifest.permission.ACCESS_COARSE_LOCATION) else Journal.autoPlace = on
            }

            SectionLabel("Journals")
            Journal.journals().forEach { b ->
                val n = remember(v) { Journal.all().count { it.str("journal") == b.id } }
                Row(Modifier.fillMaxWidth().clickable { editBook = b }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(Color(b.color)))
                    Text("  ${b.name}", color = p.tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text("$n entries  ›", color = p.mu, fontSize = 12.5.sp)
                }
            }
            Text("+ New journal", color = p.ac, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { newBook = true }.padding(vertical = 8.dp))

            SectionLabel("Templates")
            Journal.templates().forEach { t ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.name, color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(stripMd(t.body).replace('\n', ' ').take(60), color = p.mu, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("✕", color = p.mu, modifier = Modifier.clickable { confirm(ctx, "Remove the “${t.name}” template?", "Remove") { Journal.deleteTemplate(t) } }.padding(8.dp))
                }
            }
            Text("+ New template", color = p.ac, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { newTpl = true }.padding(vertical = 8.dp))
            Text("Tip: any entry can become a template from its ⋯ menu.", color = p.mu, fontSize = 12.sp)

            SectionLabel("Reminders to write")
            val rems = remember(v) { Journal.reminders() }
            if (rems.isEmpty()) Text("None yet. The 10:30 PM daily review in Settings also nudges you to write.", color = p.mu, fontSize = 13.sp)
            rems.forEach { r ->
                Row(Modifier.fillMaxWidth().clickable { editRem = r }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        SwitchRow("${r.time} · ${daysLabel(r.days)}", r.text.ifBlank { "Time to journal" }, r.on) { on ->
                            Journal.saveReminders(Journal.reminders().map { if (it.id == r.id) it.copy(on = on) else it })
                        }
                    }
                }
            }
            Text("+ Add reminder", color = p.ac, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable { editRem = JRem("", "21:30", (1..7).toList(), "A few lines about today?", true) }.padding(vertical = 8.dp))

            SectionLabel("Export")
            Text("Makes a PDF with text, photos, drawings and video stills of the ${if (Journal.current == "all") "all your journals" else Journal.book(Journal.current).name + " journal"}, saved to Downloads.",
                color = p.mu, fontSize = 12.5.sp)
            if (exporting.isNotEmpty()) Text(exporting, color = p.ac, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            else FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                GhostBtn("This month") { export("month") }; GhostBtn("Last month") { export("last") }
                GhostBtn("This year") { export("year") }; GhostBtn("Everything") { export("all") }
            }
            Text("Entries and media stay on this phone and in your Life Manager data folder.", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 14.dp))
        }
    }

    if (newBook || editBook != null) {
        val b = editBook
        var name by remember(b) { mutableStateOf(b?.name ?: "") }
        var color by remember(b) { mutableStateOf(b?.color ?: JCOLORS[Journal.journals().size % JCOLORS.size]) }
        AlertDialog(onDismissRequest = { newBook = false; editBook = null }, containerColor = p.sf,
            title = { Text(if (b == null) "New journal" else "Edit journal") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("e.g. Work, Gratitude, Travel") })
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        JCOLORS.forEach { c -> Box(Modifier.size(28.dp).clip(CircleShape).background(Color(c)).border(if (c == color) 3.dp else 0.dp, p.tx, CircleShape).clickable { color = c }) }
                    }
                    if (b != null && Journal.journals().size > 1) Text("Delete journal (entries move to ${Journal.journals().first { it.id != b.id }.name})", color = p.bad, fontSize = 13.sp,
                        modifier = Modifier.padding(top = 16.dp).clickable { confirm(ctx, "Delete the ${b.name} journal? Its entries are kept and moved.", "Delete") { Journal.deleteJournal(b.id); editBook = null } })
                }
            },
            confirmButton = { TextButton(onClick = {
                if (name.isBlank()) { toast(ctx, "Give it a name"); return@TextButton }
                val l = Journal.journals().toMutableList()
                if (b == null) l += JBook("b${System.currentTimeMillis()}", name.trim(), color) else l.replaceAll { if (it.id == b.id) it.copy(name = name.trim(), color = color) else it }
                Journal.saveJournals(l); newBook = false; editBook = null
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { newBook = false; editBook = null }) { Text("Cancel") } })
    }
    if (newTpl) {
        var name by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { newTpl = false }, containerColor = p.sf, title = { Text("New template") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Name") })
                    OutlinedTextField(value = body, onValueChange = { body = it }, minLines = 5, modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        placeholder = { Text("## Heading\n- bullet\n- [ ] to-do") })
                }
            },
            confirmButton = { TextButton(onClick = { if (name.isBlank() || body.isBlank()) toast(ctx, "Needs a name and some text") else { Journal.addTemplate(name.trim(), body); newTpl = false } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { newTpl = false }) { Text("Cancel") } })
    }
    editRem?.let { r ->
        var time by remember(r) { mutableStateOf(r.time) }
        val days = remember(r) { mutableStateListOf<Int>().apply { addAll(r.days) } }
        var text by remember(r) { mutableStateOf(r.text) }
        AlertDialog(onDismissRequest = { editRem = null }, containerColor = p.sf, title = { Text(if (r.id.isEmpty()) "New reminder" else "Edit reminder") },
            text = {
                Column {
                    TimeField("Time", time) { time = it }
                    Lab("Days")
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { i, l ->
                            val d = i + 1; val on = d in days
                            Box(Modifier.size(32.dp).clip(CircleShape).background(if (on) p.ac else p.sf2).clickable { if (on) days.remove(d) else days.add(d) }, contentAlignment = Alignment.Center) {
                                Text(l, color = if (on) p.acTx else p.tx, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Lab("Message")
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (r.id.isNotEmpty()) Text("Delete reminder", color = p.bad, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp).clickable {
                        Journal.saveReminders(Journal.reminders().filter { it.id != r.id }); editRem = null
                    })
                }
            },
            confirmButton = { TextButton(onClick = {
                if (days.isEmpty()) { toast(ctx, "Pick at least one day"); return@TextButton }
                val nr = JRem(r.id.ifEmpty { "r${System.currentTimeMillis()}" }, time, days.sorted(), text.trim(), true)
                val l = Journal.reminders().toMutableList()
                val i = l.indexOfFirst { it.id == nr.id }
                if (i >= 0) l[i] = nr else l += nr
                Journal.saveReminders(l); editRem = null
                toast(ctx, "Reminder set for ${nr.time}, ${daysLabel(nr.days)}")
            }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editRem = null }) { Text("Cancel") } })
    }
}

fun daysLabel(days: List<Int>): String = when {
    days.size == 7 -> "every day"
    days.sorted() == listOf(1, 2, 3, 4, 5) -> "weekdays"
    days.sorted() == listOf(6, 7) -> "weekends"
    else -> days.sorted().joinToString(", ") { listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")[it - 1] }
}
