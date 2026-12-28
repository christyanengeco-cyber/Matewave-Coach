package cc.skysparkle.matewave.coach

import android.content.res.Resources
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Material
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceType
import cc.skysparkle.matewave.engine.opposite

/** One short coaching note in the "Vs Coach" mode; [alert] marks a warning that needs attention. */
data class VsCoachNote(
    /** 0-based ply of the move the note is about. */
    val ply: Int,
    val text: String,
    /** Stockfish's mark for the move, when the background analysis has already scored it. */
    val mark: MoveMark? = null,
    /** Engine's better move in SAN, when known. */
    val bestSan: String? = null,
    val alert: Boolean = false,
    /** True when the note is about the coach's move instead of the player's. */
    val opponent: Boolean = false
)

/**
 * Offline coach of the "Vs Coach" mode: a one-line comment written only from facts of the position,
 * plus the Stockfish mark when the background analysis already has it. It never searches, so the
 * game always goes on whether or not a note is produced. With [Resources] the note is localized;
 * without them it stays English.
 */
object VsCoachFeedback {

    fun note(
        ply: Int,
        before: Board,
        move: Move,
        after: Board,
        mark: MoveMark? = null,
        bestSan: String? = null,
        bookMove: Boolean = false,
        res: Resources? = null
    ): VsCoachNote {
        val san = Notation.toSan(before, move)
        val captured = before.squares[move.to]
        val noMoves = ChessEngine.legalMoves(after).isEmpty()
        val mate = noMoves && ChessEngine.isInCheck(after, after.sideToMove)
        val check = !mate && ChessEngine.isInCheck(after, after.sideToMove)

        val verdict = when {
            mate -> coachText(res, R.string.coach_text_vs_checkmate, "Checkmate with %1\$s. Well finished!", san)
            mark != null -> markText(mark, san, bestSan, res)
            bookMove -> coachText(
                res, R.string.coach_text_vs_book,
                "%1\$s is opening theory: develop your pieces and fight for the centre.", san
            )
            captured != null || move.isEnPassant -> coachText(
                res, R.string.coach_text_vs_capture, "%1\$s wins %2\$s.",
                san, article(captured?.type ?: PieceType.PAWN, res)
            )
            move.promotion != null -> coachText(
                res, R.string.coach_text_vs_promotion, "%1\$s promotes: a new piece decides the endgame.", san
            )
            move.isCastleKingSide || move.isCastleQueenSide -> coachText(
                res, R.string.coach_text_vs_castle, "%1\$s castles: the king is safer and the rook joins.", san
            )
            check -> coachText(res, R.string.coach_text_vs_check, "%1\$s gives check: look for the follow-up.", san)
            else -> quietText(ply, res)
        }

        // A sacrifice marked as best by the engine is not "hanging" anything: no warning then.
        val goodMark = mark != null && mark !in CoachMove.BAD_MARKS
        val warning = if (mate || goodMark) "" else bestOpponentCapture(after)?.let { (reply, net) ->
            if (net >= 3) {
                coachText(res, R.string.coach_text_vs_warning, " Watch out: %1\$s can win material.", Notation.toSan(after, reply))
            } else ""
        } ?: ""

        return VsCoachNote(ply, verdict + warning, mark, bestSan, alert = warning.isNotEmpty())
    }

