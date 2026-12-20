package com.aether.livewall.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf
import com.aether.livewall.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest

/**
 * Self-updater:
 * Checks the user's own server monitor (:8790) at GET /api/update/aether and downloads from
 * /api/update/aether.apk. Verifies exact byte size, SHA-256, package name, higher versionCode,
 * and matching release signing certificate before handing the APK to Android's PackageInstaller.
 */
object Updater {
    const val APP = "aether"
    const val PORT = 8790
    const val LOCAL_NET_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

    private const val TAG = "AetherUpdater"
    private const val CHECK_EVERY_MS = 60_000L
    private const val LATER_MS = 24 * 3_600_000L

    private val HOSTS = listOf(
        "http://192.0.2.10:$PORT",
        "http://server.example.net:$PORT"
    )

    data class Offer(
        val version: String,
        val file: String,
        val size: Long,
        val sha256: String,
        val base: String
    )

    sealed class State {
        data object None : State()
        data class Available(val offer: Offer) : State()
        data class Downloading(val offer: Offer, val got: Long) : State()
        data class Checking(val offer: Offer) : State()
        data class NeedsPermission(val offer: Offer) : State()
        data class Installing(val offer: Offer) : State()
        data class Failed(val offer: Offer, val why: String) : State()
    }

    val state = mutableStateOf<State>(State.None)
    val note = mutableStateOf("")

    @Volatile private var lastCheckMs = 0L
    @Volatile private var checking = false
    @Volatile private var downloading = false
    @Volatile private var installing = false
    @Volatile private var cancelled = false
    @Volatile var appInForeground = false
    private var readyFile: File? = null

    fun busy(): Boolean = checking || downloading || installing

    fun needsLocalNetPermission(): Boolean = Build.VERSION.SDK_INT >= 37

    fun hasLocalNetPermission(ctx: Context): Boolean =
        !needsLocalNetPermission() ||
            ctx.checkSelfPermission(LOCAL_NET_PERMISSION) == PackageManager.PERMISSION_GRANTED

    private fun isLocalBase(base: String): Boolean {
        val host = runCatching { URI(base).host }.getOrNull() ?: return false
        val parts = host.split('.').map { it.toIntOrNull() ?: return false }
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        return parts[0] == 10 ||
            (parts[0] == 172 && parts[1] in 16..31) ||
            (parts[0] == 192 && parts[1] == 168)
    }

    private fun orderedBases(ctx: Context): List<String> {
        val localAllowed = hasLocalNetPermission(ctx)
        return HOSTS.sortedBy { if (isLocalBase(it) && !localAllowed) 1 else 0 }
    }

    fun onStart(ctx: Context) {
        if (BuildConfig.DEBUG) return
        UpdateNotices.setUp(ctx)
        announceReplacedAndCleanUp(ctx)
        val cur = state.value
        val ready = readyFile
        if (cur is State.NeedsPermission && ready != null && ready.exists() &&
            ctx.packageManager.canRequestPackageInstalls()
        ) {
            install(ctx, cur.offer, ready)
            return
        }
        val elapsed = SystemClock.elapsedRealtime() - lastCheckMs
        if (lastCheckMs == 0L || elapsed > CHECK_EVERY_MS) {
            check(ctx, manual = false)
        }
    }

    fun checkNow(ctx: Context) {
        if (BuildConfig.DEBUG) {
            note.value = "Updates are disabled in debug builds."
            return
        }
        note.value = "Checking server for updates..."
        check(ctx, manual = true)
    }

    fun installedVersion(ctx: Context): String =
        runCatching { mine(ctx).versionName.orEmpty() }.getOrDefault(BuildConfig.VERSION_NAME)

    /** Synchronous check called by [UpdateCheckJob] every 15 minutes. */
    fun backgroundCheck(ctx: Context) {
        if (BuildConfig.DEBUG) return
        if (busy()) return
        val app = ctx.applicationContext
        val result = fetchOffer(app)
        val found = result.offer
        val have = installedVersion(app)
        if (found != null && newer(found.version, have) && !laterFor(app, found.version)) {
            if (!busy()) {
                state.value = State.Available(found)
            }
            notifyReadyOnce(app, found)
        } else if (result.answered && found == null) {
            UpdateNotices.clear(app)
        }
    }

