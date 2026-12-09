package com.dayroutine.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.ContactsContract
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import org.json.JSONObject
import java.time.LocalDate

// ---------------------------------------------------------------- activity
class MainActivity : FragmentActivity() {
    var activeWeb: WebView? = null
    var fileCallback: ValueCallback<Array<Uri>>? = null
    val launch = mutableStateOf<String?>(null)
    val share = mutableStateOf<Share?>(null)
    lateinit var fileLauncher: ActivityResultLauncher<String>
    private var stoppedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fileLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            fileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
            fileCallback = null
        }
        enableEdgeToEdge()
        Notifier.channels(this)
        Repo.load(this)
        W.load(this)
        M.load(this)
        H.load(this)
        Mods.migrate(this)
        handleIntent(intent)
        if (Mods.setupDone() && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            && !Store.p(this).contains("notifAskedNative")) {
            Store.p(this).edit().putBoolean("notifAskedNative", true).apply()
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        setContent { AppRoot(this) }
        Scheduler.reschedule(this)
        Vault.backupAsync(this) // creates Documents/Life Manager on first run
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i != null && (i.action == Intent.ACTION_SEND || i.action == Intent.ACTION_SEND_MULTIPLE)) {
            val text = listOfNotNull(i.getStringExtra(Intent.EXTRA_SUBJECT), i.getStringExtra(Intent.EXTRA_TEXT)).filter { it.isNotBlank() }.distinct().joinToString("\n\n")
            val uris = if (i.action == Intent.ACTION_SEND) listOfNotNull(streamOf(i)) else streamsOf(i)
            if (text.isNotBlank() || uris.isNotEmpty()) { share.value = Share(text, uris); launch.value = "share|||" + System.nanoTime() }
            i.action = null // so a screen rotation doesn't import it twice
            return
        }
        val open = i?.getStringExtra("open") ?: return
        launch.value = open + "|" + (i.getStringExtra("date") ?: "") + "|" + (i.getStringExtra("id") ?: "") + "|" + System.nanoTime()
        i.removeExtra("open")
    }

    @Suppress("DEPRECATION")
    private fun streamOf(i: Intent): Uri? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)
    @Suppress("DEPRECATION")
    private fun streamsOf(i: Intent): List<Uri> = (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)) ?: emptyList()

    override fun onStart() {
        super.onStart()
        if (stoppedAt > 0 && SystemClock.elapsedRealtime() - stoppedAt > 120_000) Lock.unlocked.value = false
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
        Vault.backupAsync(this) // mirror any changes into the data folder
    }

    override fun onResume() {
        super.onResume()
        Repo.refresh()
        CalSync.syncAsync(this) // copies new/changed phone-calendar events (at most every 15 min)
        EmergencyCloud.onAppOpen(this) // emergency vault: "I'm alive" check-in, keep its file current, look for requests
        activeWeb?.evaluateJavascript("window.onNativeResume&&onNativeResume()", null)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Repo.version.intValue++
        if (requestCode == 9) Vault.backupAsync(this, true)
        activeWeb?.evaluateJavascript("window.onNativeResume&&onNativeResume()", null)
    }

    @Deprecated("Contact picker for the Calendar screen")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != 77 || resultCode != RESULT_OK || uri == null) return
        val proj = arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
            ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
        try {
            contentResolver.query(uri, proj, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val o = JSONObject().put("name", c.getString(0) ?: "").put("phone", c.getString(1) ?: "")
                        .put("contactId", c.getLong(2).toString())
                    activeWeb?.evaluateJavascript("window.onContactPicked&&onContactPicked(" + JSONObject.quote(o.toString()) + ")", null)
                }
            }
        } catch (e: Exception) { }
    }
}

/** Text, links, photos or videos shared into the app from another app; they become a journal entry. */
data class Share(val text: String, val uris: List<Uri>)

// ---------------------------------------------------------------- navigation state
enum class Tab(val label: String) { TODAY("Today"), WORKOUT("Workout"), JOURNAL("Journal"), CALENDAR("Calendar"), MONEY("Money"), MORE("More") }

class Nav {
    var tab by mutableStateOf(Tab.TODAY)
    var more by mutableStateOf<String?>(null)
    var day by mutableStateOf(LocalDate.now())
    var logReq by mutableStateOf<Pair<LocalDate, String>?>(null)
    var journalDate by mutableStateOf<LocalDate?>(null)   // request: start a new entry for this date
    var journalEntry by mutableStateOf<String?>(null)     // entry open in the editor
    var journalMood by mutableStateOf<Int?>(null)         // mood picked on the journal widget
    var workoutLog by mutableStateOf<String?>(null)       // "Log set" from the workout widget ("" = pick exercise)
}

/** A tab is shown only if its feature is switched on. */
fun tabOn(t: Tab) = when (t) {
    Tab.TODAY -> Mods.on("routine"); Tab.WORKOUT -> Mods.on("workout"); Tab.JOURNAL -> Mods.on("journal")
    Tab.CALENDAR -> Mods.on("calendar"); Tab.MONEY -> Mods.on("finance"); Tab.MORE -> true
}

