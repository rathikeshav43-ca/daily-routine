package com.dayroutine.app

import android.Manifest
import androidx.compose.ui.platform.LocalFocusManager
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

data class Feature(val key: String, val emoji: String, val name: String, val desc: String, val color: Color)

val FEATURES = listOf(
    Feature("routine", "⏰", "Routine & alarms", "Weekday & weekend schedules, alarms, reminders, done-vs-planned tracking and reports", Color(0xFF4F6BFF)),
    Feature("calendar", "🎂", "Calendar & wishes", "Your phone calendar, birthdays, anniversaries and automatic SMS/WhatsApp wishes", Color(0xFFEC4899)),
    Feature("workout", "💪", "Workout & diet", "Training plan, exercise guide with muscle maps, meal plan, food diary and progress", Color(0xFF22C55E)),
    Feature("journal", "📔", "Journal", "Entries with photos, voice, drawings, mood, tags, On This Day and reminders", Color(0xFFF59E0B)),
    Feature("finance", "💰", "Money", "Income & expenses (cash and bank), budgets, loans, assets, investments, money lent to friends & family", Color(0xFF16A34A)),
)

/** Which parts of the app are switched on, and the user's profile. Stored with the routine data so it's backed up. */
object Mods {
    private fun modules(): JSONObject = Repo.settings().optJSONObject("modules") ?: JSONObject().also { Repo.settings().put("modules", it) }
    fun on(k: String): Boolean = Scheduler.mod(Repo.st, k)
    fun count() = FEATURES.count { on(it.key) }
    fun set(k: String, v: Boolean) {
        modules().put(k, v)
        Repo.save()
        if (k == "journal") JournalReminders.schedule(Repo.app)
    }
    fun setupDone() = Repo.settings().optBoolean("setupDone", false)
    var name: String
        get() = Repo.settings().optJSONObject("profile")?.str("name").orEmpty()
        set(v) { (Repo.settings().optJSONObject("profile") ?: JSONObject().also { Repo.settings().put("profile", it) }).put("name", v.trim()); Repo.save(false) }

    /** Someone upgrading from 8.0 or earlier is already using the app: keep everything on and skip setup. */
    fun migrate(c: Context) {
        val s = Repo.settings()
        if (s.has("setupDone")) return
        val used = Store.log(c).length() > 0 || Repo.events().length() > 0 || s.optBoolean("onboarded") ||
            (try { Journal.all().isNotEmpty() } catch (e: Exception) { false }) || (try { W.profiles().isNotEmpty() } catch (e: Exception) { false })
        if (!used) return
        s.put("setupDone", true)
        if (!s.has("profile")) s.put("profile", JSONObject().put("name", try { W.active()?.str("name").orEmpty() } catch (e: Exception) { "" }))
        Repo.save(false)
    }

    fun finishSetup(name: String, picked: Set<String>) {
        val s = Repo.settings()
        s.put("profile", JSONObject().put("name", name.trim()))
        val m = JSONObject(); FEATURES.forEach { m.put(it.key, it.key in picked) }
        s.put("modules", m).put("setupDone", true).put("onboarded", true)
        Repo.save()
        // journal without the routine's nightly review still gets a gentle nudge
        if ("journal" in picked && "routine" !in picked && Journal.reminders().isEmpty())
            Journal.saveReminders(listOf(JRem("r${System.currentTimeMillis()}", "21:30", (1..7).toList(), "A few lines about today?", true)))
        JournalReminders.schedule(Repo.app)
    }
}

