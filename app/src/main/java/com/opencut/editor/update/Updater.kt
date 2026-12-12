package com.opencut.editor.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.opencut.editor.BuildConfig
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** User preferences. */
class AppSettings(context: Context) {
    private val prefs = context.getSharedPreferences("opencut_settings", Context.MODE_PRIVATE)

    var autoCheckUpdates: Boolean
        get() = prefs.getBoolean("auto_update", true)
        set(v) = prefs.edit().putBoolean("auto_update", v).apply()

    var lastUpdateCheck: Long
        get() = prefs.getLong("last_check", 0)
        set(v) = prefs.edit().putLong("last_check", v).apply()

    var skippedVersion: Int
        get() = prefs.getInt("skipped_version", 0)
        set(v) = prefs.edit().putInt("skipped_version", v).apply()

    var exportResolution: Int
        get() = prefs.getInt("export_res", 1080)
        set(v) = prefs.edit().putInt("export_res", v).apply()

    var exportQuality: Int
        get() = prefs.getInt("export_quality", 1)
        set(v) = prefs.edit().putInt("export_quality", v).apply()

    var defaultAspect: String
        get() = prefs.getString("default_aspect", "R9_16") ?: "R9_16"
        set(v) = prefs.edit().putString("default_aspect", v).apply()

    var photoDurationMs: Long
        get() = prefs.getLong("photo_ms", 3000)
        set(v) = prefs.edit().putLong("photo_ms", v).apply()

    var textDurationMs: Long
        get() = prefs.getLong("text_ms", 3000)
        set(v) = prefs.edit().putLong("text_ms", v).apply()
}

/** Checks the GitHub releases of the OpenCut repository and installs newer builds. */
object Updater {
    const val REPO = "prasanthrama007-sys/OpenCut-Android-"
    const val REPO_URL = "https://github.com/$REPO"

    data class Release(
        val tag: String,
        val versionCode: Int,
        val title: String,
        val notes: String,
        val apkUrl: String,
        val apkName: String,
        val sizeBytes: Long,
        val pageUrl: String,
    )

    val currentVersionName: String get() = BuildConfig.VERSION_NAME
    val currentVersionCode: Int get() = BuildConfig.VERSION_CODE

    /** "v1.0.12" → 12 (the CI run number, which is also the app's versionCode). */
    fun codeFromTag(tag: String): Int = tag.substringAfterLast('.').filter { it.isDigit() }.toIntOrNull() ?: 0

    private fun wants32Bit(): Boolean = Build.SUPPORTED_64_BIT_ABIS.isEmpty()

    /** Blocking network call. Returns null if nothing could be read. */
    fun fetchLatest(): Release? {
        val conn = URL("https://api.github.com/repos/$REPO/releases/latest").openConnection() as HttpURLConnection
        conn.connectTimeout = 15000
        conn.readTimeout = 15000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "OpenCut-Android")
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("GitHub answered ${conn.responseCode}")
            val o = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = o.optString("tag_name")
            val assets = o.optJSONArray("assets") ?: return null
            var best: JSONObject? = null
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                val name = a.optString("name")
                if (!name.endsWith(".apk")) continue
                val is32 = name.contains("32bit")
                if (is32 == wants32Bit()) best = a
                if (best == null) best = a
            }
            val asset = best ?: return null
            return Release(
                tag = tag,
                versionCode = codeFromTag(tag),
                title = o.optString("name", tag),
                notes = o.optString("body", "").trim(),
                apkUrl = asset.optString("browser_download_url"),
                apkName = asset.optString("name"),
                sizeBytes = asset.optLong("size", 0),
                pageUrl = o.optString("html_url", "$REPO_URL/releases/latest"),
            )
        } finally {
            conn.disconnect()
        }
    }

    fun isNewer(r: Release) = r.versionCode > currentVersionCode

    private fun updateDir(context: Context) = File(context.cacheDir, "updates").apply { mkdirs() }

    /** Blocking download. Calls [onProgress] with 0..100. */
    fun download(context: Context, r: Release, onProgress: (Int) -> Unit, isCancelled: () -> Boolean): File {
        updateDir(context).listFiles()?.forEach { it.delete() }
        val out = File(updateDir(context), "OpenCut-update.apk")
        var url = URL(r.apkUrl)
        var conn: HttpURLConnection
        var redirects = 0
        while (true) {
            conn = url.openConnection() as HttpURLConnection
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 20000
            conn.readTimeout = 30000
            conn.setRequestProperty("User-Agent", "OpenCut-Android")
            val code = conn.responseCode
            if (code in 300..399 && redirects < 5) {
                val loc = conn.getHeaderField("Location") ?: break
                conn.disconnect()
                url = URL(url, loc)
                redirects++
                continue
            }
            if (code !in 200..299) {
                conn.disconnect()
                throw IllegalStateException("Download failed (HTTP $code)")
            }
            break
        }
        try {
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: r.sizeBytes.coerceAtLeast(1)
            conn.inputStream.use { input ->
                FileOutputStream(out).use { fos ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var last = -1
                    while (true) {
                        if (isCancelled()) throw IllegalStateException("Download cancelled")
                        val n = input.read(buf)
                        if (n < 0) break
                        fos.write(buf, 0, n)
                        done += n
                        val pct = (done * 100 / total).toInt().coerceIn(0, 100)
                        if (pct != last) { last = pct; onProgress(pct) }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
        return out
    }

    fun canInstall(context: Context): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        val i = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }

    /** Opens the system installer for a downloaded APK. */
    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", apk)
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }
}
