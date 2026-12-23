package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Material
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType

/** Counters of one side's pawns that explain a long-term cost of a move. */
data class PawnFacts(val doubled: Int, val isolated: Int, val passed: Int) {
    fun short(): String =
        listOfNotNull(
            doubled.takeIf { it > 0 }?.let { "doubled $it" },
            isolated.takeIf { it > 0 }?.let { "isolated $it" },
            passed.takeIf { it > 0 }?.let { "passed $it" }
        ).joinToString(", ").ifEmpty { "none" }
}

/**
 * Facts of one position for the player who just moved, used to explain why the engine preferred
 * another move. Nothing here searches: attacks, material and pawn structure come from the rules.
 */
data class PositionFacts(
    /** Mover's material minus the opponent's, in pawns. */
    val materialForMover: Int,
    /** Mover's pieces attacked and not defended, as "knight e5". */
    val hanging: List<String>,
    /** Opponent attacks on the squares around the mover's king. */
    val kingPressure: Int,
    /** Legal moves the opponent has: how free they are after the move. */
    val opponentMobility: Int,
    /** Checking moves the opponent has after the move: how exposed the mover's king is. */
    val opponentChecks: Int,
    /** Central squares the mover occupies or attacks. */
    val center: Int,
    val pawns: PawnFacts
) {
    /**
     * The differences against the position after the engine's move, played first and engine
     * second, e.g. "hanging: knight e5 vs none; opponent moves 31 vs 28".
     */
    fun explainAgainst(engine: PositionFacts): String {
        val parts = ArrayList<String>()
        if (materialForMover != engine.materialForMover) {
            parts += "material $materialForMover vs ${engine.materialForMover}"
        }
        if (hanging != engine.hanging) {
            parts += "hanging: ${hanging.joinToString().ifEmpty { "none" }} vs ${engine.hanging.joinToString().ifEmpty { "none" }}"
        }
        if (kingPressure != engine.kingPressure) parts += "king pressure $kingPressure vs ${engine.kingPressure}"
        if (opponentMobility != engine.opponentMobility) {
            parts += "opponent moves $opponentMobility vs ${engine.opponentMobility}"
        }
        if (opponentChecks != engine.opponentChecks) parts += "opponent checks $opponentChecks vs ${engine.opponentChecks}"
        if (center != engine.center) parts += "center $center vs ${engine.center}"
        if (pawns != engine.pawns) parts += "pawns ${pawns.short()} vs ${engine.pawns.short()}"
        return parts.joinToString("; ")
    }

    companion object {
        /** The four central squares d4, e4, d5, e5. */
        private val CENTER = intArrayOf(27, 28, 35, 36)

        /** Facts for [mover], who has just moved: [board] is the position with the opponent to move. */
        fun of(board: Board, mover: PieceColor): PositionFacts {
            val opponent = if (mover == PieceColor.WHITE) PieceColor.BLACK else PieceColor.WHITE
            var material = 0
            val hanging = ArrayList<String>()
            val pawnSquares = HashMap<PieceColor, MutableList<Int>>()
            for (sq in 0 until 64) {
                val piece = board.pieceAt(sq) ?: continue
                val points = Material.points(piece.type)
                material += if (piece.color == PieceColor.WHITE) points else -points
                if (piece.type == PieceType.PAWN) {
                    pawnSquares.getOrPut(piece.color) { ArrayList() }.add(sq)
                }
                if (piece.color == mover && piece.type != PieceType.KING &&
                    ChessEngine.isSquareAttacked(board, sq, opponent) &&
                    !ChessEngine.isSquareAttacked(board, sq, mover)
                ) {
                    hanging += "${piece.type.name.lowercase()} ${Move.squareName(sq)}"
                }
            }
            val pressure = ring(board.kingSquare(mover)).count {
                ChessEngine.isSquareAttacked(board, it, opponent)
            }
            val center = CENTER.count { sq ->
                board.pieceAt(sq)?.color == mover || ChessEngine.isSquareAttacked(board, sq, mover)
            }
            val replies = ChessEngine.legalMoves(board)
            return PositionFacts(
                materialForMover = if (mover == PieceColor.WHITE) material else -material,
                hanging = hanging,
                kingPressure = pressure,
                opponentMobility = replies.size,
                opponentChecks = replies.count { ChessEngine.isInCheck(ChessEngine.applyMove(board, it), mover) },
                center = center,
                pawns = pawnFacts(pawnSquares[mover].orEmpty(), pawnSquares[opponent].orEmpty(), mover)
            )
        }

        private fun ring(square: Int): List<Int> {
            val file = square % 8
            val rank = square / 8
            val squares = ArrayList<Int>(9)
            for (r in (rank - 1)..(rank + 1)) {
                if (r !in 0..7) continue
                for (f in (file - 1)..(file + 1)) {
                    if (f in 0..7) squares += r * 8 + f
                }
            }
            return squares
        }

        private fun pawnFacts(own: List<Int>, enemy: List<Int>, color: PieceColor): PawnFacts {
            val files = IntArray(8)
            own.forEach { files[it % 8]++ }
            val doubled = files.sumOf { (it - 1).coerceAtLeast(0) }
            val isolated = own.count { pawn ->
                val file = pawn % 8
                (file == 0 || files[file - 1] == 0) && (file == 7 || files[file + 1] == 0)
            }
            val passed = own.count { pawn -> isPassed(pawn, enemy, color) }
            return PawnFacts(doubled, isolated, passed)
        }

        private fun isPassed(pawn: Int, enemyPawns: List<Int>, color: PieceColor): Boolean {
            val file = pawn % 8
            val rank = pawn / 8
            return enemyPawns.none { other ->
                val otherFile = other % 8
                val otherRank = other / 8
                kotlin.math.abs(otherFile - file) <= 1 &&
                    if (color == PieceColor.WHITE) otherRank > rank else otherRank < rank
            }
        }
    }
}
