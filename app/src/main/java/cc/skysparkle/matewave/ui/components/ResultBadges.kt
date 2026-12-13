package cc.skysparkle.matewave.ui.components

import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.PieceColor

/**
 * The badges on the kings: a plus on a king in check while the game goes on; at the end a
 * crown on the winner and the reason on the loser (mate, flag, clock), or a half on both kings
 * for a draw.
 */
fun resultBadges(
    board: Board,
    status: GameStatus,
    timedOutSide: PieceColor? = null,
    resignedSide: PieceColor? = null
): List<SquareBadge> {
    fun king(color: PieceColor): Int? = runCatching { board.kingSquare(color) }.getOrNull()?.takeIf { it in 0..63 }
    fun pair(loser: PieceColor?, loserRes: Int): List<SquareBadge> {
        if (loser == null) return emptyList()
        val winner = if (loser == PieceColor.WHITE) PieceColor.BLACK else PieceColor.WHITE
        return listOfNotNull(
            king(loser)?.let { SquareBadge(it, loserRes) },
            king(winner)?.let { SquareBadge(it, R.drawable.result_win) }
        )
    }
    return when (status) {
        GameStatus.ONGOING ->
            ChessEngine.checkedKingSquare(board)?.let { listOf(SquareBadge(it, R.drawable.result_check)) } ?: emptyList()
        GameStatus.CHECKMATE -> pair(board.sideToMove, R.drawable.result_mate)
        GameStatus.RESIGNATION -> pair(resignedSide, R.drawable.result_resign)
        GameStatus.TIMEOUT -> pair(timedOutSide, R.drawable.result_timeout)
        GameStatus.STALEMATE, GameStatus.DRAW_50_MOVES, GameStatus.DRAW_REPETITION, GameStatus.DRAW_MATERIAL,
        GameStatus.TIMEOUT_DRAW, GameStatus.DRAW_AGREEMENT ->
            listOfNotNull(king(PieceColor.WHITE), king(PieceColor.BLACK)).map { SquareBadge(it, R.drawable.result_draw) }
    }
}
