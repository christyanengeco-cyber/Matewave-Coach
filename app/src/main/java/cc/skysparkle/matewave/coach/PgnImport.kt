package cc.skysparkle.matewave.coach

import android.content.res.Resources
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceColor

/**
 * Reads a PGN game of any origin: headers, SAN moves, NAGs, comments and result. Variations are
 * skipped; every move is checked against [ChessEngine], so an illegal PGN is rejected with a
 * clear message instead of producing a broken review.
 */
object PgnImport {

    private val HEADER = Regex("""^\[([A-Za-z0-9_]+)\s+"(.*)"\]\s*$""")
    private val MOVE_NUMBER = Regex("""^\d+\.+""")
    private val CLOCK = Regex("""\[%[^\]]*]""")
    private val RESULTS = setOf("1-0", "0-1", "1/2-1/2", "*")

    data class PgnMove(
        val san: String,
        val uci: String,
        val comment: String? = null,
        val nags: List<Int> = emptyList()
    )

    data class ImportedGame(
        val headers: Map<String, String>,
        val meta: CoachGameMeta,
        val startBoard: Board,
        val moves: List<PgnMove>,
        val result: String,
        val finalStatus: GameStatus,
        val resignedSide: PieceColor? = null,
        val timedOutSide: PieceColor? = null
    ) {
        val sans: List<String> get() = moves.map { it.san }
    }

