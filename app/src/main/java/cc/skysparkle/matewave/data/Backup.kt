package cc.skysparkle.matewave.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A backup of the player's data in one JSON file: profile, rating, statistics, learning progress,
 * friends and settings. The device's own keys stay on the device, as does an unfinished game.
 */
object Backup {
    private const val FORMAT = "matewave-backup"
    private const val VERSION = 1
    private const val MAX_BYTES = 64 * 1024 * 1024
    private const val IMAGE_DIR = "friend_images"

    /** Settings that belong to this device, not to the player. */
    private val DEVICE_ONLY = setOf(
        "device_keys", "device_identity", "permission_requests", "rate_prompt",
        // The Lichess sign-in stays on this phone; its token is encrypted with a key that cannot leave it.
        "lichess_auth", "lichess_sync", "lichess_puzzles", "lichess_profile", "eboard", "coach_secrets"
    )

    private val SAFE_NAME = Regex("[A-Za-z0-9_.-]{1,100}")

    fun fileName(): String =
        "Matewave backup " + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) + ".json"

    fun write(context: Context, out: OutputStream) {
        val app = context.applicationContext
        val prefs = JSONObject()
        for (name in prefsNames(app)) {
            val values = JSONObject()
            for ((key, value) in app.getSharedPreferences(name, Context.MODE_PRIVATE).all) {
                val entry = when (value) {
                    is Boolean -> JSONObject().put("t", "b").put("v", value)
                    is Int -> JSONObject().put("t", "i").put("v", value)
                    is Long -> JSONObject().put("t", "l").put("v", value)
                    is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
                    is String -> JSONObject().put("t", "s").put("v", value)
                    is Set<*> -> JSONObject().put("t", "ss").put("v", JSONArray(value.map { it.toString() }))
                    else -> null
                } ?: continue
                values.put(key, entry)
            }
            prefs.put(name, values)
        }

        val files = JSONObject()
        File(app.filesDir, IMAGE_DIR).listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") }?.forEach {
            files.put(it.name, Base64.encodeToString(it.readBytes(), Base64.NO_WRAP))
        }

        val root = JSONObject()
            .put("format", FORMAT)
            .put("version", VERSION)
            .put("created", System.currentTimeMillis())
            .put("prefs", prefs)
            .put(IMAGE_DIR, files)
        out.write(root.toString().toByteArray(Charsets.UTF_8))
        out.flush()
    }

    /**
     * Replaces this device's data with the backup's. The whole file is checked before anything
     * is written; false if it is not a Matewave backup.
     */
    fun restore(context: Context, input: InputStream): Boolean {
        val app = context.applicationContext
        val bytes = input.readBytesLimited() ?: return false
        val parsed = runCatching { parse(String(bytes, Charsets.UTF_8)) }.getOrNull() ?: return false

        for (name in prefsNames(app)) {
            if (name !in parsed.prefs) app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit()
        }
        for ((name, values) in parsed.prefs) {
            val editor = app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
            for ((key, value) in values) {
                when (value) {
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is Long -> editor.putLong(key, value)
                    is Float -> editor.putFloat(key, value)
                    is String -> editor.putString(key, value)
                    is Set<*> -> editor.putStringSet(key, value.map { it.toString() }.toSet())
                }
            }
            editor.commit()
        }

        val dir = File(app.filesDir, IMAGE_DIR)
        dir.listFiles()?.forEach { it.delete() }
        if (parsed.images.isNotEmpty()) dir.mkdirs()
        for ((name, data) in parsed.images) File(dir, name).writeBytes(data)
        return true
    }

    /** Starts the app afresh, so every screen and setting reads the restored data. */
    fun restartApp(activity: Activity) {
        val launch = activity.packageManager.getLaunchIntentForPackage(activity.packageName) ?: return
        val component = launch.component ?: return
        activity.startActivity(Intent.makeRestartActivityTask(component))
        Runtime.getRuntime().exit(0)
    }

    private class Parsed(val prefs: Map<String, Map<String, Any>>, val images: Map<String, ByteArray>)

    private fun parse(text: String): Parsed? {
        val root = JSONObject(text)
        if (root.optString("format") != FORMAT || root.optInt("version", Int.MAX_VALUE) > VERSION) return null

        val prefs = LinkedHashMap<String, Map<String, Any>>()
        val prefsJson = root.getJSONObject("prefs")
        for (name in prefsJson.keys()) {
            if (!SAFE_NAME.matches(name) || name in DEVICE_ONLY) continue
            val valuesJson = prefsJson.getJSONObject(name)
            val values = LinkedHashMap<String, Any>()
            for (key in valuesJson.keys()) {
                val entry = valuesJson.getJSONObject(key)
                values[key] = when (entry.getString("t")) {
                    "b" -> entry.getBoolean("v")
                    "i" -> entry.getInt("v")
                    "l" -> entry.getLong("v")
                    "f" -> entry.getDouble("v").toFloat()
                    "s" -> entry.getString("v")
                    "ss" -> entry.getJSONArray("v").let { array -> (0 until array.length()).map { array.getString(it) }.toSet() }
                    else -> return null
                }
            }
            prefs[name] = values
        }

        val images = LinkedHashMap<String, ByteArray>()
        root.optJSONObject(IMAGE_DIR)?.let { files ->
            for (name in files.keys()) {
                if (!SAFE_NAME.matches(name) || name.startsWith(".")) continue
                images[name] = Base64.decode(files.getString(name), Base64.NO_WRAP)
            }
        }
        return Parsed(prefs, images)
    }

    private fun prefsNames(context: Context): List<String> =
        File(context.applicationInfo.dataDir, "shared_prefs").listFiles()
            ?.map { it.name }
            ?.filter { it.endsWith(".xml") }
            ?.map { it.removeSuffix(".xml") }
            ?.filter { SAFE_NAME.matches(it) && it !in DEVICE_ONLY }
            ?.sorted()
            .orEmpty()

    private fun InputStream.readBytesLimited(): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > MAX_BYTES) return null
        }
        return out.toByteArray()
    }
}
