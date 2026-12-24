package cc.skysparkle.matewave.analysis

import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Material
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.PieceType
import kotlin.math.exp

/** How good a played move was, with the badge shown for it. */
enum class MoveMark(val badgeRes: Int) {
    BRILLIANT(R.drawable.move_brilliant),
    GREAT(R.drawable.move_great),
    BEST(R.drawable.move_best),
    EXCELLENT(R.drawable.move_excellent),
    GOOD(R.drawable.move_good),
    BOOK(R.drawable.move_book),
    INACCURACY(R.drawable.move_inaccuracy),
    MISTAKE(R.drawable.move_mistake),
    MISS(R.drawable.move_miss),
    BLUNDER(R.drawable.move_blunder)
}

/**
 * Engine view of one position: the best move for the side to move and how winning the best
 * and second best lines are for that side, in percent. A finished game has no best move.
 */
data class PositionScore(
    val bestMove: String?,
    val bestWin: Double,
    val secondWin: Double?,
    /** Principal variation of the best line from this position, in UCI moves. */
    val pv: List<String> = emptyList(),
    val depth: Int = 0,
    /** Next-best engine lines (multipv 2 and 3), best first. */
    val alts: List<EngineLine> = emptyList()
)

/**
 * Marks moves by how much of the mover's winning chance they gave away, measured as in Lichess
 * (win percentage from centipawns), with the extra marks chess.com players know.
 */
object MoveClassifier {

    fun winPercent(score: EngineScore?): Double {
        if (score == null) return 50.0
        score.mate?.let { return if (it > 0) 100.0 else 0.0 }
        val cp = (score.cp ?: 0).coerceIn(-1000, 1000)
        return 50.0 + 50.0 * (2.0 / (1.0 + exp(-0.00368208 * cp)) - 1.0)
    }

    fun scoreOf(eval: EngineEval): PositionScore =
        PositionScore(eval.bestMove, winPercent(eval.best), eval.second?.let { winPercent(it) }, eval.pv, eval.depth, eval.alts)

    /**
     * [before] is the position the move was played in, [after] the one it led to; for a game
     * that ended with the move, [afterWinForMover] replaces the engine view of [after].
     */
    fun classify(
        board: Board,
        move: Move,
        before: PositionScore,
        after: PositionScore?,
        afterWinForMover: Double?,
        inBook: Boolean,
        previous: MoveMark?
    ): MoveMark? {
        if (inBook) return MoveMark.BOOK
        val moverAfter = afterWinForMover ?: after?.let { 100.0 - it.bestWin } ?: return null
        val loss = (before.bestWin - moverAfter).coerceAtLeast(0.0)
        val isBest = move.toUci() == before.bestMove || loss < 0.5

        if (loss < 2.0 && moverAfter >= 50.0 && before.bestWin < 97.0 && isSacrifice(board, move)) {
            return MoveMark.BRILLIANT
        }
        if (isBest) {
            val second = before.secondWin
            // The only move that keeps the game, not a plain finish of an already won one.
            val onlyMove = second != null && before.bestWin - second >= 20.0
            return if (onlyMove && moverAfter >= 40.0 && before.bestWin < 97.0) {
                MoveMark.GREAT
            } else {
                MoveMark.BEST
            }
        }
        val mark = when {
            loss < 2.0 -> MoveMark.EXCELLENT
            loss < 10.0 -> MoveMark.GOOD
            loss < 20.0 -> MoveMark.INACCURACY
            loss < 30.0 -> MoveMark.MISTAKE
            else -> MoveMark.BLUNDER
        }
        // The opponent had just gone wrong and the chance was let slip.
        val opponentErred = previous == MoveMark.MISTAKE || previous == MoveMark.BLUNDER
        if (opponentErred && (mark == MoveMark.INACCURACY || mark == MoveMark.MISTAKE)) return MoveMark.MISS
        return mark
    }

    /** A piece left where the opponent can take it for less than it is worth. */
    private fun isSacrifice(board: Board, move: Move): Boolean {
        val piece = board.pieceAt(move.from) ?: return false
        val type = move.promotion ?: piece.type
        if (type == PieceType.PAWN || type == PieceType.KING) return false
        val value = Material.points(type)
        val captured = if (move.isEnPassant) 1 else board.pieceAt(move.to)?.let { Material.points(it.type) } ?: 0
        if (value - captured < 2) return false

        val after = ChessEngine.applyMove(board, move)
        val takers = ChessEngine.legalMoves(after).filter { it.to == move.to }
        if (takers.isEmpty()) return false
        val cheapest = takers.minOf { m -> after.pieceAt(m.from)?.let { Material.points(it.type) } ?: 0 }
        val defended = ChessEngine.isSquareAttacked(after, move.to, piece.color)
        return !defended || cheapest < value
    }
}
