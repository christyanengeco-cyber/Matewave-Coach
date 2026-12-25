package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.analysis.GameReview
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType

/**
 * One "play a stretch of the game" lesson taken from a reviewed game: the position before a
 * real mistake, the side that made it, the engine's solution and the real continuation so the
 * opponent can follow what actually happened while the player repeats the game moves.
 */
data class ArenaLesson(
    val id: String,
    val startFen: String,
    val playerColor: PieceColor,
    val gameLabel: String?,
    val moveNumber: Int,
    val phase: GamePhase,
    val theme: CoachTheme,
    val cause: CoachCause?,
    val mark: MoveMark?,
    val lossPct: Double?,
    val playedSan: String,
    val playedUci: String,
    val bestSan: String,
    val bestUci: String,
    val whyFacts: String? = null,
    val bestLine: List<String> = emptyList(),
    /** Real game moves from the starting position, in UCI, starting with the mistake itself. */
    val realLine: List<String> = emptyList()
)

/** One move played by the user or the opponent while training a lesson. */
data class ArenaLessonMove(
    val san: String,
    val uci: String,
    val byPlayer: Boolean,
    val mark: MoveMark? = null,
    val lossPct: Double? = null,
    val bestSan: String? = null,
    val bestUci: String? = null
)

/** Context shown while training: the game, the move number/side and the phase of the lesson. */
object ArenaContext {
    fun phaseOf(fen: String, stored: GamePhase?): GamePhase {
        if (stored != null) return stored
        val board = runCatching { Board.fromFen(fen) }.getOrNull() ?: return GamePhase.MIDDLEGAME
        val pieces = board.squares.count { it != null && it.type != PieceType.KING && it.type != PieceType.PAWN }
        return when {
            pieces <= 6 -> GamePhase.ENDGAME
            board.fullmoveNumber <= 8 -> GamePhase.OPENING
            else -> GamePhase.MIDDLEGAME
        }
    }

    /** "12." for White's move, "12..." for Black's. */
    fun moveTag(fen: String): String {
        val board = runCatching { Board.fromFen(fen) }.getOrNull() ?: return ""
        return if (board.sideToMove == PieceColor.WHITE) "${board.fullmoveNumber}." else "${board.fullmoveNumber}..."
    }
}

object ArenaLessons {

    const val MAX_LESSONS = 8

    /**
     * Builds lessons from the same mistakes "Train my mistakes" picks (blunders, mistakes, misses
     * or any move that gave away at least 10% of the winning chances), worst first, capped at
     * [MAX_LESSONS]. Opening mistakes are included like any other phase.
     */
    fun from(review: GameReview): List<ArenaLesson> {
        val dossier = CoachDossierBuilder.from(review)
        val gameLabel = listOfNotNull(
            review.whiteName?.takeIf { it.isNotBlank() },
            review.blackName?.takeIf { it.isNotBlank() }
        ).joinToString(" vs ").takeIf { it.isNotBlank() }
        val seen = HashSet<String>()
        val lessons = ArrayList<ArenaLesson>()
        for (move in dossier.moves) {
            val bad = move.mark == MoveMark.BLUNDER || move.mark == MoveMark.MISTAKE || move.mark == MoveMark.MISS
            val lostChance = (move.lossPct ?: 0.0) >= 10.0
            if (!bad && !lostChance) continue
            val board = review.boards.getOrNull(move.ply) ?: continue
            val engineUci = move.bestUci ?: continue
            if (engineUci == move.uci) continue
            val best = Notation.fromUci(board, engineUci) ?: continue
            val legal = ChessEngine.legalMoves(board)
            if (legal.none { it.toUci() == engineUci }) continue
            val bestSan = Notation.toSan(board, best, legal, withCheck = true)
            val fen = board.toFen()
            if (!seen.add("$fen|$engineUci")) continue
            lessons.add(
                ArenaLesson(
                    id = "lesson:$fen|$engineUci",
                    startFen = fen,
                    playerColor = board.sideToMove,
                    gameLabel = gameLabel,
                    moveNumber = board.fullmoveNumber,
                    phase = move.phase,
                    theme = move.theme,
                    cause = move.cause,
                    mark = move.mark,
                    lossPct = move.lossPct,
                    playedSan = move.san,
                    playedUci = move.uci,
                    bestSan = bestSan,
                    bestUci = engineUci,
                    whyFacts = move.whyFacts,
                    bestLine = move.bestLine,
                    realLine = review.moves.drop(move.ply).map { it.toUci() }
                )
            )
        }
        return lessons.sortedWith(
            compareByDescending<ArenaLesson> { severity(it) }.thenByDescending { it.lossPct ?: 0.0 }
        ).take(MAX_LESSONS)
    }

    private fun severity(lesson: ArenaLesson): Int = when (lesson.mark) {
        MoveMark.BLUNDER -> 4
        MoveMark.MISS -> 3
        MoveMark.MISTAKE -> 2
        else -> 1
    }
}
