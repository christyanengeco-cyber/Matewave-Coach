package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.analysis.MoveMark

/**
 * Rules of a "play a stretch of the game" lesson. The first user move is the critical one from
 * the reviewed game. A good first move gets 2 more user moves (praise and stop); a mistake lets
 * the player keep going up to [MAX_USER_MOVES] user moves, or until the bad consequence is clear
 * (winning chance dropped [TROUBLE_DROP] points), and then the lesson stops to explain it.
 */
object ArenaPlay {

    const val MAX_USER_MOVES = 7
    const val MIN_TROUBLE_MOVES = 3
    const val GOOD_MOVE_LOSS = 5.0
    const val TROUBLE_MOVE_LOSS = 8.0
    const val TROUBLE_DROP = 15.0
    const val GOOD_FINISH_MOVES = 3

    fun isGoodMove(uci: String, bestUci: String, lossPct: Double?): Boolean =
        uci == bestUci || (lossPct != null && lossPct < GOOD_MOVE_LOSS)

    fun isTroubleMove(lossPct: Double?, mark: MoveMark?): Boolean =
        (lossPct != null && lossPct >= TROUBLE_MOVE_LOSS) ||
            mark == MoveMark.BLUNDER || mark == MoveMark.MISTAKE || mark == MoveMark.MISS || mark == MoveMark.INACCURACY

    fun shouldFinish(
        userMoves: Int,
        trouble: Boolean,
        baselineWin: Double?,
        currentWin: Double?,
        gameOver: Boolean
    ): Boolean {
        if (gameOver) return true
        if (!trouble) return userMoves >= GOOD_FINISH_MOVES
        if (userMoves >= MAX_USER_MOVES) return true
        if (userMoves >= MIN_TROUBLE_MOVES && baselineWin != null && currentWin != null &&
            baselineWin - currentWin >= TROUBLE_DROP
        ) return true
        return false
    }

    data class OpponentChoice(val uci: String?, val realIndex: Int, val offScript: Boolean)

    /**
     * Hybrid opponent: while the user repeats the real game move, the opponent repeats the real
     * reply from [realLine] (the user's move at [realIndex] is realLine[realIndex]). Once the user
     * deviates, or the real line ends, the engine's best move ([engineBestUci]) replies instead.
     */
    fun opponentMove(
        userPlayedUci: String,
        realIndex: Int,
        realLine: List<String>,
        offScript: Boolean,
        engineBestUci: String?
    ): OpponentChoice {
        if (!offScript && userPlayedUci == realLine.getOrNull(realIndex)) {
            val replyIndex = realIndex + 1
            val reply = realLine.getOrNull(replyIndex)
            if (reply != null) return OpponentChoice(reply, replyIndex + 1, offScript = false)
        }
        return OpponentChoice(engineBestUci, realIndex, offScript = true)
    }
}
