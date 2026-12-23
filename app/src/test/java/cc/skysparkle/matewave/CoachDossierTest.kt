package cc.skysparkle.matewave

import cc.skysparkle.matewave.analysis.GameReview
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.CoachDossierBuilder
import cc.skysparkle.matewave.coach.CoachTheme
import cc.skysparkle.matewave.coach.CoachTemplates
import cc.skysparkle.matewave.coach.PgnImport
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachDossierTest {

    /** 1. f3 e5 2. g4 Qh4# with authored marks: f3 inaccuracy, g4 blunder. */
    private fun foolsMate(): GameReview = reviewOf(
        ucis = listOf("f2f3", "e7e5", "g2g4", "d8h4"),
        marks = listOf(MoveMark.INACCURACY, null, MoveMark.BLUNDER, MoveMark.BEST),
        bestMoves = listOf("e2e4", "e7e5", "e2e4", "d8h4"),
        whiteWin = listOf(50.0, 45.0, 55.0, 5.0, 0.0)
    )

    private fun reviewOf(
        ucis: List<String>,
        marks: List<MoveMark?>,
        bestMoves: List<String>,
        whiteWin: List<Double>
    ): GameReview {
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
            flipped = false
        )
    }

    @Test
    fun buildsFactsFromReview() {
        val dossier = CoachDossierBuilder.from(foolsMate())
        assertEquals("0-1", dossier.meta.result)
        assertEquals(4, dossier.moves.size)
        assertEquals("1. f3", dossier.moves[0].label)
        assertEquals("1... e5", dossier.moves[1].label)
        assertEquals("2. g4", dossier.moves[2].label)

        val g4 = dossier.moves[2]
        assertEquals(MoveMark.BLUNDER, g4.mark)
        assertEquals(50.0, g4.lossPct!!, 0.001)
        assertEquals("e4", g4.bestSan)
        assertNotNull(g4.cause)
        assertTrue(g4.isMistake)

        val best = dossier.moves[3]
        assertEquals(MoveMark.BEST, best.mark)
        assertNull(best.bestSan)
    }

    @Test
    fun keyMomentsListMistakesInGameOrder() {
        val dossier = CoachDossierBuilder.from(foolsMate())
        val moments = dossier.keyMoments(3)
        assertEquals(listOf(0, 2), moments.map { it.ply })
    }

    @Test
    fun compactTextListsPromptedPlies() {
        val dossier = CoachDossierBuilder.from(foolsMate())
        val text = dossier.toCompactText()
        assertTrue(text.contains("ply 2"))
        assertTrue(text.contains("best=e4"))
        val plies = dossier.promptMoves().map { it.ply }.toSet()
        assertEquals(setOf(0, 1, 2, 3), plies)
    }

    @Test
    fun compactTextRespectsBudgetAndKeepsNotableMoves() {
        val dossier = CoachDossierBuilder.from(foolsMate())
        val (text, moves) = dossier.compact(600)
        assertTrue(text.length <= 630)
        assertTrue(moves.any { it.ply == 2 })
    }

    @Test
    fun templatesWriteFromFactsOnly() {
        val dossier = CoachDossierBuilder.from(foolsMate())
        val blunder = dossier.moves[2]
        val comment = CoachTemplates.comment(blunder)
        assertTrue(comment.contains("blunder"))
        assertTrue(comment.contains("e4"))
        val summary = CoachTemplates.summary(dossier)
        assertTrue(summary.contains("blunder"))
        assertTrue(summary.contains("2. g4"))
    }

    @Test
    fun importedAnnotationsAreCarriedIntoTheDossier() {
        val game = PgnImport.parse("1. f3?! e5 2. g4?? Qh4# 0-1")
        assertEquals(listOf(6), game.moves[0].nags)
        val dossier = CoachDossierBuilder.from(foolsMate(), game)
        assertEquals("White", dossier.meta.white)
        assertEquals("0-1", dossier.meta.result)
        assertEquals(listOf(6), dossier.moves[0].nags)
        assertTrue(dossier.moves[2].theme == CoachTheme.OPENING || dossier.moves[2].theme == CoachTheme.ALLOWED_MATE ||
            dossier.moves[2].theme == CoachTheme.MISSED_WIN)
    }

    @Test
    fun engineReplyIsAFactOfTheMove() {
        val dossier = CoachDossierBuilder.from(foolsMate())
        // After 2. g4 the engine's answer for Black is Qh4#.
        assertEquals("Qh4#", dossier.moves[2].replySan)
        assertNull(dossier.moves[3].replySan)
        assertTrue(dossier.toCompactText().contains("reply=Qh4#"))
    }

    @Test
    fun aPieceLeftWhereItCanBeTakenIsMarked() {
        // 1. e4 e5 2. Nf3 Nc6 3. Nxe5: the knight on e5 can be taken by the c6 knight.
        val dossier = CoachDossierBuilder.from(
            reviewOf(
                ucis = listOf("e2e4", "e7e5", "g1f3", "b8c6", "f3e5", "c6e5"),
                marks = listOf(MoveMark.GOOD, MoveMark.GOOD, MoveMark.GOOD, MoveMark.GOOD, MoveMark.MISTAKE, MoveMark.BEST),
                bestMoves = listOf("e2e4", "e7e5", "g1f3", "b8c6", "d2d4", "c6e5"),
                whiteWin = listOf(50.0, 52.0, 50.0, 52.0, 45.0, 40.0, 38.0)
            )
        )
        assertTrue(dossier.moves[4].canBeCaptured)
        assertEquals(false, dossier.moves[5].canBeCaptured)
        assertTrue(dossier.toCompactText().contains("can-be-taken"))
    }
}
