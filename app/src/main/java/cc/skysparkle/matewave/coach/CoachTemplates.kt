package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.engine.PieceColor

/** Offline coach: plain comment templates written only from the dossier facts. */
object CoachTemplates {

    fun markName(mark: MoveMark?): String = when (mark) {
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

    fun comment(move: CoachMove): String {
        val name = move.label
        val best = move.bestSan?.let { " $it was the move to play." } ?: ""
        val loss = move.lossPct
        return when (move.mark) {
            null -> "$name has not been scored by the engine yet."
            MoveMark.BOOK -> "$name is opening theory."
            MoveMark.BEST -> "$name is the best move." + themeNote(move)
            MoveMark.EXCELLENT -> "$name is excellent" + lossNote(loss) + "." + best
            MoveMark.GOOD -> "$name is a good move" + lossNote(loss) + "." + best
            MoveMark.BRILLIANT -> "$name is a brilliant move: a sacrifice that keeps the winning chances." + themeNote(move)
            MoveMark.GREAT -> "$name is a great move: the only move that keeps the advantage." + themeNote(move)
            MoveMark.INACCURACY -> "$name is an inaccuracy" + lossNote(loss) + "." + causeNote(move) + best
            MoveMark.MISTAKE -> "$name is a mistake" + lossNote(loss) + "." + causeNote(move) + best
            MoveMark.MISS -> "$name misses a chance" + lossNote(loss) + "." + causeNote(move) + best
            MoveMark.BLUNDER -> "$name is a blunder" + lossNote(loss) + "." + causeNote(move) + best
        }
    }

    fun summary(dossier: CoachDossier): String {
        val meta = dossier.meta
        val sb = StringBuilder("${meta.white} vs ${meta.black} (${meta.result}).")
        val accuracy = buildList {
            dossier.whiteAccuracy?.let { add("White ${CoachDossier.pct(it)}%") }
            dossier.blackAccuracy?.let { add("Black ${CoachDossier.pct(it)}%") }
        }
        if (accuracy.isNotEmpty()) sb.append(" Accuracy: ${accuracy.joinToString(", ")}.")
        val moves = dossier.moves
        if (moves.isEmpty()) return sb.toString()

        val blunders = moves.count { it.mark == MoveMark.BLUNDER }
        val mistakes = moves.count { it.mark == MoveMark.MISTAKE }
        val misses = moves.count { it.mark == MoveMark.MISS }
        val inaccuracies = moves.count { it.mark == MoveMark.INACCURACY }
        val bright = moves.count { it.mark == MoveMark.BRILLIANT || it.mark == MoveMark.GREAT }
        val counts = buildList {
            if (blunders > 0) add("$blunders blunder${if (blunders == 1) "" else "s"}")
            if (misses > 0) add("$misses missed chance${if (misses == 1) "" else "s"}")
            if (mistakes > 0) add("$mistakes mistake${if (mistakes == 1) "" else "s"}")
            if (inaccuracies > 0) add("$inaccuracies inaccuracy${if (inaccuracies == 1) "" else "ies"}")
            if (bright > 0) add("$bright great or brilliant move${if (bright == 1) "" else "s"}")
        }
        if (counts.isNotEmpty()) sb.append(" Both sides: ${counts.joinToString(", ")}.")

        val moments = dossier.keyMoments(3)
        if (moments.isNotEmpty()) {
            sb.append(" Key moments: ")
            sb.append(moments.joinToString("; ") { "${it.label} (${markName(it.mark)})" })
            sb.append('.')
        } else {
            sb.append(" No major mistakes stood out.")
        }
        return sb.toString()
    }

    /** Offline answer for the chat: the template comment plus the engine's better move, if any. */
    fun chatAnswer(move: CoachMove): String {
        val base = comment(move)
        val extra = buildList {
            if (move.cause != null) add("Likely cause: ${move.cause.label}.")
            if (move.theme != CoachTheme.POSITIONAL && move.theme != CoachTheme.OPENING) {
                add("Theme: ${move.theme.label}.")
            }
            if (move.bestSan == null && move.mark in setOf(MoveMark.BEST, MoveMark.BRILLIANT, MoveMark.GREAT)) {
                add("The engine agrees this was the strongest move.")
            }
        }
        val suffix = if (extra.isEmpty()) "" else " " + extra.joinToString(" ")
        return base + suffix
    }

    fun sideName(side: PieceColor): String = if (side == PieceColor.WHITE) "White" else "Black"

    private fun lossNote(loss: Double?): String =
        if (loss != null && loss >= 0.5) " (it gives up about ${CoachDossier.pct(loss)}% of the winning chances)" else ""

    private fun causeNote(move: CoachMove): String = when (move.cause) {
        CoachCause.MISSED_MATE -> " A forced mate was available."
        CoachCause.LEFT_PIECE_HANGING -> " It leaves a piece where the opponent can take it."
        CoachCause.BAD_TRADE -> " The exchange is bad: the opponent can win material."
        CoachCause.MISSED_THREAT -> " It overlooks the opponent's threat."
        CoachCause.MISSED_WIN -> " It lets a winning position slip."
        CoachCause.OVERLOOKED_BETTER_MOVE, null -> ""
    }

    private fun themeNote(move: CoachMove): String = when (move.theme) {
        CoachTheme.FORK -> " It makes a fork."
        CoachTheme.CHECK -> " It gives check."
        CoachTheme.PROMOTION -> " It promotes a pawn."
        CoachTheme.CAPTURE -> " It wins material."
        else -> ""
    }
}
