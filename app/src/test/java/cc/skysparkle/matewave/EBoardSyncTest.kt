package cc.skysparkle.matewave

import cc.skysparkle.matewave.eboard.BoardReading
import cc.skysparkle.matewave.eboard.EBoardState
import cc.skysparkle.matewave.eboard.EBoardSync
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Notation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EBoardSyncTest {
    private fun readingOf(board: Board, identities: Boolean): BoardReading {
        val pieces = Array(64) { board.pieceAt(it) }
        return if (identities) BoardReading.fromPieces(pieces) else BoardReading(BooleanArray(64) { pieces[it] != null }, null)
    }

    @Test
    fun findsTheMoveWithAndWithoutPieceIdentities() {
        val start = Board.startPosition()
        val e4 = Notation.fromSan(start, "e4")!!
        val after = ChessEngine.applyMove(start, e4)
        for (ids in listOf(true, false)) {
            val state = EBoardSync.compare(start, null, null, readingOf(after, ids), canMove = true)
            assertEquals(EBoardState.Played(e4), state)
        }
    }

    @Test
    fun asksToMakeTheOpponentsMove() {
        val start = Board.startPosition()
        val e4 = Notation.fromSan(start, "e4")!!
        val after = ChessEngine.applyMove(start, e4)
        val state = EBoardSync.compare(after, start, e4, readingOf(start, true), canMove = false)
        assertEquals(EBoardState.MakeMove(e4), state)
    }

    @Test
    fun castlingIsFoundFromTakenSquaresAlone() {
        val board = Board.fromFen("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1")
        val castle = Notation.fromSan(board, "O-O")!!
        val state = EBoardSync.compare(board, null, null, readingOf(ChessEngine.applyMove(board, castle), false), canMove = true)
        assertEquals(EBoardState.Played(castle), state)
    }

    @Test
    fun aDifferentPositionListsTheSquares() {
        val start = Board.startPosition()
        val odd = Board.fromFen("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPP1/RNBQKBNR w KQkq - 0 1")
        val state = EBoardSync.compare(start, null, null, readingOf(odd, true), canMove = false)
        assertTrue(state is EBoardState.Differs && 7 + 8 in state.squares)
    }
}
