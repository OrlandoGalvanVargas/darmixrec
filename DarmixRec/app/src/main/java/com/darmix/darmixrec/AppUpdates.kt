package com.darmix.darmixrec

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class ReleaseInfo(
    val version: String,
    val publishedAt: Long,
    val notes: List<String>,
    val apkUrl: String,
    val size: Long,
)

sealed interface UpdateState {
    data object None : UpdateState
    data class Available(val release: ReleaseInfo, val failed: Boolean = false) : UpdateState
    data class Downloading(val release: ReleaseInfo, val read: Long, val total: Long) : UpdateState
    data class Ready(val release: ReleaseInfo, val file: File) : UpdateState
}

object AppUpdates {
    private const val API = "https://api.github.com/repos/OrlandoGalvanVargas/darmixrec/releases/latest"
    private const val PREFS = "darmixrec_updates"
    private const val KEY_CHECKED = "checkedAt"
    private const val KEY_RELEASE = "release"
    private const val INTERVAL_MS = 30L * 60L * 1000L
    private const val TIMEOUT_MS = 15_000

    val state = MutableStateFlow<UpdateState>(UpdateState.None)
    val dismissed = MutableStateFlow(false)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private var download: Job? = null
    private var awaitingPermission = false

    fun onAppOpened() {
        if (state.value !is UpdateState.Downloading) dismissed.value = false
    }

    fun refresh(context: Context) {
        val app = context.applicationContext
        scope.launch {
            lock.withLock {
                val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                val now = System.currentTimeMillis()
                val checkedAt = prefs.getLong(KEY_CHECKED, 0L)
                val cached = prefs.getString(KEY_RELEASE, null)
                val fresh = checkedAt in 1..now && now - checkedAt < INTERVAL_MS
                val release = if (fresh) {
                    cached?.let { decode(it) }
                } else {
                    when (val result = fetch()) {
                        is Fetch.Found -> {
                            prefs.edit().putLong(KEY_CHECKED, now).putString(KEY_RELEASE, encode(result.release)).apply()
                            result.release
                        }
                        Fetch.Empty -> {
                            prefs.edit().putLong(KEY_CHECKED, now).remove(KEY_RELEASE).apply()
                            null
                        }
                        Fetch.Error -> cached?.let { decode(it) }
                    }
                }
                apply(app, release)
            }
        }
    }

    private fun apply(context: Context, release: ReleaseInfo?) {
        val installed = installedVersion(context)
        if (release == null || compare(release.version, installed) <= 0) {
            cleanup(context, keep = null)
            if (state.value !is UpdateState.Downloading) state.value = UpdateState.None
            return
        }
        cleanup(context, keep = release.version)
        val current = state.value
        if (current is UpdateState.Downloading && current.release.version == release.version) return
        val file = apkFile(context, release.version)
        state.value = if (file.isFile && isValidApk(context, file, release.version)) {
            UpdateState.Ready(release, file)
        } else {
            UpdateState.Available(release)
        }
    }

