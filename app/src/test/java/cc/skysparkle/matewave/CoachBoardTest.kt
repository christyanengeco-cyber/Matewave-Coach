package cc.skysparkle.matewave

import cc.skysparkle.matewave.analysis.GameReview
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.CoachBoard
import cc.skysparkle.matewave.coach.CoachChatMessage
import cc.skysparkle.matewave.coach.CoachDossier
import cc.skysparkle.matewave.coach.CoachDossierBuilder
import cc.skysparkle.matewave.coach.CoachPrompts
import cc.skysparkle.matewave.coach.CoachTools
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceColor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachBoardTest {

    /** 1. f3 e5 2. g4 Qh4# with engine lines attached to the positions. */
    private fun review(playerColor: PieceColor? = PieceColor.WHITE): GameReview {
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
        return GameReview(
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
            playerColor = playerColor,
            pvSans = pvSans,
            candidateSans = listOf(emptyList(), emptyList(), listOf("d4"), emptyList(), emptyList())
        )
    }

    private fun dossier(playerColor: PieceColor? = PieceColor.WHITE): CoachDossier =
        CoachDossierBuilder.from(review(playerColor))

    @Test
    fun dossierCarriesEngineLines() {
        val dossier = dossier()
        val g4 = dossier.moves[2]
        assertEquals(listOf("e4"), g4.bestLine)
        assertEquals(listOf("Qh4#"), g4.afterLine)
        assertEquals(listOf("d4"), g4.candidates)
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
        assertTrue(prompt.contains("The player plays White"))
        assertTrue(prompt.contains("2. g4, played by White (the player's move)"))
        assertTrue(prompt.contains("Engine's expected continuation after the played move: Qh4#"))
        assertTrue(prompt.contains("Other engine candidate moves (from its next-best lines): d4"))
        assertTrue(prompt.contains("Position BEFORE the move (White to move):"))
        assertTrue(prompt.contains("Position AFTER the move (Black to move):"))
        assertTrue(prompt.contains("Legal moves for White: "))
        assertTrue(prompt.contains("FEN: "))
        assertTrue(prompt.contains("Question from the player: por que g4 é ruim?"))
        assertTrue(prompt.contains("call the tools"))
        assertFalse(prompt.contains("Board BEFORE"))
    }

    @Test
    fun chatPromptIsHonestAboutThePlayersSide() {
        val black = dossier(PieceColor.BLACK)
        val prompt = CoachPrompts.chatPrompt(black, 2, "meu peão?")
        assertTrue(prompt.contains("The player plays Black"))
        assertTrue(prompt.contains("2. g4, played by White (the opponent's move)"))

        val open = CoachPrompts.chatPrompt(dossier(null), 2, "e o cavalo?")
        assertTrue(open.contains("The player's color is unknown"))
        assertTrue(open.contains("never say \"your\""))
        assertFalse(open.contains("(the player's move)"))
    }

    @Test
    fun chatPromptCarriesTheConversationAcrossMoves() {
        val history = listOf(
            CoachChatMessage(true, "por que f3 é ruim?", 0),
            CoachChatMessage(false, "enfraquece o rei.", 0),
            CoachChatMessage(true, "e depois de g4?", 2)
        )
        val prompt = CoachPrompts.chatPrompt(dossier(), 2, "e agora?", history)
        assertTrue(prompt.contains("[1. f3] Player: por que f3 é ruim?"))
        assertTrue(prompt.contains("[1. f3] Coach: enfraquece o rei."))
        assertTrue(prompt.contains("[2. g4] Player: e depois de g4?"))
        assertTrue(prompt.contains("may be about other moves"))
    }

    @Test
    fun squareFactsCheckAttacksInsteadOfGuessing() {
        val board = Board.fromFen("7k/8/8/7p/6bP/5P2/8/7K w - - 0 1")
        val bishop = CoachBoard.squareFacts(board, "g4")
        assertTrue(bishop.startsWith("Square g4: black bishop."))
        assertTrue(bishop.contains("Attacked by White: white pawn f3"))
        assertTrue(bishop.contains("Defends own pieces on: h5"))
        assertFalse(bishop.contains("h4"))
        val pawn = CoachBoard.squareFacts(board, "h4")
        assertTrue(pawn.startsWith("Square h4: white pawn."))
        assertTrue(pawn.contains("Its attacks: g5."))
        assertTrue(pawn.contains("Attacked by Black: none"))
        assertFalse(pawn.contains("bishop"))
        val h5Pawn = CoachBoard.attacksFrom(board, Move.squareFromName("h5")).map { CoachBoard.squareName(it) }
        assertEquals(listOf("g4"), h5Pawn)
        val queen = CoachBoard.squareFacts(Board.fromFen("k7/8/3Q4/8/8/8/8/K7 w - - 0 1"), "d6")
        assertTrue(queen.contains("g3"))
        assertTrue(queen.contains("h2"))
        assertFalse(queen.contains("h4"))
    }

    @Test
    fun squareFactsToolAndPromptCarryTheAskedSquares() = runBlocking {
        val tool = CoachTools.run(dossier(), 2, CoachTools.SQUARE_FACTS, """{"line":["Qh4#"],"square":"h4"}""")
        assertTrue(tool.startsWith("Square h4: black queen."))
        val prompt = CoachPrompts.chatPrompt(dossier(), 2, "o peão de g4 ataca h5?")
        assertTrue(prompt.contains("Verified square facts for squares named in the question"))
        assertTrue(prompt.contains("Square g4: white pawn."))
        assertTrue(prompt.contains("Its attacks: f5, h5"))
        assertTrue(prompt.contains("After the played move: Square g4: white pawn."))
        assertTrue(prompt.contains("After the engine's preferred move e4 (if it were played instead): Square e4: white pawn."))
        assertTrue(CoachPrompts.selfReviewPrompt().contains("square_facts"))
    }

    @Test
    fun legalLineIsCompactAndMarksCheck() {
        val start = CoachBoard.legalLine(Board.startPosition())
        assertTrue(start.contains("e4"))
        assertTrue(start.contains("Nf3"))
        val checking = CoachBoard.legalLine(Board.fromFen("k7/8/8/8/8/8/4Q3/4K3 w - - 0 1"))
        assertTrue(checking.contains("Qa6+"))
        val mate = CoachBoard.legalLine(Board.fromFen("rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3"))
        assertEquals("No legal moves (checkmate)", mate)
    }

    @Test
    fun coachVoiceMatchesTheChatCoachStyle() {
        val system = CoachPrompts.system("Brazilian Portuguese")
        assertTrue(system.contains("se eu fosse você"))
        assertTrue(system.contains("Não chequei"))
        assertTrue(system.contains("plain text"))
        assertTrue(system.contains("Natural conversation"))
        assertTrue(system.contains("Corte seco"))
        val prompt = CoachPrompts.chatPrompt(dossier(), 2, "qual lance?")
        assertTrue(prompt.contains("real coach texting a student"))
        assertTrue(prompt.contains("Se eu fosse você"))
        assertTrue(prompt.contains("Não chequei"))
    }
}
