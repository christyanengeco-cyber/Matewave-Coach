package cc.skysparkle.matewave

import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.VsCoachFeedback
import cc.skysparkle.matewave.coach.VsCoachNote
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VsCoachFeedbackTest {

    private fun play(vararg sans: String): Board {
        var board = Board.startPosition()
        for (san in sans) {
            val move = Notation.fromSan(board, san) ?: error("illegal move $san")
            board = ChessEngine.applyMove(board, move)
        }
        return board
    }

    private fun noteAfter(
        before: Board,
        from: String,
        to: String,
        mark: MoveMark? = null,
        bestSan: String? = null,
        book: Boolean = false
    ): VsCoachNote {
        val fromSquare = Move.squareFromName(from)
        val toSquare = Move.squareFromName(to)
        val move = ChessEngine.legalMovesFrom(before, fromSquare).first { it.to == toSquare }
        return VsCoachFeedback.note(0, before, move, ChessEngine.applyMove(before, move), mark, bestSan, book)
    }

    @Test
    fun `checkmate is praised`() {
        val board = play("f3", "e5", "g4")
        val note = noteAfter(board, "d8", "h4")
        assertTrue(note.text, note.text.startsWith("Checkmate"))
    }

    @Test
    fun `book move is named`() {
        val note = noteAfter(Board.startPosition(), "e2", "e4", book = true)
        assertTrue(note.text, note.text.contains("opening theory"))
    }

    @Test
    fun `hanging piece is warned`() {
        val board = Board.fromFen("4k3/8/8/3q4/4N3/8/P7/4K3 w - - 0 1")
        val note = noteAfter(board, "a2", "a3")
        assertTrue(note.text, note.text.contains("Watch out"))
        assertTrue(note.text, note.text.contains("Qxe4"))
    }

    @Test
    fun `engine mark wins over the heuristic`() {
        val note = noteAfter(Board.startPosition(), "g1", "f3", mark = MoveMark.BLUNDER, bestSan = "e4")
        assertTrue(note.text, note.text.contains("blunder"))
        assertTrue(note.text, note.text.contains("e4 was stronger"))
        assertEquals(MoveMark.BLUNDER, note.mark)
    }

    @Test
    fun `quiet move still gets a note`() {
        val note = noteAfter(Board.startPosition(), "a2", "a3")
        assertTrue(note.text.isNotBlank())
    }
}
