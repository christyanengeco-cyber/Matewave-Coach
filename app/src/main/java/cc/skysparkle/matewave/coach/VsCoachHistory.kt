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

    /** The two notes of the latest move pair: the player's move and the coach's reply. */
    data class CoachPair(val myPly: Int, val coachPly: Int, val mine: VsCoachNote?, val opponent: VsCoachNote?)

    /** Notes of the latest pair that has any note, skipping ones rejected by [allowed]. */
    fun lastPair(
        notes: List<VsCoachNote?>,
        plies: Int,
        startSide: PieceColor,
        playerColor: PieceColor,
        allowed: (VsCoachNote) -> Boolean
    ): CoachPair? {
        val last = minOf(plies - 1, notes.size - 1)
        var found = -1
        for (i in last downTo 0) {
            val n = notes.getOrNull(i)
            if (n != null && allowed(n)) {
                found = i
                break
            }
        }
        if (found < 0) return null
        val myPly = if (isPlayerPly(found, startSide, playerColor)) found
        else if (found > 0 && isPlayerPly(found - 1, startSide, playerColor)) found - 1
        else found
        val coachPly = if (myPly == found) found + 1 else found
        val mine = notes.getOrNull(myPly)?.takeIf {
            myPly != coachPly && isPlayerPly(myPly, startSide, playerColor) && allowed(it)
        }
        val opponent = notes.getOrNull(coachPly)?.takeIf {
            myPly != coachPly && !isPlayerPly(coachPly, startSide, playerColor) && allowed(it)
        }
        return CoachPair(myPly, coachPly, mine, opponent)
    }

    /**
     * Note the card shows: from the latest pair, the one the player picked ([pick] true = mine,
     * false = coach's, null = the newest), or null when that pair was dismissed ([dismissPly]).
     */
    fun cardNote(
        notes: List<VsCoachNote?>,
        plies: Int,
        startSide: PieceColor,
        playerColor: PieceColor,
        pick: Boolean?,
        dismissPly: Int,
        allowed: (VsCoachNote) -> Boolean
    ): VsCoachNote? {
        val pair = lastPair(notes, plies, startSide, playerColor, allowed) ?: return null
        val newestPly = maxOf(pair.mine?.ply ?: -1, pair.opponent?.ply ?: -1)
        if (newestPly <= dismissPly) return null
        return when (pick) {
            true -> pair.mine ?: pair.opponent
            false -> pair.opponent ?: pair.mine
            null -> if ((pair.opponent?.ply ?: -1) > (pair.mine?.ply ?: -1)) pair.opponent else pair.mine
        }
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
