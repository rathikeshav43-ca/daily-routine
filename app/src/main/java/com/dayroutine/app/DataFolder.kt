package com.dayroutine.app

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.documentfile.provider.DocumentFile
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Mirrors everything the app knows into a folder you can see on the phone:
 * Documents/Life Manager/ (or a folder you pick). The live data stays in private
 * app storage; this folder is a readable, restorable copy that survives uninstalling.
 */
object Vault {
    const val FOLDER = "Life Manager"
    const val BACKUP = "Life Manager backup.json"
    // names used before the app was renamed: still recognised for restore and for a folder you picked
    private const val OLD_FOLDER = "Daily Routine"
    private const val OLD_BACKUP = "Daily Routine backup.json"
    private fun isRoot(d: DocumentFile) = d.name == FOLDER || d.name == OLD_FOLDER || d.findFile(BACKUP) != null || d.findFile(OLD_BACKUP) != null
    private const val PHOTOS = "Journal media"
    private const val OLD_PHOTOS = "Journal photos"
    private const val SNAPS = "Snapshots"
    private const val KEEP_SNAPS = 14
    private val main = Handler(Looper.getMainLooper())
    val tick = mutableIntStateOf(0)

    private fun prefs(c: Context) = c.getSharedPreferences("vault", Context.MODE_PRIVATE)
    fun includeJournal(c: Context) = prefs(c).getBoolean("journal", true)
    fun includeMoney(c: Context) = prefs(c).getBoolean("money", true)
    fun setIncludeMoney(c: Context, on: Boolean) { prefs(c).edit().putBoolean("money", on).remove("hash").apply(); backupAsync(c) }
    fun setIncludeJournal(c: Context, on: Boolean) { prefs(c).edit().putBoolean("journal", on).remove("hash").apply(); backupAsync(c) }
    fun tree(c: Context): Uri? = prefs(c).getString("tree", null)?.let { Uri.parse(it) }?.takeIf { u ->
        c.contentResolver.persistedUriPermissions.any { it.uri == u && it.isWritePermission }
    }
    fun lastAt(c: Context) = prefs(c).getLong("at", 0L)
    fun lastError(c: Context) = prefs(c).getString("err", "") ?: ""
    fun photoPlace(c: Context) = prefs(c).getString("photoLoc", "") ?: ""

    fun location(c: Context): String = tree(c)?.let { u -> (DocumentFile.fromTreeUri(c, u)?.name ?: "chosen folder").let { n -> if (n == FOLDER) n else "$n/$FOLDER" } }
        ?: "Documents/$FOLDER"

    fun legacyNeedsPermission(c: Context) = Build.VERSION.SDK_INT < 29 && tree(c) == null &&
        c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

    // ------------------------------------------------------------ what goes in the backup
    fun snapshot(c: Context): JSONObject {
        val state = try { JSONObject(Store.state(c) ?: "{}") } catch (e: Exception) { JSONObject() }
        val journal = try { Journal.exportJson(c) } catch (e: Exception) { JSONObject() }
        return JSONObject().put("app", "life-manager").put("version", 7)
            .put("routine", JSONObject().put("state", state).put("log", Store.log(c)))
            .put("journal", if (includeJournal(c)) journal else JSONObject.NULL)
            .put("workout", W.docs)
            .put("money", if (includeMoney(c)) M.d else JSONObject.NULL)
            .put("habits", H.d)
            .put("emergency", Emergency.exportLocal(c) ?: JSONObject.NULL)
    }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    fun backupAsync(c: Context, force: Boolean = false, done: ((String) -> Unit)? = null) {
        val app = c.applicationContext
        Thread { val r = backup(app, force); main.post { tick.intValue++; done?.invoke(r) } }.start()
    }

