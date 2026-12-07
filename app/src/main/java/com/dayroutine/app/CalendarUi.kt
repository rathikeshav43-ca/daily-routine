@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.dayroutine.app

import android.Manifest
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Parsed once per screen draw so the month grid stays fast with hundreds of copied events. */
class Ev(val o: JSONObject) {
    val id = o.str("id")
    val type = o.str("type", "event")
    val date: LocalDate? = try { LocalDate.parse(o.str("date")) } catch (e: Exception) { null }
    private val until: LocalDate? = o.str("until").takeIf { it.isNotEmpty() }?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } }
    private val repeat = o.str("repeat", "none")
    private val noYear = o.optBoolean("noYear")
    val time = o.str("time")
    fun on(d: LocalDate): Boolean {
        val b = date ?: return false
        if (until != null && d.isAfter(until)) return false
        return when (repeat) {
            "yearly" -> (noYear || d.year >= b.year) && b.withYear(d.year) == d
            "monthly" -> !d.isBefore(b) && d.dayOfMonth == minOf(b.dayOfMonth, d.lengthOfMonth())
            "weekly" -> !d.isBefore(b) && d.dayOfWeek == b.dayOfWeek
            else -> d == b
        }
    }
    fun next(from: LocalDate = LocalDate.now()): LocalDate? {
        if (repeat == "none") return date?.takeIf { !it.isBefore(from) }
        for (i in 0..400) { val d = from.plusDays(i.toLong()); if (on(d)) return d }
        return null
    }
    val needsContact get() = type in WISHABLE && o.optJSONObject("contact")?.str("phone").isNullOrEmpty()
}

fun ordSuffix(n: Int): String { val m = n % 100; return if (m in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" } }
fun ageOn(o: JSONObject, d: LocalDate): Int {
    if (o.optBoolean("noYear") || o.str("repeat") != "yearly") return 0
    return try { maxOf(0, d.year - LocalDate.parse(o.str("date")).year) } catch (e: Exception) { 0 }
}
fun renderWish(tpl: String, o: JSONObject, d: LocalDate): String {
    val first = o.optJSONObject("contact")?.str("name")?.trim()?.split(Regex("\\s+"))?.firstOrNull().orEmpty()
    val a = ageOn(o, d)
    return tpl.replace("{name}", first).replace("{age}", if (a > 0) "$a" else "").replace("{nth}", if (a > 0) "$a${ordSuffix(a)}" else "")
        .replace(Regex("  +"), " ").trim()
}

private fun subLine(o: JSONObject, d: LocalDate): String {
    val t = o.str("time"); val end = o.str("end")
    val time = when {
        t.isEmpty() -> "All day" + if (end.startsWith("until")) " $end" else ""
        Regex("^\\d{2}:\\d{2}$").matches(end) && end != t -> "$t–$end"
        else -> t
    }
    val a = ageOn(o, d)
    return listOfNotNull(time,
        if (o.str("type") == "birthday" && a > 0) "turns $a" else null,
        if (o.str("type") == "anniversary" && a > 0) "$a${ordSuffix(a)} year" else null,
        mapOf("weekly" to "Every week", "monthly" to "Every month", "yearly" to "Every year")[o.str("repeat")],
        o.str("phoneCal").takeIf { o.str("source") == "phone" && it.isNotEmpty() }?.let { "📅 $it" }).joinToString(" · ")
}

private fun wishBadge(act: android.content.Context, o: JSONObject, d: LocalDate): String? {
    val w = o.optJSONObject("wish")
    if (w == null || !w.optBoolean("on")) return null
    return when (Wishes.status(act, o.str("id"), d.k())) {
        "sent" -> "✓ Wish sent"; "sending" -> "Sending…"; "failed" -> "⚠ Not sent"; "skipped" -> "Won't send"; "notified" -> "✓ Reminded"
        else -> (if (w.str("channel") == "sms") "💬 " else "🟢 ") + w.str("time", "00:05")
    }
}

@Composable
private fun CalRow(e: Ev, d: LocalDate, right: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val t = etype(e.type)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(13.dp)).background(t.color.copy(alpha = if (p.dark) 0.19f else 0.12f)), contentAlignment = Alignment.Center) {
            Text(t.emoji, fontSize = 19.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.o.str("title", "Event"), color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subLine(e.o, d), color = p.mu, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            right != null -> right()
            e.needsContact -> Pill("Add contact", fg = Color(0xFFEC4899), bg = Color(0x1FEC4899))
            else -> wishBadge(ctx, e.o, d)?.let { Pill(it) }
        }
    }
}

