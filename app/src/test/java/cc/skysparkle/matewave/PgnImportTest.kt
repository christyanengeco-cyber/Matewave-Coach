package cc.skysparkle.matewave

import cc.skysparkle.matewave.coach.PgnImport
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.PieceColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PgnImportTest {

    @Test
    fun parsesHeadersMovesCommentsNagsAndResult() {
        val pgn = """
            [Event "Casual"]
            [Site "?"]
            [Date "2026.01.02"]
            [White "Alice"]
            [Black "Bob"]
            [Result "1-0"]
            [ECO "C60"]
            [Opening "Ruy Lopez"]

            1. e4 {best by test} e5 $2 2. Nf3 (2. Bc4 Nc6) Nc6 3. Bb5 a6 1-0
        """.trimIndent()
        val game = PgnImport.parse(pgn)
        assertEquals("Alice", game.meta.white)
        assertEquals("Bob", game.meta.black)
        assertEquals("C60", game.meta.eco)
        assertEquals("Ruy Lopez", game.meta.opening)
        assertEquals("1-0", game.result)
        assertEquals(GameStatus.RESIGNATION, game.finalStatus)
        assertEquals(PieceColor.BLACK, game.resignedSide)
        assertEquals(6, game.moves.size)
        assertEquals(listOf("e4", "e5", "Nf3", "Nc6", "Bb5", "a6"), game.sans)
        assertEquals("best by test", game.moves[0].comment)
        assertTrue(2 in game.moves[1].nags)
        assertEquals("e2e4", game.moves[0].uci)
    }

    @Test
    fun suffixAnnotationsBecomeNags() {
        val game = PgnImport.parse("1. e4?! e5?? 2. Nf3! Nc6 1/2-1/2")
        assertEquals(listOf(6), game.moves[0].nags)
        assertEquals(listOf(4), game.moves[1].nags)
        assertEquals(listOf(1), game.moves[2].nags)
        assertEquals("1/2-1/2", game.result)
        assertEquals(GameStatus.DRAW_AGREEMENT, game.finalStatus)
    }

    @Test
    fun mateAndPromotionAreAccepted() {
        val fool = PgnImport.parse("1. f3 e5 2. g4 Qh4# 0-1")
        assertEquals(GameStatus.CHECKMATE, fool.finalStatus)
        assertEquals(4, fool.moves.size)
        assertEquals("d8h4", fool.moves[3].uci)

        val promo = PgnImport.parse("1. a4 b5 2. axb5 a6 3. bxa6 Nc6 4. a7 Rb8 5. axb8=Q Nf6 1-0")
        assertEquals(10, promo.moves.size)
        assertEquals("a7b8q", promo.moves[8].uci)
    }

    @Test
    fun fenHeaderStartsFromPosition() {
        val pgn = """
            [FEN "4k3/8/8/8/8/8/4P3/4K3 w - - 0 1"]
            [Result "*"]

            1. e4 Kd7 2. e5 *
        """.trimIndent()
        val game = PgnImport.parse(pgn)
        assertEquals(3, game.moves.size)
        assertEquals("*", game.result)
        assertNull(game.resignedSide)
    }

    @Test
    fun illegalMoveIsRejected() {
        val error = runCatching { PgnImport.parse("1. e4 e5 2. Ke4") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error!!.message!!.contains("Ke4"))
    }

    @Test
    fun emptyPgnIsRejected() {
        val error = runCatching { PgnImport.parse("   ") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
