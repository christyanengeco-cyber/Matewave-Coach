package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.analysis.GameReview
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType
import cc.skysparkle.matewave.engine.opposite

/**
 * Turns a finished [GameReview] (and, when available, the imported PGN) into the compact dossier
 * the coach writes from. Every field is a chess fact taken from the engine or the board; the
 * theme and cause are hints derived from those facts, never engine calculations of their own.
 */
object CoachDossierBuilder {

    fun from(review: GameReview, imported: PgnImport.ImportedGame? = null): CoachDossier {
        val moves = review.moves.indices.map { ply -> buildMove(review, imported, ply) }
        return CoachDossier(
            meta = imported?.meta ?: metaFrom(review),
            startFen = review.startBoard.toFen(),
            finalFen = (review.boards.lastOrNull() ?: review.startBoard).toFen(),
            finalStatus = review.finalStatus,
            moves = moves,
            whiteAccuracy = review.whiteAccuracy,
            blackAccuracy = review.blackAccuracy,
            bookPlies = review.bookPlies,
            reviewComplete = review.done,
            playerColor = review.playerColor
        )
    }

    /**
     * One-move dossier for a training arena card: the position before the mistake, the move that
     * was played and the engine's solution, so the chat can explain why the solution is better.
     * The player is the side to move in [card], who made the mistake.
     */
    fun fromCard(card: ArenaCard): CoachDossier? {
        val board = runCatching { Board.fromFen(card.fen) }.getOrNull() ?: return null
        val side = board.sideToMove
        val played = runCatching { Move.fromUci(card.playedUci) }.getOrNull()
        val after = played?.let { runCatching { ChessEngine.applyMove(board, it) }.getOrNull() } ?: board
        val move = CoachMove(
            ply = 0,
            number = board.fullmoveNumber,
            side = side,
            san = card.playedSan,
            uci = card.playedUci,
            mark = card.mark,
            lossPct = card.lossPct,
            bestSan = card.bestSan,
            bestUci = card.bestUci,
            winBefore = null,
            winAfter = null,
            phase = if (isEndgame(board)) GamePhase.ENDGAME else GamePhase.MIDDLEGAME,
            theme = card.theme,
            piece = played?.let { board.pieceAt(it.from)?.type?.name?.lowercase() } ?: "piece",
            cause = card.cause,
            whyFacts = card.whyFacts,
            bestLine = card.bestLine
        )
        return CoachDossier(
            meta = CoachGameMeta(result = "*"),
            startFen = card.fen,
            finalFen = after.toFen(),
            finalStatus = GameStatus.ONGOING,
            moves = listOf(move),
            whiteAccuracy = null,
            blackAccuracy = null,
            bookPlies = 0,
            reviewComplete = true,
            playerColor = side
        )
    }

    /** Dossier of a lesson's played moves, so the AI can review and chat about the whole stretch. */
    fun fromLesson(lesson: ArenaLesson, played: List<ArenaLessonMove>): CoachDossier {
        val boards = ArrayList<Board>()
        val moves = ArrayList<CoachMove>()
        var board = runCatching { Board.fromFen(lesson.startFen) }.getOrNull() ?: Board.startPosition()
        boards.add(board)
        for ((index, item) in played.withIndex()) {
            val legal = runCatching { Notation.fromUci(board, item.uci) }.getOrNull() ?: break
            val piece = board.pieceAt(legal.from)?.type?.name?.lowercase() ?: "piece"
            moves.add(
                CoachMove(
                    ply = index,
                    number = board.fullmoveNumber,
                    side = board.sideToMove,
                    san = item.san,
                    uci = item.uci,
                    mark = item.mark,
                    lossPct = item.lossPct,
                    bestSan = item.bestSan,
                    bestUci = item.bestUci,
                    winBefore = null,
                    winAfter = null,
                    phase = lesson.phase,
                    theme = if (item.byPlayer) lesson.theme else CoachTheme.POSITIONAL,
                    piece = piece,
                    cause = if (item.byPlayer && item.mark?.let { it in CoachMove.BAD_MARKS } == true) lesson.cause else null
                )
            )
            board = ChessEngine.applyMove(board, legal).also { boards.add(it) }
        }
        val names = lesson.gameLabel?.split(" vs ", limit = 2)
        return CoachDossier(
            meta = CoachGameMeta(white = names?.getOrNull(0)?.trim().orEmpty().ifBlank { "White" },
                black = names?.getOrNull(1)?.trim().orEmpty().ifBlank { "Black" }, result = "*"),
            startFen = lesson.startFen,
            finalFen = board.toFen(),
            finalStatus = GameStatus.ONGOING,
            moves = moves,
            whiteAccuracy = null,
            blackAccuracy = null,
            bookPlies = 0,
            reviewComplete = true,
            playerColor = lesson.playerColor
        )
    }