    fun startDownload(context: Context) {
        val app = context.applicationContext
        val release = when (val s = state.value) {
            is UpdateState.Available -> s.release
            else -> return
        }
        download?.cancel()
        state.value = UpdateState.Downloading(release, 0L, release.size)
        download = scope.launch {
            val target = apkFile(app, release.version)
            val part = File(target.parentFile, target.name + ".part")
            try {
                target.parentFile?.mkdirs()
                part.delete()
                val connection = open(release.apkUrl, "application/octet-stream")
                try {
                    if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
                    val total = connection.contentLengthLong.takeIf { it > 0 } ?: release.size
                    var read = 0L
                    var lastEmit = 0L
                    connection.inputStream.use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                read += n
                                val now = System.currentTimeMillis()
                                if (now - lastEmit > 120L) {
                                    lastEmit = now
                                    state.value = UpdateState.Downloading(release, read, total)
                                }
                            }
                        }
                    }
                } finally {
                    connection.disconnect()
                }
                target.delete()
                if (!part.renameTo(target)) throw IOException("rename")
                if (!isValidApk(app, target, release.version)) {
                    target.delete()
                    throw IOException("invalid")
                }
                dismissed.value = false
                state.value = UpdateState.Ready(release, target)
            } catch (e: Throwable) {
                part.delete()
                if (e is kotlinx.coroutines.CancellationException) {
                    state.value = UpdateState.Available(release)
                } else {
                    state.value = UpdateState.Available(release, failed = true)
                }
            }
        }
    }

    fun cancelDownload() {
        download?.cancel()
        download = null
    }

    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallSettings(activity: Activity) {
        awaitingPermission = true
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))
        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            try {
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
            } catch (_: ActivityNotFoundException) {
                DxPermissions.openAppDetails(activity)
            }
        }
    }

    fun onResume(activity: Activity) {
        if (!awaitingPermission) return
        if (!canInstall(activity)) return
        awaitingPermission = false
        install(activity)
    }

    fun install(activity: Activity) {
        val ready = state.value as? UpdateState.Ready ?: return
        if (!ready.file.isFile) {
            state.value = UpdateState.Available(ready.release)
            return
        }
        if (!canInstall(activity)) {
            openInstallSettings(activity)
            return
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", ready.file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            state.value = UpdateState.Available(ready.release, failed = true)
        }
    }

    fun installedVersion(context: Context): String = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0"
    } catch (_: Throwable) {
        "0"
    }

    fun compare(a: String, b: String): Int {
        val x = parts(a)
        val y = parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    private fun parts(version: String): List<Int> =
        clean(version).split('.').map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }

    private fun clean(tag: String): String = tag.trim().trimStart('v', 'V').substringBefore('-').substringBefore('+')

    private fun isValidApk(context: Context, file: File, version: String): Boolean = try {
        @Suppress("DEPRECATION")
        val info = context.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
        info != null && info.packageName == context.packageName && compare(info.versionName ?: "0", version) == 0
    } catch (_: Throwable) {
        false
    }

    private fun updatesDir(context: Context) = File(context.filesDir, "updates")

    private fun apkFile(context: Context, version: String) = File(updatesDir(context), "DarmixRec_${clean(version)}.apk")

    private fun cleanup(context: Context, keep: String?) {
        val keepName = keep?.let { apkFile(context, it).name }
        val downloading = (state.value as? UpdateState.Downloading)?.let { apkFile(context, it.release.version).name + ".part" }
        updatesDir(context).listFiles()?.forEach { f ->
            if (f.name != keepName && f.name != downloading) f.delete()
        }
    }

    private sealed interface Fetch {
        data class Found(val release: ReleaseInfo) : Fetch
        data object Empty : Fetch
        data object Error : Fetch
    }

    private fun fetch(): Fetch = try {
        val connection = open(API, "application/vnd.github+json")
        try {
            when (connection.responseCode) {
                200 -> {
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    parse(JSONObject(body))?.let { Fetch.Found(it) } ?: Fetch.Empty
                }
                404 -> Fetch.Empty
                else -> Fetch.Error
            }
        } finally {
            connection.disconnect()
        }
    } catch (_: Throwable) {
        Fetch.Error
    }

    private fun open(url: String, accept: String): HttpURLConnection {
        var current = URL(url)
        repeat(5) {
            val c = current.openConnection() as HttpURLConnection
            c.connectTimeout = TIMEOUT_MS
            c.readTimeout = TIMEOUT_MS
            c.instanceFollowRedirects = false
            c.setRequestProperty("Accept", accept)
            c.setRequestProperty("User-Agent", "DarmixRec")
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            val code = c.responseCode
            if (code in 300..399) {
                val location = c.getHeaderField("Location") ?: return c
                c.disconnect()
                current = URL(current, location)
            } else {
                return c
            }
        }
        throw IOException("redirects")
    }

    private fun parse(json: JSONObject): ReleaseInfo? {
        if (json.optBoolean("draft") || json.optBoolean("prerelease")) return null
        val version = clean(json.optString("tag_name").ifBlank { json.optString("name") })
        if (version.isBlank() || version.none { it.isDigit() }) return null
        val assets = json.optJSONArray("assets") ?: JSONArray()
        var url: String? = null
        var size = 0L
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            if (url == null || name.startsWith("DarmixRec", ignoreCase = true)) {
                url = a.optString("browser_download_url").ifBlank { null } ?: continue
                size = a.optLong("size")
                if (name.startsWith("DarmixRec", ignoreCase = true)) break
            }
        }
        val apk = url ?: return null
        val published = try {
            Instant.parse(json.optString("published_at")).toEpochMilli()
        } catch (_: Throwable) {
            0L
        }
        return ReleaseInfo(version, published, notes(json.optString("body")), apk, size)
    }

    private fun notes(body: String): List<String> {
        val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val bullets = lines.filter { it.startsWith("- ") || it.startsWith("* ") || it.startsWith("+ ") }.map { it.substring(2) }
        val source = bullets.ifEmpty { lines.filterNot { it.startsWith("#") } }
        return source.map { strip(it) }.filter { it.isNotBlank() }.take(8)
    }

    private fun strip(text: String): String =
        text.replace(Regex("\\[([^]]*)]\\([^)]*\\)"), "$1")
            .replace("**", "")
            .replace("__", "")
            .replace("`", "")
            .trim()

    private fun encode(r: ReleaseInfo): String = JSONObject()
        .put("version", r.version)
        .put("publishedAt", r.publishedAt)
        .put("notes", JSONArray(r.notes))
        .put("apkUrl", r.apkUrl)
        .put("size", r.size)
        .toString()

    private fun decode(text: String): ReleaseInfo? = try {
        val o = JSONObject(text)
        val n = o.optJSONArray("notes") ?: JSONArray()
        ReleaseInfo(
            version = o.getString("version"),
            publishedAt = o.optLong("publishedAt"),
            notes = List(n.length()) { n.optString(it) },
            apkUrl = o.getString("apkUrl"),
            size = o.optLong("size"),
        )
    } catch (_: Throwable) {
        null
    }
}
