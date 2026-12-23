package cc.skysparkle.matewave

import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import cc.skysparkle.matewave.ai.maiaMoveProbabilities
import cc.skysparkle.matewave.ai.moveVocab
import cc.skysparkle.matewave.engine.Board
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Runs the shipped fp16 Maia-2 model in the JVM and compares it with the reference predictions
 * of the maia2-onnx project (MIT, IndieFoundry; top moves from the official PyTorch model).
 */
class MaiaModelTest {
    private val golden = listOf(
        Golden("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", 1100, 1100, "g1f3", 0.3018),
        Golden("r1bqkbnr/pppp1ppp/2n5/1B2p3/4P3/5N2/PPPP1PPP/RNBQK2R b KQkq - 3 3", 1900, 1100, "d7d6", 0.4625),
        Golden("rnbqkbnr/pppp1ppp/8/8/3pP3/2P5/PP3PPP/RNBQKBNR b KQkq - 0 3", 1900, 1100, "d4c3", 0.6717),
        Golden("R7/P4k2/8/8/8/8/r5PK/8 w - - 0 1", 1100, 1100, "h2h3", 0.7155)
    )

    private data class Golden(val fen: String, val elo: Int, val opponentElo: Int, val top: String, val probability: Double)

    @Test
    fun `model reproduces the maia2 reference moves`() {
        val model = File("src/main/assets/maia2-rapid-fp16.onnx")
        assumeTrue("Maia-2 model not present", model.exists())
        val vocab = moveVocab(File("src/main/assets/maia2-moves.txt").readLines())
        val env = OrtEnvironment.getEnvironment()
        val session = env.createSession(model.readBytes(), OrtSession.SessionOptions())
        try {
            for (case in golden) {
                val probabilities = maiaMoveProbabilities(session, vocab, Board.fromFen(case.fen), case.elo, case.opponentElo)
                assertNotNull(case.fen, probabilities)
                val best = probabilities!!.first()
                assertEquals(case.fen, case.top, best.first.toUci())
                assertEquals(case.fen, case.probability, best.second, 0.02)
                assertEquals(case.fen, 1.0, probabilities.sumOf { it.second }, 1e-4)
                assertTrue(case.fen, probabilities.size > 1)
            }
        } finally {
            session.close()
        }
    }
}
