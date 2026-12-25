package com.mremotedroid.app.update

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.mremotedroid.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A published build of Remotalis, as read from its GitHub release. */
data class Release(val versionCode: Long, val tag: String, val apkUrl: String)

/**
 * Updates the app in place: the release APK is signed with the same key as the
 * installed one, so Android installs it over the old version and keeps the data.
 * Only the release build (fr.amnconseil.remotalis) checks for updates; the debug
 * build has another package name and never matches the release APK.
 */
object AppUpdate {
    const val PACKAGE = "fr.amnconseil.remotalis"
    private const val LATEST_API = "https://api.github.com/repos/aambp/remotalis/releases/latest"
    private const val APK_NAME = "Remotalis.apk"
    private val TAG = Regex("""v1\.0\.(\d+)""")
    private val TRUSTED_HOSTS = listOf("github.com", "githubusercontent.com")
    private const val PREFS = "updates"
    private const val KEY_LAST_CHECK = "last_check"
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    /** Reads the GitHub "latest release" JSON. Null unless it holds our APK under a v1.0.N tag. */
    fun parseLatest(json: String): Release? {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return null
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val tag = o.optString("tag_name")
        val code = TAG.matchEntire(tag)?.groupValues?.get(1)?.toLongOrNull() ?: return null
        val assets = o.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            if (asset.optString("name") != APK_NAME) continue
            val url = asset.optString("browser_download_url")
            if (isTrusted(url)) return Release(code, tag, url)
        }
        return null
    }

    /** Only https downloads from GitHub's own hosts. */
    fun isTrusted(url: String): Boolean {
        val parsed = runCatching { URL(url) }.getOrNull() ?: return false
        if (parsed.protocol != "https") return false
        val host = parsed.host
        return TRUSTED_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    /**
     * Asks GitHub for the latest release. Returns it when it is newer than the
     * installed build, null when up to date, and throws [IOException] when offline.
     */
    fun checkForUpdate(context: Context): Release? {
        if (context.packageName != PACKAGE) return null
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        val conn = URL(LATEST_API).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            val release = parseLatest(conn.inputStream.bufferedReader().use { it.readText() })
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_LAST_CHECK, System.currentTimeMillis()).apply()
            return release?.takeIf { it.versionCode > installed }
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads the APK into the cache and checks that it is this app, newer than the installed one. */
    fun download(context: Context, release: Release): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val part = File(dir, "$APK_NAME.part")
        val target = File(dir, APK_NAME)
        val conn = URL(release.apkUrl).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            if (conn.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${conn.responseCode}")
            conn.inputStream.use { input -> part.outputStream().use { input.copyTo(it) } }
        } finally {
            conn.disconnect()
        }
        target.delete()
        if (!part.renameTo(target)) throw IOException("cannot store the update")
        val info = context.packageManager.getPackageArchiveInfo(target.path, 0)
        val installed = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        if (info == null || info.packageName != PACKAGE || info.longVersionCode <= installed) {
            target.delete()
            throw IOException("not an update of this app")
        }
        return target
    }

    /** Opens the system installer on the downloaded APK: one confirmation, data kept. */
    fun installIntent(context: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        return Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** Shows the offer; "Installer" downloads the APK and opens the system installer. */
    fun offer(activity: ComponentActivity, release: Release) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.update_title)
            .setMessage(activity.getString(R.string.update_message, release.tag))
            .setPositiveButton(R.string.update_install) { _, _ -> install(activity, release) }
            .setNegativeButton(R.string.update_later, null)
            .show()
    }

    private fun install(activity: ComponentActivity, release: Release) {
        Toast.makeText(activity, R.string.update_downloading, Toast.LENGTH_SHORT).show()
        activity.lifecycleScope.launch {
            val apk = runCatching { withContext(Dispatchers.IO) { download(activity, release) } }
                .getOrElse {
                    Toast.makeText(activity, R.string.update_failed, Toast.LENGTH_LONG).show()
                    return@launch
                }
            activity.startActivity(installIntent(activity, apk))
        }
    }

    /** At most one automatic check a day, run at start. Shows the offer when there is a newer build. */
    fun checkAtStart(activity: ComponentActivity) {
        val prefs = activity.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getLong(KEY_LAST_CHECK, 0L)
        if (System.currentTimeMillis() - last < DAY_MS) return
        activity.lifecycleScope.launch {
            // offline or up to date: nothing to show
            val release = runCatching { withContext(Dispatchers.IO) { checkForUpdate(activity) } }
                .getOrNull() ?: return@launch
            offer(activity, release)
        }
    }

    /** Button on the About screen: always checks, and says so when nothing is new. */
    fun checkNow(activity: ComponentActivity) {
        activity.lifecycleScope.launch {
            val result = runCatching { withContext(Dispatchers.IO) { checkForUpdate(activity) } }
            result.onFailure { Toast.makeText(activity, R.string.update_failed, Toast.LENGTH_LONG).show() }
            result.onSuccess { release ->
                if (release == null) Toast.makeText(activity, R.string.update_uptodate, Toast.LENGTH_SHORT).show()
                else offer(activity, release)
            }
        }
    }
}
