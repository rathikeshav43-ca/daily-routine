package com.dayroutine.app

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.mutableStateOf
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * Emergency vault ↔ Firebase. Everything here blocks: call it off the main thread.
 * Uploads only sealed bytes, contact emails and verifiers; codes and keys stay on the phone.
 */
object EmergencyCloud {
    data class Req(val id: String, val name: String, val email: String, val at: Long, val until: Long)
    data class Status(val state: String, val lastSeen: Long, val releasedAt: Long, val warned: Int, val pending: List<Req>, val at: Long = System.currentTimeMillis())

    val status = mutableStateOf<Status?>(null)
    val signedIn = mutableStateOf(false)

    fun configured() = BuildConfig.FB_API_KEY.isNotEmpty() && BuildConfig.FB_APP_ID.isNotEmpty() && BuildConfig.FB_PROJECT.isNotEmpty()
    fun site() = "https://${BuildConfig.FB_PROJECT}.web.app"
    fun link(vaultId: String) = "${site()}/v/$vaultId"

    @Volatile private var ready = false
    fun init(c: Context): Boolean {
        if (!configured()) return false
        if (ready) return true
        synchronized(this) {
            if (!ready) {
                try { FirebaseApp.getInstance() } catch (e: IllegalStateException) {
                    FirebaseApp.initializeApp(c.applicationContext, FirebaseOptions.Builder()
                        .setApiKey(BuildConfig.FB_API_KEY).setApplicationId(BuildConfig.FB_APP_ID)
                        .setProjectId(BuildConfig.FB_PROJECT).setStorageBucket(BuildConfig.FB_BUCKET.ifEmpty { null }).build())
                }
                ready = true
                signedIn.value = FirebaseAuth.getInstance().currentUser != null
            }
        }
        return true
    }

    fun user(c: Context): FirebaseUser? = if (init(c)) FirebaseAuth.getInstance().currentUser else null
    fun vaultId(c: Context): String? = user(c)?.uid
    private fun fs() = FirebaseFirestore.getInstance()
    private fun vaultRef(uid: String) = fs().collection("vaults").document(uid)
    private fun store() = FirebaseStorage.getInstance().reference

    private fun <T> Task<T>.get(sec: Long = 60): T = try { Tasks.await(this, sec, TimeUnit.SECONDS) } catch (e: ExecutionException) { throw e.cause ?: e }

    /** Turns Firebase errors into something a person can act on. */
    fun why(e: Throwable): String = when (e) {
        is FirebaseNetworkException, is java.net.UnknownHostException -> "No internet connection. Try again when you're online."
        is java.util.concurrent.TimeoutException -> "The server took too long. Check your connection and try again."
        is FirebaseAuthWeakPasswordException -> "Use a longer password: at least 8 characters."
        is FirebaseAuthUserCollisionException -> "There's already an account with this email. Sign in instead."
        is FirebaseAuthInvalidUserException -> "No account with this email. Create one instead."
        is FirebaseAuthInvalidCredentialsException -> "Wrong email or password."
        else -> {
            val m = e.message.orEmpty()
            when {
                "PERMISSION_DENIED" in m -> "The server refused this. Sign out and in again."
                "CONFIGURATION_NOT_FOUND" in m || "OPERATION_NOT_ALLOWED" in m -> "Email sign-in isn't switched on in Firebase yet."
                m.isNotEmpty() -> m.take(160)
                else -> "Something went wrong."
            }
        }
    }

    private fun run(block: () -> Unit): String? = try { block(); null } catch (e: Throwable) { why(e) }

    // ------------------------------------------------------------------ account
    fun signIn(c: Context, email: String, pw: String): String? = run {
        init(c); FirebaseAuth.getInstance().signInWithEmailAndPassword(email.trim(), pw).get(); signedIn.value = true
    }
    fun createAccount(c: Context, email: String, pw: String): String? {
        if (pw.length < 8) return "Use a longer password: at least 8 characters."
        return run { init(c); FirebaseAuth.getInstance().createUserWithEmailAndPassword(email.trim(), pw).get(); signedIn.value = true }
    }
    fun resetPassword(c: Context, email: String): String? = run { init(c); FirebaseAuth.getInstance().sendPasswordResetEmail(email.trim()).get() }
    fun signOut(c: Context) {
        if (!init(c)) return
        FirebaseAuth.getInstance().signOut(); signedIn.value = false; status.value = null
        Emergency.setStamp(c, "checkin", 0); Emergency.setStamp(c, "keyfp", 0)
    }

