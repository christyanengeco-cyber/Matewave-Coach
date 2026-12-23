package cc.skysparkle.matewave.ai

import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import java.util.Random

/**
 * One rating scale for the computer opponent. Maia-2 has no level below 1100, so from 1100 up the
 * human-like net plays; below it the classic engine plays with a beginner's share of random moves.
 */
object OpponentLevel {
    const val MIN_ELO = 200
    const val MAX_ELO = 2000
    const val STEP = 100
    const val MAIA_MIN_ELO = 1100

    fun humanBot(elo: Int?): Boolean = elo != null && elo >= MAIA_MIN_ELO

    /** Chance of throwing the engine move away for a random legal one: 75% at 200, 15% at 1100. */
    fun blunderChance(elo: Int): Double {
        if (elo >= MAIA_MIN_ELO) return 0.0
        val t = ((MAIA_MIN_ELO - elo).toDouble() / (MAIA_MIN_ELO - MIN_ELO)).coerceIn(0.0, 1.0)
        return 0.15 + 0.60 * t
    }

    /** The move of the weakened engine: usually the engine's, sometimes any legal move. */
    fun weakMove(board: Board, elo: Int, engineMove: Move?, random: Random): Move? {
        val legal = ChessEngine.legalMoves(board)
        if (legal.isEmpty()) return null
        if (legal.size == 1) return legal.first()
        if (random.nextDouble() >= blunderChance(elo)) return engineMove ?: legal[random.nextInt(legal.size)]
        return legal[random.nextInt(legal.size)]
    }

    /**
     * How long the computer "thinks" before answering: a random 35-100% of the chosen maximum,
     * scaled up when many moves are legal (a hard position) and kept within 1-30 s.
     */
    fun delayMillis(maxSeconds: Int, legalMoves: Int, random: Random): Long {
        if (maxSeconds <= 0) return 0
        val jitter = 0.35 + 0.65 * random.nextDouble()
        val complexity = 0.5 + 0.5 * (legalMoves.coerceIn(0, 40) / 40.0)
        val seconds = (maxSeconds * jitter * complexity).coerceIn(1.0, 30.0)
        return (seconds * 1000).toLong()
    }
}