    /**
     * Entry point for [UpdateService] (notification Update / Install / Try again buttons).
     * Returns null when work started (so the service watches [state]), or an error string otherwise.
     */
    fun updateFromNotice(ctx: Context): String? {
        if (BuildConfig.DEBUG) return "Updates are disabled in debug builds."
        val app = ctx.applicationContext
        val cur = state.value
        val ready = readyFile
        if (cur is State.NeedsPermission && ready != null && ready.exists()) {
            if (app.packageManager.canRequestPackageInstalls()) {
                install(app, cur.offer, ready)
                return null
            }
            return null
        }
        val existingOffer = when (cur) {
            is State.Available -> cur.offer
            is State.Failed -> cur.offer
            else -> null
        }
        if (existingOffer != null) {
            download(app, existingOffer)
            return null
        }
        val res = fetchOffer(app)
        val found = res.offer
        val have = installedVersion(app)
        return when {
            found != null && newer(found.version, have) -> {
                download(app, found)
                null
            }
            !res.answered -> "Couldn't reach your server (${res.lastError ?: "unreachable"})."
            res.notOfferedYet -> "The server isn't serving Aether updates yet."
            else -> "Aether is already up to date ($have)."
        }
    }

    private data class FetchResult(
        val offer: Offer?,
        val answered: Boolean,
        val notOfferedYet: Boolean,
        val lastError: String?
    )

    private fun fetchOffer(app: Context): FetchResult {
        var offer: Offer? = null
        var answered = false
        var notOfferedYet = false
        var lastError: String? = null
        for (base in orderedBases(app)) {
            try {
                val json = getJson("$base/api/update/$APP")
                answered = true
                if (!json.isNull("version")) {
                    offer = Offer(
                        version = json.getString("version"),
                        file = json.getString("file"),
                        size = json.getLong("size"),
                        sha256 = json.getString("sha256").lowercase(),
                        base = base
                    )
                }
                break
            } catch (e: HttpCode) {
                if (e.code == 404) {
                    answered = true
                    notOfferedYet = true
                    break
                }
                lastError = e.message
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
            }
        }
        return FetchResult(offer, answered, notOfferedYet, lastError)
    }

    private fun check(ctx: Context, manual: Boolean) {
        if (checking || downloading || installing) return
        checking = true
        lastCheckMs = SystemClock.elapsedRealtime()
        val app = ctx.applicationContext

        Thread({
            val res = fetchOffer(app)
            checking = false
            val have = installedVersion(app)
            val found = res.offer
            when {
                found != null && newer(found.version, have) -> {
                    if (manual || !laterFor(app, found.version)) {
                        if (state.value !is State.Downloading && state.value !is State.Installing) {
                            state.value = State.Available(found)
                        }
                        notifyReadyOnce(app, found)
                    }
                    if (manual) {
                        note.value = "Aether ${found.version} is ready on your server. Tap Update above."
                    }
                }
                !manual -> Unit
                !res.answered -> {
                    val detail = res.lastError ?: "unreachable"
                    note.value = "Couldn't reach your server ($detail)."
                }
                res.notOfferedYet -> note.value = "The server isn't serving Aether updates yet."
                else -> {
                    note.value = "Up to date ($have is the newest on your server)."
                    UpdateNotices.clear(app)
                }
            }
        }, "aether-update-check").start()
    }

    fun dismiss() {
        if (!downloading) state.value = State.None
    }

    fun later(ctx: Context) {
        val cur = state.value
        val offer = when (cur) {
            is State.Available -> cur.offer
            is State.Failed -> cur.offer
            is State.NeedsPermission -> cur.offer
            else -> null
        }
        if (offer != null) {
            laterVersion(ctx, offer.version)
        } else {
            UpdateNotices.clear(ctx)
        }
        if (cur is State.Downloading) cancelled = true
        state.value = State.None
    }

    /** Hides [version] for 24 h even if the process was cold-started by the notification Later button. */
    fun laterVersion(ctx: Context, version: String) {
        prefs(ctx).edit()
            .putString("later.version", version)
            .putLong("later.at", System.currentTimeMillis())
            .apply()
        UpdateNotices.clear(ctx)
        val cur = state.value
        if (cur is State.Available && cur.offer.version == version) {
            state.value = State.None
        }
    }

