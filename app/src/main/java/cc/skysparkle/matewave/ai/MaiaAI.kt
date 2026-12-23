package cc.skysparkle.matewave.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random

/**
 * Human-like opponent: Maia-2 (CSSLab, University of Toronto, MIT), a neural net trained on
 * human games that predicts what a player of a given Elo would play instead of searching for
 * the best move. It is the "Human-like (Maia)" option next to the Stockfish-based levels.
 *
 * The model (`assets/maia2-rapid-fp16.onnx`, an fp16 export of the official Maia-2 rapid
 * weights) sees the board as 18 bitboards from the side to move's point of view (Black is
 * mirrored) plus both players' Elo bucket, and returns logits for a fixed 1880-move
 * vocabulary. Those logits are softmaxed over the legal moves and one is sampled, so the bot
 * keeps the human error profile. If the model or runtime is unavailable, [bestMove] returns
 * null and the caller falls back to [ChessAI].
 */
class MaiaAI(private val context: Context) {
    @Volatile private var session: OrtSession? = null
    @Volatile private var vocab: Map<String, Int>? = null
    /** Set when the model could not be loaded, so it is not read again on every move. */
    @Volatile private var failed = false

    private fun session(): OrtSession {
        session?.let { return it }
        synchronized(this) {
            session?.let { return it }
            val env = OrtEnvironment.getEnvironment()
            val bytes = context.assets.open(MODEL_ASSET).use { it.readBytes() }
            val options = OrtSession.SessionOptions()
            try {
                options.setIntraOpNumThreads(2)
                options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                return env.createSession(bytes, options).also { session = it }
            } finally {
                options.close()
            }
        }
    }

    private fun vocab(): Map<String, Int> {
        vocab?.let { return it }
        synchronized(this) {
            vocab?.let { return it }
            val lines = context.assets.open(MOVES_ASSET).bufferedReader().use { it.readLines() }
            return moveVocab(lines).also { vocab = it }
        }
    }

    /**
     * One human-like move for the side to move, or null when the position has no legal moves
     * or the model cannot run (the caller should fall back to [ChessAI]).
     */
    fun bestMove(
        board: Board,
        elo: Int,
        opponentElo: Int = elo,
        random: Random = Random(),
        isCancelled: () -> Boolean = { false }
    ): Move? {
        val legal = ChessEngine.legalMoves(board)
        if (legal.size <= 1) return legal.firstOrNull()
        if (isCancelled() || failed) return null
        return runCatching {
            val probabilities = maiaMoveProbabilities(session(), vocab(), board, elo, opponentElo)
                ?: return null
            MaiaPolicy.sample(probabilities, random)
        }.onFailure { failed = true }.getOrNull()
    }

    private companion object {
        const val MODEL_ASSET = "maia2-rapid-fp16.onnx"
        const val MOVES_ASSET = "maia2-moves.txt"
    }
}

/** Elo levels offered in the setup screen; Maia-2 buckets them by 100 anyway. */
val MAIA_LEVELS = intArrayOf(1100, 1500, 1900)

/** Flat index = channel * 64 + rank * 8 + file, a1 = 0, always from the side to move's view. */
internal object MaiaPolicy {
    const val CHANNELS = 18
    const val BOARD_TENSOR_SIZE = CHANNELS * 64

    class Input(val planes: FloatArray, val mirrored: Boolean)

    /** <1100 -> 0, [1100, 1200) -> 1, ..., [1900, 2000) -> 9, >=2000 -> 10. */
    fun eloCategory(elo: Int): Long = when {
        elo < 1100 -> 0
        elo >= 2000 -> 10
        else -> ((elo - 1100) / 100 + 1).toLong()
    }

    fun encode(board: Board): Input {
        val mirrored = board.sideToMove == PieceColor.BLACK
        val planes = FloatArray(BOARD_TENSOR_SIZE)
        for (sq in 0 until 64) {
            val piece = board.squares[sq] ?: continue
            val own = piece.color == board.sideToMove
            val channel = pieceChannel(piece.type) + if (own) 0 else 6
            planes[channel * 64 + (if (mirrored) sq xor 56 else sq)] = 1f
        }
        // The turn plane: after mirroring the side to move is always "White".
        for (i in 12 * 64 until 13 * 64) planes[i] = 1f
        castlingRights(board, mirrored).forEachIndexed { i, has ->
            if (has) for (j in (13 + i) * 64 until (14 + i) * 64) planes[j] = 1f
        }
        board.enPassantTarget?.let { ep ->
            planes[17 * 64 + (if (mirrored) ep xor 56 else ep)] = 1f
        }
        return Input(planes, mirrored)
    }

    /** UCI of [move] in the model's frame (side to move as White), promotion suffix kept. */
    fun moveKey(move: Move, mirrored: Boolean): String {
        val from = if (mirrored) move.from xor 56 else move.from
        val to = if (mirrored) move.to xor 56 else move.to
        val promotion = move.promotion?.symbol?.lowercaseChar()?.toString() ?: ""
        return Move.squareName(from) + Move.squareName(to) + promotion
    }