private fun agoText(ms: Long): String {
    if (ms == 0L) return "never"
    val m = (System.currentTimeMillis() - ms) / 60_000
    return when { m < 1 -> "just now"; m < 60 -> "$m min ago"; m < 1440 -> "${m / 60} h ago"; else -> "${m / 1440} days ago" }
}

// ================================================================ screen
@Composable
fun CalendarScreen(act: MainActivity, nav: Nav) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = Repo.version.intValue
    val tick = CalSync.tick.intValue
    var month by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    var sel by rememberSaveable { mutableStateOf(LocalDate.now().k()) }
    var edit by remember { mutableStateOf<String?>(null) }
    var msg by remember { mutableStateOf("") }
    var showAllNeed by remember { mutableStateOf(false) }
    var showCals by remember { mutableStateOf(false) }
    val evs = remember(v) { Repo.events().objs().map { Ev(it) } }
    val syncOn = Repo.settings().optBoolean("phoneSync", true)
    val perm = remember(v, tick) { CalSync.hasPerm(ctx) }

    val calPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { Repo.settings().put("phoneSync", true); Repo.save(false); CalSync.syncAsync(ctx, true) { msg = it } }
        else toast(ctx, "Calendar access is needed to copy your phone calendar")
    }
    val contactsPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) { msg = CalSync.importContacts(ctx, Repo.st); Repo.save() } else toast(ctx, "Contacts access is needed to import birthdays")
    }
    LaunchedEffect(Unit) {
        CalSync.syncAsync(ctx, force = CalSync.cals.isEmpty(), minGapMs = 60_000L) { if (it.isNotEmpty()) msg = it }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 96.dp)) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Birthdays, meetings & events", color = p.mu, fontSize = 13.sp)
                    Text("Calendar", color = p.tx, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
                GhostBtn("Today") { month = YearMonth.now().toString(); sel = LocalDate.now().k() }
            }
            if (syncOn && !perm) CardBox(Modifier.padding(top = 6.dp)) {
                Text("📅  Bring in your phone calendar", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Copies your Google, Outlook or Samsung events here, birthdays included, so you can add automatic wishes to them.",
                    color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp))
                PrimaryBtn("Allow calendar access") { calPerm.launch(Manifest.permission.READ_CALENDAR) }
            }
            MonthCard(evs, YearMonth.parse(month), LocalDate.parse(sel), { month = it.toString() }) { d -> sel = d.k(); if (YearMonth.from(d).toString() != month) month = YearMonth.from(d).toString() }

            // ---- selected day
            val sd = LocalDate.parse(sel)
            val dayList = evs.filter { it.on(sd) }.sortedBy { it.time.ifEmpty { "00:00" } }
            SectionLabel(if (sd == LocalDate.now()) "Today" else "${sd.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}, ${sd.dayOfMonth} ${sd.mon()}")
            CardBox(pad = 4) {
                dayList.forEach { e -> CalRow(e, sd) { edit = e.id } }
                Text("+ Add an event on this day", color = p.ac, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().clickable { edit = "new:$sel" }.padding(12.dp))
            }

            // ---- birthdays without a contact
            val today = LocalDate.now()
            val need = remember(v) { evs.filter { it.needsContact }.mapNotNull { e -> e.next(today)?.let { e to it } }.sortedBy { it.second } }
            if (need.isNotEmpty()) {
                SectionLabel("Add a contact to send wishes")
                CardBox(pad = 4) {
                    Text("${need.size} birthday${if (need.size == 1) "" else "s"} and anniversaries have no phone number yet. Open one and choose the contact to switch its wish on.",
                        color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(10.dp))
                    (if (showAllNeed) need else need.take(3)).forEach { (e, d) ->
                        CalRow(e, d, right = { Text(countdown(today, d), color = p.mu, fontSize = 12.sp) }) { edit = e.id }
                    }
                    if (need.size > 3) Text(if (showAllNeed) "Show fewer" else "Show all ${need.size}", color = p.ac, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.fillMaxWidth().clickable { showAllNeed = !showAllNeed }.padding(12.dp))
                }
            }

            // ---- coming up
            val up = remember(v) {
                val out = mutableListOf<Pair<Ev, LocalDate>>()
                for (i in 0 until 60) { val d = today.plusDays(i.toLong()); evs.filter { it.on(d) }.sortedBy { it.time }.forEach { if (out.size < 15) out += it to d }; if (out.size >= 15) break }
                out
            }
            SectionLabel("Coming up")
            CardBox(pad = 4) {
                if (up.isEmpty()) Text("Nothing in the next 60 days.", color = p.mu, modifier = Modifier.padding(12.dp))
                up.forEach { (e, d) ->
                    CalRow(e, d, right = {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(countdown(today, d), color = etype(e.type).color, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                            Text("${d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${d.dayOfMonth} ${d.mon()}", color = p.mu, fontSize = 11.sp)
                        }
                    }) { edit = e.id }
                }
            }

            // ---- phone calendar & contacts
            SectionLabel("From your phone")
            CardBox {
                SwitchRow("Sync phone calendar", "Copies every event from your phone's calendars and keeps them up to date. Changes you make here are never overwritten.",
                    syncOn && perm) { on ->
                    if (on) { if (!perm) calPerm.launch(Manifest.permission.READ_CALENDAR) else { Repo.settings().put("phoneSync", true); Repo.save(false); CalSync.syncAsync(ctx, true) { msg = it } } }
                    else confirm(ctx, "Stop syncing? Copied events you haven't changed will be removed from the app. Ones you edited or added a wish to stay.", "Stop syncing") {
                        Repo.settings().put("phoneSync", false); val n = CalSync.removeImported(Repo.st); Repo.save(); msg = "Sync off · removed $n copied events"
                    }
                }
                if (syncOn && perm) {
                    Text("Last synced ${agoText(CalSync.lastAt(ctx))} · ${CalSync.lastCount(ctx)} events" + if (msg.isNotEmpty()) "\n$msg" else "",
                        color = p.mu, fontSize = 12.5.sp)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostBtn("Sync now") { msg = "Syncing…"; CalSync.syncAsync(ctx, true) { msg = it } }
                        GhostBtn(if (showCals) "Hide calendars" else "Choose calendars") { showCals = !showCals }
                    }
                    if (showCals) {
                        val off = CalSync.offSet(Repo.st)
                        if (CalSync.cals.isEmpty()) Text("No calendars found yet. Tap Sync now.", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp))
                        CalSync.cals.forEach { c ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(10.dp).clip(CircleShape).background(Color(c.color or 0xFF000000.toInt())))
                                Spacer(Modifier.width(10.dp))
                                Box(Modifier.weight(1f)) {
                                    SwitchRow(c.name, c.account.takeIf { it.isNotEmpty() && it != c.name } ?: if (c.holiday) "Holidays" else null, c.id.toString() !in off) { on ->
                                        val ids = off.toMutableSet(); if (on) ids.remove(c.id.toString()) else ids.add(c.id.toString())
                                        Repo.settings().put("phoneCalsOff", JSONArray(ids.toList())); Repo.save(false)
                                        CalSync.syncAsync(ctx, true) { msg = it }
                                    }
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = p.line, modifier = Modifier.padding(vertical = 8.dp))
                    SwitchRow("App reminders for copied events", "Off by default: your calendar app already reminds you about meetings, so this would double up. Birthdays always get a 9 AM reminder.",
                        Repo.settings().optBoolean("phoneRemind", false)) { on ->
                        Repo.settings().put("phoneRemind", on)
                        Repo.events().objs().filter { it.str("source") == "phone" && !it.optBoolean("edited") && it.str("type") !in WISHABLE }
                            .forEach { it.put("remind", if (on) "at" else "none") }
                        Repo.save()
                    }
                }
                HorizontalDivider(color = p.line, modifier = Modifier.padding(vertical = 8.dp))
                Text("Birthdays saved in Contacts", color = p.tx, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
                Text("Imports every birthday and anniversary stored on your contacts, with their phone number, so a wish needs only one switch.",
                    color = p.mu, fontSize = 12.sp)
                GhostBtn("Import from contacts", Modifier.padding(top = 8.dp)) {
                    if (Perms.has(ctx, Manifest.permission.READ_CONTACTS)) { msg = CalSync.importContacts(ctx, Repo.st); Repo.save(); toast(ctx, msg) }
                    else contactsPerm.launch(Manifest.permission.READ_CONTACTS)
                }
            }
        }
        ExtendedFloatingActionButton(onClick = { edit = "new:$sel" }, containerColor = p.ac, contentColor = p.acTx,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp), icon = { Icon(Ico.plus, null) }, text = { Text("Event") })
    }
    edit?.let { EventSheet(it) { edit = null } }
}

