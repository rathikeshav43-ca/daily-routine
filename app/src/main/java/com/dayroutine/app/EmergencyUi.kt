package com.dayroutine.app

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().let { it.nice() + " " + it.year }
private fun ago(ms: Long): String {
    if (ms <= 0) return "never"
    val m = (System.currentTimeMillis() - ms) / 60000
    return when { m < 2 -> "just now"; m < 60 -> "$m min ago"; m < 1440 -> "${m / 60} h ago"; else -> day(ms) }
}
private fun mb(b: Long) = if (b >= 1024 * 1024) "%.1f MB".format(b / 1048576.0) else "${maxOf(1, b / 1024)} KB"

/** More › Emergency vault. */
@Composable
fun EmergencyScreen(act: MainActivity) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    if (!EmergencyCloud.configured()) {
        Column(Modifier.fillMaxSize().padding(18.dp)) {
            CardBox {
                Text("Not connected in this build", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("This copy of the app was built without the vault's server settings. Install the latest build from the main branch.",
                    color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        return
    }
    // codes live on this screen, so it sits behind the phone's lock like the journal and money
    if (Lock.available(ctx) && !Lock.unlocked.value) {
        LaunchedEffect(Unit) { Lock.prompt(act, "Unlock your emergency vault") }
        Column(Modifier.fillMaxSize().padding(30.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text("🔒", fontSize = 40.sp)
            Text("Emergency vault is locked", color = p.tx, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            PrimaryBtn("Unlock", Modifier.padding(top = 16.dp)) { Lock.prompt(act, "Unlock your emergency vault") }
        }
        return
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { EmergencyCloud.init(ctx) } }
    if (!EmergencyCloud.signedIn.value) SignIn() else VaultHome()
}

@Composable
private fun Busy(text: String) {
    val p = LocalPal.current
    if (text.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(p.acT).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.padding(end = 10.dp).size(18.dp), strokeWidth = 2.dp, color = p.ac)
        Text(text, color = p.tx, fontSize = 13.sp)
    }
}

// ------------------------------------------------------------------ sign in
@Composable
private fun SignIn() {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var pw by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf("") }
    fun go(label: String, f: () -> String?) {
        if (email.isBlank()) { toast(ctx, "Enter your email"); return }
        scope.launch {
            busy = label
            val e = withContext(Dispatchers.IO) { f() ?: run { EmergencyCloud.checkIn(ctx, true); EmergencyCloud.syncContacts(ctx); EmergencyCloud.refreshStatus(ctx); null } }
            busy = ""
            if (e != null) toast(ctx, e)
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 40.dp).imePadding()) {
        Intro()
        CardBox {
            Text("Your vault account", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("It's how the vault knows you're fine (opening the app checks you in) and how you're warned and can decline a request. Use an email you read.",
                color = p.mu, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 4.dp))
            Lab("Email")
            OutlinedTextField(email, { email = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            Lab("Password")
            OutlinedTextField(pw, { pw = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), placeholder = { Text("At least 8 characters") })
            Busy(busy)
            BtnRow(Modifier.padding(top = 14.dp)) {
                PrimaryBtn("Sign in") { go("Signing in…") { EmergencyCloud.signIn(ctx, email, pw) } }
                GhostBtn("Create account") { go("Creating your account…") { EmergencyCloud.createAccount(ctx, email, pw) } }
            }
            Text("Forgot password?", color = p.ac, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp).clickable {
                if (email.isBlank()) toast(ctx, "Enter your email first")
                else scope.launch { toast(ctx, withContext(Dispatchers.IO) { EmergencyCloud.resetPassword(ctx, email) } ?: "Reset link sent to $email") }
            })
        }
    }
}

@Composable
private fun Intro() {
    val p = LocalPal.current
    CardBox {
        Text("🛟  If something happens to you", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("Choose people you trust and leave them a message, important information, your money summary and photos. " +
            "They can open it only if you stop opening this app for the time you choose, or if one of them asks and you don't decline within 7 days.",
            color = p.mu, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
        Text("Everything is encrypted on this phone. The server and Google only ever hold scrambled data; only your contacts' codes open it.",
            color = p.mu, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

// ------------------------------------------------------------------ the vault
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VaultHome() {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    @Suppress("UNUSED_VARIABLE") val v = Emergency.version.intValue
    val st = EmergencyCloud.status.value
    var busy by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var card by remember { mutableStateOf<JSONObject?>(null) }
    val vid = EmergencyCloud.vaultId(ctx) ?: ""

    fun work(label: String, then: () -> Unit = {}, f: () -> String?) {
        scope.launch {
            busy = label
            val e = withContext(Dispatchers.IO) { f() }
            busy = ""
            if (e != null) toast(ctx, e) else then()
        }
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { EmergencyCloud.checkIn(ctx); EmergencyCloud.refreshStatus(ctx) } }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { uris -> upload(uris, { busy = it }, scope, ctx) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> upload(uris, { busy = it }, scope, ctx) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 60.dp).imePadding()) {
        Busy(busy)

        // ---------------- status
        val contacts = Emergency.contacts(ctx)
        st?.pending?.forEach { r ->
            CardBox(Modifier.padding(top = 4.dp)) {
                Text("⚠️  ${r.name.ifEmpty { r.email }} asked to open your vault", color = p.bad, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Asked on ${day(r.at)}. It opens to your contacts on ${day(r.until)} unless you deny it.", color = p.tx, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                PrimaryBtn("Deny this request", Modifier.padding(top = 10.dp)) { work("Denying…") { EmergencyCloud.deny(ctx, r.id) } }
            }
        }
        if (st?.state == "released") {
            CardBox {
                Text("Your vault was released on ${day(st.releasedAt)}", color = p.bad, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text("Your contacts were emailed and can open it. If all is well, lock it again; anything they already downloaded stays with them.",
                    color = p.tx, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
                PrimaryBtn("Lock it again", Modifier.padding(top = 10.dp)) { work("Locking…") { EmergencyCloud.relock(ctx) } }
            }
        }
        CardBox {
            val on = contacts.isNotEmpty()
            Text(if (on) "✅  Vault is on" else "Add a contact to switch the vault on", color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text("Last check-in ${ago(st?.lastSeen ?: 0)} · vault file updated ${ago(Emergency.uploadedAt(ctx))}", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 4.dp))
            Lab("Open to my contacts after this long without opening the app")
            Seg(Emergency.DAY_CHOICES.map { it.toString() to (if (it < 90) "$it days" else "${it / 30} months") }, Emergency.days(ctx).toString()) {
                Emergency.setDays(ctx, it.toInt()); work("Saving…") { EmergencyCloud.checkIn(ctx, true) }
            }
            Text("You get warning emails 14 and 4 days before. Just opening the app resets the clock.", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            if (on) BtnRow(Modifier.padding(top = 10.dp)) {
                GhostBtn("Update vault now") { work("Encrypting and uploading…") { EmergencyCloud.syncContacts(ctx) ?: EmergencyCloud.upload(ctx) } }
            }
        }

        // ---------------- contacts
        SectionLabel("Emergency contacts")
        CardBox {
            if (contacts.isEmpty()) Text("No one yet. Each person gets their own access card: a link and a 12-character code.", color = p.mu, fontSize = 13.sp)
            contacts.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(c.str("name"), 36)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(c.str("name"), color = p.tx, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text(c.str("email") + if (c.str("synced").isEmpty()) " · not uploaded yet" else "", color = p.mu, fontSize = 12.sp)
                    }
                }
                BtnRow(Modifier.padding(bottom = 6.dp)) {
                    GhostBtn("Access card") { card = c }
                    GhostBtn("Email them") { work("Sending…", { toast(ctx, "Sent to ${c.str("email")}") }) { EmergencyCloud.syncContacts(ctx) ?: EmergencyCloud.intro(ctx, c.str("id")) } }
                    GhostBtn("Remove", color = p.bad) {
                        confirm(ctx, "Remove ${c.str("name")}? Their code stops working.", "Remove") {
                            Emergency.removeContact(ctx, c.str("id")); work("Removing…") { EmergencyCloud.syncContacts(ctx) ?: EmergencyCloud.upload(ctx) }
                        }
                    }
                }
            }
            PrimaryBtn("+ Add contact", Modifier.padding(top = 8.dp)) { adding = true }
        }

        // ---------------- texts
        SectionLabel("What they'll read")
        CardBox {
            TextBlock("Just-in-case message", Emergency.message(ctx), "Whatever you'd want them to hear from you.") { Emergency.setText(ctx, "message", it) }
            TextBlock("Important information", Emergency.info(ctx),
                "Where your will and documents are, insurance policies, bank lockers, who to call, how to reach your employer…") { Emergency.setText(ctx, "info", it) }
            Text("Never write passwords, PINs or full card numbers here.", color = p.warn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
        }

        SectionLabel("Also include")
        CardBox {
            SwitchRow("Money summary", "Accounts (last 4 digits only), investments, property, loans and money with friends", Emergency.includeMoney(ctx)) { Emergency.setFlag(ctx, "incMoney", it) }
            SwitchRow("App backup", "A file they can restore into Life Manager: routine, workouts, habits and (if on) money", Emergency.includeBackup(ctx)) { Emergency.setFlag(ctx, "incBackup", it) }
            if (Emergency.includeBackup(ctx)) SwitchRow("Journal entries in the backup", "Off unless you want them read", Emergency.includeJournal(ctx)) { Emergency.setFlag(ctx, "incJournal", it) }
        }

        // ---------------- memories
        SectionLabel("Photos & memories")
        CardBox {
            val mem = Emergency.memories(ctx)
            Text("${mem.size} file${if (mem.size == 1) "" else "s"} · ${mb(Emergency.mediaBytes(ctx))} of 300 MB", color = p.mu, fontSize = 12.5.sp)
            mem.forEach { m ->
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(when (m.str("type").substringBefore('/')) { "image" -> "🖼️"; "video" -> "🎬"; "audio" -> "🎙️"; else -> "📄" }, fontSize = 18.sp)
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(m.str("name"), color = p.tx, fontSize = 14.sp, maxLines = 1)
                        Text(mb(m.optLong("size")), color = p.mu, fontSize = 12.sp)
                    }
                    Text("Remove", color = p.bad, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clickable {
                        work("Removing…") { EmergencyCloud.removeMemory(ctx, m.str("id")) }
                    }.padding(8.dp))
                }
            }
            BtnRow(Modifier.padding(top = 8.dp)) {
                PrimaryBtn("+ Photos & videos") { pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
                GhostBtn("+ Other files") { pickFiles.launch(arrayOf("*/*")) }
            }
        }

        // ---------------- account
        SectionLabel("Account")
        CardBox {
            Text("Signed in as ${EmergencyCloud.user(ctx)?.email.orEmpty()}", color = p.tx, fontSize = 14.sp)
            BtnRow(Modifier.padding(top = 10.dp)) {
                GhostBtn("Send me a test email") { work("Sending…", { toast(ctx, "Sent. Check your inbox (and spam).") }) { EmergencyCloud.testEmail(ctx) } }
                GhostBtn("Sign out", color = p.bad) { confirm(ctx, "Sign out? The vault keeps running, but you won't be checked in until you sign in again.", "Sign out") { EmergencyCloud.signOut(ctx) } }
            }
        }
        Intro()
    }

    if (adding) AddContactSheet(onClose = { adding = false }) { c ->
        Emergency.putContact(ctx, c); adding = false
        work("Sealing a key for ${c.str("name")}…", { card = Emergency.contact(ctx, c.str("id")) }) { EmergencyCloud.syncContacts(ctx) ?: EmergencyCloud.upload(ctx) }
    }
    card?.let { c -> AccessCard(c, vid) { card = null } }
}

@Composable
private fun TextBlock(label: String, value: String, hint: String, onChange: (String) -> Unit) {
    var t by remember { mutableStateOf(value) }
    Lab(label)
    OutlinedTextField(t, { t = it; onChange(it) }, modifier = Modifier.fillMaxWidth(), minLines = 4, placeholder = { Text(hint) })
}

private fun upload(uris: List<Uri>, show: (String) -> Unit, scope: kotlinx.coroutines.CoroutineScope, ctx: android.content.Context) {
    if (uris.isEmpty()) return
    scope.launch {
        var err: String? = null
        uris.forEachIndexed { i, u ->
            show("Encrypting and uploading ${i + 1} of ${uris.size}…")
            err = withContext(Dispatchers.IO) { EmergencyCloud.addMemory(ctx, u) } ?: err
        }
        show("Updating the vault…")
        withContext(Dispatchers.IO) { EmergencyCloud.upload(ctx) }
        show("")
        toast(ctx, err ?: "Added ${uris.size} file${if (uris.size == 1) "" else "s"}")
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddContactSheet(onClose: () -> Unit, onSave: (JSONObject) -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = p.sf) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 30.dp).imePadding()) {
            Text("Add emergency contact", color = p.tx, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            Text("Someone you trust completely. They'll get their own access card; give it to them in person or keep it in a sealed envelope.",
                color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Lab("Name"); OutlinedTextField(name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Lab("Email (where the vault will write to them)")
            OutlinedTextField(email, { email = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            Lab("Phone (optional)")
            OutlinedTextField(phone, { phone = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            Row(Modifier.fillMaxWidth().padding(top = 18.dp)) {
                Spacer(Modifier.weight(1f))
                PrimaryBtn("Save") {
                    val e = email.trim().lowercase()
                    when {
                        name.isBlank() -> toast(ctx, "Add their name")
                        !Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(e) -> toast(ctx, "That email doesn't look right")
                        Emergency.contacts(ctx).any { it.str("email") == e } -> toast(ctx, "That email is already a contact")
                        else -> onSave(Emergency.newContact(name, e, phone))
                    }
                }
            }
        }
    }
}

@Composable
private fun AccessCard(c: JSONObject, vid: String, onClose: () -> Unit) {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val text = Emergency.cardText(Mods.name, EmergencyCloud.link(vid), c)
    AlertDialog(onDismissRequest = onClose, containerColor = p.sf,
        title = { Text("Access card · ${c.str("name")}", color = p.tx) },
        text = {
            Column {
                Text("Code", color = p.mu, fontSize = 12.sp)
                SelectionContainer { Text(VCrypto.pretty(c.str("code")), color = p.tx, fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace) }
                Text("Link", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                SelectionContainer { Text(EmergencyCloud.link(vid), color = p.tx, fontSize = 13.sp) }
                Text("Best handed over in person or printed and sealed. Anyone with this card and ${c.str("name")}'s email could ask to open the vault early; you'd be told and could deny it.",
                    color = p.mu, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 12.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = {
                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    .putExtra(Intent.EXTRA_SUBJECT, "Emergency vault access card"), "Share the card"))
            }) { Text("Share or print", color = p.ac) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Done", color = p.tx) } })
}