    /** Softmax restricted to the legal moves, most likely first. */
    fun probabilities(legal: List<Pair<Move, Int>>, logits: FloatArray): List<Pair<Move, Double>> {
        val max = legal.maxOf { logits[it.second] }
        val weights = legal.map { it.first to Math.exp((logits[it.second] - max).toDouble()) }
        val total = weights.sumOf { it.second }
        return weights.map { it.first to it.second / total }.sortedByDescending { it.second }
    }

    /** Samples the policy, dropping moves below [minP] (keeping the top one). */
    fun sample(probabilities: List<Pair<Move, Double>>, random: Random, minP: Double = 0.01): Move? {
        if (probabilities.isEmpty()) return null
        val pool = probabilities.filterIndexed { i, p -> i == 0 || p.second >= minP }
        val total = pool.sumOf { it.second }
        var r = random.nextDouble() * total
        for ((move, p) in pool) {
            r -= p
            if (r < 0) return move
        }
        return pool.last().first
    }

    private fun pieceChannel(type: PieceType): Int = when (type) {
        PieceType.PAWN -> 0
        PieceType.KNIGHT -> 1
        PieceType.BISHOP -> 2
        PieceType.ROOK -> 3
        PieceType.QUEEN -> 4
        PieceType.KING -> 5
    }

    /**
     * Castling rights in the order K, Q, k, q of the (possibly mirrored) board. Like
     * python-chess, a right only counts when the king and rook still stand on their squares.
     */
    private fun castlingRights(board: Board, mirrored: Boolean): BooleanArray {
        fun has(sq: Int, type: PieceType, color: PieceColor) =
            board.squares[sq]?.let { it.type == type && it.color == color } == true
        val wk = board.whiteKingSideCastle && has(4, PieceType.KING, PieceColor.WHITE) && has(7, PieceType.ROOK, PieceColor.WHITE)
        val wq = board.whiteQueenSideCastle && has(4, PieceType.KING, PieceColor.WHITE) && has(0, PieceType.ROOK, PieceColor.WHITE)
        val bk = board.blackKingSideCastle && has(60, PieceType.KING, PieceColor.BLACK) && has(63, PieceType.ROOK, PieceColor.BLACK)
        val bq = board.blackQueenSideCastle && has(60, PieceType.KING, PieceColor.BLACK) && has(56, PieceType.ROOK, PieceColor.BLACK)
        return if (mirrored) booleanArrayOf(bk, bq, wk, wq) else booleanArrayOf(wk, wq, bk, bq)
    }
}

/** Vocabulary lines (UCI moves in the model's fixed order) to move index. */
internal fun moveVocab(lines: List<String>): Map<String, Int> =
    lines.map { it.trim() }.filter { it.isNotEmpty() }.mapIndexed { index, uci -> uci to index }.toMap()

/**
 * One Maia-2 forward pass: legal moves with their probability, most likely first, or null when
 * the position has no legal moves or no legal move is in the vocabulary.
 */
internal fun maiaMoveProbabilities(
    session: OrtSession,
    vocab: Map<String, Int>,
    board: Board,
    elo: Int,
    opponentElo: Int
): List<Pair<Move, Double>>? {
    val legal = ChessEngine.legalMoves(board)
    if (legal.isEmpty()) return null
    val input = MaiaPolicy.encode(board)
    val indexed = legal.mapNotNull { move -> vocab[MaiaPolicy.moveKey(move, input.mirrored)]?.let { move to it } }
    if (indexed.isEmpty()) return null

    val env = OrtEnvironment.getEnvironment()
    val boards = directFloats(input.planes)
    val self = directLong(MaiaPolicy.eloCategory(elo))
    val opponent = directLong(MaiaPolicy.eloCategory(opponentElo))
    OnnxTensor.createTensor(env, boards, longArrayOf(1, MaiaPolicy.CHANNELS.toLong(), 8, 8)).use { boardsTensor ->
        OnnxTensor.createTensor(env, self, longArrayOf(1)).use { selfTensor ->
            OnnxTensor.createTensor(env, opponent, longArrayOf(1)).use { opponentTensor ->
                val inputs = mapOf("boards" to boardsTensor, "elo_self" to selfTensor, "elo_oppo" to opponentTensor)
                session.run(inputs).use { result ->
                    val logitsTensor = result.get(0) as OnnxTensor
                    val logits = FloatArray(logitsTensor.info.shape.last().toInt())
                    logitsTensor.floatBuffer.get(logits)
                    return MaiaPolicy.probabilities(indexed, logits)
                }
            }
        }
    }
}

private fun directFloats(values: FloatArray) =
    ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        .put(values).also { it.rewind() }

private fun directLong(value: Long) =
    ByteBuffer.allocateDirect(8).order(ByteOrder.nativeOrder()).asLongBuffer()
        .put(value).also { it.rewind() }
