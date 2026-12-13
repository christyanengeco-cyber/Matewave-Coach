package cc.skysparkle.matewave.puzzles

import android.content.Context
import cc.skysparkle.matewave.R
import org.json.JSONObject

/** The three puzzle paths of 100 levels each, from beginner tactics to hard combinations. */
enum class PuzzlePath(val key: String, val titleRes: Int, val rangeRes: Int, val pieceRes: Int) {
    EASY("easy", R.string.puzzle_path_easy, R.string.puzzle_path_easy_range, R.drawable.path_piece_pawn),
    MEDIUM("medium", R.string.puzzle_path_medium, R.string.puzzle_path_medium_range, R.drawable.path_piece_rook),
    HARD("hard", R.string.puzzle_path_hard, R.string.puzzle_path_hard_range, R.drawable.path_piece_queen)
}

/**
 * Levels of the puzzle paths and how far the player got. Each level is one puzzle, picked so the
 * rating rises evenly along the path and the themes keep changing (assets/puzzle_paths.json).
 * A level opens once the one before it is solved.
 */
object PuzzlePaths {
    const val LEVELS = 100
    private const val PREFS = "puzzle_paths"

    @Volatile
    private var cached: Map<PuzzlePath, List<Int>>? = null

    private fun levels(context: Context): Map<PuzzlePath, List<Int>> {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val json = context.assets.open("puzzle_paths.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
            val root = JSONObject(json)
            val result = PuzzlePath.entries.associateWith { path ->
                val ids = root.optJSONArray(path.key)
                if (ids == null) emptyList() else (0 until ids.length()).map { ids.getInt(it) }
            }
            cached = result
            return result
        }
    }

    /** The puzzle of [level] (1-based) on [path], or null if there is none. */
    fun puzzle(context: Context, path: PuzzlePath, level: Int): Puzzle? {
        val id = levels(context)[path]?.getOrNull(level - 1) ?: return null
        return PuzzleRepository.byId(context, id)
    }

    fun levelCount(context: Context, path: PuzzlePath): Int = levels(context)[path]?.size ?: 0

    /** How many levels of [path] are solved; the next one is the current level. */
    fun solved(context: Context, path: PuzzlePath): Int =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(path.key, 0)

    fun isOpen(context: Context, path: PuzzlePath, level: Int): Boolean = level <= solved(context, path) + 1

    /** Records a solved level; solving an earlier level again changes nothing. */
    fun markSolved(context: Context, path: PuzzlePath, level: Int) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (level > prefs.getInt(path.key, 0)) prefs.edit().putInt(path.key, level).apply()
    }
}