    // ------------------------------------------------------------------ alive signal
    /** Opening the app is the proof of life. Throttled; `force` for the button. */
    fun checkIn(c: Context, force: Boolean = false): String? {
        val u = user(c) ?: return "Sign in first."
        if (!force && System.currentTimeMillis() - Emergency.stamp(c, "checkin") < 6 * 3600_000L) return null
        return run {
            vaultRef(u.uid).set(mapOf(
                "owner" to mapOf("name" to Mods.name, "email" to (u.email ?: "")),
                "lastSeen" to FieldValue.serverTimestamp(),
                "days" to Emergency.days(c),
                "app" to BuildConfig.VERSION_NAME,
            ), SetOptions.merge()).get()
            Emergency.setStamp(c, "checkin")
        }
    }

    fun refreshStatus(c: Context, sec: Long = 60): String? {
        val u = user(c) ?: return "Sign in first."
        return run {
            val d = vaultRef(u.uid).get().get(sec)
            val rq = vaultRef(u.uid).collection("requests").whereEqualTo("status", "pending").get().get(sec)
            status.value = Status(
                state = d.getString("state") ?: "active",
                lastSeen = d.getTimestamp("lastSeen")?.toDate()?.time ?: 0L,
                releasedAt = d.getTimestamp("releasedAt")?.toDate()?.time ?: 0L,
                warned = (d.getLong("warned") ?: 0L).toInt(),
                pending = rq.documents.map { r ->
                    Req(r.id, r.getString("name").orEmpty(), r.getString("email").orEmpty(),
                        r.getTimestamp("at")?.toDate()?.time ?: 0L, r.getTimestamp("until")?.toDate()?.time ?: 0L)
                }.sortedBy { it.until })
        }
    }

    fun deny(c: Context, rid: String): String? {
        val u = user(c) ?: return "Sign in first."
        return run {
            vaultRef(u.uid).collection("requests").document(rid).update(mapOf("status" to "denied", "deniedAt" to FieldValue.serverTimestamp())).get()
            refreshStatus(c)
        }
    }

    fun relock(c: Context): String? {
        val u = user(c) ?: return "Sign in first."
        return run { vaultRef(u.uid).update(mapOf("state" to "active", "lastSeen" to FieldValue.serverTimestamp())).get(); refreshStatus(c) }
    }

    // ------------------------------------------------------------------ contacts: email + verifier + wrapped key
    private fun keyFp(c: Context) = VCrypto.hex(VCrypto.sha256(Emergency.vaultKey(c))).take(12)

    /** Puts every local contact on the server (re-wrapping all of them if this phone made a new vault key) and removes deleted ones. */
    fun syncContacts(c: Context): String? {
        val u = user(c) ?: return "Sign in first."
        return run {
            val fp = keyFp(c)
            val col = vaultRef(u.uid).collection("contacts")
            val local = Emergency.contacts(c)
            for (ct in local) {
                if (ct.str("synced") == fp) continue
                val d = Emergency.contactDoc(c, u.uid, ct)
                col.document(ct.str("id")).set(d.toMap()).get()
                Emergency.putContact(c, JSONObject(ct.toString()).put("synced", fp))
            }
            val ids = local.map { it.str("id") }.toSet()
            for (r in col.get().get().documents) if (r.id !in ids) r.reference.delete().get()
        }
    }

    // ------------------------------------------------------------------ the sealed vault file and memories
    fun upload(c: Context): String? {
        val u = user(c) ?: return "Sign in first."
        return run {
            val sealed = Emergency.seal(c, Emergency.buildVault(c, Mods.name))
            store().child("vaults/${u.uid}/vault.bin").putBytes(sealed, StorageMetadata.Builder().setContentType("application/octet-stream").build()).get(180)
            vaultRef(u.uid).set(mapOf("blob" to mapOf("size" to sealed.size, "at" to FieldValue.serverTimestamp())), SetOptions.merge()).get()
            Emergency.markClean(c, System.currentTimeMillis())
        }
    }