fun countdown(today: LocalDate, d: LocalDate): String = ChronoUnit.DAYS.between(today, d).let { n -> when (n) { 0L -> "Today"; 1L -> "Tomorrow"; else -> "in $n days" } }

@Composable
private fun MonthCard(evs: List<Ev>, ym: YearMonth, sel: LocalDate, onMonth: (YearMonth) -> Unit, onPick: (LocalDate) -> Unit) {
    val p = LocalPal.current
    val today = LocalDate.now()
    val first = ym.atDay(1)
    val start = first.minusDays((first.dayOfWeek.value - 1).toLong())
    val cells = (0 until 42).map { start.plusDays(it.toLong()) }.let { l -> if (l[35].month != ym.month) l.take(35) else l }
    val byDay = remember(evs, ym) { cells.associateWith { d -> evs.filter { it.on(d) } } }
    CardBox(Modifier.padding(top = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = p.tx, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { onMonth(ym.minusMonths(1)) }.padding(horizontal = 14.dp))
            Text("${ym.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${ym.year}", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text("›", color = p.tx, fontSize = 26.sp, modifier = Modifier.clip(CircleShape).clickable { onMonth(ym.plusMonths(1)) }.padding(horizontal = 14.dp))
        }
        Row(Modifier.padding(top = 6.dp)) {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach { Text(it, color = p.mu, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.weight(1f)) }
        }
        cells.chunked(7).forEach { week ->
            Row(Modifier.padding(top = 4.dp)) {
                week.forEach { d ->
                    val on = d == sel; val isToday = d == today; val inMonth = d.month == ym.month
                    val dots = byDay[d].orEmpty().map { etype(it.type).color }.distinct().take(3)
                    Column(Modifier.weight(1f).height(48.dp).padding(2.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (on) p.ac else Color.Transparent)
                        .border(if (isToday && !on) 1.5.dp else 0.dp, if (isToday && !on) p.ac else Color.Transparent, RoundedCornerShape(12.dp))
                        .clickable { onPick(d) }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                        Text("${d.dayOfMonth}", color = when { on -> p.acTx; !inMonth -> p.mu.copy(alpha = 0.5f); else -> p.tx },
                            fontSize = 14.sp, fontWeight = if (isToday || on) FontWeight.Bold else FontWeight.Medium)
                        Row(Modifier.height(7.dp).padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                            dots.forEach { c -> Box(Modifier.size(5.dp).clip(CircleShape).background(if (on) p.acTx else c)) }
                        }
                    }
                }
            }
        }
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ETYPES.values.forEach { t -> Legend(t.color, t.name) }
        }
    }
}

