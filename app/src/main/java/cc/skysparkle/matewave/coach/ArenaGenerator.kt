package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.analysis.GameReview
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Notation

/** One training exercise: a position from a real game where the player erred, and Stockfish's best move. */
data class ArenaCard(
    /** Stable key: position plus best move, so the same exercise is never stored twice. */
    val id: String,
    val fen: String,
    val bestUci: String,
    val bestSan: String,
    val playedUci: String,
    val playedSan: String,
    val mark: MoveMark?,
    val lossPct: Double?,
    val theme: CoachTheme,
    val cause: CoachCause?,
    val gameLabel: String? = null,
    /** Engine's preferred line from the position, in SAN (starts with the best move). */
    val bestLine: List<String> = emptyList(),
    /** Concrete differences between the played move and the engine's move, for the chat. */
    val whyFacts: String? = null,
    /** Phase of the game where the mistake happened; null on cards saved before this was recorded. */
    val phase: GamePhase? = null,
    /** Cached AI (or offline) considerations shown after the solution is revealed. */
    val considerations: String? = null,
    /** Spaced repetition: when the card is due again (epoch millis), 0 means new/due now. */
    val dueAt: Long = 0L,
    val intervalDays: Int = 0,
    val streak: Int = 0,
    val solvedCount: Int = 0,
    val failedCount: Int = 0
)

object ArenaGenerator {

    const val MAX_CARDS = 40

    /**
     * Picks the positions worth drilling from a finished review: blunders, mistakes, misses and
     * any move that gave away at least 10% of the winning chances (a lost opportunity). The
     * solution is the engine's best move recorded in [GameReview.bestMoves] and it is checked
     * against the legal moves of the position before becoming a card.
     */
    fun from(review: GameReview): List<ArenaCard> {
        val dossier = CoachDossierBuilder.from(review)
        val gameLabel = listOfNotNull(
            review.whiteName?.takeIf { it.isNotBlank() },
            review.blackName?.takeIf { it.isNotBlank() }
        ).joinToString(" vs ").takeIf { it.isNotBlank() }
        val seen = HashSet<String>()
        val cards = ArrayList<ArenaCard>()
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
            val id = "$fen|$engineUci"
            if (!seen.add(id)) continue
            cards.add(
                ArenaCard(
                    id = id,
                    fen = fen,
                    bestUci = engineUci,
                    bestSan = bestSan,
                    playedUci = move.uci,
                    playedSan = move.san,
                    mark = move.mark,
                    lossPct = move.lossPct,
                    theme = move.theme,
                    cause = move.cause,
                    gameLabel = gameLabel,
                    bestLine = move.bestLine,
                    whyFacts = move.whyFacts,
                    phase = move.phase
                )
            )
        }
        return cards.sortedWith(
            compareByDescending<ArenaCard> { severity(it) }.thenByDescending { it.lossPct ?: 0.0 }
        ).take(MAX_CARDS)
    }

    private fun severity(card: ArenaCard): Int = when (card.mark) {
        MoveMark.BLUNDER -> 4
        MoveMark.MISS -> 3
        MoveMark.MISTAKE -> 2
        else -> 1
    }
}

/** Spaced repetition for arena cards. Pure functions so the scheduling is unit-tested. */
object ArenaScheduler {
    const val DAY_MS = 24L * 60 * 60 * 1000
    private val INTERVALS = intArrayOf(1, 3, 7, 14, 30, 60)

    fun isDue(card: ArenaCard, now: Long): Boolean = card.dueAt <= now

    /** Cards due at [now], oldest due first and the hardest (most failures) before the rest. */
    fun due(cards: List<ArenaCard>, now: Long): List<ArenaCard> =
        cards.filter { isDue(it, now) }
            .sortedWith(compareBy<ArenaCard> { it.dueAt }.thenByDescending { it.failedCount })

    /** Right answers grow the interval; a wrong answer resets it and makes the card due now. */
    fun answer(card: ArenaCard, correct: Boolean, now: Long): ArenaCard =
        if (correct) {
            val streak = card.streak + 1
            val interval = INTERVALS[(streak - 1).coerceIn(0, INTERVALS.lastIndex)]
            card.copy(
                streak = streak,
                intervalDays = interval,
                dueAt = now + interval * DAY_MS,
                solvedCount = card.solvedCount + 1
            )
        } else {
            card.copy(
                streak = 0,
                intervalDays = 0,
                dueAt = now,
                failedCount = card.failedCount + 1
            )
        }
}
