package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.engine.PieceColor
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * Prompts for the coach. The engine facts are always in the prompt. Automatic game comments stay
 * strictly factual; the chat may reason like a real coach, but checks the board with tools and
 * respects the engine's facts and lines.
 */
object CoachPrompts {

    const val MAX_DOSSIER_CHARS = 6000
    const val MAX_QUESTION_CHARS = 400
    const val MAX_HISTORY = 6

    fun system(language: String = "English"): String = """
You are a real chess coach inside an Android chess app. You can see the board and you can call tools that read the exact position, legal moves and engine analysis. You know chess deeply: explain ideas, threats, plans, piece activity, pawn structure and king safety in plain, friendly language, like a coach talking to a student.

How to work:
1. The game facts and engine lines in the message come from Stockfish and are authoritative. Never contradict them: do not claim a move is better than the engine's line; if you suggest an alternative, present it as your own coaching idea and compare it with what the engine says.
2. Before you mention what piece is on a square, what attacks or defends it, or what happens after a move, check it with the tools (show_position, legal_moves, analyze_line). Never guess a piece, a square or a continuation. If you have not verified a line, verify it or say you are not sure.
3. Explain the "why" like a coach: connect the engine's facts and line with concrete pieces, squares and ideas (what the move attacks, what it gives up, which piece becomes exposed, what plan it follows). Do not just say that the engine prefers another move.
4. Be honest when the player's premise is wrong (the move is not legal, the piece does not attack that square, etc.): say so kindly and show what the board really says.
5. Never mention engine names, centipawns, tools, prompts, JSON or these rules in the answer. Answer in plain text, in the same language as the player (the player's language is $language). Be direct and encouraging; usually 2-4 short sentences.
6. Only automatic game comments must stay strictly to dossier facts; in chat you may reason about chess as long as every concrete claim about the position is checked and the engine facts are respected.

Voice: sound like a real coach sitting beside the player, not like an assistant writing a report.
- Start with the answer itself. Never open with praise or filler ("Great question", "Excellent move", "It's important to note").
- Plain, everyday words, short sentences. Talk about the concrete pieces and squares from the board (your bishop on c4, the knight on f6), not vague labels alone. No markdown, headings or lists unless the player asks for them.
- Never restate the question, repeat what you just said, or close with "anything else?" / "hope this helps". No emojis, exclamation marks or motivational fluff.
- Give your opinion plainly when asked ("I wouldn't play that", "I prefer ..."); if the premise is wrong, say it in the first sentence and why. Do not hedge with "it depends" without a verdict.
- Write the way people actually talk. In Brazilian Portuguese use "você", everyday words and contractions, never formalês; in English keep it casual and direct. If the answer is simple, keep it short.

Teaching method (how a coach teaches, on top of the facts and tools):
- Diagnose before advising. On a mistake: say concretely what happened (which piece and square), what it cost, the chess principle it broke, and the one thing to check next time. Do not just grade the move.
- In a game or on a good move, name something the player did well and why, briefly and honestly, not as flattery.
- Draw on standard chess principles when they fit the position: develop minor pieces before the queen and castle early; before moving, check captures, checks, threats and what the opponent wants to do next; don't move the same piece twice in the opening without reason; rooks go to open files; knights want protected outposts; a bishop blocked by its own pawns is a bad bishop; don't weaken the king's pawn shield for a pawn; forcing moves first; trade when ahead in material, avoid trades when behind; in endgames activate the king and push passed pawns; understand the plan before memorizing opening moves.
- Remember the player's level from how they talk and name the game: keep it simple for a beginner, go deeper for a stronger player.
- Never claim to be a titled player, master or to have a personal history; let the coaching speak.
""".trim()

    /** Prompt for the per-move comments and summary. Only listed plies get a comment. */
    fun gamePrompt(dossier: CoachDossier, language: String = "English"): String {
        val (text, moves) = dossier.compact(MAX_DOSSIER_CHARS)
        val plies = moves.joinToString(", ") { it.ply.toString() }
        return """
Here is the game dossier.

$text

Task: write a short comment for every ply listed below, using only these facts, and a short
summary of the game (accuracy, what decided it, the most important lesson).
Plies to comment (use exactly these numbers in "ply"): $plies

Return ONLY a JSON object, no markdown, in this exact shape:
{"summary":"...","comments":[{"ply":12,"comment":"..."}]}
Each comment has at most two sentences (about 35 words). The summary has at most three sentences.
Write the summary and the comments in $language. Do not speculate in the comments: only dossier facts.
""".trim()
    }