private fun handleLaunch(s: String, nav: Nav) {
    val parts = s.split("|")
    val date = parts.getOrNull(1).orEmpty()
    val id = parts.getOrNull(2).orEmpty()
    when (parts[0]) {
        "log" -> if (date.isNotEmpty() && id.isNotEmpty()) {
            val d = LocalDate.parse(date)
            nav.tab = Tab.TODAY; nav.day = d; nav.logReq = d to id
        }
        "review" -> { nav.tab = Tab.JOURNAL; nav.journalEntry = null; nav.journalDate = LocalDate.now() }
        "jnew" -> {
            nav.tab = Tab.JOURNAL; nav.journalEntry = null
            nav.journalMood = id.removePrefix("mood:").toIntOrNull()?.takeIf { id.startsWith("mood:") }
            nav.journalDate = try { LocalDate.parse(date) } catch (e: Exception) { LocalDate.now() }
        }
        "today" -> nav.tab = Tab.TODAY
        "journal" -> { nav.tab = Tab.JOURNAL; nav.journalEntry = null }
        "workout" -> nav.tab = Tab.WORKOUT
        "wlog" -> { nav.tab = Tab.WORKOUT; nav.workoutLog = id }
        "more" -> { nav.tab = Tab.MORE; nav.more = "profile" }
        "mreview" -> { nav.tab = Tab.MORE; nav.more = "review" }
        "share" -> { nav.tab = Tab.JOURNAL; nav.journalEntry = null }
        "tomorrow" -> { nav.tab = Tab.TODAY; nav.day = LocalDate.now().plusDays(1) }
    }
}

@Composable
fun AppRoot(act: MainActivity) {
    val v = Repo.version.intValue
    val nav = remember { Nav() }
    val mode = remember(v) { Repo.settings().str("theme", "system") }
    val dark = when (mode) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
    val view = LocalView.current
    SideEffect {
        WindowCompat.getInsetsController(act.window, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }
    val launch = act.launch.value
    LaunchedEffect(launch) { if (launch != null) { handleLaunch(launch, nav); act.launch.value = null } }
    val tabs = Tab.values().filter { tabOn(it) }
    val cur = if (nav.tab in tabs) nav.tab else tabs.first()
    BackHandler(enabled = cur != tabs.first()) { nav.tab = tabs.first() }

    AppTheme(dark) {
        val p = LocalPal.current
        if (!Mods.setupDone()) { SetupFlow { nav.tab = Tab.values().first { tabOn(it) }; nav.more = null }; return@AppTheme }
        Scaffold(containerColor = p.bg, bottomBar = { BottomBar(nav, tabs, cur) }) { pad ->
            // content is capped at a comfortable reading width on tablets and foldables
            Box(Modifier.padding(pad).fillMaxSize().background(p.bg), contentAlignment = Alignment.TopCenter) { Box(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                when (cur) {
                    Tab.TODAY -> TodayScreen(act, nav)
                    Tab.WORKOUT -> WorkoutScreen(act, nav)
                    Tab.JOURNAL -> JournalScreen(act, nav)
                    Tab.CALENDAR -> CalendarScreen(act, nav)
                    Tab.MONEY -> MoneyScreen(act, nav)
                    Tab.MORE -> MoreScreen(act, nav, dark)
                }
            } }
        }
    }
}

@Composable
private fun BottomBar(nav: Nav, tabs: List<Tab>, cur: Tab) {
    val p = LocalPal.current
    val navLabel = capSp(11f) // big system fonts: tab names grow a little, not so much they clip ("Workou")
    NavigationBar(containerColor = p.sf, tonalElevation = 0.dp) {
        tabs.forEach { t ->
            val icon: ImageVector = when (t) {
                Tab.TODAY -> Ico.today; Tab.WORKOUT -> Ico.workout; Tab.JOURNAL -> Ico.journal
                Tab.CALENDAR -> Ico.calendar; Tab.MONEY -> Ico.money; Tab.MORE -> Ico.more
            }
            NavigationBarItem(
                modifier = Modifier.testTag("tab_" + t.label),
                selected = cur == t,
                onClick = {
                    if (t == Tab.MORE && cur == Tab.MORE) nav.more = null
                    if (t == Tab.JOURNAL && cur == Tab.JOURNAL) { nav.journalDate = null; nav.journalEntry = null }
                    nav.tab = t
                },
                icon = { Icon(icon, contentDescription = t.label) },
                label = { Text(t.label, fontSize = navLabel, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false) },
                alwaysShowLabel = tabs.size <= 5, // six tabs: only the selected one shows its name, so nothing gets squashed
                colors = NavigationBarItemDefaults.colors(selectedIconColor = p.ac, selectedTextColor = p.ac, indicatorColor = p.acT,
                    unselectedIconColor = p.mu, unselectedTextColor = p.mu),
            )
        }
    }
}

// ---------------------------------------------------------------- screens still drawn as web pages (until Releases 6–7)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun WebSection(act: MainActivity, url: String, dark: Boolean, onExit: () -> Unit) {
    var web by remember { mutableStateOf<WebView?>(null) }
    AndroidView(modifier = Modifier.fillMaxSize(), factory = { c ->
        WebView(c).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            setBackgroundColor(if (dark) 0xFF0C0E13.toInt() else 0xFFF5F6FA.toInt())
            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val u = request.url
                    if (u.scheme == "http" || u.scheme == "https") {
                        try { act.startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (e: Exception) { }
                        return true
                    }
                    return false
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onShowFileChooser(w: WebView, cb: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
                    act.fileCallback?.onReceiveValue(null)
                    act.fileCallback = cb
                    act.fileLauncher.launch("*/*")
                    return true
                }
                override fun onJsConfirm(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                    android.app.AlertDialog.Builder(act).setMessage(message)
                        .setPositiveButton("OK") { _, _ -> result.confirm() }
                        .setNegativeButton("Cancel") { _, _ -> result.cancel() }
                        .setOnCancelListener { result.cancel() }.show()
                    return true
                }
                override fun onJsAlert(view: WebView, url: String?, message: String?, result: JsResult): Boolean {
                    android.app.AlertDialog.Builder(act).setMessage(message)
                        .setPositiveButton("OK") { _, _ -> result.confirm() }
                        .setOnCancelListener { result.confirm() }.show()
                    return true
                }
            }
            addJavascriptInterface(WebBridge(act, this), "Android")
            loadUrl(url)
            web = this
            act.activeWeb = this
        }
    })
    DisposableEffect(Unit) {
        onDispose {
            val w = web
            if (act.activeWeb === w) act.activeWeb = null
            w?.destroy()
            Repo.refresh() // pick up anything the web screen saved, so native edits never overwrite it
        }
    }
    BackHandler {
        val w = web
        if (w == null) onExit()
        else w.evaluateJavascript("window.handleBack?handleBack():false") { r -> if (r != "true") onExit() }
    }
}

