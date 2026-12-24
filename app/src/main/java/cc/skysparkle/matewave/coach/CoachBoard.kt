package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.Piece
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType
import cc.skysparkle.matewave.engine.opposite

/**
 * Reads a position as text and rule facts for the coach AI, so it can talk about concrete pieces
 * and squares instead of guessing. Everything here comes from the board rules; nothing searches.
 */
object CoachBoard {

    /** Positions of the game: index 0 is the start, index i is before move i, the last is final. */
    fun boards(dossier: CoachDossier): List<Board> {
        val out = ArrayList<Board>(dossier.moves.size + 1)
        var board = Board.fromFen(dossier.startFen)
        out.add(board)
        for (move in dossier.moves) {
            val legal = Notation.fromUci(board, move.uci) ?: break
            board = ChessEngine.applyMove(board, legal)
            out.add(board)
        }
        while (out.size < dossier.moves.size + 1) out.add(board)
        return out
    }

    fun diagram(board: Board): String = buildString {
        for (rank in 7 downTo 0) {
            append(rank + 1).append(' ')
            for (file in 0..7) {
                val piece = board.squares[rank * 8 + file]
                append(if (piece == null) '.' else piece.fenChar())
                if (file < 7) append(' ')
            }
            append('\n')
        }
        append("  a b c d e f g h")
    }

    /** Board diagram, side to move, check, FEN and undefended pieces under attack. */
    fun describe(board: Board): String = buildString {
        append(diagram(board)).append('\n')
        append(sideName(board.sideToMove)).append(" to move")
        if (ChessEngine.isInCheck(board, board.sideToMove)) append(" (in check)")
        append(". FEN: ").append(board.toFen())
        val hanging = hanging(board)
        append("\nPieces attacked by the opponent and not defended by their own side: ")
        append(hanging.joinToString(", ").ifEmpty { "none" })
    }

    /** Non-king pieces attacked by the opponent and not defended by a friendly piece. */
    fun hanging(board: Board): List<String> {
        val out = ArrayList<String>()
        for (sq in 0 until 64) {
            val piece = board.pieceAt(sq) ?: continue
            if (piece.type == PieceType.KING) continue
            val enemy = piece.color.opposite()
            if (ChessEngine.isSquareAttacked(board, sq, enemy) &&
                !ChessEngine.isSquareAttacked(board, sq, piece.color)
            ) {
                out.add("${sideName(piece.color).lowercase()} ${pieceName(piece)} ${squareName(sq)}")
            }
        }
        return out
    }

    /** Legal moves of the side to move as one compact SAN list; x, + and # already mark captures and checks. */
    fun legalLine(board: Board): String {
        val moves = ChessEngine.legalMoves(board)
        if (moves.isEmpty()) {
            return if (ChessEngine.isInCheck(board, board.sideToMove)) "No legal moves (checkmate)"
            else "No legal moves (stalemate)"
        }
        return moves.joinToString(", ") { Notation.toSan(board, it, withCheck = true) }
    }

