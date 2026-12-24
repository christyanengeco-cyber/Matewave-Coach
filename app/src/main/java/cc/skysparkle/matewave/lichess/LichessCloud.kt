package cc.skysparkle.matewave.lichess

import android.content.Context
import cc.skysparkle.matewave.analysis.EngineEval
import cc.skysparkle.matewave.analysis.EngineLine
import cc.skysparkle.matewave.analysis.EngineScore
import cc.skysparkle.matewave.analysis.MoveClassifier
import cc.skysparkle.matewave.analysis.PositionScore
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.PieceColor

/**
 * Lichess's cloud evaluations: deep analysis already stored for many positions, mostly openings
 * and well-known lines. Used only to review finished games, never while one is played. A
 * position Lichess does not know, or any error, falls back to Stockfish on the phone.
 */
object LichessCloud {
    private val cache = object : LinkedHashMap<String, PositionScore?>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PositionScore?>?) = size > 2000
    }

    /** Set after Lichess said "too many requests"; the cloud is left alone for a while. */
    @Volatile private var pausedUntil = 0L

    suspend fun score(context: Context, board: Board): PositionScore? {
        if (!LichessSettings.enabled(context)) return null
        if (System.currentTimeMillis() < pausedUntil) return null
        val fen = board.toFen()
        synchronized(cache) { if (cache.containsKey(fen)) return cache[fen] }
        val json = try {
            LichessClient.cloudEval(context, fen)
        } catch (e: LichessError) {
            if (e.code == 429) pausedUntil = System.currentTimeMillis() + 60_000
            return null
        } catch (e: Exception) {
            return null
        }
        val result = json?.optJSONArray("pvs")?.let { pvs ->
            // Cloud scores are from White's side; the analysis wants the side to move.
            val sign = if (board.sideToMove == PieceColor.WHITE) 1 else -1
            fun scoreAt(i: Int): EngineScore? {
                val pv = pvs.optJSONObject(i) ?: return null
                return when {
                    pv.has("mate") && !pv.isNull("mate") -> EngineScore(null, pv.optInt("mate") * sign)
                    pv.has("cp") && !pv.isNull("cp") -> EngineScore(pv.optInt("cp") * sign, null)
                    else -> null
                }
            }
            val best = scoreAt(0) ?: return@let null
            // The cloud's moves are UCI from the side to move (castling may be e1h1), so replay
            // them to get the PV in the app's own UCI (needed by the review's SAN conversion).
            fun lineOf(index: Int): List<String> {
                val moves = pvs.optJSONObject(index)?.optString("moves").orEmpty()
                if (moves.isBlank()) return emptyList()
                return LichessMoves.replay(board, moves).moves.map { it.toUci() }
            }
            val bestLine = lineOf(0)
            val secondPv = lineOf(1)
            val bestMove = bestLine.firstOrNull()
                ?: normalizeCastling(board, pvs.optJSONObject(0)?.optString("moves")?.substringBefore(' ')?.takeIf { it.length >= 4 })
            val pv = bestLine.take(cc.skysparkle.matewave.analysis.GameReview.PV_PLIES)
            val alts = if (secondPv.isEmpty()) emptyList() else listOf(EngineLine(scoreAt(1), secondPv.take(cc.skysparkle.matewave.analysis.GameReview.PV_PLIES)))
            MoveClassifier.scoreOf(EngineEval(bestMove, best, scoreAt(1), pv, 0, alts))
        }
        synchronized(cache) { cache[fen] = result }
        return result
    }

    /** Lichess may write castling as the king taking its rook (e1h1); the app uses e1g1. */
    private fun normalizeCastling(board: Board, uci: String?): String? {
        if (uci == null) return null
        return cc.skysparkle.matewave.lichess.LichessMoves.fromUci(board, uci)?.toUci() ?: uci
    }
}
