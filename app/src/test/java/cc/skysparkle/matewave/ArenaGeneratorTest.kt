package cc.skysparkle.matewave

import cc.skysparkle.matewave.analysis.GameReview
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.ArenaContext
import cc.skysparkle.matewave.coach.ArenaGenerator
import cc.skysparkle.matewave.coach.ArenaLessonMove
import cc.skysparkle.matewave.coach.ArenaLessons
import cc.skysparkle.matewave.coach.ArenaPlay
import cc.skysparkle.matewave.coach.ArenaScheduler
import cc.skysparkle.matewave.coach.ArenaStore
import cc.skysparkle.matewave.coach.CoachDossierBuilder
import cc.skysparkle.matewave.coach.CoachPrompts
import cc.skysparkle.matewave.coach.GamePhase
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArenaGeneratorTest {

    /** 1. f3 e5 2. g4 Qh4#: f3 inaccuracy (small loss), g4 blunder (big loss). */
    private fun foolsMate(
        marks: List<MoveMark?> = listOf(MoveMark.INACCURACY, null, MoveMark.BLUNDER, MoveMark.BEST),
        bestMoves: List<String> = listOf("e2e4", "e7e5", "e2e4", "d8h4"),
        whiteWin: List<Double> = listOf(50.0, 45.0, 55.0, 5.0, 0.0)
    ): GameReview {
        val start = Board.startPosition()
        val ucis = listOf("f2f3", "e7e5", "g2g4", "d8h4")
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
            whiteName = "Alice",
            blackName = "Bob",
            flipped = false
        )
    }

    @Test
    fun picksErrorPositionsWithEngineSolution() {
        val cards = ArenaGenerator.from(foolsMate())
        // f3 is only an inaccuracy with a 5% loss: skipped. g4 is the blunder: kept.
        assertEquals(1, cards.size)
        val card = cards.single()
        assertEquals("e2e4", card.bestUci)
        assertEquals("e4", card.bestSan)
        assertEquals("g2g4", card.playedUci)
        assertEquals("g4", card.playedSan)
        assertEquals(MoveMark.BLUNDER, card.mark)
        assertEquals("Alice vs Bob", card.gameLabel)
        val board = Board.fromFen(card.fen)
        assertEquals(cc.skysparkle.matewave.engine.PieceColor.WHITE, board.sideToMove)
        assertEquals(2, board.fullmoveNumber)
        assertEquals(Board.startPosition().let { start ->
            val afterE4 = ChessEngine.applyMove(start, Move.fromUci("f2f3"))
            ChessEngine.applyMove(afterE4, Move.fromUci("e7e5")).toFen()
        }, card.fen)
    }

    @Test
    fun solutionIsLegalInTheCardPosition() {
        val card = ArenaGenerator.from(foolsMate()).single()
        val board = Board.fromFen(card.fen)
        val legal = ChessEngine.legalMoves(board)
        assertTrue(legal.any { it.toUci() == card.bestUci })
        assertEquals("g4", Notation.toSan(board, Move.fromUci(card.playedUci), legal, withCheck = true))
    }

    @Test
    fun skipsCardsWhoseBestMoveIsThePlayedMoveOrIllegal() {
        val sameAsPlayed = ArenaGenerator.from(foolsMate(bestMoves = listOf("e2e4", "e7e5", "g2g4", "d8h4")))
        assertTrue(sameAsPlayed.isEmpty())
        val illegalBest = ArenaGenerator.from(foolsMate(bestMoves = listOf("e2e4", "e7e5", "e2e5", "d8h4")))
        assertTrue(illegalBest.isEmpty())
    }

    @Test
    fun noMistakesGivesNoCards() {
        val clean = foolsMate(
            marks = listOf(MoveMark.BEST, MoveMark.BEST, MoveMark.EXCELLENT, MoveMark.BEST),
            bestMoves = listOf("f2f3", "e7e5", "g2g4", "d8h4"),
            whiteWin = listOf(50.0, 50.0, 50.0, 50.0, 50.0)
        )
        assertTrue(ArenaGenerator.from(clean).isEmpty())
    }

    @Test
    fun lostOpportunityWithoutBadMarkStillBecomesACard() {
        val cards = ArenaGenerator.from(
            foolsMate(
                marks = listOf(MoveMark.GOOD, MoveMark.GOOD, MoveMark.GOOD, MoveMark.GOOD),
                whiteWin = listOf(50.0, 50.0, 80.0, 20.0, 20.0)
            )
        )
        assertEquals(1, cards.size)
        assertEquals("g2g4", cards.single().playedUci)
    }

    @Test
    fun schedulerSchedulesCorrectAnswersAndResetsOnMiss() {
        val card = ArenaGenerator.from(foolsMate()).single()
        val now = 1_000_000_000L
        assertTrue(ArenaScheduler.isDue(card, now))

        val first = ArenaScheduler.answer(card, correct = true, now = now)
        assertFalse(ArenaScheduler.isDue(first, now))
        assertEquals(1, first.streak)
        assertEquals(1, first.intervalDays)
        assertEquals(now + ArenaScheduler.DAY_MS, first.dueAt)
        assertEquals(1, first.solvedCount)

        val second = ArenaScheduler.answer(first, correct = true, now = now)
        assertEquals(2, second.streak)
        assertEquals(3, second.intervalDays)

        val miss = ArenaScheduler.answer(second, correct = false, now = now)
        assertEquals(0, miss.streak)
        assertEquals(0, miss.intervalDays)
        assertEquals(now, miss.dueAt)
        assertEquals(1, miss.failedCount)
        assertTrue(ArenaScheduler.isDue(miss, now))
    }

    @Test
    fun storeJsonRoundTripKeepsSchedule() {
        val card = ArenaGenerator.from(foolsMate()).single()
        val scheduled = ArenaScheduler.answer(card, correct = true, now = 5000L)
        val restored = ArenaStore.fromJson(ArenaStore.toJson(listOf(scheduled))).single()
        assertEquals(scheduled.id, restored.id)
        assertEquals(scheduled.fen, restored.fen)
        assertEquals(scheduled.bestUci, restored.bestUci)
        assertEquals(scheduled.bestSan, restored.bestSan)
        assertEquals(scheduled.mark, restored.mark)
        assertEquals(scheduled.theme, restored.theme)
        assertEquals(scheduled.dueAt, restored.dueAt)
        assertEquals(scheduled.streak, restored.streak)
        assertEquals(1, restored.solvedCount)
    }

    @Test
    fun cardChatDossierSeesThePositionPlayedMoveAndSolution() {
        val card = ArenaGenerator.from(foolsMate()).single()
            .copy(bestLine = listOf("e4", "e5"), whyFacts = "hanging: none vs none")
        val dossier = CoachDossierBuilder.fromCard(card)!!
        assertEquals(PieceColor.WHITE, dossier.playerColor)
        val move = dossier.moveAt(0)!!
        assertEquals("g4", move.san)
        assertEquals("e4", move.bestSan)
        assertEquals(listOf("e4", "e5"), move.bestLine)
        assertEquals("hanging: none vs none", move.whyFacts)
        assertEquals(2, move.number)
        val prompt = CoachPrompts.chatPrompt(dossier, 0, "por que e4 é melhor que g4?")
        assertTrue(prompt.contains("Move in focus: ply 0, 2. g4"))
        assertTrue(prompt.contains("the player's move"))
        assertTrue(prompt.contains("Engine's preferred move: e4"))
        assertTrue(prompt.contains("Engine's main line from before the move: e4 e5"))
        assertTrue(prompt.contains("Concrete differences, played move vs engine move: hanging: none vs none"))
        assertTrue(prompt.contains("Position BEFORE the move"))
        assertTrue(prompt.contains("Position AFTER the move"))
        assertTrue(prompt.contains("After the engine's preferred move e4"))
    }

    @Test
    fun storeJsonRoundTripKeepsChatFacts() {
        val card = ArenaGenerator.from(foolsMate()).single()
            .copy(bestLine = listOf("e4", "e5"), whyFacts = "hanging: none")
        val restored = ArenaStore.fromJson(ArenaStore.toJson(listOf(card))).single()
        assertEquals(listOf("e4", "e5"), restored.bestLine)
        assertEquals("hanging: none", restored.whyFacts)
        val old = ArenaStore.fromJson(
            """[{"id":"x","fen":"${card.fen}","bestUci":"e2e4","bestSan":"e4"}]"""
        ).single()
        assertTrue(old.bestLine.isEmpty())
        assertEquals(null, old.whyFacts)
    }

    @Test
    fun dueQueuePutsOldestDueFirstAndHardestFirstOnTies() {
        val base = ArenaGenerator.from(foolsMate()).single()
        val a = base.copy(id = "a", dueAt = 100L, failedCount = 0)
        val b = base.copy(id = "b", dueAt = 100L, failedCount = 3)
        val future = base.copy(id = "c", dueAt = 999L)
        val due = ArenaScheduler.due(listOf(a, future, b), now = 500L)
        assertEquals(listOf("b", "a"), due.map { it.id })
    }

    @Test
    fun lessonsComeFromTheSameMistakesWithRealContinuation() {
        val lessons = ArenaLessons.from(foolsMate())
        assertEquals(1, lessons.size)
        val lesson = lessons.single()
        assertEquals("e2e4", lesson.bestUci)
        assertEquals("g2g4", lesson.playedUci)
        assertEquals(MoveMark.BLUNDER, lesson.mark)
        assertEquals(PieceColor.WHITE, lesson.playerColor)
        assertEquals(2, lesson.moveNumber)
        assertEquals(GamePhase.MIDDLEGAME, lesson.phase)
        assertEquals("Alice vs Bob", lesson.gameLabel)
        assertEquals(listOf("g2g4", "d8h4"), lesson.realLine)
    }

    @Test
    fun lessonsJsonRoundTripKeepsContextAndLine() {
        val lesson = ArenaLessons.from(foolsMate()).single()
        val restored = ArenaStore.lessonsFromJson(ArenaStore.lessonsToJson(listOf(lesson))).single()
        assertEquals(lesson, restored)
        assertTrue(ArenaStore.lessonsFromJson("[]").isEmpty())
        assertTrue(ArenaStore.lessonsFromJson("lixo").isEmpty())
    }

    @Test
    fun lessonDossierCarriesThePlayedStretch() {
        val lesson = ArenaLessons.from(foolsMate()).single()
        val played = listOf(
            ArenaLessonMove("g4", "g2g4", byPlayer = true, mark = MoveMark.BLUNDER, bestSan = "e4", bestUci = "e2e4"),
            ArenaLessonMove("Qh4#", "d8h4", byPlayer = false)
        )
        val dossier = CoachDossierBuilder.fromLesson(lesson, played)
        assertEquals(2, dossier.moves.size)
        assertEquals(PieceColor.WHITE, dossier.playerColor)
        val move = dossier.moveAt(0)!!
        assertEquals("g4", move.san)
        assertEquals("e4", move.bestSan)
        assertEquals(MoveMark.BLUNDER, move.mark)
        assertTrue(dossier.moveAt(1)!!.side == PieceColor.BLACK)
        val prompt = CoachPrompts.chatPrompt(dossier, 0, "o que fiz errado?")
        assertTrue(prompt.contains("g4"))
        assertTrue(prompt.contains("Engine's preferred move: e4"))
    }

    @Test
    fun playRulesStopAfterGoodFirstMovePlusTwoOrOnTrouble() {
        assertTrue(ArenaPlay.isGoodMove("e2e4", "e2e4", lossPct = 40.0))
        assertTrue(ArenaPlay.isGoodMove("g1f3", "e2e4", lossPct = 2.0))
        assertFalse(ArenaPlay.isGoodMove("g2g4", "e2e4", lossPct = 30.0))
        assertTrue(ArenaPlay.isTroubleMove(9.0, MoveMark.MISTAKE))
        assertTrue(ArenaPlay.isTroubleMove(null, MoveMark.MISS))
        assertFalse(ArenaPlay.isTroubleMove(1.0, MoveMark.GOOD))

        assertFalse(ArenaPlay.shouldFinish(1, trouble = false, baselineWin = 55.0, currentWin = 60.0, gameOver = false))
        assertTrue(ArenaPlay.shouldFinish(3, trouble = false, baselineWin = 55.0, currentWin = 60.0, gameOver = false))
        assertFalse(ArenaPlay.shouldFinish(2, trouble = true, baselineWin = 80.0, currentWin = 50.0, gameOver = false))
        assertTrue(ArenaPlay.shouldFinish(3, trouble = true, baselineWin = 80.0, currentWin = 60.0, gameOver = false))
        assertFalse(ArenaPlay.shouldFinish(3, trouble = true, baselineWin = 80.0, currentWin = 75.0, gameOver = false))
        assertTrue(ArenaPlay.shouldFinish(7, trouble = true, baselineWin = 80.0, currentWin = 75.0, gameOver = false))
        assertTrue(ArenaPlay.shouldFinish(1, trouble = true, baselineWin = 80.0, currentWin = 60.0, gameOver = true))
    }

    @Test
    fun opponentFollowsTheRealGameUntilThePlayerDeviates() {
        val real = listOf("g2g4", "d8h4", "a2a3")
        assertEquals(
            ArenaPlay.OpponentChoice("d8h4", 2, offScript = false),
            ArenaPlay.opponentMove("g2g4", 0, real, offScript = false, engineBestUci = "e7e5")
        )
        assertEquals(
            ArenaPlay.OpponentChoice("e7e5", 0, offScript = true),
            ArenaPlay.opponentMove("e2e4", 0, real, offScript = false, engineBestUci = "e7e5")
        )
        assertEquals(
            ArenaPlay.OpponentChoice("e7e5", 2, offScript = true),
            ArenaPlay.opponentMove("g2g4", 2, real, offScript = true, engineBestUci = "e7e5")
        )
        assertEquals(
            ArenaPlay.OpponentChoice("e7e5", 1, offScript = true),
            ArenaPlay.opponentMove("a2a3", 1, real, offScript = false, engineBestUci = "e7e5")
        )
    }

    @Test
    fun contextFallsBackToMoveNumberAndMaterial() {
        val start = Board.startPosition().toFen()
        assertEquals(GamePhase.OPENING, ArenaContext.phaseOf(start, null))
        assertEquals(GamePhase.ENDGAME, ArenaContext.phaseOf(start, GamePhase.ENDGAME))
        assertEquals("1.", ArenaContext.moveTag(start))
        val afterWhite = ChessEngine.applyMove(Board.startPosition(), Move.fromUci("e2e4")).toFen()
        assertEquals("1...", ArenaContext.moveTag(afterWhite))
    }
}