    @Synchronized
    fun backup(c: Context, force: Boolean = false): String {
        if (legacyNeedsPermission(c)) return "Allow storage access to create the folder"
        return try {
            val sink = sink(c)
            val body = snapshot(c)
            val hash = sha(body.toString())
            var wrote = false
            if (force || hash != prefs(c).getString("hash", null)) {
                val text = JSONObject(body.toString()).put("exportedAt", Instant.now().toString()).toString(1)
                sink.write("", BACKUP, "application/json", text.toByteArray())
                sink.write(SNAPS, "backup-${LocalDate.now()}.json", "application/json", text.toByteArray())
                if (W.profiles().isNotEmpty()) sink.write("", "Workout (Rep Ledger format).json", "application/json", W.exportJson().toByteArray())
                if (!prefs(c).getBoolean("readme-lm", false) || force) { sink.write("", "README.txt", "text/plain", README.toByteArray()); prefs(c).edit().putBoolean("readme-lm", true).apply() }
                sink.prune(SNAPS, KEEP_SNAPS)
                prefs(c).edit().putString("hash", hash).apply()
                wrote = true
            }
            val photos = if (includeJournal(c)) copyPhotos(c, sink) else 0
            prefs(c).edit().putLong("at", System.currentTimeMillis()).putString("err", "").apply()
            when {
                photos > 0 -> "Backed up, plus $photos new photo${if (photos == 1) "" else "s"}"
                wrote -> "Backed up to ${location(c)}"
                else -> "Already up to date"
            }
        } catch (e: Exception) {
            prefs(c).edit().putString("err", e.message ?: e.javaClass.simpleName).apply()
            "Backup failed: ${e.message}"
        }
    }

    private fun copyPhotos(c: Context, sink: Sink): Int {
        val p = prefs(c)
        val key = "photos:" + sink.id
        val done = p.getStringSet(key, emptySet())!!.toMutableSet()
        val files = File(c.filesDir, "journal").listFiles()?.filter { it.isFile && it.name !in done } ?: return 0
        var n = 0
        for (f in files) {
            val place = sink.writePhoto(PHOTOS, f.name, Journal.mimeOf(f.name), f)
            if (place != null) { done += f.name; n++; p.edit().putString("photoLoc", place).apply() }
        }
        p.edit().putStringSet(key, done).apply()
        return n
    }

    // ------------------------------------------------------------ where files go
    interface Sink {
        val id: String
        fun write(sub: String, name: String, mime: String, bytes: ByteArray)
        /** Returns a human description of where the photo went, or null on failure. */
        fun writePhoto(sub: String, name: String, mime: String, src: File): String?
        fun prune(sub: String, keep: Int)
    }

    private fun sink(c: Context): Sink {
        tree(c)?.let { u -> DocumentFile.fromTreeUri(c, u)?.let { return TreeSink(c, it, u.toString()) } }
        return if (Build.VERSION.SDK_INT >= 29) MediaSink(c) else LegacySink()
    }

    /** A folder you picked (works on every Android version and after reinstalling). */
    private class TreeSink(val c: Context, picked: DocumentFile, override val id: String) : Sink {
        val root: DocumentFile = if (isRoot(picked)) picked
            else picked.findFile(FOLDER)?.takeIf { it.isDirectory } ?: picked.createDirectory(FOLDER) ?: throw IllegalStateException("Can't create folder")
        fun dir(sub: String): DocumentFile = if (sub.isEmpty()) root else root.findFile(sub)?.takeIf { it.isDirectory } ?: root.createDirectory(sub)
            ?: throw IllegalStateException("Can't create $sub")
        fun out(sub: String, name: String, mime: String, fill: (java.io.OutputStream) -> Unit) {
            val d = dir(sub)
            val f = d.findFile(name) ?: d.createFile(mime, name) ?: throw IllegalStateException("Can't create $name")
            c.contentResolver.openOutputStream(f.uri, "wt")?.use(fill) ?: throw IllegalStateException("Can't write $name")
        }
        override fun write(sub: String, name: String, mime: String, bytes: ByteArray) = out(sub, name, mime) { it.write(bytes) }
        override fun writePhoto(sub: String, name: String, mime: String, src: File): String? =
            try { out(sub, name, mime) { o -> src.inputStream().use { it.copyTo(o) } }; "${root.name}/$sub" } catch (e: Exception) { null }
        override fun prune(sub: String, keep: Int) {
            dir(sub).listFiles().filter { it.name?.startsWith("backup-") == true }.sortedByDescending { it.name }.drop(keep).forEach { it.delete() }
        }
    }