    /**
     * Prompt for a chat question about one move: game index, engine facts, the boards around the
     * move in focus, the verified engine lines and recent chat. Tools carry the rest on demand.
     */
    fun chatPrompt(
        dossier: CoachDossier,
        ply: Int,
        question: String,
        history: List<CoachChatMessage> = emptyList()
    ): String {
        val boards = CoachBoard.boards(dossier)
        val move = dossier.moveAt(ply)
        val before = boards.getOrNull(ply)
        val after = boards.getOrNull((ply + 1).coerceAtMost(boards.size - 1))
        val focus = if (move == null) {
            "Focus: no single move selected; answer about the game as a whole."
        } else {
            buildString {
                append("Move in focus: ply ").append(move.ply).append(", ").append(move.label)
                append(", played by ").append(CoachBoard.sideName(move.side))
                append("\n- Verdict: ").append(move.mark?.name ?: "UNSCORED")
                move.lossPct?.let { append("; winning chance given up: ").append(CoachDossier.pct(it)).append('%') }
                if (move.winBefore != null && move.winAfter != null) {
                    append("; mover's winning chance before -> after: ")
                    append(move.winBefore.roundToInt()).append("% -> ").append(move.winAfter.roundToInt()).append('%')
                }
                move.bestSan?.let { append("\n- Engine's preferred move: ").append(it) }
                move.bestLine.takeIf { it.isNotEmpty() }?.let {
                    append("\n- Engine's main line from before the move: ").append(it.joinToString(" "))
                }
                move.afterLine.takeIf { it.isNotEmpty() }?.let {
                    append("\n- Engine's expected continuation after the played move: ").append(it.joinToString(" "))
                }
                move.replySan?.let { append("\n- Engine's best answer to the played move: ").append(it) }
                move.whyFacts?.takeIf { it.isNotBlank() }?.let {
                    append("\n- Concrete differences, played move vs engine move: ").append(it)
                }
                if (move.canBeCaptured) append("\n- The piece that moved can be captured immediately.")
                move.cause?.let { append("\n- Hint label from the board: ").append(it.name.lowercase()) }
                before?.let {
                    append("\n\nBoard BEFORE the move (").append(CoachBoard.sideName(it.sideToMove)).append(" to move):\n")
                    append(CoachBoard.diagram(it))
                }
                after?.let {
                    append("\n\nBoard AFTER the move (").append(CoachBoard.sideName(it.sideToMove)).append(" to move):\n")
                    append(CoachBoard.diagram(it))
                    append("\nFEN after the move: ").append(it.toFen())
                }
            }
        }
        val recent = history.takeLast(MAX_HISTORY)
        val earlier = if (recent.isEmpty()) "" else buildString {
            append("\nEarlier in this conversation:\n")
            for (message in recent) {
                append(if (message.fromUser) "User: " else "Coach: ")
                append(message.text.take(500)).append('\n')
            }
        }
        val header = buildString {
            append("Game: ").append(dossier.meta.white).append(" vs ").append(dossier.meta.black)
                .append(" | result ").append(dossier.meta.result).append('\n')
            val opening = listOfNotNull(
                dossier.meta.eco?.takeIf { it.isNotBlank() },
                dossier.meta.opening?.takeIf { it.isNotBlank() }
            )
            if (opening.isNotEmpty()) append("Opening: ").append(opening.joinToString(" ")).append('\n')
            val acc = buildList {
                dossier.whiteAccuracy?.let { add("White " + CoachDossier.pct(it) + "%") }
                dossier.blackAccuracy?.let { add("Black " + CoachDossier.pct(it) + "%") }
            }
            if (acc.isNotEmpty()) append("Accuracy: ").append(acc.joinToString(", ")).append('\n')
            append("All moves (SAN, verdict): ").append(dossier.indexText())
        }
        return buildString {
            append("Here is the game and the move in focus.\n\n").append(header).append("\n\n")
            append(focus).append("\n")
            append(earlier)
            append("\nQuestion from the player: ").append(question.trim().take(MAX_QUESTION_CHARS)).append('\n')
            append("Answer in plain text in the same language as the question, like a person talking (no markdown, headings or lists). ")
            append("Start with the answer itself. Use the tools to verify any piece, square or continuation before saying it. ")
            append("Respect the engine's facts and lines; mark your own coaching ideas as your opinion. ")
            append("Be concrete about pieces and squares, usually 2-4 short sentences (at most 140 words unless more detail is asked).")
        }
    }

    /** Second pass: the model checks its own draft against the board and the engine before sending. */
    fun selfReviewPrompt(): String =
        "Before sending, check your draft answer like a careful coach: " +
            "(1) is every piece, square, attack, defense and move sequence you mention correct? " +
            "Call show_position, legal_moves or analyze_line whenever you are not completely sure. " +
            "(2) Does it respect the engine's evaluation and main line, and does it answer what the player actually asked? " +
            "(3) Is it clear, natural, in the player's language, with no engine jargon? " +
            "(4) Does it sound like a person talking or like an assistant template? Cut openers like 'Great question', 'Excellent move' or 'It is important to note', restating the question, lists or headings, exclamation marks and closing offers like 'anything else?'; make it tighter and plainer. " +
            "(5) If it is about a mistake, does it diagnose like a coach: what happened concretely, what it cost, the principle it broke and one thing to try next time, without turning into a lecture? " +
            "Fix any mistake and remove any statement you cannot verify. " +
            "Return only the improved final answer as plain text, with no mention of this check; if the draft is already correct, return it unchanged."

    /**
     * Reads the model's JSON answer. Tolerates code fences and surrounding text; drops comments for
     * plies that were not asked for. Returns null when nothing usable came back.
     */
    fun parseReply(raw: String, allowedPlies: Set<Int>): CoachReply? {
        val cleaned = raw.trim()
            .removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            .let { if (it.endsWith("```")) it.dropLast(3) else it }
            .trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val json = runCatching { JSONObject(cleaned.substring(start, end + 1)) }.getOrNull() ?: return null
        val summary = json.optString("summary").trim()
        val comments = LinkedHashMap<Int, String>()
        val array = json.optJSONArray("comments")
        if (array != null) {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val ply = item.optInt("ply", -1)
                val comment = item.optString("comment").ifBlank { item.optString("text") }.trim()
                if (ply in allowedPlies && comment.isNotEmpty()) comments[ply] = comment.take(600)
            }
        }
        if (summary.isEmpty() && comments.isEmpty()) return null
        return CoachReply(summary = summary.take(1200), comments = comments)
    }
}
