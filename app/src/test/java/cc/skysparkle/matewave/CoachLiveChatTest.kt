package cc.skysparkle.matewave

import cc.skysparkle.matewave.coach.CoachClient
import cc.skysparkle.matewave.coach.CoachDossierBuilder
import cc.skysparkle.matewave.coach.CoachPrompts
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.PieceColor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachLiveChatTest {

    private fun dossier(sans: List<String> = emptyList(), color: PieceColor = PieceColor.WHITE) =
        CoachDossierBuilder.fromGame(
            startBoard = Board.startPosition(),
            sans = sans,
            marks = List(sans.size) { null },
            bestSans = List(sans.size) { null },
            playerColor = color
        )

    @Test
    fun liveDossierExistsBeforeTheFirstMove() {
        val d = dossier()
        assertTrue(d.moves.isEmpty())
        assertTrue(d.indexText().isBlank())
        assertTrue(d.startFen == d.finalFen)
    }

    @Test
    fun livePromptDefaultsToCheckQuestionsOnThePlayersTurn() {
        val prompt = CoachPrompts.liveChatPrompt(
            dossier = dossier(),
            playerColor = PieceColor.WHITE,
            playerToMove = true,
            whiteWin = 50.0,
            finished = false,
            question = "e agora?"
        )
        assertTrue(prompt.contains("Default coaching mode is ON"))
        assertTrue(prompt.contains("1 to 3 short check questions"))
        assertTrue(prompt.contains("do NOT reveal the best move"))
        assertTrue(prompt.contains("No moves have been played yet"))
        assertTrue(prompt.contains("e agora?"))
    }

    @Test
    fun livePromptGivesAVerdictAfterThePlayersMove() {
        val prompt = CoachPrompts.liveChatPrompt(
            dossier = dossier(listOf("e4")),
            playerColor = PieceColor.WHITE,
            playerToMove = false,
            whiteWin = 55.0,
            finished = false,
            question = "o que acha?"
        )
        assertTrue(prompt.contains("Give the verdict on the player's last move (1. e4)"))
        assertTrue(prompt.contains("55.0%"))
        assertFalse(prompt.contains("do NOT reveal the best move"))
    }

    @Test
    fun livePromptClosesTheQuizWhenTheGameIsOver() {
        val prompt = CoachPrompts.liveChatPrompt(
            dossier = dossier(listOf("f3", "e5", "g4", "Qh4#")),
            playerColor = PieceColor.WHITE,
            playerToMove = false,
            whiteWin = 0.0,
            finished = true,
            question = "e agora?"
        )
        assertTrue(prompt.contains("The game is over"))
        assertFalse(prompt.contains("do NOT reveal the best move"))
        assertFalse(prompt.contains("Give the verdict"))
    }

    @Test
    fun reasoningContentIsOnlyForwardedWhenPresent() {
        assertNull(CoachClient.message("assistant", "oi").opt("reasoning_content"))
        assertTrue(CoachClient.message("assistant", "oi", "pensei").optString("reasoning_content") == "pensei")
        val call = CoachClient.ToolCall("id1", "show_position", "{}")
        assertNull(CoachClient.assistantToolMessage("", listOf(call)).opt("reasoning_content"))
        assertTrue(
            CoachClient.assistantToolMessage("", listOf(call), "pensei").optString("reasoning_content") == "pensei"
        )
    }
}