    private val KNIGHT_STEPS = arrayOf(1 to 2, 2 to 1, 2 to -1, 1 to -2, -1 to -2, -2 to -1, -2 to 1, -1 to 2)
    private val DIAGONALS = arrayOf(1 to 1, 1 to -1, -1 to 1, -1 to -1)
    private val ORTHOGONALS = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)

    /**
     * Squares the piece on [from] geometrically attacks or defends, respecting blockers. Pins are
     * ignored; use legal moves when it matters whether a capture is actually legal.
     */
    fun attacksFrom(board: Board, from: Int): List<Int> {
        val piece = board.pieceAt(from) ?: return emptyList()
        val file = from % 8
        val rank = from / 8
        val out = ArrayList<Int>()
        fun add(f: Int, r: Int) {
            if (f in 0..7 && r in 0..7) out.add(r * 8 + f)
        }
        fun ray(df: Int, dr: Int) {
            var f = file + df
            var r = rank + dr
            while (f in 0..7 && r in 0..7) {
                val sq = r * 8 + f
                out.add(sq)
                if (board.pieceAt(sq) != null) break
                f += df
                r += dr
            }
        }
        when (piece.type) {
            PieceType.PAWN -> {
                val dr = if (piece.color == PieceColor.WHITE) 1 else -1
                add(file - 1, rank + dr)
                add(file + 1, rank + dr)
            }
            PieceType.KNIGHT -> for ((df, dr) in KNIGHT_STEPS) add(file + df, rank + dr)
            PieceType.BISHOP -> for ((df, dr) in DIAGONALS) ray(df, dr)
            PieceType.ROOK -> for ((df, dr) in ORTHOGONALS) ray(df, dr)
            PieceType.QUEEN -> {
                for ((df, dr) in DIAGONALS) ray(df, dr)
                for ((df, dr) in ORTHOGONALS) ray(df, dr)
            }
            PieceType.KING -> {
                for ((df, dr) in DIAGONALS) add(file + df, rank + dr)
                for ((df, dr) in ORTHOGONALS) add(file + df, rank + dr)
            }
        }
        return out
    }

    private fun attackersOf(board: Board, target: Int): List<Pair<PieceColor, String>> {
        val out = ArrayList<Pair<PieceColor, String>>()
        for (sq in 0 until 64) {
            val piece = board.pieceAt(sq) ?: continue
            if (target in attacksFrom(board, sq)) {
                out.add(piece.color to "${sideName(piece.color).lowercase()} ${pieceName(piece)} ${squareName(sq)}")
            }
        }
        return out
    }

    /**
     * Verified facts of one square: the piece on it, the squares it attacks or defends, and which
     * pieces attack or defend it. Used in the prompt and by the square_facts tool.
     */
    fun squareFacts(board: Board, square: String): String {
        val name = square.trim().lowercase()
        val sq = runCatching { Move.squareFromName(name) }.getOrNull()
            ?: return "Unknown square '$square'."
        val piece = board.pieceAt(sq)
        val attackers = attackersOf(board, sq)
        return buildString {
            append("Square ").append(squareName(sq)).append(": ")
            if (piece == null) {
                append("empty.")
                for (color in listOf(PieceColor.WHITE, PieceColor.BLACK)) {
                    append(" Attacked by ").append(sideName(color)).append(": ")
                    append(attackers.filter { it.first == color }.joinToString(", ") { it.second }.ifEmpty { "none" }).append('.')
                }
            } else {
                append(sideName(piece.color).lowercase()).append(' ').append(pieceName(piece)).append('.')
                val own = piece.color
                val targets = attacksFrom(board, sq)
                append(" Its attacks: ")
                append(targets.filter { board.pieceAt(it)?.color != own }.joinToString(", ") { squareName(it) }.ifEmpty { "none" }).append('.')
                val defended = targets.filter { board.pieceAt(it)?.color == own }
                if (defended.isNotEmpty()) {
                    append(" Defends own pieces on: ").append(defended.joinToString(", ") { squareName(it) }).append('.')
                }
                val enemy = own.opposite()
                append(" Attacked by ").append(sideName(enemy)).append(": ")
                append(attackers.filter { it.first == enemy }.joinToString(", ") { it.second }.ifEmpty { "none" })
                append("; defended by ").append(sideName(own)).append(": ")
                append(attackers.filter { it.first == own }.joinToString(", ") { it.second }.ifEmpty { "none" }).append('.')
            }
        }
    }

    /** Legal moves for the side to move, with captures and checks called out. */
    fun legalReport(board: Board): String = buildString {
        val moves = ChessEngine.legalMoves(board)
        if (moves.isEmpty()) {
            append("No legal moves")
            if (ChessEngine.isInCheck(board, board.sideToMove)) append(" (checkmate)") else append(" (stalemate)")
            return@buildString
        }
        val side = sideName(board.sideToMove)
        val sans = moves.map { Notation.toSan(board, it, withCheck = true) }
        append("Legal moves for $side: ").append(sans.joinToString(", "))
        val captures = moves.filter { board.pieceAt(it.to) != null || it.isEnPassant }
            .map { Notation.toSan(board, it, withCheck = true) }
        if (captures.isNotEmpty()) append("\nCaptures: ").append(captures.joinToString(", "))
        val checks = moves.filter { ChessEngine.isInCheck(ChessEngine.applyMove(board, it), board.sideToMove.opposite()) }
            .map { Notation.toSan(board, it, withCheck = true) }
        if (checks.isNotEmpty()) append("\nChecks: ").append(checks.joinToString(", "))
    }

    /** Applies [line] (SAN or UCI moves) to [board]; throws when a move is not legal. */
    fun play(board: Board, line: List<String>): Board {
        var current = board
        for (raw in line) {
            var token = raw.trim().trimEnd('!', '?', '#', '+')
            if ('.' in token) token = token.substringAfterLast('.').trim()
            if (token.isEmpty()) continue
            val move = Notation.fromSan(current, token) ?: Notation.fromUci(current, token)
                ?: throw IllegalArgumentException("Illegal move '$raw' in this position")
            current = ChessEngine.applyMove(current, move)
        }
        return current
    }

    fun sideName(color: PieceColor): String = if (color == PieceColor.WHITE) "White" else "Black"

    fun squareName(square: Int): String = "${'a' + square % 8}${'1' + square / 8}"

    private fun pieceName(piece: Piece): String = piece.type.name.lowercase()
}
