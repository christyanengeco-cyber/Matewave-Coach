package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.analysis.MoveClassifier
import cc.skysparkle.matewave.analysis.Stockfish
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Notation
import org.json.JSONArray
import org.json.JSONObject

/**
 * Tools the coach AI may call during chat. Each call is answered locally by the board rules or by
 * Stockfish, so the model checks pieces, squares and lines instead of guessing them.
 */
object CoachTools {

    const val SHOW_POSITION = "show_position"
    const val LEGAL_MOVES = "legal_moves"
    const val SQUARE_FACTS = "square_facts"
    const val ANALYZE_LINE = "analyze_line"

    private const val POSITION_PROPS = """{
        "from": {"type":"string","enum":["after_move","before_move","start"],"description":"Base position. after_move (default) is the board after the move being discussed; before_move is the board the player was looking at; start is the first position of the game."},
        "line": {"type":"array","items":{"type":"string"},"description":"Moves played from the base position, in SAN or UCI, e.g. [\"Bxf5\",\"Nxf5\"]. Optional; empty shows the base position itself."}
    }"""

    /** OpenAI-compatible tool definitions sent with the chat request. */
    fun definitions(): JSONArray = JSONArray().apply {
        put(
            tool(
                SHOW_POSITION,
                "Show the board diagram, side to move, check, FEN and undefended pieces after playing an optional line of moves. Use it to check where pieces are and what a move changes.",
                """{"type":"object","properties":$POSITION_PROPS}"""
            )
        )
        put(
            tool(
                LEGAL_MOVES,
                "List every legal move in a position, plus its captures and checks, in SAN. Use it to check whether a move is legal or what captures and checks exist.",
                """{"type":"object","properties":$POSITION_PROPS}"""
            )
        )
        put(
            tool(
                SQUARE_FACTS,
                "Show the piece on a square, the squares it attacks or defends, and which pieces attack or defend it, in a position obtained by playing an optional line. Use it to verify any claim that a piece attacks, defends, watches, threatens or captures a square.",
                """{"type":"object","properties":{
                    "from": {"type":"string","enum":["after_move","before_move","start"],"description":"Base position: after_move (default), before_move or start."},
                    "line": {"type":"array","items":{"type":"string"},"description":"Moves played from the base position, in SAN or UCI. Optional."},
                    "square": {"type":"string","description":"Square name to inspect, e.g. \"g4\" or \"h4\"."}
                },"required":["square"]}"""
            )
        )
        put(
            tool(
                ANALYZE_LINE,
                "Ask Stockfish for its evaluation (winning chance, best move, best line) of a position obtained by playing an optional line of moves. Use it to verify what the engine thinks of a line or an alternative move.",
                """{"type":"object","properties":{
                    "from": {"type":"string","enum":["after_move","before_move","start"],"description":"Base position: after_move (default), before_move or start."},
                    "line": {"type":"array","items":{"type":"string"},"description":"Moves played from the base position, in SAN or UCI."},
                    "depth": {"type":"integer","minimum":8,"maximum":18,"description":"Search depth, default 16."}
                }}"""
            )
        )
    }

    private fun tool(name: String, description: String, parameters: String): JSONObject =
        JSONObject().put("type", "function").put(
            "function",
            JSONObject().put("name", name).put("description", description).put("parameters", JSONObject(parameters))
        )

    /** Runs one tool call and returns plain text for the model; errors come back as text too. */
    suspend fun run(dossier: CoachDossier, focusPly: Int, name: String, arguments: String): String {
        val args = runCatching { JSONObject(arguments.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        return runCatching {
            val board = reach(dossier, focusPly, args)
            when (name) {
                SHOW_POSITION -> CoachBoard.describe(board)
                LEGAL_MOVES -> CoachBoard.legalReport(board)
                SQUARE_FACTS -> CoachBoard.squareFacts(board, args.optString("square"))
                ANALYZE_LINE -> analyze(board, args.optInt("depth", 16).coerceIn(8, 18))
                else -> "Unknown tool: $name"
            }
        }.getOrElse { "Error: ${it.message ?: "could not run $name"}" }
    }

    private fun reach(dossier: CoachDossier, focusPly: Int, args: JSONObject): Board {
        val boards = CoachBoard.boards(dossier)
        val beforeIndex = focusPly.coerceIn(0, boards.size - 1)
        val base = when (args.optString("from", "after_move").lowercase()) {
            "start" -> boards.first()
            "before_move", "before" -> boards[beforeIndex]
            else -> boards[(beforeIndex + 1).coerceAtMost(boards.size - 1)]
        }
        val line = args.optJSONArray("line")?.let { array ->
            (0 until array.length()).map { array.optString(it) }
        }.orEmpty()
        return CoachBoard.play(base, line)
    }

    private suspend fun analyze(board: Board, depth: Int): String {
        val eval = Stockfish.evaluate(board.toFen(), depth = depth, maxMillis = 1200)
            ?: return "The engine could not analyse this position."
        val side = CoachBoard.sideName(board.sideToMove)
        val score = eval.best
        return buildString {
            append("Stockfish evaluation, $side to move: ")
            when {
                score?.mate != null -> {
                    val mate = score.mate
                    append("mate in ").append(kotlin.math.abs(mate))
                    append(if (mate > 0) " for $side" else " against $side")
                }
                score?.cp != null -> {
                    append(String.format(java.util.Locale.US, "%+.2f", score.cp / 100.0))
                    append(" pawns (positive favours $side)")
                }
                else -> append("unknown")
            }
            append("; winning chance for $side ").append(CoachDossier.pct(MoveClassifier.winPercent(score))).append('%')
            append(" (depth ${eval.depth}).")
            val best = eval.bestMove?.let { uci ->
                runCatching { Notation.fromUci(board, uci)?.let { Notation.toSan(board, it, withCheck = true) } }.getOrNull()
            }
            if (best != null) append(" Best move: ").append(best).append('.')
            val line = pvToSan(board, eval.pv)
            if (line.isNotEmpty()) append(" Main line: ").append(line.joinToString(" "))
            for (alt in eval.alts) {
                val altLine = pvToSan(board, alt.pv)
                if (altLine.isEmpty()) continue
                append(" Other engine line: ").append(altLine.joinToString(" "))
                alt.score?.let {
                    append(" (winning chance for $side ").append(CoachDossier.pct(MoveClassifier.winPercent(it))).append("%)")
                }
                append('.')
            }
        }
    }

    private fun pvToSan(start: Board, pv: List<String>): List<String> {
        var board = start
        val out = ArrayList<String>()
        for (uci in pv.take(8)) {
            val move = Notation.fromUci(board, uci) ?: break
            out.add(Notation.toSan(board, move, withCheck = true))
            board = ChessEngine.applyMove(board, move)
        }
        return out
    }
}