    /**
     * Dossier of a game still in progress ("Vs Coach"), so the on-demand chat can talk about the
     * moves already played. Marks and best moves are added as Stockfish finds them.
     */
    fun fromGame(
        startBoard: Board,
        sans: List<String>,
        marks: List<MoveMark?>,
        bestSans: List<String?>,
        playerColor: PieceColor,
        whiteName: String = "White",
        blackName: String = "Black"
    ): CoachDossier? {
        if (sans.isEmpty()) return null
        val moves = ArrayList<CoachMove>(sans.size)
        var board = startBoard
        for ((index, san) in sans.withIndex()) {
            val legal = Notation.fromSan(board, san) ?: break
            val mark = marks.getOrNull(index)
            val bestSan = bestSans.getOrNull(index)?.takeIf { it != san }
            val bestMove = bestSan?.let { Notation.fromSan(board, it) }
            val endgame = isEndgame(board)
            val phase = when {
                mark == MoveMark.BOOK -> GamePhase.OPENING
                endgame -> GamePhase.ENDGAME
                else -> GamePhase.MIDDLEGAME
            }
            val theme = when {
                mark == MoveMark.BOOK -> CoachTheme.BOOK
                board.fullmoveNumber <= 10 && !endgame -> CoachTheme.OPENING
                endgame -> CoachTheme.ENDGAME
                else -> CoachTheme.POSITIONAL
            }
            moves.add(
                CoachMove(
                    ply = index,
                    number = board.fullmoveNumber,
                    side = board.sideToMove,
                    san = san,
                    uci = legal.toUci(),
                    mark = mark,
                    lossPct = null,
                    bestSan = bestSan,
                    bestUci = bestMove?.toUci(),
                    winBefore = null,
                    winAfter = null,
                    phase = phase,
                    theme = theme,
                    piece = board.pieceAt(legal.from)?.type?.name?.lowercase() ?: "piece",
                    cause = null
                )
            )
            board = ChessEngine.applyMove(board, legal)
        }
        if (moves.isEmpty()) return null
        return CoachDossier(
            meta = CoachGameMeta(white = whiteName, black = blackName, result = "*"),
            startFen = startBoard.toFen(),
            finalFen = board.toFen(),
            finalStatus = GameStatus.ONGOING,
            moves = moves,
            whiteAccuracy = null,
            blackAccuracy = null,
            bookPlies = 0,
            reviewComplete = true,
            playerColor = playerColor
        )
    }

    fun metaFrom(review: GameReview): CoachGameMeta {
        val lastBoard = review.boards.lastOrNull() ?: review.startBoard
        val status = review.finalStatus
        val loser = review.resignedSide ?: review.timedOutSide
        val result = when (status) {
            GameStatus.CHECKMATE -> if (lastBoard.sideToMove == PieceColor.WHITE) "0-1" else "1-0"
            GameStatus.TIMEOUT, GameStatus.RESIGNATION -> when (loser) {
                PieceColor.WHITE -> "0-1"
                PieceColor.BLACK -> "1-0"
                null -> "*"
            }
            GameStatus.STALEMATE, GameStatus.DRAW_AGREEMENT, GameStatus.DRAW_REPETITION,
            GameStatus.DRAW_50_MOVES, GameStatus.DRAW_MATERIAL, GameStatus.TIMEOUT_DRAW -> "1/2-1/2"
            GameStatus.ONGOING -> "*"
        }
        return CoachGameMeta(
            white = review.whiteName ?: "White",
            black = review.blackName ?: "Black",
            result = result
        )
    }

