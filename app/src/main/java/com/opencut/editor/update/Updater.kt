package com.opencut.editor.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.opencut.editor.BuildConfig
import org.json.JSONObject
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

/** Checks the GitHub releases of the OpenCut repository for newer builds (never installs anything itself). */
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

    /** Opens the APK download in the browser; the user installs it like any downloaded file. */
    fun openDownload(context: Context, r: Release) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(r.apkUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }

    fun openReleasePage(context: Context, r: Release) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(r.pageUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(i)
    }
}
