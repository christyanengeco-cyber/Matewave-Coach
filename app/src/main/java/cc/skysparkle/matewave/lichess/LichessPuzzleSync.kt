package cc.skysparkle.matewave.lichess

import android.content.Context
import cc.skysparkle.matewave.puzzles.Puzzle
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

    /** A puzzle from the Lichess API as the app's puzzle; the id stays negative to keep it apart. */
    fun toPuzzle(p: LichessPuzzle): Puzzle = Puzzle(
        id = -(p.id.hashCode() and 0x3fffffff) - 1,
        theme = themeOf(p.themes),
        fen = p.fen,
        solutionUci = p.solution,
        rating = p.rating,
        lichessId = p.id
    )

    /** The app's theme name for Lichess theme keys, for the puzzle title. */
    private fun themeOf(themes: List<String>): String {
        val map = linkedMapOf(
            "mateIn1" to "mate_in_1", "mateIn2" to "mate_in_2", "mateIn3" to "mate_in_3",
            "fork" to "fork", "pin" to "pin", "skewer" to "skewer", "discoveredAttack" to "discovered_attack",
            "hangingPiece" to "hanging_piece", "sacrifice" to "sacrifice", "deflection" to "deflection",
            "zugzwang" to "zugzwang", "trappedPiece" to "trapped_piece", "promotion" to "promotion",
            "attraction" to "attraction", "doubleCheck" to "double_check", "clearance" to "clearance",
            "enPassant" to "en_passant", "interference" to "interference", "xRayAttack" to "xray",
            "rookEndgame" to "rook_endgame", "pawnEndgame" to "pawn_endgame", "bishopEndgame" to "bishop_endgame",
            "knightEndgame" to "knight_endgame", "queenEndgame" to "queen_endgame"
        )
        for ((k, v) in map) if (k in themes) return v
        return "tactic"
    }
}