    fun openInstallSetting(ctx: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${ctx.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { ctx.startActivity(intent) }
    }

    fun download(ctx: Context, offer: Offer) {
        if (downloading || installing) return
        downloading = true
        cancelled = false
        readyFile = null
        state.value = State.Downloading(offer, 0L)
        UpdateNotices.clear(ctx)

        val app = ctx.applicationContext
        val dir = File(app.cacheDir, "updates").apply { mkdirs() }
        val done = File(dir, File(offer.file).name)
        val part = File(dir, done.name + ".part")

        Thread({
            val error: String? = try {
                if (!(done.length() == offer.size && sha256(done) == offer.sha256)) {
                    fetch(offer, part) { got -> state.value = State.Downloading(offer, got) }
                    done.delete()
                    if (!part.renameTo(done)) throw IOException("Couldn't save the update file.")
                }
                state.value = State.Checking(offer)
                verify(app, done)
                null
            } catch (e: Exception) {
                part.delete()
                if (cancelled) "" else (e.message ?: e.javaClass.simpleName)
            }

            downloading = false
            when {
                error == "" -> state.value = State.None
                error != null -> state.value = State.Failed(offer, error)
                app.packageManager.canRequestPackageInstalls() -> install(app, offer, done)
                else -> {
                    readyFile = done
                    state.value = State.NeedsPermission(offer)
                }
            }
        }, "aether-update-download").start()
    }

    private fun fetch(offer: Offer, to: File, progress: (Long) -> Unit) {
        val conn = URL("${offer.base}/api/update/$APP.apk").openConnection() as HttpURLConnection
        conn.connectTimeout = 5_000
        conn.readTimeout = 30_000
        conn.useCaches = false
        conn.instanceFollowRedirects = false
        try {
            if (conn.responseCode != 200) throw IOException("The server answered ${conn.responseCode}.")
            val digest = MessageDigest.getInstance("SHA-256")
            var got = 0L
            var lastPct = -1
            conn.inputStream.use { input ->
                to.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelled) throw IOException("cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        got += n
                        if (got > offer.size) throw IOException("Downloaded file is larger than expected.")
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        val pct = if (offer.size > 0) (got * 100 / offer.size).toInt() else 0
                        if (pct != lastPct) {
                            lastPct = pct
                            progress(got)
                        }
                    }
                }
            }
            if (got != offer.size || hex(digest.digest()) != offer.sha256) {
                throw IOException("Checksum mismatch. Try downloading again.")
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun verify(ctx: Context, file: File) {
        @Suppress("DEPRECATION")
        val theirs = ctx.packageManager.getPackageArchiveInfo(
            file.path,
            PackageManager.GET_SIGNING_CERTIFICATES
        ) ?: throw IOException("Downloaded file isn't a valid Android app.")

        if (theirs.packageName != ctx.packageName) {
            throw IOException("Package mismatch (${theirs.packageName}).")
        }
        val current = mine(ctx)
        if (theirs.longVersionCode <= current.longVersionCode) {
            throw IOException("This copy (${theirs.versionName}) isn't newer than installed.")
        }
        val newKeys = certs(theirs)
        if (newKeys.isEmpty() || newKeys != certs(current)) {
            throw IOException("Signing key mismatch; Android won't allow this update.")
        }
    }

    private fun install(ctx: Context, offer: Offer, file: File) {
        installing = true
        state.value = State.Installing(offer)
        val app = ctx.applicationContext
        prefs(app).edit().putString("installing", offer.version).apply()
        Thread({
            try {
                val installer = app.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                    setAppPackageName(app.packageName)
                    setSize(file.length())
                    if (Build.VERSION.SDK_INT >= 31) {
                        setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                    }
                }
                val sessionId = installer.createSession(params)
                installer.openSession(sessionId).use { session ->
                    session.openWrite("base.apk", 0, file.length()).use { out ->
                        file.inputStream().use { it.copyTo(out, 256 * 1024) }
                        session.fsync(out)
                    }
                    val result = PendingIntent.getBroadcast(
                        app,
                        sessionId,
                        Intent(app, UpdateReceiver::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    )
                    session.commit(result.intentSender)
                }
            } catch (e: Exception) {
                installing = false
                prefs(app).edit().remove("installing").apply()
                val why = "Installer failed: ${e.message ?: e.javaClass.simpleName}"
                state.value = State.Failed(offer, why)
                UpdateNotices.failed(app, offer, why)
            }
        }, "aether-update-install").start()
    }

    fun installerSaid(ctx: Context, status: Int, message: String?, confirm: Intent?) {
        val offer = (state.value as? State.Installing)?.offer
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val version = offer?.version ?: prefs(ctx).getString("installing", "").orEmpty()
                if (confirm != null) {
                    if (appInForeground) {
                        runCatching { ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }
                    // Always expose the confirm intent in the notification shade if backgrounded or dismissed.
                    UpdateNotices.confirm(ctx, version.ifEmpty { "update" }, confirm)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                installing = false
                state.value = State.None
            }
            else -> {
                installing = false
                prefs(ctx).edit().remove("installing").apply()
                val why = if (status == PackageInstaller.STATUS_FAILURE_ABORTED) {
                    "Update cancelled."
                } else {
                    "Android couldn't install the update" + (message?.let { ": $it" } ?: ".")
                }
                if (offer != null) {
                    state.value = State.Failed(offer, why)
                }
                UpdateNotices.failed(ctx, offer, why)
            }
        }
    }

    fun replaced(ctx: Context) {
        val p = prefs(ctx)
        val to = p.getString("installing", null) ?: return
        // Only celebrate when the installed app really matches the version we started installing.
        if (to != installedVersion(ctx)) return
        installing = false
        p.edit().remove("installing").putString("updated", to).commit()
        Log.i(TAG, "Updated Aether to $to")
        UpdateNotices.updated(ctx, to)
    }

    private fun announceReplacedAndCleanUp(ctx: Context) {
        val p = prefs(ctx)
        val to = p.getString("updated", null)
        if (to != null) {
            p.edit().remove("updated").apply()
            UpdateNotices.clear(ctx)
            if (to == installedVersion(ctx)) {
                Toast.makeText(ctx, "Aether updated to $to", Toast.LENGTH_SHORT).show()
            }
        }
        val have = installedVersion(ctx)
        File(ctx.cacheDir, "updates").listFiles()?.forEach { f ->
            val v = Regex("Aether-([0-9.]+)\\.apk").matchEntire(f.name)?.groupValues?.get(1)
            if (v == null || !newer(v, have)) {
                if (f != readyFile) f.delete()
            }
        }
    }

    /**
     * Trap 1: mark a version as announced ONLY when notifications are enabled and notify() succeeded,
     * so a check that ran before POST_NOTIFICATIONS was granted doesn't silence the version forever.
     */
    private fun notifyReadyOnce(ctx: Context, offer: Offer) {
        val p = prefs(ctx)
        if (p.getString("notified.version", null) == offer.version) return
        if (UpdateNotices.ready(ctx, offer)) {
            p.edit().putString("notified.version", offer.version).apply()
        }
    }

    private class HttpCode(val code: Int) : IOException("server returned HTTP $code")

    private fun getJson(url: String): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 2_500
        conn.readTimeout = 5_000
        conn.useCaches = false
        conn.instanceFollowRedirects = false
        try {
            if (conn.responseCode != 200) throw HttpCode(conn.responseCode)
            return JSONObject(conn.inputStream.use { String(it.readBytes(), Charsets.UTF_8) })
        } finally {
            conn.disconnect()
        }
    }

    private fun laterFor(ctx: Context, version: String): Boolean {
        val p = prefs(ctx)
        return p.getString("later.version", null) == version &&
            System.currentTimeMillis() - p.getLong("later.at", 0L) < LATER_MS
    }

    private fun prefs(ctx: Context) =
        ctx.applicationContext.getSharedPreferences("aether_updates", Context.MODE_PRIVATE)

    @Suppress("DEPRECATION")
    private fun mine(ctx: Context): PackageInfo =
        ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)

    private fun certs(info: PackageInfo): Set<String> =
        info.signingInfo?.apkContentsSigners.orEmpty().map {
            hex(MessageDigest.getInstance("SHA-256").digest(it.toByteArray()))
        }.toSet()

    /** Compares dotted version strings numerically: "1.10" > "1.9", "1.0.1" > "1.0.0". */
    fun newer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.split('.').map { seg -> seg.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val diff = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (diff != 0) return diff > 0
        }
        return false
    }

    private fun sha256(file: File): String {
        if (!file.exists()) return ""
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(256 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return hex(digest.digest())
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                Updater.replaced(context)
                return
            }
            UpdateNotices.ACTION_LATER -> {
                val version = intent.getStringExtra(UpdateNotices.EXTRA_VERSION)
                if (!version.isNullOrBlank()) {
                    Updater.laterVersion(context, version)
                } else {
                    Updater.later(context)
                }
                return
            }
        }
        val confirm = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_INTENT)
        }
        Updater.installerSaid(
            context,
            intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE),
            intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
            confirm
        )
    }
}