// ================================================================ event editor
@Composable
fun EventSheet(key: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val orig = remember(key) { if (key.startsWith("new:")) null else Repo.events().objs().firstOrNull { it.str("id") == key } }
    val newDate = key.removePrefix("new:").takeIf { key.startsWith("new:") }
    val w0 = orig?.optJSONObject("wish") ?: JSONObject()
    val c0 = orig?.optJSONObject("contact") ?: JSONObject()
    var type by remember { mutableStateOf(orig?.str("type", "event") ?: "event") }
    var title by remember { mutableStateOf(orig?.str("title") ?: "") }
    var date by remember { mutableStateOf(orig?.str("date")?.let { try { LocalDate.parse(it) } catch (e: Exception) { null } } ?: newDate?.let { LocalDate.parse(it) } ?: LocalDate.now()) }
    var allDay by remember { mutableStateOf(orig?.let { it.str("time").isEmpty() } ?: false) }
    var time by remember { mutableStateOf(orig?.str("time")?.takeIf { it.isNotEmpty() } ?: "09:00") }
    var repeat by remember { mutableStateOf(orig?.str("repeat", "none") ?: "none") }
    var remind by remember { mutableStateOf(orig?.str("remind", "at") ?: "at") }
    var wishOn by remember { mutableStateOf(w0.optBoolean("on")) }
    var cName by remember { mutableStateOf(c0.str("name")) }
    var phone by remember { mutableStateOf(c0.str("phone")) }
    var channel by remember { mutableStateOf(w0.str("channel", "sms")) }
    var message by remember { mutableStateOf(w0.str("message").ifEmpty { DEFMSG[type] ?: "" }) }
    var wishTime by remember { mutableStateOf(w0.str("time", "00:05")) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data ?: return@rememberLauncherForActivityResult
        try {
            ctx.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    cName = c.getString(0) ?: ""; phone = c.getString(1) ?: ""
                    if (title.isBlank() && type in WISHABLE) title = "$cName's $type"
                }
            }
        } catch (e: Exception) { toast(ctx, "Couldn't read that contact") }
    }
    val smsPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) toast(ctx, "Without SMS permission the wish will arrive as a notification for you to send")
        Scheduler.reschedule(ctx)
    }

    fun draft(): JSONObject {
        val o = JSONObject((orig ?: JSONObject().put("id", uid()).put("created", System.currentTimeMillis())).toString())
        o.put("type", type).put("title", title.trim()).put("date", date.k()).put("time", if (allDay) JSONObject.NULL else time)
            .put("repeat", repeat).put("remind", remind)
            .put("contact", if (cName.isNotBlank() || phone.isNotBlank()) JSONObject().put("name", cName.trim()).put("phone", phone.trim()) else JSONObject.NULL)
            .put("wish", JSONObject().put("on", wishOn && type in WISHABLE).put("channel", channel).put("message", message.trim()).put("time", wishTime))
        if (orig != null && orig.optBoolean("noYear") && orig.str("date").take(4) != date.k().take(4)) o.put("noYear", false)
        return o
    }
    fun userSig(o: JSONObject) = listOf("type", "title", "date", "time", "repeat", "remind").joinToString("|") { o.str(it) } + "|" +
        (o.optJSONObject("contact")?.toString() ?: "") + "|" + (o.optJSONObject("wish")?.let { w -> if (w.optBoolean("on")) w.toString() else "off" } ?: "off")

    fun save() {
        val e = draft()
        if (e.str("title").isEmpty() && cName.isNotBlank() && type in WISHABLE) e.put("title", "${cName.trim()}'s $type")
        if (e.str("title").isEmpty()) { toast(ctx, "Give the event a title"); return }
        if (wishOn && type in WISHABLE) {
            if (phone.isBlank()) { toast(ctx, "Choose a contact or type a phone number for the wish"); return }
            if (message.isBlank()) { toast(ctx, "Write the wish message"); return }
        }
        if (orig != null && orig.str("source") == "phone" && userSig(orig) != userSig(e)) e.put("edited", true)
        val list = Repo.events().objs().toMutableList()
        val i = list.indexOfFirst { it.str("id") == e.str("id") }
        if (i >= 0) list[i] = e else list += e
        Repo.st.put("events", JSONArray(list))
        Repo.save()
        if (wishOn && type in WISHABLE && channel == "sms" && !Perms.has(ctx, Manifest.permission.SEND_SMS)) smsPerm.launch(Manifest.permission.SEND_SMS)
        onClose()
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text(if (orig == null) "New event" else "Edit event", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (orig != null) {
                val note = when (orig.str("source")) {
                    "phone" -> "📅 From your phone calendar" + orig.str("phoneCal").let { if (it.isNotEmpty()) " · $it" else "" } +
                        (if (orig.optBoolean("phoneGone")) "\nNo longer in your phone calendar; kept because you customised it."
                        else if (orig.optBoolean("edited")) "\nYou've changed this event, so the phone calendar won't overwrite it."
                        else "\nFollows your phone calendar until you change something here.")
                    "contacts" -> "👥 From contacts" + if (orig.optBoolean("noYear")) " · year unknown" else ""
                    else -> ""
                }
                if (note.isNotEmpty()) Text(note, color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(p.sf2).padding(10.dp))
            }
            Lab("Type")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ETYPES.forEach { (k, t) ->
                    ChipToggle("${t.emoji} ${t.name}", type == k, t.color) {
                        val was = type; type = k
                        if (k in WISHABLE) { repeat = "yearly"; allDay = true; if (message.isBlank() || message == DEFMSG[was]) message = DEFMSG[k] ?: "" }
                    }
                }
            }
            Lab("Title")
            OutlinedTextField(value = title, onValueChange = { title = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(if (type in WISHABLE) "e.g. Mom's birthday" else "e.g. Dentist") })
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Lab("Date")
                    GhostBtn(date.nice() + if (orig?.optBoolean("noYear") == true) " (year unknown)" else "", Modifier.fillMaxWidth()) { pickDate(ctx, date) { date = it } }
                }
                if (!allDay) TimeField("Time", time, Modifier.weight(1f)) { time = it }
            }
            SwitchRow("All day", null, allDay) { allDay = it }
            Lab("Repeat")
            Seg(listOf("none" to "Once", "weekly" to "Weekly", "monthly" to "Monthly", "yearly" to "Yearly"), repeat) { repeat = it }
            Lab("Remind me")
            Seg(listOf("none" to "No", "at" to (if (allDay) "9 AM" else "At time"), "1h" to "1 hr", "1d" to "1 day", "1w" to "1 week"), remind) { remind = it }
            orig?.str("loc")?.takeIf { it.isNotEmpty() }?.let { Text("📍 $it", color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp)) }

            if (type in WISHABLE) {
                SectionLabel("Automatic wish")
                CardBox {
                    Text("Contact", color = p.mu, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    GhostBtn(if (cName.isNotBlank()) "👤 $cName  ·  change" else "👤 Choose from contacts", Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        try { pick.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) } catch (e: Exception) { toast(ctx, "No contacts app found") }
                    }
                    OutlinedTextField(value = phone, onValueChange = { phone = it }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                        placeholder = { Text("or type a phone number") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
                    SwitchRow("Send a wish automatically", if (phone.isBlank()) "Choose a contact first" else "On the day, at the time below", wishOn) {
                        if (it && phone.isBlank()) toast(ctx, "Choose a contact first") else wishOn = it
                    }
                    if (wishOn) {
                        Seg(listOf("sms" to "💬 SMS · automatic", "whatsapp" to "🟢 WhatsApp · 1 tap"), channel) { channel = it }
                        Lab("Message")
                        OutlinedTextField(value = message, onValueChange = { message = it }, minLines = 3, modifier = Modifier.fillMaxWidth())
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("{name}", "{age}", "{nth}").forEach { tok -> Pill("+ $tok") { message = message.trimEnd() + " " + tok } }
                        }
                        TimeField("Send at", wishTime, Modifier.padding(top = 6.dp)) { wishTime = it }
                        val d = draft()
                        val next = Ev(d).next() ?: date
                        Text("${cName.ifBlank { phone }} gets this on ${next.nice()} at $wishTime:\n" + renderWish(message, d, next),
                            color = p.tx, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp).clip(RoundedCornerShape(10.dp)).background(p.acT).padding(10.dp))
                        if (Regex("\\{(age|nth)\\}").containsMatchIn(message) && ageOn(d, next) == 0)
                            Text("Birth year unknown, so {age}/{nth} will be left out. Set the real year in Date to use them.", color = p.warn, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        Text(if (channel == "sms") "Sends by itself. You get a preview at 8 PM the evening before, with a Don't send button."
                            else "WhatsApp can't send by itself: you'll get a notification that opens the chat with the message ready.",
                            color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                        if (orig != null && w0.optBoolean("on")) {
                            val dk = next.k()
                            var skipped by remember(dk) { mutableStateOf(Wishes.status(ctx, orig.str("id"), dk) == "skipped") }
                            SwitchRow("Don't send on ${next.nice()}", "Skips just this year", skipped) { s ->
                                Wishes.setStatus(ctx, orig.str("id"), dk, if (s) "skipped" else ""); skipped = s; Scheduler.reschedule(ctx)
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (orig != null) Text("Delete", color = p.bad, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                    confirm(ctx, if (orig.str("source") == "phone") "Remove this event from the app? It stays in your phone calendar and won't be copied again." else "Delete this event?", "Delete") {
                        if (orig.str("source") == "phone") {
                            val ig = Repo.settings().optJSONArray("phoneIgnored") ?: JSONArray().also { Repo.settings().put("phoneIgnored", it) }
                            ig.put(orig.str("phoneKey"))
                        }
                        Repo.st.put("events", JSONArray(Repo.events().objs().filter { it.str("id") != orig.str("id") }))
                        Repo.save(); onClose()
                    }
                }.padding(8.dp))
                Spacer(Modifier.weight(1f))
                GhostBtn("Cancel") { onClose() }
                PrimaryBtn("Save") { save() }
            }
        }
    }
}
