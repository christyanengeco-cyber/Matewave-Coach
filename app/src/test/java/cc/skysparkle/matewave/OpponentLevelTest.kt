package cc.skysparkle.matewave

import cc.skysparkle.matewave.ai.OpponentLevel
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class OpponentLevelTest {

    @Test
    fun maiaOnlyFromItsMinimum() {
        assertFalse(OpponentLevel.humanBot(null))
        assertFalse(OpponentLevel.humanBot(200))
        assertFalse(OpponentLevel.humanBot(OpponentLevel.MAIA_MIN_ELO - 100))
        assertTrue(OpponentLevel.humanBot(OpponentLevel.MAIA_MIN_ELO))
        assertTrue(OpponentLevel.humanBot(2000))
    }

    @Test
    fun blunderChanceFallsWithRatingAndIsZeroForMaia() {
        assertEquals(0.75, OpponentLevel.blunderChance(200), 1e-9)
        assertEquals(0.0, OpponentLevel.blunderChance(1100), 1e-9)
        val low = OpponentLevel.blunderChance(400)
        val high = OpponentLevel.blunderChance(900)
        assertTrue(low > high)
        assertTrue(high > 0.0)
    }

    @Test
    fun weakMoveIsAlwaysLegal() {
        val board = Board.startPosition()
        val legal = ChessEngine.legalMoves(board).map { it.toUci() }.toSet()
        val engineMove = Move.fromUci("e2e4")
        val random = Random(7)
        repeat(200) {
            val move = OpponentLevel.weakMove(board, 400, engineMove, random)
            assertNotNull(move)
            assertTrue(move!!.toUci() in legal)
        }
    }

    @Test
    fun weakMoveFollowsTheEngineAtMaiaRange() {
        val board = Board.startPosition()
        val engineMove = Move.fromUci("e2e4")
        repeat(50) {
            assertEquals("e2e4", OpponentLevel.weakMove(board, 1100, engineMove, Random(it.toLong()))?.toUci())
        }
    }

    @Test
    fun delayStaysInRangeAndGrowsWithTheChosenMaximum() {
        val random = Random(3)
        repeat(200) {
            val delay = OpponentLevel.delayMillis(maxSeconds = 10, legalMoves = 30, random = random)
            assertTrue(delay in 1_000..30_000)
        }
        assertEquals(0L, OpponentLevel.delayMillis(0, 30, random))
        val short = (1..50).map { OpponentLevel.delayMillis(3, 20, Random(it.toLong())) }.average()
        val long = (1..50).map { OpponentLevel.delayMillis(20, 20, Random(it.toLong())) }.average()
        assertTrue(long > short)
    }
}
