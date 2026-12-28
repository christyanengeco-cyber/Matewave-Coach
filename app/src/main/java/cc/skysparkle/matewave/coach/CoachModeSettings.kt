package cc.skysparkle.matewave.coach

import android.content.Context

/** What the player wants to see after each move in the "Vs Coach" mode. Everything is on by default. */
data class CoachModePrefs(
    val evalBar: Boolean = true,
    val coachNote: Boolean = true,
    val opponentWarnings: Boolean = true,
    val moveClass: Boolean = true,
    val undoRedo: Boolean = true,
    val moveList: Boolean = true,
    /** Keep each note on screen until the player confirms reading it. */
    val confirmRead: Boolean = false
) {
    /** Stockfish is needed for the evaluation bar, the move classification and the upgraded coach note. */
    val engineNeeded: Boolean get() = evalBar || moveClass || coachNote
}

object CoachModeSettings {
    private const val PREFS = "coach_mode"
    private const val KEY_EVAL_BAR = "eval_bar"
    private const val KEY_COACH_NOTE = "coach_note"
    private const val KEY_OPPONENT_WARNINGS = "opponent_warnings"
    private const val KEY_MOVE_CLASS = "move_class"
    private const val KEY_UNDO_REDO = "undo_redo"
    private const val KEY_MOVE_LIST = "move_list"
    private const val KEY_CONFIRM_READ = "confirm_read"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context): CoachModePrefs {
        val p = prefs(context)
        return CoachModePrefs(
            evalBar = p.getBoolean(KEY_EVAL_BAR, true),
            coachNote = p.getBoolean(KEY_COACH_NOTE, true),
            opponentWarnings = p.getBoolean(KEY_OPPONENT_WARNINGS, true),
            moveClass = p.getBoolean(KEY_MOVE_CLASS, true),
            undoRedo = p.getBoolean(KEY_UNDO_REDO, true),
            moveList = p.getBoolean(KEY_MOVE_LIST, true),
            confirmRead = p.getBoolean(KEY_CONFIRM_READ, false)
        )
    }

    fun save(context: Context, prefs: CoachModePrefs) {
        prefs(context).edit()
            .putBoolean(KEY_EVAL_BAR, prefs.evalBar)
            .putBoolean(KEY_COACH_NOTE, prefs.coachNote)
            .putBoolean(KEY_OPPONENT_WARNINGS, prefs.opponentWarnings)
            .putBoolean(KEY_MOVE_CLASS, prefs.moveClass)
            .putBoolean(KEY_UNDO_REDO, prefs.undoRedo)
            .putBoolean(KEY_MOVE_LIST, prefs.moveList)
            .putBoolean(KEY_CONFIRM_READ, prefs.confirmRead)
            .apply()
    }
}
