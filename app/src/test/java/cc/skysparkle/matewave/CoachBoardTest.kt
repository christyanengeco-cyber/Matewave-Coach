package cc.skysparkle.matewave

import cc.skysparkle.matewave.analysis.GameReview
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.CoachBoard
import cc.skysparkle.matewave.coach.CoachDossier
import cc.skysparkle.matewave.coach.CoachDossierBuilder
import cc.skysparkle.matewave.coach.CoachPrompts
import cc.skysparkle.matewave.coach.CoachTools
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachBoardTest {

    /** 1. f3 e5 2. g4 Qh4# with engine lines attached to the positions. */
    private fun dossier(): CoachDossier {
        val ucis = listOf("f2f3", "e7e5", "g2g4", "d8h4")
        val marks = listOf(MoveMark.INACCURACY, null, MoveMark.BLUNDER, MoveMark.BEST)
        val bestMoves = listOf("e2e4", "e7e5", "e2e4", "d8h4")
        val whiteWin = listOf(50.0, 45.0, 55.0, 5.0, 0.0)
        val pvSans = listOf(listOf("e4"), listOf("e5"), listOf("e4"), listOf("Qh4#"), emptyList())
        val start = Board.startPosition()
        val boards = ArrayList<Board>().apply { add(start) }
        val moves = ArrayList<Move>()
        val sans = ArrayList<String>()
        var board = start
        for (uci in ucis) {
            val move = Move.fromUci(uci)
            sans.add(Notation.toSan(board, move, withCheck = true))
            moves.add(move)
            board = ChessEngine.applyMove(board, move)
            boards.add(board)
        }
        val review = GameReview(
            startBoard = start,
            boards = boards,
            moves = moves,
            sans = sans,
            whiteWin = whiteWin,
            bestMoves = bestMoves,
            marks = marks,
            bookPlies = 0,
            progress = 1f,
            whiteAccuracy = 30.0,
            blackAccuracy = 98.0,
            finalStatus = GameStatus.CHECKMATE,
            timedOutSide = null,
            resignedSide = null,
            whiteName = "White",
            blackName = "Black",
            flipped = false,
            pvSans = pvSans
        )
        return CoachDossierBuilder.from(review)
    }

    @Test
    fun dossierCarriesEngineLines() {
        val dossier = dossier()
        val g4 = dossier.moves[2]
        assertEquals(listOf("e4"), g4.bestLine)
        assertEquals(listOf("Qh4#"), g4.afterLine)
        assertTrue(dossier.indexText().contains("2. g4 [BLUNDER]"))
        assertTrue(dossier.indexText().contains("2... Qh4# [BEST]"))
    }

    @Test
    fun boardCanBeRebuiltFromDossier() {
        val boards = CoachBoard.boards(dossier())
        assertEquals(5, boards.size)
        assertEquals(Board.startPosition().toFen(), boards.first().toFen())
        assertTrue(ChessEngine.isInCheck(boards.last(), boards.last().sideToMove))
        val diagram = CoachBoard.diagram(Board.startPosition())
        assertTrue(diagram.contains("8 r n b q k b n r"))
        assertTrue(diagram.contains("1 R N B Q K B N R"))
        assertTrue(diagram.contains("  a b c d e f g h"))
    }

    @Test
    fun playFollowsSanAndRejectsIllegalMoves() {
        val start = Board.startPosition()
        val board = CoachBoard.play(start, listOf("e4", "e5", "Nf3"))
        assertEquals(board.toFen(), CoachBoard.play(start, listOf("e2e4", "e7e5", "g1f3")).toFen())
        assertThrows(IllegalArgumentException::class.java) {
            CoachBoard.play(start, listOf("Ke2"))
        }
    }

    @Test
    fun hangingFindsAttackedUndefendedPiece() {
        val board = Board.fromFen("rnbqkbnr/1ppppppp/p7/1B6/8/8/PPPPPPPP/RNBQK1NR w KQkq - 0 1")
        assertTrue(CoachBoard.hanging(board).contains("white bishop b5"))
        assertFalse(CoachBoard.hanging(Board.startPosition()).isNotEmpty())
    }

    @Test
    fun legalReportNamesMovesCapturesAndChecks() {
        val checking = CoachBoard.legalReport(Board.fromFen("k7/8/8/8/8/8/4Q3/4K3 w - - 0 1"))
        assertTrue(checking.contains("Checks:"))
        assertTrue(checking.contains("Qa6+"))
        val start = CoachBoard.legalReport(Board.startPosition())
        assertTrue(start.contains("e4"))
        assertFalse(start.contains("Captures:"))
    }

    @Test
    fun showPositionToolPlaysTheLineFromAfterTheMove() = runBlocking {
        val dossier = dossier()
        val out = CoachTools.run(dossier, 2, CoachTools.SHOW_POSITION, """{"line":["Qh4#"]}""")
        assertTrue(out.contains("White to move (in check)"))
        assertTrue(out.contains("FEN: "))
        val bad = CoachTools.run(dossier, 2, CoachTools.SHOW_POSITION, """{"line":["Ke2"]}""")
        assertTrue(bad.startsWith("Error:"))
        val legal = CoachTools.run(dossier, 2, CoachTools.LEGAL_MOVES, "{}")
        assertTrue(legal.contains("Legal moves for Black"))
        assertTrue(legal.contains("Qh4#"))
    }

    @Test
    fun chatPromptHasWholeGameBoardAndEngineLines() {
        val prompt = CoachPrompts.chatPrompt(dossier(), 2, "por que g4 é ruim?")
        assertTrue(prompt.contains("All moves (SAN, verdict): 1. f3 [INACCURACY]"))
        assertTrue(prompt.contains("2... Qh4# [BEST]"))
        assertTrue(prompt.contains("Engine's expected continuation after the played move: Qh4#"))
        assertTrue(prompt.contains("Board BEFORE the move (White to move):"))
        assertTrue(prompt.contains("Board AFTER the move (Black to move):"))
        assertTrue(prompt.contains("Question from the player: por que g4 é ruim?"))
        assertTrue(prompt.contains("Use the tools to verify"))
    }
}
