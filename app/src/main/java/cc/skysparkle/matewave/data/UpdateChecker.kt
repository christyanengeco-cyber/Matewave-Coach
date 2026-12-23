package cc.skysparkle.matewave.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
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
    private const val COOLDOWN_MS = 6 * 60 * 60 * 1000L

    data class Release(val tag: String, val url: String)

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The last release seen, without touching the network. */
    fun cached(context: Context): Release? {
        val prefs = prefs(context)
        val tag = prefs.getString(KEY_TAG, null) ?: return null
        return Release(tag, prefs.getString(KEY_URL, null) ?: RELEASES_PAGE)
    }

    /** The newest published release, from the cache when it was checked recently. */
    suspend fun check(context: Context, force: Boolean = false): Release? {
        val prefs = prefs(context)
        val last = prefs.getLong(KEY_CHECKED, 0L)
        if (!force && System.currentTimeMillis() - last < COOLDOWN_MS) return cached(context)
        val release = withContext(Dispatchers.IO) { fetch() } ?: return cached(context)
        prefs.edit()
            .putLong(KEY_CHECKED, System.currentTimeMillis())
            .putString(KEY_TAG, release.tag)
            .putString(KEY_URL, release.url)
            .apply()
        return release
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
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val array = JSONArray(body)
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                if (item.optBoolean("draft")) continue
                val tag = item.optString("tag_name").takeIf { it.isNotBlank() } ?: continue
                val url = item.optString("html_url").takeIf { it.isNotBlank() } ?: continue
                return Release(tag, url)
            }
            null
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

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
