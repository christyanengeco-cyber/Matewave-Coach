package cc.skysparkle.matewave.coach

import android.content.res.Resources
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.engine.PieceColor

/**
 * Offline coach: plain comment templates written only from the dossier facts. Every builder takes
 * optional [Resources]: with them the text comes from `strings_coach_text.xml`, without them the
 * English template is returned (prompts and JVM tests run without Android resources).
 */
object CoachTemplates {

    fun markName(mark: MoveMark?, res: Resources? = null): String =
        res?.getString(markRes(mark)) ?: when (mark) {
            MoveMark.BRILLIANT -> "Brilliant"
            MoveMark.GREAT -> "Great move"
            MoveMark.BEST -> "Best move"
            MoveMark.EXCELLENT -> "Excellent"
            MoveMark.GOOD -> "Good"
            MoveMark.BOOK -> "Book move"
            MoveMark.INACCURACY -> "Inaccuracy"
            MoveMark.MISTAKE -> "Mistake"
            MoveMark.MISS -> "Miss"
            MoveMark.BLUNDER -> "Blunder"
            null -> "Not scored"
        }

    fun comment(move: CoachMove, res: Resources? = null): String {
        val name = move.label
        val best = move.bestSan?.let {
            coachText(res, R.string.coach_text_best_note, " %1\$s was the move to play.", it)
        } ?: ""
        val loss = lossNote(move.lossPct, res)
        return when (move.mark) {
            null -> coachText(res, R.string.coach_text_comment_unscored, "%1\$s has not been scored by the engine yet.", name)
            MoveMark.BOOK -> coachText(res, R.string.coach_text_comment_book, "%1\$s is opening theory.", name)
            MoveMark.BEST -> coachText(res, R.string.coach_text_comment_best, "%1\$s is the best move.", name) + themeNote(move, res)
            MoveMark.EXCELLENT -> coachText(res, R.string.coach_text_comment_excellent, "%1\$s is excellent", name) + loss + "." + best
            MoveMark.GOOD -> coachText(res, R.string.coach_text_comment_good, "%1\$s is a good move", name) + loss + "." + best
            MoveMark.BRILLIANT -> coachText(
                res, R.string.coach_text_comment_brilliant,
                "%1\$s is a brilliant move: a sacrifice that keeps the winning chances.", name
            ) + themeNote(move, res)
            MoveMark.GREAT -> coachText(
                res, R.string.coach_text_comment_great,
                "%1\$s is a great move: the only move that keeps the advantage.", name
            ) + themeNote(move, res)
            MoveMark.INACCURACY -> coachText(res, R.string.coach_text_comment_inaccuracy, "%1\$s is an inaccuracy", name) +
                loss + "." + causeNote(move, res) + best
            MoveMark.MISTAKE -> coachText(res, R.string.coach_text_comment_mistake, "%1\$s is a mistake", name) +
                loss + "." + causeNote(move, res) + best
            MoveMark.MISS -> coachText(res, R.string.coach_text_comment_miss, "%1\$s misses a chance", name) +
                loss + "." + causeNote(move, res) + best
            MoveMark.BLUNDER -> coachText(res, R.string.coach_text_comment_blunder, "%1\$s is a blunder", name) +
                loss + "." + causeNote(move, res) + best
        }
    }

    fun summary(dossier: CoachDossier, res: Resources? = null): String {
        val meta = dossier.meta
        val sb = StringBuilder(
            coachText(res, R.string.coach_text_summary_intro, "%1\$s vs %2\$s (%3\$s).", meta.white, meta.black, meta.result)
        )
        val accuracy = buildList {
            dossier.whiteAccuracy?.let { add(sideName(PieceColor.WHITE, res) + " " + CoachDossier.pct(it) + "%") }
            dossier.blackAccuracy?.let { add(sideName(PieceColor.BLACK, res) + " " + CoachDossier.pct(it) + "%") }
        }
        if (accuracy.isNotEmpty()) {
            sb.append(coachText(res, R.string.coach_text_summary_accuracy, " Accuracy: %1\$s.", accuracy.joinToString(", ")))
        }
        val moves = dossier.moves
        if (moves.isEmpty()) return sb.toString()

        val counts = countsText(moves, res)
        if (counts.isNotEmpty()) {
            sb.append(coachText(res, R.string.coach_text_summary_counts, " Both sides: %1\$s.", counts))
        }

        val moments = dossier.keyMoments(3)
        if (moments.isNotEmpty()) {
            val text = moments.joinToString("; ") { "${it.label} (${markName(it.mark, res)})" }
            sb.append(coachText(res, R.string.coach_text_summary_key_moments, " Key moments: %1\$s.", text))
        } else {
            sb.append(coachText(res, R.string.coach_text_summary_no_mistakes, " No major mistakes stood out."))
        }
        return sb.toString()
    }