    /**
     * Parses the first game in [text]. Throws [IllegalArgumentException] when it cannot be read;
     * with [res] the message is localized, otherwise it stays English.
     */
    fun parse(text: String, res: Resources? = null): ImportedGame {
        val clean = text.trim().removePrefix("\uFEFF")
        if (clean.isEmpty()) {
            throw IllegalArgumentException(coachText(res, R.string.coach_text_pgn_empty, "The PGN is empty."))
        }
        val headers = LinkedHashMap<String, String>()
        val moveText = StringBuilder()
        var inMoves = false
        for (raw in clean.split(Regex("\r?\n"))) {
            val line = raw.trim()
            if (!inMoves) {
                if (line.isEmpty()) continue
                val m = HEADER.matchEntire(line)
                if (m != null) {
                    headers[m.groupValues[1]] = unescape(m.groupValues[2])
                    continue
                }
                inMoves = true
            }
            moveText.append(raw).append('\n')
        }

        val startBoard = headers["FEN"]?.takeIf { it.isNotBlank() }?.let { fen ->
            runCatching { Board.fromFen(fen) }.getOrElse {
                throw IllegalArgumentException(
                    coachText(res, R.string.coach_text_pgn_invalid_fen, "Invalid FEN header: %1\$s", fen)
                )
            }
        } ?: Board.startPosition()

        val sans = ArrayList<String>()
        val ucis = ArrayList<String>()
        val comments = ArrayList<String?>()
        val nags = ArrayList<MutableList<Int>>()
        val legalAtStart = ChessEngine.legalMoves(startBoard)
        var board = startBoard
        var legal = legalAtStart
        var resultToken: String? = null

        fun addMove(san: String, uci: String, extraNags: List<Int>) {
            sans.add(san)
            ucis.add(uci)
            comments.add(null)
            nags.add(extraNags.toMutableList())
        }

        fun attachComment(raw: String) {
            if (sans.isEmpty()) return
            val cleaned = raw.replace(CLOCK, "").replace(Regex("\\s+"), " ").trim()
            if (cleaned.isEmpty()) return
            val at = comments.size - 1
            comments[at] = if (comments[at].isNullOrBlank()) cleaned else comments[at] + " " + cleaned
        }

        val text_ = moveText.toString()
        var i = 0
        var stopped = false
        while (i < text_.length && !stopped) {
            val c = text_[i]
            when {
                c.isWhitespace() -> i++
                c == '{' -> {
                    val end = text_.indexOf('}', i + 1)
                    val body = if (end < 0) text_.substring(i + 1) else text_.substring(i + 1, end)
                    attachComment(body)
                    i = if (end < 0) text_.length else end + 1
                }
                c == ';' -> {
                    val end = text_.indexOf('\n', i)
                    i = if (end < 0) text_.length else end + 1
                }
                c == '(' -> {
                    // Variations are not part of the game; skip them, including nested ones.
                    var depth = 0
                    while (i < text_.length) {
                        val ch = text_[i]
                        if (ch == '{') {
                            val end = text_.indexOf('}', i + 1)
                            i = if (end < 0) text_.length else end + 1
                            continue
                        }
                        if (ch == '(') depth++
                        if (ch == ')') {
                            depth--
                            if (depth == 0) {
                                i++
                                break
                            }
                        }
                        i++
                    }
                }
                c == '$' -> {
                    var j = i + 1
                    while (j < text_.length && text_[j].isDigit()) j++
                    val nag = text_.substring(i + 1, j).toIntOrNull()
                    if (nag != null && nags.isNotEmpty()) nags[nags.size - 1].add(nag)
                    i = if (j > i + 1) j else i + 1
                }
                c == ')' || c == '}' -> i++ // stray closing markers: ignore
                else -> {
                    var j = i
                    while (j < text_.length && !text_[j].isWhitespace() && text_[j] !in "{}();$") j++
                    val raw = text_.substring(i, j)
                    i = j
                    val token = raw.trim()
                    if (token.isEmpty()) continue

                    var body = token
                    val number = MOVE_NUMBER.find(body)
                    if (number != null) body = body.substring(number.range.last + 1)
                    if (body.isEmpty()) continue
                    if (body in RESULTS) {
                        resultToken = body
                        stopped = true
                        continue
                    }
                    if (body == "..." || body == "e.p." || body == "ep") continue

                    var suffixes = ""
                    while (body.isNotEmpty() && (body.last() == '!' || body.last() == '?')) {
                        suffixes = body.last() + suffixes
                        body = body.dropLast(1)
                    }
                    if (body.isEmpty()) continue
                    val suffixNag = when (suffixes) {
                        "!" -> 1
                        "?" -> 2
                        "!!" -> 3
                        "??" -> 4
                        "!?" -> 5
                        "?!" -> 6
                        else -> null
                    }
                    val move = Notation.fromSan(board, body, legal)
                        ?: Notation.fromUci(board, body)
                        ?: throw IllegalArgumentException(
                            coachText(
                                res, R.string.coach_text_pgn_illegal_move,
                                "Illegal move \"%1\$s\": no legal move matches it in the position after %2\$s",
                                token, movesSummary(sans, res)
                            )
                        )
                    val san = Notation.toSan(board, move, legal, withCheck = true)
                    val uci = move.toUci()
                    addMove(san, uci, listOfNotNull(suffixNag))
                    board = ChessEngine.applyMove(board, move)
                    legal = ChessEngine.legalMoves(board)
                }
            }
        }
        if (sans.isEmpty()) {
            throw IllegalArgumentException(coachText(res, R.string.coach_text_pgn_no_moves, "No moves found in the PGN."))
        }
        val result = resultToken ?: headers["Result"]?.takeIf { it in RESULTS } ?: "*"
        val termination = headers["Termination"]?.lowercase().orEmpty()
        val mate = legal.isEmpty()
        val loser = when (result) {
            "1-0" -> PieceColor.BLACK
            "0-1" -> PieceColor.WHITE
            else -> null
        }
        val timeForfeit = termination.contains("time") || termination.contains("forfeit")
        val finalStatus = when {
            mate && ChessEngine.isInCheck(board, board.sideToMove) -> GameStatus.CHECKMATE
            mate -> GameStatus.STALEMATE
            loser != null -> if (timeForfeit) GameStatus.TIMEOUT else GameStatus.RESIGNATION
            result == "1/2-1/2" -> when {
                termination.contains("stalemate") -> GameStatus.STALEMATE
                termination.contains("repetition") -> GameStatus.DRAW_REPETITION
                termination.contains("fifty") || termination.contains("50") -> GameStatus.DRAW_50_MOVES
                termination.contains("insufficient") || termination.contains("material") ||
                    ChessEngine.isDeadPosition(board) -> GameStatus.DRAW_MATERIAL
                else -> GameStatus.DRAW_AGREEMENT
            }
            else -> GameStatus.ONGOING
        }
        val meta = CoachGameMeta(
            white = name(headers["White"]) ?: "White",
            black = name(headers["Black"]) ?: "Black",
            result = result,
            event = optional(headers["Event"]),
            date = optional(headers["Date"]),
            eco = optional(headers["ECO"]),
            opening = optional(headers["Opening"]),
            timeControl = optional(headers["TimeControl"])
        )
        val moves = sans.indices.map { PgnMove(sans[it], ucis[it], comments[it], nags[it].toList()) }
        return ImportedGame(
            headers = headers,
            meta = meta,
            startBoard = startBoard,
            moves = moves,
            result = result,
            finalStatus = finalStatus,
            resignedSide = if (finalStatus == GameStatus.RESIGNATION) loser else null,
            timedOutSide = if (finalStatus == GameStatus.TIMEOUT) loser else null
        )
    }

    private fun movesSummary(sans: List<String>, res: Resources?): String =
        if (sans.isEmpty()) {
            coachText(res, R.string.coach_text_pgn_start, "the start")
        } else {
            sans.takeLast(6).joinToString(" ")
        }

    private fun unescape(value: String): String =
        value.replace("\\\"", "\"").replace("\\\\", "\\")

    private fun optional(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() && it != "?" && it != "????.??.??" }

    private fun name(value: String?): String? =
        value?.trim()?.takeIf { it.isNotEmpty() && it != "?" }
}