    fun addMemory(c: Context, uri: Uri): String? {
        val u = user(c) ?: return "Sign in first."
        return run {
            val cr = c.contentResolver
            var name = "memory"; var size = -1L
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cur ->
                if (cur.moveToFirst()) { name = cur.getString(0) ?: name; size = if (cur.isNull(1)) -1L else cur.getLong(1) }
            }
            if (size > 60L * 1024 * 1024) throw IllegalStateException("$name is over 60 MB. Pick a shorter video or a smaller file.")
            val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("Couldn't read $name.")
            if (Emergency.mediaBytes(c) + bytes.size > Emergency.MAX_MEDIA_BYTES) throw IllegalStateException("The memories folder is full (300 MB).")
            val id = "m" + uid() + uid()
            store().child("vaults/${u.uid}/media/$id.bin").putBytes(VCrypto.seal(Emergency.vaultKey(c), bytes)).get(600)
            Emergency.putMemory(c, JSONObject().put("id", id).put("name", name).put("type", cr.getType(uri) ?: "application/octet-stream")
                .put("size", bytes.size.toLong()).put("at", System.currentTimeMillis()).put("uploaded", true).put("caption", ""))
        }
    }

    fun removeMemory(c: Context, id: String): String? {
        val u = user(c) ?: return "Sign in first."
        return run {
            try { store().child("vaults/${u.uid}/media/$id.bin").delete().get() } catch (e: Throwable) { if ("does not exist" !in e.message.orEmpty() && "Not Found" !in e.message.orEmpty()) throw e }
            Emergency.removeMemory(c, id)
        }
    }

    // ------------------------------------------------------------------ owner calls to the server (emails)
    private fun post(c: Context, path: String, body: JSONObject): String? {
        val u = user(c) ?: return "Sign in first."
        return try {
            val token = u.getIdToken(false).get(30).token ?: return "Sign in again."
            val conn = (URL("${site()}/api/$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 15_000; readTimeout = 60_000
                setRequestProperty("Content-Type", "application/json"); setRequestProperty("Authorization", "Bearer $token")
            }
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val txt = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code in 200..299) null else (try { JSONObject(txt).optString("error") } catch (e: Exception) { "" }).ifEmpty { "The server answered $code." }
        } catch (e: Throwable) { why(e) }
    }
    fun intro(c: Context, cid: String) = post(c, "intro", JSONObject().put("cid", cid))
    fun testEmail(c: Context) = post(c, "test", JSONObject())

    // ------------------------------------------------------------------ automatic work
    /** Each time the app comes to the front: say "I'm alive", keep contacts and the vault file current, look for requests. */
    fun onAppOpen(c: Context) {
        if (!configured()) return
        val app = c.applicationContext
        Thread {
            try {
                if (user(app) == null) return@Thread
                checkIn(app)
                if (Emergency.contacts(app).any { it.str("synced") != keyFp(app) }) syncContacts(app)
                if (Emergency.contacts(app).isNotEmpty() && (Emergency.dirty(app) || System.currentTimeMillis() - Emergency.uploadedAt(app) > 24 * 3600_000L)) upload(app)
                refreshStatus(app)
            } catch (e: Throwable) { }
        }.start()
    }

    /** Daily, from the midnight refresh alarm: tell the owner about a new early request even if they don't open the app. */
    @JvmStatic fun backgroundCheck(c: Context) {
        if (!configured()) return
        try {
            if (user(c) == null || refreshStatus(c, 20) != null) return
            val s = status.value ?: return
            val seen = c.getSharedPreferences("emergency", Context.MODE_PRIVATE).getStringSet("told", emptySet())!!
            val fresh = s.pending.filter { it.id !in seen }
            if (fresh.isNotEmpty()) {
                val r = fresh.first()
                Notifier.simple(c, 7900, "${r.name.ifEmpty { r.email }} asked to open your emergency vault",
                    "If that's wrong, open Life Manager › More › Emergency vault and tap Deny before ${java.time.Instant.ofEpochMilli(r.until).atZone(java.time.ZoneId.systemDefault()).toLocalDate().nice()}.")
                c.getSharedPreferences("emergency", Context.MODE_PRIVATE).edit().putStringSet("told", seen + fresh.map { it.id }).apply()
            }
        } catch (e: Throwable) { }
    }
}

private fun JSONObject.toMap(): Map<String, Any?> = keys().asSequence().associateWith { k -> opt(k).let { if (it == JSONObject.NULL) null else it } }
