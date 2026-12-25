package cc.skysparkle.matewave.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/**
 * Looks for a newer release of this fork on GitHub, so the app can say an update exists.
 * The answer is cached and the network is only asked again after [COOLDOWN_MS].
 *
 * shortcut: one fork URL and a version comparison by numbers, update when the fork moves.
 */
object UpdateChecker {
    const val RELEASES_PAGE = "https://github.com/christyanengeco-cyber/Matewave-Coach/releases"
    private const val RELEASES_API = "https://api.github.com/repos/christyanengeco-cyber/Matewave-Coach/releases?per_page=5"
    private const val PREFS = "update_check"
    private const val KEY_CHECKED = "checked_at"
    private const val KEY_TAG = "latest_tag"
    private const val KEY_URL = "latest_url"
    private const val KEY_APK = "latest_apk"
    private const val KEY_DISMISSED = "dismissed_tag"
    private const val COOLDOWN_MS = 15 * 60 * 1000L

    /** [apkUrl] is the release's APK asset, or null when the release has no APK attached. */
    data class Release(val tag: String, val url: String, val apkUrl: String? = null)

    private val _latest = MutableStateFlow<Release?>(null)

    /** The newest release found, for the screens that show the notice. */
    val latest: StateFlow<Release?> = _latest

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The last release seen, without touching the network. */
    fun cached(context: Context): Release? {
        val prefs = prefs(context)
        val tag = prefs.getString(KEY_TAG, null) ?: return null
        return Release(
            tag = tag,
            url = prefs.getString(KEY_URL, null) ?: RELEASES_PAGE,
            apkUrl = prefs.getString(KEY_APK, null)?.takeIf { it.isNotBlank() }
        )
    }

    /** The newest published release, from the cache when it was checked recently. */
    suspend fun check(context: Context, force: Boolean = false): Release? {
        val prefs = prefs(context)
        val last = prefs.getLong(KEY_CHECKED, 0L)
        if (!force && System.currentTimeMillis() - last < COOLDOWN_MS) {
            return cached(context)?.also { _latest.value = it }
        }
        val release = withContext(Dispatchers.IO) { fetch() }
            ?: return cached(context)?.also { _latest.value = it }
        prefs.edit()
            .putLong(KEY_CHECKED, System.currentTimeMillis())
            .putString(KEY_TAG, release.tag)
            .putString(KEY_URL, release.url)
            .putString(KEY_APK, release.apkUrl)
            .apply()
        _latest.value = release
        return release
    }

    fun installedVersion(context: Context): String = runCatching {
        val manager = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageInfo(context.packageName, 0)
        }
        info.versionName.orEmpty()
    }.getOrDefault("")

    /** A release newer than the installed app that the player did not dismiss yet. */
    fun updateAvailable(context: Context): Release? {
        val release = _latest.value ?: cached(context) ?: return null
        if (!isNewer(release.tag, installedVersion(context))) return null
        if (prefs(context).getString(KEY_DISMISSED, null) == release.tag) return null
        return release
    }

    /** Hides the notice for this release until a newer one appears. */
    fun dismiss(context: Context, tag: String) {
        prefs(context).edit().putString(KEY_DISMISSED, tag).apply()
    }

    private fun fetch(): Release? = runCatching {
        val connection = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Matewave-Coach")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return null
            parseReleases(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    /** Newest non-draft release in the GitHub API JSON, including the first APK asset if any. */
    internal fun parseReleases(body: String): Release? {
        val array = JSONArray(body)
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            if (item.optBoolean("draft")) continue
            val tag = item.optString("tag_name").takeIf { it.isNotBlank() } ?: continue
            val url = item.optString("html_url").takeIf { it.isNotBlank() } ?: continue
            val assets = item.optJSONArray("assets")
            var apkUrl: String? = null
            if (assets != null) {
                for (j in 0 until assets.length()) {
                    val asset = assets.optJSONObject(j) ?: continue
                    val name = asset.optString("name")
                    val download = asset.optString("browser_download_url")
                    if (name.endsWith(".apk", ignoreCase = true) && download.isNotBlank()) {
                        apkUrl = download
                        break
                    }
                }
            }
            return Release(tag, url, apkUrl)
        }
        return null
    }

    /** True when [tag] (e.g. "v2.1.1-coach") is newer than the installed [versionName]. */
    fun isNewer(tag: String, versionName: String): Boolean {
        val newer = versionParts(tag)
        val installed = versionParts(versionName)
        for (i in 0 until maxOf(newer.size, installed.size)) {
            val a = newer.getOrElse(i) { 0 }
            val b = installed.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun versionParts(version: String): List<Int> =
        Regex("\\d+").findAll(version.removePrefix("v").substringBefore('-'))
            .map { it.value.toIntOrNull() ?: 0 }
            .toList()
}
