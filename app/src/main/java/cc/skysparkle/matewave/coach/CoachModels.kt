package cc.skysparkle.matewave.coach

import androidx.annotation.StringRes
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.PieceColor
import java.util.Locale
import kotlin.math.roundToInt

/** Which part of the game a move belongs to. */
enum class GamePhase(val label: String, @StringRes val labelRes: Int) {
    OPENING("opening", R.string.coach_text_phase_opening),
    MIDDLEGAME("middlegame", R.string.coach_text_phase_middlegame),
    ENDGAME("endgame", R.string.coach_text_phase_endgame)
}

/** Tactical or strategic idea the engine facts point to; a hint for the coach, never a calculation. */
enum class CoachTheme(val label: String, @StringRes val labelRes: Int) {
    BOOK("opening theory", R.string.coach_text_theme_book),
    OPENING("opening development", R.string.coach_text_theme_opening),
    MISSED_MATE("missed mate", R.string.coach_text_theme_missed_mate),
    ALLOWED_MATE("allowed mate", R.string.coach_text_theme_allowed_mate),
    MISSED_WIN("missed win", R.string.coach_text_theme_missed_win),
    HANGING_PIECE("hanging piece", R.string.coach_text_theme_hanging_piece),
    BAD_TRADE("bad exchange", R.string.coach_text_theme_bad_trade),
    FORK("fork", R.string.coach_text_theme_fork),
    CHECK("check", R.string.coach_text_theme_check),
    CAPTURE("capture", R.string.coach_text_theme_capture),
    PROMOTION("promotion", R.string.coach_text_theme_promotion),
    ENDGAME("endgame technique", R.string.coach_text_theme_endgame),
    POSITIONAL("positional play", R.string.coach_text_theme_positional)
}

/** Likely cause of a bad move, from the facts of the position. */
enum class CoachCause(val label: String, @StringRes val labelRes: Int) {
    MISSED_MATE("missed a forced mate", R.string.coach_text_cause_missed_mate),
    LEFT_PIECE_HANGING("left a piece where it could be taken", R.string.coach_text_cause_left_piece_hanging),
    BAD_TRADE("made a bad exchange", R.string.coach_text_cause_bad_trade),
    MISSED_THREAT("overlooked the opponent's threat", R.string.coach_text_cause_missed_threat),
    MISSED_WIN("did not convert a winning position", R.string.coach_text_cause_missed_win),
    OVERLOOKED_BETTER_MOVE("overlooked a better move", R.string.coach_text_cause_overlooked_better_move)
}

/** Header information of a game, from PGN headers or the live game. */
data class CoachGameMeta(
    val white: String = "White",
    val black: String = "Black",
    val result: String = "*",
    val event: String? = null,
    val date: String? = null,
    val eco: String? = null,
    val opening: String? = null,
    val timeControl: String? = null
)

/**
 * One played move with the engine facts: the mark, the winning chance given away, the engine's
 * best move and hints. The coach only narrates these facts.
 */
data class CoachMove(
    /** 0-based index in the move list (ply). */
    val ply: Int,
    /** Number shown in the move list: 1 for White's and Black's first move. */
    val number: Int,
    val side: PieceColor,
    val san: String,
    val uci: String,
    val mark: MoveMark?,
    /** Winning chance given away by the mover, in percentage points. */
    val lossPct: Double?,
    /** Engine's move when it differs from the one played; null otherwise. */
    val bestSan: String?,
    val bestUci: String?,
    /** Mover's winning chance before and after the move, 0..100. */
    val winBefore: Double?,
    val winAfter: Double?,
    val phase: GamePhase,
    val theme: CoachTheme,
    val piece: String,
    val cause: CoachCause?,
    val pgnComment: String? = null,
    val nags: List<Int> = emptyList(),
    /** The engine's best answer to this move, from the opponent's side. */
    val replySan: String? = null,
    /** True when the opponent could capture the piece that just moved. */
    val canBeCaptured: Boolean = false,
    /** Concrete differences against the engine's move: "hanging: knight e5 vs none; ...". */
    val whyFacts: String? = null,
    /** Engine's preferred line from before this move, in SAN (starts with the best move). */
    val bestLine: List<String> = emptyList(),
    /** Engine's expected continuation after this move, in SAN, from the opponent's side. */
    val afterLine: List<String> = emptyList(),
    /** Other moves the engine ranked next (from its alternative lines), in SAN. */
    val candidates: List<String> = emptyList()
) {
    /** "12. Nf6" for White, "12... Nf6" for Black. */
    val label: String
        get() = if (side == PieceColor.WHITE) "$number. $san" else "$number... $san"

    val isMistake: Boolean
        get() = mark in BAD_MARKS

    companion object {
        val BAD_MARKS = setOf(MoveMark.INACCURACY, MoveMark.MISTAKE, MoveMark.MISS, MoveMark.BLUNDER)
        private val GOOD_MARKS = setOf(MoveMark.BRILLIANT, MoveMark.GREAT, MoveMark.BEST, MoveMark.EXCELLENT, MoveMark.GOOD)
    }
}

