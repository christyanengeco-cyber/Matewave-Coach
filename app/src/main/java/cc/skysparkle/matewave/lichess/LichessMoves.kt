package cc.skysparkle.matewave.lichess

import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceType

/** Reading Lichess's move lists into the app's own boards and moves. */
object LichessMoves {
    /** The legal move written as UCI, also when castling is written king-takes-rook (e1h1). */
    fun fromUci(board: Board, uci: String): Move? {
        Notation.fromUci(board, uci)?.let { return it }
        if (uci.length < 4) return null
        val from = runCatching { Move.squareFromName(uci.substring(0, 2)) }.getOrNull() ?: return null
        val to = runCatching { Move.squareFromName(uci.substring(2, 4)) }.getOrNull() ?: return null
        val piece = board.pieceAt(from) ?: return null
        val target = board.pieceAt(to)
        if (piece.type != PieceType.KING || target?.type != PieceType.ROOK || target.color != piece.color) return null
        val kingSide = to % 8 > from % 8
        return ChessEngine.legalMovesFrom(board, from).firstOrNull { if (kingSide) it.isCastleKingSide else it.isCastleQueenSide }
    }

    /** The board Lichess starts a game from: "startpos" or a FEN. */
    fun initialBoard(initialFen: String?): Board =
        if (initialFen.isNullOrBlank() || initialFen == "startpos") Board.startPosition()
        else runCatching { Board.fromFen(initialFen) }.getOrElse { Board.startPosition() }

    /**
     * Plays a space-separated UCI move list from [start]: every board, the moves and their SAN.
     * Stops at the first move that cannot be read.
     */
    fun replay(start: Board, uciMoves: String): Replay {
        val boards = arrayListOf(start)
        val moves = ArrayList<Move>()
        val sans = ArrayList<String>()
        for (uci in uciMoves.split(' ').filter { it.isNotBlank() }) {
            val board = boards.last()
            val move = fromUci(board, uci) ?: break
            sans.add(Notation.toSan(board, move))
            moves.add(move)
            boards.add(ChessEngine.applyMove(board, move))
        }
        return Replay(boards, moves, sans)
    }

    data class Replay(val boards: List<Board>, val moves: List<Move>, val sans: List<String>) {
        val board: Board get() = boards.last()
    }
}
