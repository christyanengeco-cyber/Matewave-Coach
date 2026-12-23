package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Material
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceType

/** One short coaching note about the player's last move in the "Vs Coach" mode. */
data class VsCoachNote(
    /** 0-based ply of the move the note is about. */
    val ply: Int,
    val text: String,
    /** Stockfish's mark for the move, when the background analysis has already scored it. */
    val mark: MoveMark? = null,
    /** Engine's better move in SAN, when known. */
    val bestSan: String? = null
)

/**
 * Offline coach of the "Vs Coach" mode: a one-line comment written only from facts of the position,
 * plus the Stockfish mark when the background analysis already has it. It never searches, so the
 * game always goes on whether or not a note is produced.
 */
object VsCoachFeedback {

    fun note(
        ply: Int,
        before: Board,
        move: Move,
        after: Board,
        mark: MoveMark? = null,
        bestSan: String? = null,
        bookMove: Boolean = false
    ): VsCoachNote {
        val san = Notation.toSan(before, move)
        val captured = before.squares[move.to]
        val noMoves = ChessEngine.legalMoves(after).isEmpty()
        val mate = noMoves && ChessEngine.isInCheck(after, after.sideToMove)
        val check = !mate && ChessEngine.isInCheck(after, after.sideToMove)

        val verdict = when {
            mate -> "Checkmate with $san. Well finished!"
            mark != null -> markText(mark, san, bestSan)
            bookMove -> "$san is opening theory: develop your pieces and fight for the centre."
            captured != null || move.isEnPassant -> "$san wins ${article(captured?.type ?: PieceType.PAWN)}."
            move.promotion != null -> "$san promotes: a new piece decides the endgame."
            move.isCastleKingSide || move.isCastleQueenSide -> "$san castles: the king is safer and the rook joins."
            check -> "$san gives check: look for the follow-up."
            else -> quietText(ply)
        }

        // A sacrifice marked as best by the engine is not "hanging" anything: no warning then.
        val goodMark = mark != null && mark !in CoachMove.BAD_MARKS
        val warning = if (mate || goodMark) "" else bestOpponentCapture(after)?.let { (reply, net) ->
            if (net >= 3) " Watch out: ${Notation.toSan(after, reply)} can win material." else ""
        } ?: ""

        return VsCoachNote(ply, verdict + warning, mark, bestSan)
    }

    /**
     * The opponent's most profitable capture, with a one-exchange estimate of its net material
     * gain (a defended target only keeps the difference). Null when nothing can be taken.
     */
    private fun bestOpponentCapture(board: Board): Pair<Move, Int>? {
        var best: Pair<Move, Int>? = null
        for (reply in ChessEngine.legalMoves(board)) {
            val target = board.squares[reply.to] ?: continue
            val attacker = board.squares[reply.from] ?: continue
            val targetValue = Material.points(target.type)
            if (targetValue < 3 || targetValue <= (best?.second ?: 0)) continue
            val afterCapture = ChessEngine.applyMove(board, reply)
            val defended = ChessEngine.legalMoves(afterCapture).any { it.to == reply.to }
            val net = if (defended) targetValue - Material.points(attacker.type) else targetValue
            if (net > (best?.second ?: 0)) best = reply to net
        }
        return best
    }

    private fun markText(mark: MoveMark, san: String, bestSan: String?): String {
        val better = if (bestSan != null) " $bestSan was stronger." else ""
        return when (mark) {
            MoveMark.BRILLIANT -> "$san is brilliant: a sacrifice that keeps the win."
            MoveMark.GREAT -> "$san is great: the only move that keeps the advantage."
            MoveMark.BEST -> "$san is the engine's best move."
            MoveMark.EXCELLENT -> "$san is excellent."
            MoveMark.GOOD -> "$san is a good move."
            MoveMark.BOOK -> "$san is opening theory."
            MoveMark.INACCURACY -> "$san is an inaccuracy.$better"
            MoveMark.MISTAKE -> "$san is a mistake.$better"
            MoveMark.MISS -> "$san misses a chance.$better"
            MoveMark.BLUNDER -> "$san is a blunder.$better"
        }
    }

    private fun quietText(ply: Int): String = when (ply % 3) {
        0 -> "Quiet move. Ask what your opponent threatens now."
        1 -> "A calm move: improve your least active piece."
        else -> "Solid. Keep your king safe and your pieces coordinated."
    }

    private fun article(type: PieceType): String = "a ${pieceName(type)}"

    private fun pieceName(type: PieceType): String = when (type) {
        PieceType.PAWN -> "pawn"
        PieceType.KNIGHT -> "knight"
        PieceType.BISHOP -> "bishop"
        PieceType.ROOK -> "rook"
        PieceType.QUEEN -> "queen"
        PieceType.KING -> "king"
    }
}
