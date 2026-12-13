package cc.skysparkle.matewave.lichess

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Results of Lichess puzzles solved in the app, sent to Lichess so they count for the puzzle
 * rating there. Results wait on the phone while there is no connection and go out in one batch.
 */
object LichessPuzzleSync {
    private const val PREFS = "lichess_puzzles"
    private const val KEY_QUEUE = "queue"
    private const val MAX_QUEUE = 500

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun record(context: Context, lichessId: String, win: Boolean) {
        if (!LichessAuth.signedIn(context)) return
        synchronized(this) {
            val arr = queue(context)
            arr.put(JSONObject().put("id", lichessId).put("win", win))
            val trimmed = JSONArray()
            for (i in maxOf(0, arr.length() - MAX_QUEUE) until arr.length()) trimmed.put(arr.get(i))
            prefs(context).edit().putString(KEY_QUEUE, trimmed.toString()).apply()
        }
        LichessAccount.launch { runCatching { flush(context.applicationContext) } }
    }

    fun pending(context: Context): Int = queue(context).length()

    private fun queue(context: Context): JSONArray =
        runCatching { JSONArray(prefs(context).getString(KEY_QUEUE, "[]")) }.getOrDefault(JSONArray())

    /** Sends what is waiting; keeps it for later if Lichess cannot be reached. */
    suspend fun flush(context: Context) {
        if (!LichessAuth.signedIn(context)) return
        val arr = synchronized(this) { queue(context) }
        if (arr.length() == 0) return
        val results = (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { PuzzleResult(it.optString("id"), it.optBoolean("win")) }
        }.filter { it.id.isNotEmpty() }
        results.chunked(50).forEach { LichessClient.solvePuzzles(context, it) }
        synchronized(this) {
            // Keep results added while sending.
            val now = queue(context)
            val rest = JSONArray()
            for (i in arr.length() until now.length()) rest.put(now.get(i))
            prefs(context).edit().putString(KEY_QUEUE, rest.toString()).apply()
        }
    }
}