    /** "3 blunders, 1 mistake..." for the summary; [res] also localizes the plurals. */
    fun countsText(moves: List<CoachMove>, res: Resources? = null): String {
        val blunders = moves.count { it.mark == MoveMark.BLUNDER }
        val misses = moves.count { it.mark == MoveMark.MISS }
        val mistakes = moves.count { it.mark == MoveMark.MISTAKE }
        val inaccuracies = moves.count { it.mark == MoveMark.INACCURACY }
        val bright = moves.count { it.mark == MoveMark.BRILLIANT || it.mark == MoveMark.GREAT }
        return buildList {
            if (blunders > 0) add(
                countText(res, R.plurals.coach_text_blunders, blunders, "$blunders blunder${if (blunders == 1) "" else "s"}")
            )
            if (misses > 0) add(
                countText(res, R.plurals.coach_text_misses, misses, "$misses missed chance${if (misses == 1) "" else "s"}")
            )
            if (mistakes > 0) add(
                countText(res, R.plurals.coach_text_mistakes, mistakes, "$mistakes mistake${if (mistakes == 1) "" else "s"}")
            )
            if (inaccuracies > 0) add(
                countText(
                    res, R.plurals.coach_text_inaccuracies, inaccuracies,
                    "$inaccuracies inaccuracy${if (inaccuracies == 1) "" else "ies"}"
                )
            )
            if (bright > 0) add(
                countText(
                    res, R.plurals.coach_text_bright, bright,
                    "$bright great or brilliant move${if (bright == 1) "" else "s"}"
                )
            )
        }.joinToString(", ")
    }

    /** Offline answer for the chat: the template comment plus the engine's better move, if any. */
    fun chatAnswer(move: CoachMove, res: Resources? = null): String {
        val base = comment(move, res)
        val extra = buildList {
            move.cause?.let {
                add(coachText(res, R.string.coach_text_chat_cause, "Likely cause: %1\$s.", causeName(it, res)))
            }
            if (move.theme != CoachTheme.POSITIONAL && move.theme != CoachTheme.OPENING) {
                add(coachText(res, R.string.coach_text_chat_theme, "Theme: %1\$s.", themeName(move.theme, res)))
            }
            if (move.bestSan == null && move.mark in setOf(MoveMark.BEST, MoveMark.BRILLIANT, MoveMark.GREAT)) {
                add(coachText(res, R.string.coach_text_chat_engine_agrees, "The engine agrees this was the strongest move."))
            }
        }
        val suffix = if (extra.isEmpty()) "" else " " + extra.joinToString(" ")
        return base + suffix
    }

    fun sideName(side: PieceColor, res: Resources? = null): String =
        res?.getString(if (side == PieceColor.WHITE) R.string.coach_text_side_white else R.string.coach_text_side_black)
            ?: (if (side == PieceColor.WHITE) "White" else "Black")

    fun themeName(theme: CoachTheme, res: Resources? = null): String =
        res?.getString(theme.labelRes) ?: theme.label

    fun causeName(cause: CoachCause, res: Resources? = null): String =
        res?.getString(cause.labelRes) ?: cause.label

    private fun markRes(mark: MoveMark?): Int = when (mark) {
        MoveMark.BRILLIANT -> R.string.coach_text_mark_brilliant
        MoveMark.GREAT -> R.string.coach_text_mark_great
        MoveMark.BEST -> R.string.coach_text_mark_best
        MoveMark.EXCELLENT -> R.string.coach_text_mark_excellent
        MoveMark.GOOD -> R.string.coach_text_mark_good
        MoveMark.BOOK -> R.string.coach_text_mark_book
        MoveMark.INACCURACY -> R.string.coach_text_mark_inaccuracy
        MoveMark.MISTAKE -> R.string.coach_text_mark_mistake
        MoveMark.MISS -> R.string.coach_text_mark_miss
        MoveMark.BLUNDER -> R.string.coach_text_mark_blunder
        null -> R.string.coach_text_mark_unscored
    }

    private fun countText(res: Resources?, id: Int, n: Int, english: String): String =
        res?.getQuantityString(id, n, n) ?: english

    private fun lossNote(loss: Double?, res: Resources?): String =
        if (loss != null && loss >= 0.5) {
            coachText(
                res, R.string.coach_text_loss_note,
                " (it gives up about %1\$s%% of the winning chances)", CoachDossier.pct(loss)
            )
        } else ""

    private fun causeNote(move: CoachMove, res: Resources?): String = when (move.cause) {
        CoachCause.MISSED_MATE -> coachText(res, R.string.coach_text_cause_note_missed_mate, " A forced mate was available.")
        CoachCause.LEFT_PIECE_HANGING -> coachText(
            res, R.string.coach_text_cause_note_left_piece_hanging,
            " It leaves a piece where the opponent can take it."
        )
        CoachCause.BAD_TRADE -> coachText(
            res, R.string.coach_text_cause_note_bad_trade,
            " The exchange is bad: the opponent can win material."
        )
        CoachCause.MISSED_THREAT -> coachText(res, R.string.coach_text_cause_note_missed_threat, " It overlooks the opponent's threat.")
        CoachCause.MISSED_WIN -> coachText(res, R.string.coach_text_cause_note_missed_win, " It lets a winning position slip.")
        CoachCause.OVERLOOKED_BETTER_MOVE, null -> ""
    }

    private fun themeNote(move: CoachMove, res: Resources?): String = when (move.theme) {
        CoachTheme.FORK -> coachText(res, R.string.coach_text_theme_note_fork, " It makes a fork.")
        CoachTheme.CHECK -> coachText(res, R.string.coach_text_theme_note_check, " It gives check.")
        CoachTheme.PROMOTION -> coachText(res, R.string.coach_text_theme_note_promotion, " It promotes a pawn.")
        CoachTheme.CAPTURE -> coachText(res, R.string.coach_text_theme_note_capture, " It wins material.")
        else -> ""
    }
}
