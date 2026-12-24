package cc.skysparkle.matewave.analysis

import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceColor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.math.exp

/** A finished (or stopped) game to go through with Stockfish. */
data class ReviewSource(
    val startBoard: Board,
    /** The moves in SAN, as the move list shows them. */
    val sans: List<String>,
    val finalStatus: GameStatus,
    val timedOutSide: PieceColor? = null,
    val resignedSide: PieceColor? = null,
    val whiteName: String? = null,
    val blackName: String? = null,
    /** Show the board from Black's side. */
    val flipped: Boolean = false,
    /** The side the player had in this game; null for imported games or two humans on one device. */
    val playerColor: PieceColor? = null,
    /** Scores already worked out during the game, by position; reused instead of searched again. */
    val knownScores: List<PositionScore?> = emptyList(),
    /** An id for the game, so a review in progress is not started over for the same game. */
    val key: String = ""
)

/**
 * The whole game as Stockfish sees it, for the review screen. [whiteWin] holds White's winning
 * chance for each position (index 0 is the start), null where it is not known yet;
 * [bestMoves] the engine's move in each position.
 */
data class GameReview(
    val startBoard: Board,
    val boards: List<Board>,
    val moves: List<Move>,
    val sans: List<String>,
    val whiteWin: List<Double?>,
    val bestMoves: List<String?>,
    val marks: List<MoveMark?>,
    val bookPlies: Int,
    /** Share of the positions already scored, 0 to 1. */
    val progress: Float,
    val whiteAccuracy: Double?,
    val blackAccuracy: Double?,
    val finalStatus: GameStatus,
    val timedOutSide: PieceColor?,
    val resignedSide: PieceColor?,
    val whiteName: String?,
    val blackName: String?,
    val flipped: Boolean,
    /** The side the player had in this game; null when it is not known. */
    val playerColor: PieceColor? = null,
    /** Engine's best line from each position, in SAN, up to [PV_PLIES] moves; empty when unknown. */
    val pvSans: List<List<String>> = emptyList(),
    /** Engine's next-best candidate moves (SAN) from each position, from its alternative lines. */
    val candidateSans: List<List<String>> = emptyList()
) {
    val done: Boolean get() = progress >= 1f

    companion object {
        const val PV_PLIES = 6
    }
}

/**
 * Scores every position of a game, one after the other, and reports the review after each one.
 * Positions Lichess has a cloud evaluation for can be scored from that first, when allowed.
 */
class ReviewAnalyzer(private val source: ReviewSource, private val bookDepth: (List<String>) -> Int) {
    private val boards = ArrayList<Board>()
    private val moves = ArrayList<Move>()
    private val sans = ArrayList<String>()
    private val scores = ArrayList<PositionScore?>()
    private val bookPlies: Int

    init {
        boards.add(source.startBoard)
        for (san in source.sans) {
            val board = boards.last()
            val move = Notation.fromSan(board, san) ?: break
            moves.add(move)
            sans.add(san)
            boards.add(ChessEngine.applyMove(board, move))
        }
        for (i in boards.indices) scores.add(source.knownScores.getOrNull(i))
        bookPlies = if (Notation.isStandardStart(source.startBoard)) bookDepth(sans) else 0
    }

    /**
     * Works through the unscored positions. [cloud] may give a score without a search (for
     * example from the Lichess cloud); [onUpdate] receives the review after every position.
     */
    suspend fun run(cloud: (suspend (Board) -> PositionScore?)? = null, onUpdate: suspend (GameReview) -> Unit) {
        onUpdate(build())
        for (ply in bookPlies..moves.size) {
            currentCoroutineContext().ensureActive()
            if (scores[ply] != null || terminalWin(ply) != null) continue
            val board = boards[ply]
            val score = cloud?.invoke(board)
                ?: Stockfish.evaluate(board.toFen(), depth = 18, maxMillis = 1200)?.let { MoveClassifier.scoreOf(it) }
                ?: break
            scores[ply] = score
            onUpdate(build())
        }
        onUpdate(build(forceDone = true))
    }

    /** The mover's winning chance when the game ended on reaching position [ply]; null otherwise. */
    private fun terminalWin(ply: Int): Double? {
        if (ply == 0) return null
        val board = boards[ply]
        if (ChessEngine.legalMoves(board).isEmpty()) {
            return if (ChessEngine.isInCheck(board, board.sideToMove)) 100.0 else 50.0
        }
        val drawn = source.finalStatus == GameStatus.DRAW_REPETITION || source.finalStatus == GameStatus.DRAW_50_MOVES ||
            source.finalStatus == GameStatus.DRAW_MATERIAL
        return if (drawn && ply == moves.size) 50.0 else null
    }

