package cc.skysparkle.matewave

import cc.skysparkle.matewave.coach.PositionFacts
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.PieceColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PositionFactsTest {

    private fun after(vararg ucis: String): Board {
        var board = Board.startPosition()
        for (uci in ucis) board = ChessEngine.applyMove(board, Move.fromUci(uci))
        return board
    }

    @Test
    fun startPositionIsEvenAndQuiet() {
        val facts = PositionFacts.of(Board.startPosition(), PieceColor.WHITE)
        assertEquals(0, facts.materialForMover)
        assertTrue(facts.hanging.isEmpty())
        assertEquals(20, facts.opponentMobility)
        assertEquals(0, facts.pawns.doubled)
        assertEquals(0, facts.pawns.isolated)
        assertEquals(0, facts.pawns.passed)
    }

    @Test
    fun aKnightLeftWhereItCanBeTakenIsHanging() {
        // 1. e4 e5 2. Nf3 Nc6 3. Nxe5: the knight on e5 is attacked by Nc6 and not defended.
        val board = after("e2e4", "e7e5", "g1f3", "b8c6", "f3e5")
        val facts = PositionFacts.of(board, PieceColor.WHITE)
        assertTrue(facts.hanging.any { it.startsWith("knight e5") })
        // The black knight on c6 is defended by the b7 pawn, so it is not hanging.
        val black = PositionFacts.of(board, PieceColor.BLACK)
        assertFalse(black.hanging.any { it.startsWith("knight c6") })
    }

    @Test
    fun pawnStructureCountsDoubledIsolatedAndPassedPawns() {
        val doubled = Board.fromFen("4k3/8/8/8/8/4P3/4P3/4K3 w - - 0 1")
        assertEquals(1, PositionFacts.of(doubled, PieceColor.WHITE).pawns.doubled)

        val isolated = Board.fromFen("4k3/8/8/8/8/8/4P3/4K3 w - - 0 1")
        assertEquals(1, PositionFacts.of(isolated, PieceColor.WHITE).pawns.isolated)

        val passed = Board.fromFen("4k3/8/8/8/8/8/4P3/4K3 w - - 0 1")
        assertEquals(1, PositionFacts.of(passed, PieceColor.WHITE).pawns.passed)

        val blocked = Board.fromFen("4k3/8/8/8/4p3/8/4P3/4K3 w - - 0 1")
        assertEquals(0, PositionFacts.of(blocked, PieceColor.WHITE).pawns.passed)
    }

    @Test
    fun checkingMovesOfTheOpponentAreCounted() {
        assertEquals(0, PositionFacts.of(Board.startPosition(), PieceColor.WHITE).opponentChecks)
        // 1. f3 e5 2. g4 allows 2... Qh4#.
        val board = after("f2f3", "e7e5", "g2g4")
        assertTrue(PositionFacts.of(board, PieceColor.WHITE).opponentChecks >= 1)
    }

    @Test
    fun explainAgainstListsTheDifferencesPlayedFirst() {
        val played = PositionFacts.of(after("e2e4"), PieceColor.WHITE)
        val engine = PositionFacts.of(after("b2b4"), PieceColor.WHITE)
        val text = played.explainAgainst(engine)
        assertTrue(text.contains("center"))
        assertTrue(text.contains(" vs "))
        assertEquals("", played.explainAgainst(played))
    }
}
