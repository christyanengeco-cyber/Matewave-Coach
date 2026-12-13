package cc.skysparkle.matewave.data

import android.content.Context

/** An unfinished game between two people on one phone. */
data class SavedLocalGame(
    /** Moves from the standard start in UCI, space separated. */
    val movesUci: String,
    val initialSeconds: Int,
    val incrementSeconds: Int,
    val whiteMillis: Long = -1,
    val blackMillis: Long = -1
)

/**
 * Keeps the game played on one phone, so it can be continued later like a game against the AI.
 * It also remembers which of the two saved games was played last, for the Continue card.
 */
object LocalGameStore {
    private const val PREFS = "local_game"
    private const val KEY_MOVES = "moves"
    private const val KEY_INITIAL = "initial_seconds"
    private const val KEY_INCREMENT = "increment_seconds"
    private const val KEY_WHITE_MS = "white_ms"
    private const val KEY_BLACK_MS = "black_ms"
    private const val KEY_LATEST_LOCAL = "latest_is_local"

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(context: Context, game: SavedLocalGame) {
        prefs(context).edit()
            .putString(KEY_MOVES, game.movesUci)
            .putInt(KEY_INITIAL, game.initialSeconds)
            .putInt(KEY_INCREMENT, game.incrementSeconds)
            .putLong(KEY_WHITE_MS, game.whiteMillis)
            .putLong(KEY_BLACK_MS, game.blackMillis)
            .putBoolean(KEY_LATEST_LOCAL, true)
            .apply()
    }

    fun load(context: Context): SavedLocalGame? {
        val p = prefs(context)
        if (!p.contains(KEY_MOVES)) return null
        return SavedLocalGame(
            movesUci = p.getString(KEY_MOVES, "") ?: "",
            initialSeconds = p.getInt(KEY_INITIAL, Int.MAX_VALUE),
            incrementSeconds = p.getInt(KEY_INCREMENT, 0),
            whiteMillis = p.getLong(KEY_WHITE_MS, -1),
            blackMillis = p.getLong(KEY_BLACK_MS, -1)
        )
    }

    fun clear(context: Context) {
        prefs(context).edit()
            .remove(KEY_MOVES).remove(KEY_INITIAL).remove(KEY_INCREMENT)
            .remove(KEY_WHITE_MS).remove(KEY_BLACK_MS)
            .putBoolean(KEY_LATEST_LOCAL, false)
            .apply()
    }

    /** Whether the game on one phone was played after the saved game against the AI. */
    fun latestIsLocal(context: Context): Boolean = prefs(context).getBoolean(KEY_LATEST_LOCAL, false)

    /** A game against the AI was just played: it becomes the one to continue. */
    fun markAiLatest(context: Context) {
        prefs(context).edit().putBoolean(KEY_LATEST_LOCAL, false).apply()
    }
}