    private fun buildMove(review: GameReview, imported: PgnImport.ImportedGame?, ply: Int): CoachMove {
        val before = review.boards[ply]
        val move = review.moves[ply]
        val after = review.boards[ply + 1]
        val mover = before.sideToMove
        val mark = review.marks.getOrNull(ply)
        val winBefore = review.whiteWin.getOrNull(ply)?.let { if (mover == PieceColor.WHITE) it else 100.0 - it }
        val winAfter = review.whiteWin.getOrNull(ply + 1)?.let { if (mover == PieceColor.WHITE) it else 100.0 - it }
        val loss = if (winBefore != null && winAfter != null) (winBefore - winAfter).coerceAtLeast(0.0) else null

        val engineUci = review.bestMoves.getOrNull(ply)
        val bestMove = engineUci?.let { Notation.fromUci(before, it) }
        val bestUci = bestMove?.toUci() ?: engineUci
        val bestSan = if (bestMove != null && bestMove.toUci() != move.toUci() &&
            mark != MoveMark.BOOK && mark != MoveMark.BEST && mark != MoveMark.BRILLIANT && mark != MoveMark.GREAT
        ) {
            Notation.toSan(before, bestMove, withCheck = true)
        } else null

        val phase = when {
            ply < review.bookPlies -> GamePhase.OPENING
            isEndgame(before) -> GamePhase.ENDGAME
            else -> GamePhase.MIDDLEGAME
        }
        val theme = themeOf(before, move, after, mark, bestMove, loss, winBefore)
        val cause = causeOf(mark, theme)
        val importedMove = imported?.moves?.getOrNull(ply)
        val replySan = review.bestMoves.getOrNull(ply + 1)?.let { uci ->
            runCatching { Notation.fromUci(after, uci) }.getOrNull()?.let { Notation.toSan(after, it, withCheck = true) }
        }
        val canBeCaptured = after.pieceAt(move.to) != null &&
            ChessEngine.legalMoves(after).any { it.to == move.to }
        // Why the engine preferred its move: plain facts of the two resulting positions.
        val whyFacts = if (bestMove != null && bestMove.toUci() != move.toUci()) {
            runCatching {
                PositionFacts.of(after, mover)
                    .explainAgainst(PositionFacts.of(ChessEngine.applyMove(before, bestMove), mover))
            }.getOrNull()?.takeIf { it.isNotBlank() }
        } else null
        return CoachMove(
            ply = ply,
            number = before.fullmoveNumber,
            side = mover,
            san = review.sans.getOrNull(ply) ?: Notation.toSan(before, move, withCheck = true),
            uci = move.toUci(),
            mark = mark,
            lossPct = loss?.let { round1(it) },
            bestSan = bestSan,
            bestUci = bestUci,
            winBefore = winBefore?.let { round1(it) },
            winAfter = winAfter?.let { round1(it) },
            phase = phase,
            theme = theme,
            piece = before.pieceAt(move.from)?.type?.name?.lowercase() ?: "piece",
            cause = cause,
            pgnComment = importedMove?.comment,
            nags = importedMove?.nags ?: emptyList(),
            replySan = replySan,
            canBeCaptured = canBeCaptured,
            whyFacts = whyFacts,
            bestLine = review.pvSans.getOrNull(ply).orEmpty(),
            afterLine = review.pvSans.getOrNull(ply + 1).orEmpty(),
            candidates = review.candidateSans.getOrNull(ply).orEmpty()
        )
    }

    private fun round1(value: Double): Double = Math.round(value * 10.0) / 10.0

    private fun isEndgame(board: Board): Boolean {
        var material = 0
        var queens = 0
        for (piece in board.squares) {
            if (piece == null) continue
            when (piece.type) {
                PieceType.QUEEN -> queens++
                else -> {}
            }
            material += pieceValue(piece.type)
        }
        return material <= 14 || (queens == 0 && material <= 24)
    }

    private fun pieceValue(type: PieceType): Int = when (type) {
        PieceType.PAWN -> 1
        PieceType.KNIGHT, PieceType.BISHOP -> 3
        PieceType.ROOK -> 5
        PieceType.QUEEN -> 9
        PieceType.KING -> 0
    }