    /** Android 10+: Documents/Life Manager via MediaStore, no permission needed. */
    private class MediaSink(val c: Context) : Sink {
        override val id = "media-lm" // new id so every photo/video is copied into the renamed folder once
        val col: Uri = MediaStore.Files.getContentUri("external")
        fun rel(sub: String) = Environment.DIRECTORY_DOCUMENTS + "/" + FOLDER + "/" + (if (sub.isEmpty()) "" else "$sub/")
        fun find(collection: Uri, relPath: String, name: String): Uri? =
            c.contentResolver.query(collection, arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME}=?", arrayOf(relPath, name), null)
                ?.use { if (it.moveToFirst()) ContentUris.withAppendedId(collection, it.getLong(0)) else null }
        fun put(collection: Uri, relPath: String, name: String, mime: String, fill: (java.io.OutputStream) -> Unit) {
            val uri = find(collection, relPath, name) ?: c.contentResolver.insert(collection, ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            }) ?: throw IllegalStateException("Can't create $name")
            c.contentResolver.openOutputStream(uri, "wt")?.use(fill) ?: throw IllegalStateException("Can't write $name")
        }
        override fun write(sub: String, name: String, mime: String, bytes: ByteArray) = put(col, rel(sub), name, mime) { it.write(bytes) }
        override fun writePhoto(sub: String, name: String, mime: String, src: File): String? = try {
            put(col, rel(sub), name, mime) { o -> src.inputStream().use { it.copyTo(o) } }; "Documents/$FOLDER/$sub"
        } catch (e: Exception) {
            // some phones only accept pictures under Pictures/, videos under Movies/, audio under Music/
            try {
                val (dir, coll) = when {
                    mime.startsWith("video") -> Environment.DIRECTORY_MOVIES to MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    mime.startsWith("audio") -> Environment.DIRECTORY_MUSIC to MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    else -> Environment.DIRECTORY_PICTURES to MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                }
                put(coll, "$dir/$FOLDER/$sub/", name, mime) { o -> src.inputStream().use { it.copyTo(o) } }; "$dir/$FOLDER/$sub"
            } catch (x: Exception) { null }
        }
        override fun prune(sub: String, keep: Int) {
            val rows = mutableListOf<Pair<Long, String>>()
            c.contentResolver.query(col, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=?", arrayOf(rel(sub)), null)?.use { cur ->
                while (cur.moveToNext()) rows += cur.getLong(0) to (cur.getString(1) ?: "")
            }
            rows.filter { it.second.startsWith("backup-") }.sortedByDescending { it.second }.drop(keep)
                .forEach { try { c.contentResolver.delete(ContentUris.withAppendedId(col, it.first), null, null) } catch (e: Exception) { } }
        }
    }

    /** Android 8–9: plain files in Documents/Life Manager (needs storage permission). */
    private class LegacySink : Sink {
        override val id = "legacy-lm"
        @Suppress("DEPRECATION")
        val root = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), FOLDER)
        fun dir(sub: String) = (if (sub.isEmpty()) root else File(root, sub)).apply { mkdirs() }
        override fun write(sub: String, name: String, mime: String, bytes: ByteArray) = File(dir(sub), name).writeBytes(bytes)
        override fun writePhoto(sub: String, name: String, mime: String, src: File): String? = try { src.copyTo(File(dir(sub), name), overwrite = true); "Documents/$FOLDER/$sub" } catch (e: Exception) { null }
        override fun prune(sub: String, keep: Int) {
            dir(sub).listFiles()?.filter { it.name.startsWith("backup-") }?.sortedByDescending { it.name }?.drop(keep)?.forEach { it.delete() }
        }
    }

    // ------------------------------------------------------------ restore
    class Found(val backup: JSONObject, val dir: DocumentFile)

    fun readFolder(c: Context, uri: Uri): Found? {
        val picked = DocumentFile.fromTreeUri(c, uri) ?: return null
        fun hasBackup(d: DocumentFile) = d.findFile(BACKUP) != null || d.findFile(OLD_BACKUP) != null
        val dir = if (hasBackup(picked)) picked else listOf(FOLDER, OLD_FOLDER).firstNotNullOfOrNull { n -> picked.findFile(n)?.takeIf { hasBackup(it) } } ?: return null
        val file = dir.findFile(BACKUP) ?: dir.findFile(OLD_BACKUP) ?: return null
        val text = c.contentResolver.openInputStream(file.uri)?.bufferedReader()?.use { it.readText() } ?: return null
        val o = try { JSONObject(text) } catch (e: Exception) { return null }
        return if (o.str("app") == "life-manager" || o.str("app") == "daily-routine") Found(o, dir) else null
    }

    /** Replaces the phone's data with the backup. Returns a summary line. */
    fun restore(c: Context, f: Found): String {
        val b = f.backup
        val r = b.optJSONObject("routine")
        r?.optJSONObject("state")?.takeIf { it.length() > 0 }?.let { Store.saveState(c, it.toString()) }
        r?.optJSONObject("log")?.let { Store.p(c).edit().putString("log", it.toString()).commit() }
        var photos = 0
        b.optJSONObject("journal")?.let { j ->
            Journal.importJson(c, j)
            val dest = File(c.filesDir, "journal").apply { mkdirs() }
            listOfNotNull(f.dir.findFile(PHOTOS), f.dir.findFile(OLD_PHOTOS)).flatMap { it.listFiles().toList() }.forEach { pf ->
                val n = pf.name ?: return@forEach
                val out = File(dest, n)
                if (!out.exists()) try { c.contentResolver.openInputStream(pf.uri)?.use { i -> out.outputStream().use { i.copyTo(it) } }; photos++ } catch (e: Exception) { }
            }
        }
        b.optJSONObject("workout")?.takeIf { it.optJSONObject("core") != null }?.let { W.replaceAll(it); W.migrated = true }
        b.optJSONObject("money")?.takeIf { it.has("accounts") }?.let { M.replaceAll(it) }
        b.optJSONObject("habits")?.takeIf { it.has("habits") }?.let { H.replaceAll(it) }
        b.optJSONObject("emergency")?.let { Emergency.importLocal(c, it) }
        prefs(c).edit().remove("hash").apply()
        Repo.load(c)
        Scheduler.reschedule(c)
        val at = b.str("exportedAt").let { s -> try { LocalDateTime.ofInstant(Instant.parse(s), ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm")) } catch (e: Exception) { s } }
        return "Restored the backup from $at" + if (photos > 0) " with $photos photo${if (photos == 1) "" else "s"}" else ""
    }

    fun useFolder(c: Context, uri: Uri) {
        try { c.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (e: Exception) { }
        prefs(c).edit().putString("tree", uri.toString()).remove("hash").putBoolean("readme-lm", false).apply()
    }

    fun useDefault(c: Context) {
        prefs(c).getString("tree", null)?.let { s ->
            try { c.contentResolver.releasePersistableUriPermission(Uri.parse(s), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (e: Exception) { }
        }
        prefs(c).edit().remove("tree").remove("hash").putBoolean("readme-lm", false).apply()
    }

    private val README = """
        Life Manager — your data folder
        ================================

        The Life Manager app copies everything here automatically whenever you leave the app.

        Life Manager backup.json ......... everything: schedules, alarms, events, birthdays, done-vs-planned log,
                                           journal entries (if enabled) and workouts. This is the file to restore from.
        Workout (Rep Ledger format).json .. your workout data in the format the Rep Ledger web app understands.
        Journal media/ ................... copies of the photos, videos, drawings and voice notes in your journal.
        Snapshots/ ....................... one backup per day for the last 14 days, in case you need to go back.

        To restore (new phone or after reinstalling):
        open the app › More › Data folder › Restore from folder, and pick this "Life Manager" folder.

        Privacy: these files are not locked. If your journal is private, either keep this folder off shared
        drives or turn off "Include journal" in More › Data folder.
    """.trimIndent()
}

// ---------------------------------------------------------------- screen
@Composable
fun DataFolderScreen() {
    val p = LocalPal.current
    val ctx = LocalContext.current
    val act = ctx as? MainActivity
    val t = Vault.tick.intValue
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var journal by remember(t) { mutableStateOf(Vault.includeJournal(ctx)) }

    fun run(force: Boolean) { busy = true; Vault.backupAsync(ctx, force) { r -> busy = false; msg = r } }

    val restorePick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val found = try { Vault.readFolder(ctx, uri) } catch (e: Exception) { null }
        if (found == null) { toast(ctx, "No “${Vault.BACKUP}” in that folder. Pick the “${Vault.FOLDER}” folder."); return@rememberLauncherForActivityResult }
        val at = found.backup.str("exportedAt").take(10)
        confirm(ctx, "Replace everything on this phone (schedules, log, journal, workouts) with the backup from $at?", "Restore") {
            msg = Vault.restore(ctx, found)
            Vault.useFolder(ctx, uri) // keep saving into the same folder from now on
            run(false)
        }
    }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        Vault.useFolder(ctx, uri); run(true)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp).padding(bottom = 30.dp)) {
        CardBox(Modifier.padding(top = 10.dp)) {
            Text("📁  ${Vault.location(ctx)}", color = p.tx, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            val last = Vault.lastAt(ctx)
            Text(if (last == 0L) "Not backed up yet" else "Last backup " + LocalDateTime.ofInstant(Instant.ofEpochMilli(last), ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern("d MMM, HH:mm")), color = p.mu, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Vault.lastError(ctx).takeIf { it.isNotEmpty() }?.let { Text("Last attempt failed: $it", color = p.bad, fontSize = 12.5.sp) }
            if (msg.isNotEmpty()) Text(msg, color = p.ac, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Text("The app keeps its live data private and copies everything to this folder each time you leave the app, so it survives uninstalling or a new phone. " +
                "Open it in your Files app: Documents › ${Vault.FOLDER}.", color = p.mu, fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp))
            Text("Upgraded from Daily Routine? Backups now go to Documents › ${Vault.FOLDER}. Once it has your files you can delete the old Daily Routine folder; Restore still reads it.",
                color = p.mu, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            if (Vault.legacyNeedsPermission(ctx)) PrimaryBtn("Allow storage access", Modifier.padding(top = 10.dp)) {
                act?.requestPermissions(arrayOf(Manifest.permission.WRITE_EXTERNAL_STORAGE), 9)
            } else Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryBtn(if (busy) "Backing up…" else "Back up now") { if (!busy) run(true) }
            }
        }
        SectionLabel("What's in it")
        CardBox {
            listOf("Life Manager backup.json" to "Schedules, alarms, events, birthdays, done-vs-planned log, journal and workouts",
                "Workout (Rep Ledger format).json" to "Opens in the Rep Ledger web app too",
                "Journal media" to (Vault.photoPlace(ctx).takeIf { it.isNotEmpty() && !it.startsWith("Documents") }?.let { "Saved in $it" } ?: "Copies of your journal photos, videos, drawings and voice notes"),
                "Snapshots" to "One backup per day for the last 14 days").forEach { (a, b) ->
                Column(Modifier.padding(vertical = 5.dp)) {
                    Text(a, color = p.tx, fontSize = 14.sp, fontWeight = FontWeight.SemiBold); Text(b, color = p.mu, fontSize = 12.5.sp)
                }
            }
        }
        SectionLabel("Privacy")
        CardBox(pad = 4) {
            SwitchRow("Include journal", "Journal text and photos are copied too. Files in this folder aren't protected by the journal lock.", journal) {
                journal = it; Vault.setIncludeJournal(ctx, it)
            }
            var money by remember(t) { mutableStateOf(Vault.includeMoney(ctx)) }
            SwitchRow("Include money", "Accounts (last 4 digits only), transactions, loans, assets and investments. Readable by anyone who opens this folder.", money) {
                money = it; Vault.setIncludeMoney(ctx, it)
            }
        }
        SectionLabel("Restore or move")
        CardBox {
            Text("New phone or reinstalled the app? Restore from your folder, then the app keeps saving into it.", color = p.mu, fontSize = 12.5.sp)
            BtnRow(Modifier.padding(top = 10.dp)) {
                GhostBtn("Restore from folder…") { restorePick.launch(null) }
                GhostBtn("Choose location…") { choose.launch(null) }
            }
            if (Vault.tree(ctx) != null) Text("Use the default Documents folder", color = p.ac, fontSize = 13.sp, modifier = Modifier.padding(top = 12.dp)
                .clickable { Vault.useDefault(ctx); run(true) })
        }
    }
}
