package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.opposite

/** Pure move-index rules of the "Vs Coach" mode, where the player's move and the coach's reply are one step. */
object VsCoachHistory {

    /** Side that moves at [ply] (0-based) when the game started with [startSide] to move. */
    fun sideAt(ply: Int, startSide: PieceColor): PieceColor =
        if (ply % 2 == 0) startSide else startSide.opposite()

    /** True when [ply] is one of the player's moves. */
    fun isPlayerPly(ply: Int, startSide: PieceColor, playerColor: PieceColor): Boolean =
        sideAt(ply, startSide) == playerColor

    /** Index of the player's last move at or before [plies] moves played, or -1 when none. */
    fun lastPlayerPly(plies: Int, startSide: PieceColor, playerColor: PieceColor): Int =
        (plies - 1 downTo 0).firstOrNull { isPlayerPly(it, startSide, playerColor) } ?: -1

    /**
     * Note the card shows for a game of [plies] moves: with [confirmRead] the first note after
     * [readPly] (so unread notes queue up), otherwise the latest note unless the player dismissed
     * it ([dismissPly]). Notes rejected by [allowed] are skipped.
     */
    fun cardNote(
        notes: List<VsCoachNote?>,
        plies: Int,
        confirmRead: Boolean,
        readPly: Int,
        dismissPly: Int,
        allowed: (VsCoachNote) -> Boolean
    ): VsCoachNote? {
        val last = minOf(plies - 1, notes.size - 1)
        if (last < 0) return null
        if (confirmRead) {
            for (i in (readPly + 1).coerceAtLeast(0)..last) {
                val n = notes.getOrNull(i) ?: continue
                if (n.ply > readPly && allowed(n)) return n
            }
            return null
        }
        for (i in last downTo 0) {
            val n = notes.getOrNull(i) ?: continue
            return if (n.ply > dismissPly && allowed(n)) n else null
        }
        return null
    }

    /**
     * Ply an undo goes back to: before the player's last move, taking the coach's reply with it
     * when it already arrived. Null when there is no player move to take back.
     */
    fun undoPly(plies: Int, startSide: PieceColor, playerColor: PieceColor): Int? {
        if (plies <= 0) return null
        // Pre-move positions of the player are the plies where it is the player's turn.
        val last = lastPlayerPly(plies, startSide, playerColor)
        return last.takeIf { it >= 0 }
    }
}