/** Everything the coach knows about one game: engine facts and PGN metadata. */
data class CoachDossier(
    val meta: CoachGameMeta,
    val startFen: String,
    val finalFen: String,
    val finalStatus: GameStatus,
    val moves: List<CoachMove>,
    val whiteAccuracy: Double?,
    val blackAccuracy: Double?,
    val bookPlies: Int,
    val reviewComplete: Boolean = true,
    /** The side the player had, when known; null for imported games or two humans. */
    val playerColor: PieceColor? = null
) {
    fun moveAt(ply: Int): CoachMove? = moves.getOrNull(ply)

    /**
     * The moves worth showing first: blunders, misses, mistakes, inaccuracies and brilliancies,
     * worst first, returned in game order.
     */
    fun keyMoments(limit: Int = 3): List<CoachMove> =
        moves.filter { it.mark in KEY_MARKS }
            .sortedByDescending { momentScore(it) }
            .take(limit)
            .sortedBy { it.ply }

    /** The dossier as compact text for the prompt, never longer than [maxChars] (plus one note line). */
    fun toCompactText(maxChars: Int = 6000): String = compact(maxChars).first

    /** Every move of the game in order, just SAN and verdict, so the coach always knows the whole game. */
    fun indexText(): String = moves.joinToString(" ") { move ->
        if (move.mark == null) move.label else "${move.label} [${move.mark.name}]"
    }

    /** The moves that made it into [toCompactText]; only these get an AI comment. */
    fun promptMoves(maxChars: Int = 6000): List<CoachMove> = compact(maxChars).second

    /**
     * Builds the prompt text and the moves it mentions. When the whole game does not fit, notable
     * moves are kept first and then quiet moves until the budget is spent.
     */
    fun compact(maxChars: Int = 6000): Pair<String, List<CoachMove>> {
        val header = buildString {
            append("Game: ").append(meta.white).append(" vs ").append(meta.black)
                .append(" | result ").append(meta.result).append('\n')
            val opening = listOfNotNull(meta.eco?.takeIf { it.isNotBlank() }, meta.opening?.takeIf { it.isNotBlank() })
            if (opening.isNotEmpty()) append("Opening: ").append(opening.joinToString(" ")).append('\n')
            val acc = buildList {
                whiteAccuracy?.let { add("White " + pct(it) + "%") }
                blackAccuracy?.let { add("Black " + pct(it) + "%") }
            }
            if (acc.isNotEmpty()) append("Accuracy: ").append(acc.joinToString(", ")).append('\n')
            append("Facts from Stockfish (loss = winning chance the mover gave up; best = engine's move; reply = engine's answer to the move; can-be-taken = the opponent can capture the piece that moved; why = differences from the engine's move, played vs engine):\n")
        }
        val full = header + moves.joinToString("\n") { it.compactLine() }
        if (full.length <= maxChars) return full to moves

        val chosen = sortedSetOf<Int>()
        var used = header.length
        for (move in moves.sortedByDescending { importance(it) }) {
            if (importance(move) == 0) continue
            val line = move.compactLine()
            if (used + line.length + 1 > maxChars) continue
            chosen.add(move.ply)
            used += line.length + 1
        }
        val kept = moves.filter { it.ply in chosen }
        val omitted = moves.size - kept.size
        val note = if (omitted > 0) "\n($omitted quiet moves omitted)" else ""
        val text = header + kept.joinToString("\n") { it.compactLine() } + note
        return text to kept
    }

    companion object {
        private val KEY_MARKS = setOf(
            MoveMark.BLUNDER, MoveMark.MISS, MoveMark.MISTAKE, MoveMark.INACCURACY,
            MoveMark.BRILLIANT, MoveMark.GREAT
        )

        fun pct(value: Double): String = String.format(Locale.US, "%.1f", value)

        private fun momentScore(move: CoachMove): Double {
            val base = when (move.mark) {
                MoveMark.BLUNDER -> 100.0
                MoveMark.MISS -> 90.0
                MoveMark.MISTAKE -> 80.0
                MoveMark.INACCURACY -> 40.0
                MoveMark.BRILLIANT -> 70.0
                MoveMark.GREAT -> 60.0
                else -> 0.0
            }
            return base + (move.lossPct ?: 0.0)
        }

        private fun importance(move: CoachMove): Int = when (move.mark) {
            MoveMark.BLUNDER, MoveMark.MISS -> 5
            MoveMark.MISTAKE -> 4
            MoveMark.INACCURACY -> 3
            MoveMark.BRILLIANT, MoveMark.GREAT -> 2
            MoveMark.BOOK -> 0
            MoveMark.BEST, MoveMark.EXCELLENT, MoveMark.GOOD -> 1
            null -> if (move.lossPct != null) 1 else 0
        }
    }
}

private fun CoachMove.compactLine(): String = buildString {
    append("ply ").append(ply).append(' ')
    append(if (side == PieceColor.WHITE) "W " else "B ")
    append(label).append(" [").append(mark?.name ?: "UNSCORED").append(']')
    lossPct?.takeIf { it >= 0.5 }?.let { append(" loss=").append(CoachDossier.pct(it)).append('%') }
    if (winBefore != null && winAfter != null) {
        append(" win=").append(winBefore.roundToInt()).append("->").append(winAfter.roundToInt()).append('%')
    }
    bestSan?.let { append(" best=").append(it) }
    replySan?.let { append(" reply=").append(it) }
    if (canBeCaptured) append(" can-be-taken")
    whyFacts?.takeIf { it.isNotBlank() }?.let { append(" why=\"").append(it.take(220)).append('"') }
    if (theme != CoachTheme.POSITIONAL && theme != CoachTheme.OPENING) append(" theme=").append(theme.name.lowercase())
    if (mark in CoachMove.BAD_MARKS || mark == MoveMark.BRILLIANT) append(" piece=").append(piece)
    cause?.let { append(" cause=").append(it.name.lowercase()) }
    pgnComment?.takeIf { it.isNotBlank() }?.let {
        val short = it.replace('\n', ' ').take(120)
        append(" note=\"").append(short).append('"')
    }
}

/** One chat message; [ply] is the move it was asked about, so context can cross moves. */
data class CoachChatMessage(val fromUser: Boolean, val text: String, val ply: Int? = null)

/** One chat message sent to the OpenAI-compatible endpoint. */
data class CoachMessage(val role: String, val content: String)
