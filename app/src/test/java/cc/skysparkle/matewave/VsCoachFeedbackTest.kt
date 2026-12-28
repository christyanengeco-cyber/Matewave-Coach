package cc.skysparkle.matewave

import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.VsCoachFeedback
import cc.skysparkle.matewave.coach.VsCoachNote
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceColor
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

    private fun opponentNoteAfter(before: Board, from: String, to: String): VsCoachNote {
        val move = ChessEngine.legalMovesFrom(before, Move.squareFromName(from))
            .first { it.to == Move.squareFromName(to) }
        return VsCoachFeedback.opponentNote(0, before, move, ChessEngine.applyMove(before, move))
    }

    @Test
    fun `coach checkmate is an opponent alert`() {
        val board = play("f3", "e5", "g4")
        val note = opponentNoteAfter(board, "d8", "h4")
        assertTrue(note.text, note.text.startsWith("Checkmate"))
        assertTrue(note.alert)
        assertTrue(note.opponent)
    }

    @Test
    fun `coach capture is named`() {
        val board = Board.fromFen("4k3/8/8/3q4/4N3/8/P7/K7 b - - 0 1")
        val note = opponentNoteAfter(board, "d5", "e4")
        assertTrue(note.text, note.text.contains("takes"))
        assertTrue(note.alert)
    }

    @Test
    fun `coach material threat is warned`() {
        val board = Board.fromFen("7k/8/4q3/8/4N3/8/P7/4K3 b - - 0 1")
        val note = opponentNoteAfter(board, "h8", "h7")
        assertTrue(note.text, note.text.contains("Watch out"))
        assertTrue(note.text, note.text.contains("knight"))
        assertTrue(note.alert)
    }

    @Test
    fun `card picks my note or the coach note of the latest pair`() {
        val notes = listOf<VsCoachNote?>(
            VsCoachNote(0, "first mine"),
            VsCoachNote(1, "first coach", opponent = true),
            VsCoachNote(2, "second mine"),
            VsCoachNote(3, "second coach", opponent = true)
        )
        val history = cc.skysparkle.matewave.coach.VsCoachHistory
        val allow = { _: VsCoachNote -> true }
        val newest = history.cardNote(notes, 4, PieceColor.WHITE, PieceColor.WHITE, null, -1, allow)
        assertEquals("second coach", newest?.text)
        val mine = history.cardNote(notes, 4, PieceColor.WHITE, PieceColor.WHITE, true, -1, allow)
        assertEquals("second mine", mine?.text)
        val coach = history.cardNote(notes, 4, PieceColor.WHITE, PieceColor.WHITE, false, -1, allow)
        assertEquals("second coach", coach?.text)
        val pair = history.lastPair(notes, 4, PieceColor.WHITE, PieceColor.WHITE, allow)
        assertEquals("second mine", pair?.mine?.text)
        assertEquals("second coach", pair?.opponent?.text)
        val dismissed = history.cardNote(notes, 4, PieceColor.WHITE, PieceColor.WHITE, null, 3, allow)
        assertEquals(null, dismissed)
        // Before the coach replies, my note of the new pair shows even if the previous pair was dismissed.
        val thinking = notes.take(3)
        val pending = history.cardNote(thinking, 3, PieceColor.WHITE, PieceColor.WHITE, null, 1, allow)
        assertEquals("second mine", pending?.text)
    }

    @Test
    fun `history steps pair my move with the coach reply`() {
        assertEquals(0, cc.skysparkle.matewave.coach.VsCoachHistory.undoPly(1, PieceColor.WHITE, PieceColor.WHITE))
        assertEquals(0, cc.skysparkle.matewave.coach.VsCoachHistory.undoPly(2, PieceColor.WHITE, PieceColor.WHITE))
        assertEquals(2, cc.skysparkle.matewave.coach.VsCoachHistory.undoPly(3, PieceColor.WHITE, PieceColor.WHITE))
        assertEquals(null, cc.skysparkle.matewave.coach.VsCoachHistory.undoPly(1, PieceColor.WHITE, PieceColor.BLACK))
        assertEquals(
            1,
            cc.skysparkle.matewave.coach.VsCoachHistory.lastPlayerPly(3, PieceColor.WHITE, PieceColor.BLACK)
        )
    }
}