@Composable
private fun MoreScreen(act: MainActivity, nav: Nav, dark: Boolean) {
    val p = LocalPal.current
    val sub = nav.more
    if (sub != null) {
        Column(Modifier.fillMaxSize()) {
            TopBar(when (sub) { "rep" -> "Insights"; "sched" -> "Plan"; "data" -> "Data folder"; "profile" -> "Profile & features"; "review" -> "Review"; "habits" -> "Habits"; "vault" -> "Emergency vault"; else -> "Settings" }, onBack = { nav.more = null })
            if (sub == "data") { BackHandler { nav.more = null }; DataFolderScreen() }
            else if (sub == "vault") { BackHandler { nav.more = null }; EmergencyScreen(act) }
            else if (sub == "profile") { BackHandler { nav.more = null }; ProfileFeatures { nav.more = null } }
            else if (sub == "review") { BackHandler { nav.more = null }; ReviewScreen(nav) }
            else if (sub == "habits") { BackHandler { nav.more = null }; HabitsScreen() }
            else key(sub, dark) {
                WebSection(act, "file:///android_asset/index.html?embed=$sub", dark) { nav.more = null }
            }
        }
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) {
            Text("More", color = p.tx, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 4.dp, top = 18.dp, bottom = 6.dp))
            CardBox(pad = 4) {
                Row(Modifier.fillMaxWidth().clickable { nav.more = "profile" }.padding(horizontal = 10.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(Mods.name.ifBlank { "?" }, 40)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Mods.name.ifBlank { "Your profile" }, color = p.tx, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text("Features: " + FEATURES.filter { Mods.on(it.key) }.joinToString(" · ") { it.emoji + " " + it.name.substringBefore(" &") }, color = p.mu, fontSize = 12.5.sp)
                    }
                    Icon(Ico.chev, null, tint = p.mu)
                }
            }
            Spacer(Modifier.height(10.dp))
            CardBox(pad = 4) {
                MoreRow("📋", "Review", "Your month or year across routine, habits, fitness, journal and money") { nav.more = "review" }
                if (Mods.on("routine")) {
                    MoreRow("✅", "Habits", "Daily habits that aren't time blocks: streaks and consistency") { nav.more = "habits" }
                    MoreRow("📊", "Insights", "Done vs planned: daily, weekly and monthly reports") { nav.more = "rep" }
                    MoreRow("🗓️", "Plan", "Weekday & weekend templates, custom schedules") { nav.more = "sched" }
                }
                MoreRow("🧩", "Profile & features", "Add or remove Routine, Calendar, Workout, Journal") { nav.more = "profile" }
                MoreRow("📁", "Data folder", "Automatic backup to Documents/Life Manager, restore") { nav.more = "data" }
                MoreRow("🛟", "Emergency vault", "Trusted contacts, a just-in-case message and memories if something happens to you") { nav.more = "vault" }
                MoreRow("⚙️", "Settings", "Alarm reliability, alerts, theme") { nav.more = "settings" }
            }
            Text("Life Manager 12.0", color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(14.dp))
        }
    }
}

@Composable
private fun MoreRow(emoji: String, title: String, sub: String, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, fontSize = 22.sp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = p.tx, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            Text(sub, color = p.mu, fontSize = 12.5.sp)
        }
        Icon(Ico.chev, null, tint = p.mu)
    }
}
