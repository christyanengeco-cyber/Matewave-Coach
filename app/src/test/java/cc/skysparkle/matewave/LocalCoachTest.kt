package cc.skysparkle.matewave

import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.CoachCause
import cc.skysparkle.matewave.coach.CoachDossier
import cc.skysparkle.matewave.coach.CoachGameMeta
import cc.skysparkle.matewave.coach.CoachMove
import cc.skysparkle.matewave.coach.CoachTheme
import cc.skysparkle.matewave.coach.GamePhase
import cc.skysparkle.matewave.coach.local.LocalCoachModel
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.PieceColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LocalCoachTest {

    private fun blunder() = CoachMove(
        ply = 2,
        number = 2,
        side = PieceColor.WHITE,
        san = "g4",
        uci = "g2g4",
        mark = MoveMark.BLUNDER,
        lossPct = 50.0,
        bestSan = "e4",
        bestUci = "e2e4",
        winBefore = 55.0,
        winAfter = 5.0,
        phase = GamePhase.OPENING,
        theme = CoachTheme.ALLOWED_MATE,
        piece = "pawn",
        cause = CoachCause.MISSED_THREAT
    )

    private fun dossier() = CoachDossier(
        meta = CoachGameMeta(white = "Alice", black = "Bob", result = "0-1"),
        startFen = Board.startPosition().toFen(),
        finalFen = Board.startPosition().toFen(),
        finalStatus = GameStatus.CHECKMATE,
        moves = listOf(blunder()),
        whiteAccuracy = 30.0,
        blackAccuracy = 98.0,
        bookPlies = 0
    )

    private fun assetJson(): String {
        val candidates = listOf(
            File("src/main/assets/coach_model.json"),
            File("app/src/main/assets/coach_model.json")
        )
        val file = candidates.firstOrNull { it.exists() }
        assertNotNull("coach_model.json asset not found", file)
        return file!!.readText(Charsets.UTF_8)
    }

    @Test
    fun bundledAssetParses() {
        val model = LocalCoachModel.parse(assetJson())
        assertNotNull(model)
        val comment = model!!.comment(blunder())
        assertTrue(comment.isNotBlank())
    }

    @Test
    fun commentNarratesDossierFactsOnly() {
        val model = LocalCoachModel.parse(assetJson())!!
        val comment = model.comment(blunder())
        assertTrue(comment.contains("2. g4"))
        assertTrue(comment.contains("e4"))
        assertTrue(comment.contains("50.0%"))
        assertFalse(comment.contains("{"))
        assertEquals(comment, model.comment(blunder()))
    }

    @Test
    fun summaryIncludesAccuracyCountsAndLesson() {
        val model = LocalCoachModel.parse(assetJson())!!
        val summary = model.summary(dossier())
        assertTrue(summary.contains("Alice vs Bob"))
        assertTrue(summary.contains("30.0%"))
        assertTrue(summary.contains("98.0%"))
        assertTrue(summary.contains("blunder"))
        assertTrue(summary.contains("2. g4"))
        assertTrue(summary.contains("Lesson:"))
    }

    @Test
    fun chatAnswerUsesLocalModel() {
        val model = LocalCoachModel.parse(assetJson())!!
        val answer = model.chatAnswer(blunder())
        assertTrue(answer.contains("2. g4"))
        assertTrue(answer.contains("e4"))
        assertTrue(answer.contains("Local coach model"))
        assertFalse(answer.contains("{"))
    }

    @Test
    fun unknownPlaceholdersAreDropped() {
        val json = """
            {
              "move_notes": { "BLUNDER": ["{label} issue {unknown}."] },
              "summary": { "intro": "{white} vs {black}: {result}." }
            }
        """.trimIndent()
        val model = LocalCoachModel.parse(json)
        assertNotNull(model)
        val comment = model!!.comment(blunder())
        assertTrue(comment.contains("2. g4 issue"))
        assertFalse(comment.contains("{unknown}"))
        assertTrue(model.summary(dossier()).contains("Alice vs Bob"))
    }

    @Test
    fun invalidJsonReturnsNull() {
        assertEquals(null, LocalCoachModel.parse("not json"))
    }
}