// ================================================================ first run
@Composable
fun SetupFlow(onDone: () -> Unit) {
    val focus = LocalFocusManager.current
    val p = LocalPal.current
    val ctx = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    var name by rememberSaveable { mutableStateOf("") }
    val picked = remember { mutableStateMapOf<String, Boolean>().apply { FEATURES.forEach { put(it.key, true) } } }
    var permTick by remember { mutableIntStateOf(0) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++ }

    Column(Modifier.fillMaxSize().background(p.bg).statusBarsPadding().imePadding()) {
        // progress dots
        Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.Center) {
            repeat(3) { i -> Box(Modifier.padding(horizontal = 4.dp).size(width = if (i == step) 22.dp else 8.dp, height = 8.dp).clip(CircleShape).background(if (i <= step) p.ac else p.line)) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 18.dp)) {
            when (step) {
                0 -> {
                    Text("👋", fontSize = 46.sp, modifier = Modifier.padding(top = 30.dp))
                    Text("Welcome to Life Manager", color = p.tx, fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                    Text("Your routine, calendar, workouts, journal and money in one place. You'll pick only the parts you want, so it stays simple and fast.",
                        color = p.mu, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                    Lab("What should we call you?")
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Your first name") })
                    Text("Used for greetings and your workout profile. Everything stays on this phone.", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
                }
                1 -> {
                    Text("What do you want to use?", color = p.tx, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                    Text("Pick one or more. You can add or remove any of these later in More › Profile & features, and nothing you've saved is lost.",
                        color = p.mu, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
                    FEATURES.forEach { f -> FeatureCard(f, picked[f.key] == true) { picked[f.key] = !(picked[f.key] ?: false) } }
                }
                else -> {
                    val chosen = FEATURES.filter { picked[it.key] == true }
                    Text("Almost ready${if (name.isNotBlank()) ", ${name.trim()}" else ""}", color = p.tx, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                    Text("A few permissions make your picks work. You can skip any of them and allow it later.", color = p.mu, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp, bottom = 10.dp))
                    val t = permTick
                    if (Build.VERSION.SDK_INT >= 33) PermRow("🔔", "Notifications", "Reminders, alarms and wishes need these", Perms.has(ctx, Manifest.permission.POST_NOTIFICATIONS)) {
                        ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    if (picked["calendar"] == true) PermRow("📅", "Calendar", "Copies your phone's events and birthdays into the app", Perms.has(ctx, Manifest.permission.READ_CALENDAR)) {
                        ask.launch(Manifest.permission.READ_CALENDAR)
                    }
                    SectionLabel("Your app")
                    chosen.forEach { f ->
                        Text("${f.emoji}  ${f.name}" + when (f.key) {
                            "routine" -> " · starts with weekday & weekend templates you can edit in Plan"
                            "workout" -> " · asks your body stats the first time you open it"
                            "journal" -> if (picked["routine"] != true) " · reminds you to write at 9:30 PM (change it in ⚙️)" else " · nudged by the 10:30 PM daily review"
                            "finance" -> " · add your accounts, then log spending or import a bank statement"
                            else -> " · birthdays arrive with wishes off until you pick a contact"
                        }, color = p.tx, fontSize = 14.sp, modifier = Modifier.padding(vertical = 5.dp))
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) GhostBtn("Back") { step-- }
            Spacer(Modifier.weight(1f))
            PrimaryBtn(when (step) { 0 -> "Next"; 1 -> "Next"; else -> "Start using the app" }) {
                focus.clearFocus() // the name keyboard otherwise stays up and hides the feature list
                when (step) {
                    0 -> step = 1
                    1 -> if (picked.values.none { it }) toast(ctx, "Pick at least one") else step = 2
                    else -> { Mods.finishSetup(name, picked.filterValues { it }.keys); onDone() }
                }
            }
        }
    }
}

@Composable
private fun FeatureCard(f: Feature, on: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(18.dp)).background(if (on) f.color.copy(alpha = 0.12f) else p.sf)
        .border(if (on) 2.dp else 1.dp, if (on) f.color else p.line, RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(f.color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) { Text(f.emoji, fontSize = 24.sp) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(f.desc, color = p.mu, fontSize = 12.5.sp)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(26.dp).clip(CircleShape).background(if (on) f.color else Color.Transparent).border(2.dp, if (on) f.color else p.line, CircleShape),
            contentAlignment = Alignment.Center) { if (on) Text("✓", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun PermRow(emoji: String, title: String, sub: String, granted: Boolean, onAllow: () -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(14.dp)).background(p.sf).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 22.sp); Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) { Text(title, color = p.tx, fontWeight = FontWeight.SemiBold); Text(sub, color = p.mu, fontSize = 12.5.sp) }
        if (granted) Text("✓ Allowed", color = p.ok, fontSize = 13.sp, fontWeight = FontWeight.Bold) else GhostBtn("Allow") { onAllow() }
    }
}

// ================================================================ More › Profile & features
@Composable
fun ProfileFeatures(onReplay: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val v = Repo.version.intValue
    var name by remember(v) { mutableStateOf(Mods.name) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 30.dp)) {
        SectionLabel("Profile")
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(name.ifBlank { "?" }, 44)
                Spacer(Modifier.width(12.dp))
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, modifier = Modifier.weight(1f), placeholder = { Text("Your name") })
            }
            if (name.trim() != Mods.name) PrimaryBtn("Save name", Modifier.padding(top = 10.dp)) { Mods.name = name; toast(ctx, "Saved") }
        }
        SectionLabel("Features")
        Text("Turn off what you don't use: its tab, alerts and reminders go away, and its data is kept for when you turn it back on.",
            color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp))
        FEATURES.forEach { f ->
            val on = Mods.on(f.key)
            FeatureCard(f, on) {
                if (on && Mods.count() <= 1) toast(ctx, "Keep at least one feature on")
                else { Mods.set(f.key, !on); toast(ctx, if (on) "${f.name} turned off · your data is kept" else "${f.name} turned on") }
            }
        }
        Text("Run the setup again", color = p.ac, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
            Repo.settings().put("setupDone", false); Repo.save(false); onReplay()
        }.padding(14.dp))
    }
}