    private fun build(forceDone: Boolean = false): GameReview {
        val count = moves.size
        val marks = ArrayList<MoveMark?>(count)
        for (i in 0 until count) {
            val before = scores[i]
            val after = scores[i + 1]
            val ended = if (after == null) terminalWin(i + 1) else null
            marks.add(
                when {
                    i < bookPlies -> MoveMark.BOOK
                    before == null || (after == null && ended == null) -> null
                    else -> MoveClassifier.classify(
                        boards[i], moves[i], before, after, ended,
                        inBook = false, previous = marks.getOrNull(i - 1)
                    )
                }
            )
        }
        val whiteWin = ArrayList<Double?>(count + 1)
        var needed = 0
        var scored = 0
        for (ply in 0..count) {
            val board = boards[ply]
            val score = scores[ply]
            val ended = terminalWin(ply)
            if (ply >= bookPlies) {
                needed++
                if (score != null || ended != null) scored++
            }
            whiteWin.add(
                when {
                    score != null -> if (board.sideToMove == PieceColor.WHITE) score.bestWin else 100.0 - score.bestWin
                    // A finished game: the winning chance of the side that made the last move.
                    ended != null -> if (board.sideToMove == PieceColor.WHITE) 100.0 - ended else ended
                    // Book theory counts as level.
                    ply < bookPlies -> 50.0
                    else -> null
                }
            )
        }
        return GameReview(
            startBoard = source.startBoard,
            boards = boards.toList(),
            moves = moves.toList(),
            sans = sans.toList(),
            whiteWin = whiteWin,
            bestMoves = scores.map { it?.bestMove },
            marks = marks,
            bookPlies = bookPlies,
            progress = if (forceDone || needed == 0) 1f else scored.toFloat() / needed,
            whiteAccuracy = accuracyOf(PieceColor.WHITE, whiteWin),
            blackAccuracy = accuracyOf(PieceColor.BLACK, whiteWin),
            finalStatus = source.finalStatus,
            timedOutSide = source.timedOutSide,
            resignedSide = source.resignedSide,
            whiteName = source.whiteName,
            blackName = source.blackName,
            flipped = source.flipped,
            playerColor = source.playerColor,
            pvSans = boards.indices.map { i ->
                val pv = scores.getOrNull(i)?.pv ?: return@map emptyList()
                pvToSan(boards[i], pv)
            },
            candidateSans = boards.indices.map { i ->
                val board = boards[i]
                scores.getOrNull(i)?.alts.orEmpty().mapNotNull { alt ->
                    val uci = alt.pv.firstOrNull() ?: return@mapNotNull null
                    val move = Notation.fromUci(board, uci) ?: return@mapNotNull null
                    Notation.toSan(board, move, withCheck = true)
                }
            }
        )
    }

    /** Converts the engine's UCI line from [start] to SAN, stopping at the first illegal move. */
    private fun pvToSan(start: Board, pv: List<String>): List<String> {
        var board = start
        val out = ArrayList<String>()
        for (uci in pv.take(GameReview.PV_PLIES)) {
            val move = Notation.fromUci(board, uci) ?: break
            out.add(Notation.toSan(board, move, withCheck = true))
            board = ChessEngine.applyMove(board, move)
        }
        return out
    }

    /**
     * Average accuracy of one side's moves after the book, from the winning chance each move gave
     * away, with the curve Lichess uses. Null until at least one such move is scored.
     */
    private fun accuracyOf(side: PieceColor, whiteWin: List<Double?>): Double? {
        var sum = 0.0
        var n = 0
        for (i in bookPlies until moves.size) {
            val mover = boards[i].sideToMove
            if (mover != side) continue
            val before = whiteWin[i] ?: continue
            val after = whiteWin[i + 1] ?: continue
            val drop = if (mover == PieceColor.WHITE) before - after else after - before
            sum += (103.1668 * exp(-0.04354 * drop.coerceAtLeast(0.0)) - 3.1669).coerceIn(0.0, 100.0)
            n++
        }
        return if (n == 0) null else sum / n
    }
}
