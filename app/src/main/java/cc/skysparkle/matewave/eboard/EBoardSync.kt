package cc.skysparkle.matewave.eboard

import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.PieceType

/** How the physical board compares with the game on screen. */
sealed interface EBoardState {
    /** Both show the same position. */
    data object InSync : EBoardState

    /** The player made this move on the board. */
    data class Played(val move: Move) : EBoardState

    /** The opponent's move (the app's, the AI's or from Lichess) still has to be made on the board. */
    data class MakeMove(val move: Move) : EBoardState

    /** The board differs from the screen on these squares. */
    data class Differs(val squares: Set<Int>) : EBoardState
}

/** Compares what the board reports with the game, and finds the move the player made on it. */
object EBoardSync {
    fun matches(board: Board, reading: BoardReading): Boolean {
        val pieces = reading.pieces
        for (sq in 0 until 64) {
            val p = board.pieceAt(sq)
            if (pieces != null) {
                if (p != pieces[sq]) return false
            } else if ((p != null) != reading.occupied[sq]) return false
        }
        return true
    }

    private fun occupancyMatches(board: Board, reading: BoardReading): Boolean =
        (0 until 64).all { (board.pieceAt(it) != null) == reading.occupied[it] }

    /**
     * [board] is the game now, [previous] the position before its last move [lastMove];
     * [canMove] is true while it is the player's turn to move on the board.
     */
    fun compare(board: Board, previous: Board?, lastMove: Move?, reading: BoardReading, canMove: Boolean): EBoardState {
        if (matches(board, reading)) return EBoardState.InSync
        if (canMove) {
            val legal = ChessEngine.legalMoves(board)
            val exact = legal.filter { matches(ChessEngine.applyMove(board, it), reading) }
            pick(exact)?.let { return EBoardState.Played(it) }
            // A board that only sees taken squares, or a promotion to a piece it reads wrongly.
            val loose = legal.filter { occupancyMatches(ChessEngine.applyMove(board, it), reading) }
            if (loose.map { it.from to it.to }.distinct().size == 1) pick(loose)?.let { return EBoardState.Played(it) }
        }
        if (previous != null && lastMove != null && matches(previous, reading)) return EBoardState.MakeMove(lastMove)
        val differs = HashSet<Int>()
        for (sq in 0 until 64) {
            val p = board.pieceAt(sq)
            val same = if (reading.pieces != null) p == reading.pieces[sq] else (p != null) == reading.occupied[sq]
            if (!same) differs.add(sq)
        }
        return EBoardState.Differs(differs)
    }

    /** One move among those that fit; a promotion becomes a queen unless the board shows otherwise. */
    private fun pick(moves: List<Move>): Move? {
        if (moves.isEmpty()) return null
        if (moves.size == 1) return moves.first()
        return moves.firstOrNull { it.promotion == PieceType.QUEEN } ?: moves.first()
    }
}