    /**
     * The coach's own move: what it does to the player (check, capture) and what material it
     * threatens next, still offline and only from facts of the board.
     */
    fun opponentNote(
        ply: Int,
        before: Board,
        move: Move,
        after: Board,
        res: Resources? = null
    ): VsCoachNote {
        val san = Notation.toSan(before, move)
        val captured = before.squares[move.to]
        val noMoves = ChessEngine.legalMoves(after).isEmpty()
        val mate = noMoves && ChessEngine.isInCheck(after, after.sideToMove)
        val check = !mate && ChessEngine.isInCheck(after, after.sideToMove)

        val verdict = when {
            mate -> coachText(res, R.string.coach_text_vs_opp_mate, "Checkmate by the coach with %1\$s.", san)
            check -> coachText(
                res, R.string.coach_text_vs_opp_check,
                "The coach gives check with %1\$s: you need to respond.", san
            )
            captured != null || move.isEnPassant -> coachText(
                res, R.string.coach_text_vs_opp_capture, "The coach takes %1\$s.",
                article(captured?.type ?: PieceType.PAWN, res)
            )
            move.promotion != null -> coachText(
                res, R.string.coach_text_vs_opp_promotion,
                "The coach promotes with %1\$s: stop the new piece.", san
            )
            move.isCastleKingSide || move.isCastleQueenSide -> coachText(
                res, R.string.coach_text_vs_opp_castle,
                "%1\$s: the coach castles and brings the rook into play.", san
            )
            else -> coachText(
                res, R.string.coach_text_vs_opp_move,
                "The coach plays %1\$s: check what it threatens.", san
            )
        }

        // In check the reply is forced, so only look for a free capture when the player is not in check.
        val coachView = after.copy(sideToMove = before.sideToMove, enPassantTarget = null)
        val threat = if (mate || check) null else bestOpponentCapture(coachView)?.takeIf { it.second >= 3 }
        val warning = threat?.let { (reply, _) ->
            val target = after.squares[reply.to]?.type
            if (target == null) "" else coachText(
                res, R.string.coach_text_vs_opp_threat, " Watch out: %1\$s wins %2\$s.",
                Notation.toSan(coachView, reply), article(target, res)
            )
        } ?: ""
        val alert = mate || check || captured != null || threat != null
        return VsCoachNote(ply, verdict + warning, alert = alert, opponent = true)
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

    private fun markText(mark: MoveMark, san: String, bestSan: String?, res: Resources?): String {
        val better = if (bestSan != null) {
            coachText(res, R.string.coach_text_vs_better, " %1\$s was stronger.", bestSan)
        } else ""
        return when (mark) {
            MoveMark.BRILLIANT -> coachText(
                res, R.string.coach_text_vs_mark_brilliant, "%1\$s is brilliant: a sacrifice that keeps the win.", san
            )
            MoveMark.GREAT -> coachText(
                res, R.string.coach_text_vs_mark_great, "%1\$s is great: the only move that keeps the advantage.", san
            )
            MoveMark.BEST -> coachText(res, R.string.coach_text_vs_mark_best, "%1\$s is the engine's best move.", san)
            MoveMark.EXCELLENT -> coachText(res, R.string.coach_text_vs_mark_excellent, "%1\$s is excellent.", san)
            MoveMark.GOOD -> coachText(res, R.string.coach_text_vs_mark_good, "%1\$s is a good move.", san)
            MoveMark.BOOK -> coachText(res, R.string.coach_text_vs_mark_book, "%1\$s is opening theory.", san)
            MoveMark.INACCURACY -> coachText(
                res, R.string.coach_text_vs_mark_inaccuracy, "%1\$s is an inaccuracy.%2\$s", san, better
            )
            MoveMark.MISTAKE -> coachText(res, R.string.coach_text_vs_mark_mistake, "%1\$s is a mistake.%2\$s", san, better)
            MoveMark.MISS -> coachText(res, R.string.coach_text_vs_mark_miss, "%1\$s misses a chance.%2\$s", san, better)
            MoveMark.BLUNDER -> coachText(res, R.string.coach_text_vs_mark_blunder, "%1\$s is a blunder.%2\$s", san, better)
        }
    }

    private fun quietText(ply: Int, res: Resources?): String = when (ply % 3) {
        0 -> coachText(res, R.string.coach_text_vs_quiet_0, "Quiet move. Ask what your opponent threatens now.")
        1 -> coachText(res, R.string.coach_text_vs_quiet_1, "A calm move: improve your least active piece.")
        else -> coachText(res, R.string.coach_text_vs_quiet_2, "Solid. Keep your king safe and your pieces coordinated.")
    }

    private fun article(type: PieceType, res: Resources?): String =
        res?.getString(pieceRes(type)) ?: "a ${pieceName(type)}"

    private fun pieceRes(type: PieceType): Int = when (type) {
        PieceType.PAWN -> R.string.coach_text_piece_pawn
        PieceType.KNIGHT -> R.string.coach_text_piece_knight
        PieceType.BISHOP -> R.string.coach_text_piece_bishop
        PieceType.ROOK -> R.string.coach_text_piece_rook
        PieceType.QUEEN -> R.string.coach_text_piece_queen
        PieceType.KING -> R.string.coach_text_piece_king
    }

    private fun pieceName(type: PieceType): String = when (type) {
        PieceType.PAWN -> "pawn"
        PieceType.KNIGHT -> "knight"
        PieceType.BISHOP -> "bishop"
        PieceType.ROOK -> "rook"
        PieceType.QUEEN -> "queen"
        PieceType.KING -> "king"
    }
}