    private fun themeOf(
        before: Board,
        move: Move,
        after: Board,
        mark: MoveMark?,
        bestMove: Move?,
        loss: Double?,
        winBefore: Double?
    ): CoachTheme {
        if (mark == MoveMark.BOOK) return CoachTheme.BOOK
        val bad = mark in CoachMove.BAD_MARKS
        if (bad && bestMove != null && bestMove.toUci() != move.toUci() && matesInOne(before, bestMove)) {
            return CoachTheme.MISSED_MATE
        }
        if (bad && (loss == null || loss >= 15.0) && hasMateInOne(after)) return CoachTheme.ALLOWED_MATE
        if (bad) {
            val capture = bestOpponentCapture(after)
            if (capture != null && capture.gain >= 2) {
                val captured = captures(before, move)
                return if (captured) CoachTheme.BAD_TRADE else CoachTheme.HANGING_PIECE
            }
        }
        if (mark == MoveMark.MISS) return CoachTheme.MISSED_WIN
        if (bad && loss != null && loss >= 10.0 && winBefore != null && winBefore >= 65.0) return CoachTheme.MISSED_WIN
        if (createsFork(before, after)) return CoachTheme.FORK
        if (move.promotion != null) return CoachTheme.PROMOTION
        if (ChessEngine.isInCheck(after, after.sideToMove)) return CoachTheme.CHECK
        if (captures(before, move)) return CoachTheme.CAPTURE
        if (before.fullmoveNumber <= 10 && !isEndgame(before)) return CoachTheme.OPENING
        if (isEndgame(before)) return CoachTheme.ENDGAME
        return CoachTheme.POSITIONAL
    }

    private fun causeOf(mark: MoveMark?, theme: CoachTheme): CoachCause? {
        if (mark !in CoachMove.BAD_MARKS) return null
        return when (theme) {
            CoachTheme.MISSED_MATE -> CoachCause.MISSED_MATE
            CoachTheme.HANGING_PIECE -> CoachCause.LEFT_PIECE_HANGING
            CoachTheme.BAD_TRADE -> CoachCause.BAD_TRADE
            CoachTheme.ALLOWED_MATE -> CoachCause.MISSED_THREAT
            CoachTheme.MISSED_WIN -> CoachCause.MISSED_WIN
            CoachTheme.FORK, CoachTheme.CHECK -> CoachCause.MISSED_THREAT
            else -> CoachCause.OVERLOOKED_BETTER_MOVE
        }
    }

    private fun captures(board: Board, move: Move): Boolean =
        board.pieceAt(move.to) != null || move.isEnPassant

    private fun matesInOne(before: Board, move: Move): Boolean {
        val after = ChessEngine.applyMove(before, move)
        return ChessEngine.isInCheck(after, after.sideToMove) && ChessEngine.legalMoves(after).isEmpty()
    }

    private fun hasMateInOne(board: Board): Boolean =
        ChessEngine.legalMoves(board).any { play -> matesInOne(board, play) }

    private data class CaptureGain(val move: Move, val gain: Int)

    /** What the side to move can win right now by capturing, taking a recapture into account. */
    private fun bestOpponentCapture(board: Board): CaptureGain? =
        ChessEngine.legalMoves(board).mapNotNull { candidate ->
            val victim = board.pieceAt(candidate.to)?.let { pieceValue(it.type) }
                ?: if (candidate.isEnPassant) 1 else 0
            if (victim == 0) return@mapNotNull null
            val next = ChessEngine.applyMove(board, candidate)
            val recapture = ChessEngine.legalMoves(next).filter { it.to == candidate.to }
            val cheapestRecapture = recapture.minOfOrNull { m -> next.pieceAt(m.from)?.let { pieceValue(it.type) } ?: 0 }
            val gain = if (recapture.isEmpty()) victim else victim - (cheapestRecapture ?: 0)
            if (gain > 0) CaptureGain(candidate, gain) else null
        }.maxByOrNull { it.gain }

    /** Enemy pieces the mover attacks now that were not attacked before; two or more is a fork hint. */
    private fun createsFork(before: Board, after: Board): Boolean {
        val mover = before.sideToMove
        val now = forkTargets(after, mover)
        val was = forkTargets(before, mover)
        return (now - was).size >= 2
    }

    private fun forkTargets(board: Board, by: PieceColor): Set<Int> {
        val enemy = by.opposite()
        val result = HashSet<Int>()
        for (sq in 0 until 64) {
            val piece = board.pieceAt(sq) ?: continue
            if (piece.color != enemy) continue
            if (piece.type != PieceType.KING && pieceValue(piece.type) < 3) continue
            if (ChessEngine.isSquareAttacked(board, sq, by)) result.add(sq)
        }
        return result
    }
}
