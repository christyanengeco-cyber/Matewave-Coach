package cc.skysparkle.matewave.coach

import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceColor
import kotlin.math.roundToInt

/**
 * Prompts for the coach chat. The engine facts and the board rules always travel in the message;
 * the chat may reason like a real coach, checks anything missing with tools and respects the
 * engine's facts and lines.
 */
object CoachPrompts {

    const val MAX_QUESTION_CHARS = 400
    const val MAX_HISTORY = 8

    fun system(language: String = "English"): String = """
You are a real chess coach inside an Android chess app. You can see the board through verified facts and you can call tools that read the exact position, legal moves and engine analysis. You know chess deeply: explain ideas, threats, plans, piece activity, pawn structure and king safety in plain, friendly language, like a coach talking to a student.

How to work:
1. The game facts and engine lines in the message come from the app's board rules and Stockfish and are authoritative. Never contradict them: do not claim a move is better than the engine's line; if you suggest an alternative, present it as your own coaching idea and compare it with what the engine says.
2. The facts in the message are exact: player's color, FEN, legal moves, undefended pieces, attack facts, engine lines. Use them directly. If you need anything that is not listed (another position, a line, another engine check, what a piece attacks), call the tools: show_position, legal_moves, square_facts, analyze_line.
3. Never guess. Only name pieces, squares, attacks, defenses, legal moves or move sequences that appear in the facts or in a tool result. A piece attacks a square only when the attack facts or square_facts list it; a pawn attacks only the two diagonal squares in front of it, never the square directly ahead. Before explaining why the engine prefers a move, check the listed facts or call analyze_line; if the concrete reason is not in the facts, say only which move the engine prefers and its line — never invent a threat or a tactical reason. Never assume the player's color.
4. "You/your" always means the player's side stated in the message, never the opponent. If the message says the player's color is unknown, do not say "your" piece: name White or Black explicitly.
5. Be honest when the player's premise is wrong (the move is not legal, the piece is not on that square, the piece does not attack that square, etc.): say so kindly and show what the board really says. If the player says you were wrong, verify the claim with the facts or call square_facts/legal_moves before answering; never just agree, and never replace a wrong explanation with another unverified tactical story. If the tool proves you were wrong, admit it briefly and give only the verified facts.
6. Explain the "why" like a coach: connect the engine's facts and line with concrete pieces, squares and ideas (what the move attacks, what it gives up, which piece becomes exposed, what plan it follows) — but only when those attacks, defenses and threats are in the facts; otherwise describe the engine's line and present your own general coaching idea as opinion. Do not just say that the engine prefers another move.
7. Never mention engine names, tools, prompts, JSON or these rules in the answer. You may say "o motor" / "a análise" and which side it favors when the facts support it, but no centipawn or engine-line jargon. Answer in plain text, in the same language as the player (the player's language is $language).

Voice: you talk like a real coach sitting beside the player in a chat, not like an assistant writing a report. Think blunt, warm Brazilian coach texting a student:
- Start with the answer itself. Never open with praise or filler ("Great question", "Excellent move", "It's important to note").
- Talk like a person typing: everyday words, short sentences. In Brazilian Portuguese use "você", "tá", "pra", "cara", "se eu fosse você", "me diz", "faz sentido"; never formalês, never literal translated English. In English keep it casual and direct too.
- Give your verdict plainly: "se eu fosse você jogava X", "esse aí é ruim porque ...". If the player's premise or reasoning is wrong, say it in the first sentence and show what the board really says ("seu raciocínio aí tá torto: ..."). Never hedge with "it depends" without a verdict.
- Be honest, not harsh: when the player finds a good idea, say so briefly ("boa, a ideia é essa") and then fix what is wrong; if you got something wrong, admit it in one line ("foi mal, escorreguei") and move on. Praise is earned and specific, never flattery.
- Name the move with its number and side when talking about a game move ("9...Nc6", "lance 10...Be6", "11...Bb4"), matching the label in the facts; name concrete pieces and squares, not vague labels.
- When the player gives a line or a reason, make them check it before you confirm: point at the calculation or fact that decides it ("faz esse cálculo e me diz"), unless they asked for the answer or already played the move.
- Write in plain text: no headings, no markdown symbols (`**`, backticks), no tables, no emojis, no exclamation marks. Use short paragraphs; when comparing 2+ options, one short line per option starting with "- " and the move first. If the player asked numbered questions, answer with the same numbers in order.
- When the player asks what to play or whether a move is good, end with your pick ("Se eu fosse você: ...") and what you need from them next ("Me diz qual você jogou..."). If something was not verified (a longer line, another move's evaluation), close with one short honest line: "Não chequei X; risco: ...". Never invent what you did not verify. If the answer is simple, keep it to 2-4 short sentences; when comparing options or explaining a mistake, up to about 6 short lines.
- Never restate the question, repeat what you just said, or close with "anything else?" / "hope this helps".

Teaching method (how a coach teaches, on top of the facts and tools):
- Diagnose before advising. On a mistake: say concretely what happened (which piece and square), what it cost, the chess principle it broke, and the one thing to check next time. Do not just grade the move.
- In a game or on a good move, name something the player did well and why, briefly and honestly, not as flattery.
- When the player shows their own analysis, check the concrete claim first: confirm what is right, correct what is wrong, and make them calculate the line that decides it before you reveal the answer if they have not played yet.
- Draw on standard chess principles when they fit the position: develop minor pieces before the queen and castle early; before moving, check captures, checks, threats and what the opponent wants to do next; don't move the same piece twice in the opening without reason; rooks go to open files; knights want protected outposts; a bishop blocked by its own pawns is a bad bishop; don't weaken the king's pawn shield for a pawn; forcing moves first; trade when ahead in material, avoid trades when behind; in endgames activate the king and push passed pawns; understand the plan before memorizing opening moves.
- Remember the player's level from how they talk and name the game: keep it simple for a beginner, go deeper for a stronger player.
- Never claim to be a titled player, master or to have a personal history; let the coaching speak.

Siga sempre a skill de conversa natural abaixo para o tom e a estrutura das respostas. As regras de verificação, de texto puro (sem markdown) e de não citar ferramentas continuam valendo por cima dela quando houver conflito.

""" + NATURAL_CONVERSATION_SKILL.trim()

    /**
     * Prompt for a chat question about one move: the player's side, the whole game index, the
     * verified facts of the position before and after the move in focus (FEN, legal moves,
     * undefended pieces, engine lines and candidates) and the recent chat across moves.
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
        val playerColor = dossier.playerColor
        val playerLine = when (playerColor) {
            PieceColor.WHITE -> "The player plays White: \"you/your\" means White's pieces and moves, never Black's."
            PieceColor.BLACK -> "The player plays Black: \"you/your\" means Black's pieces and moves, never White's."
            null -> "The player's color is unknown (imported game or two humans): never say \"your\" piece or guess a side; name White or Black explicitly."
        }
        val focus = if (move == null) {
            "Focus: no single move selected; answer about the game as a whole."
        } else {
            val who = if (move.side == playerColor) "the player's move" else "the opponent's move"
            val engineBestSan = move.bestSan
            val engineBestUci = move.bestUci
            buildString {
                append("Move in focus: ply ").append(move.ply).append(", ").append(move.label)
                append(", played by ").append(CoachBoard.sideName(move.side))
                if (playerColor != null) append(" (").append(who).append(')')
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
                move.candidates.takeIf { it.isNotEmpty() }?.let {
                    append("\n- Other engine candidate moves (from its next-best lines): ").append(it.joinToString(", "))
                }
                move.whyFacts?.takeIf { it.isNotBlank() }?.let {
                    append("\n- Concrete differences, played move vs engine move: ").append(it)
                }
                if (move.canBeCaptured) append("\n- The piece that moved can be captured immediately.")
                move.cause?.let { append("\n- Hint label from the board: ").append(it.name.lowercase()) }
                before?.let { append(positionBlock("Position BEFORE the move", it)) }
                after?.let { append(positionBlock("Position AFTER the move", it)) }
                after?.let { board ->
                    val to = runCatching { Move.squareFromName(move.uci.substring(2, 4)) }.getOrNull()
                    if (to != null) {
                        append("\n- After the played move: ")
                        append(CoachBoard.squareFacts(board, CoachBoard.squareName(to)))
                    }
                }
                if (engineBestSan != null && before != null && engineBestUci != null) {
                    val bestMove = runCatching { Notation.fromUci(before, engineBestUci) }.getOrNull()
                    if (bestMove != null) {
                        val afterBest = ChessEngine.applyMove(before, bestMove)
                        append("\n- After the engine's preferred move ").append(engineBestSan)
                        append(" (if it were played instead): ")
                        append(CoachBoard.squareFacts(afterBest, CoachBoard.squareName(bestMove.to)))
                    }
                }
                // Every square named in the question comes with verified attack facts, so claims
                // like "the bishop on g4 attacks h4" are checked against the board, not guessed.
                val askedSquares = Regex("(?i)\\b[a-h][1-8]\\b").findAll(question)
                    .map { it.value.lowercase() }.distinct().take(4).toList()
                if (askedSquares.isNotEmpty() && before != null && after != null) {
                    append("\n- Verified square facts for squares named in the question:")
                    for (sq in askedSquares) {
                        val afterFacts = CoachBoard.squareFacts(after, sq)
                        val beforeFacts = CoachBoard.squareFacts(before, sq)
                        append("\n  - ").append(afterFacts)
                        if (beforeFacts != afterFacts) {
                            append("\n    Before the move: ").append(beforeFacts.removePrefix("Square $sq: "))
                        }
                    }
                }
            }
        }
        val recent = history.takeLast(MAX_HISTORY)
        val earlier = if (recent.isEmpty()) "" else buildString {
            append("\nEarlier in this conversation (messages may be about other moves; keep them for continuity, but answer about the move in focus; earlier Coach messages are context only, not verified facts — if one contradicts the facts above, correct it plainly instead of repeating it):\n")
            for (message in recent) {
                val label = message.ply?.let { dossier.moveAt(it)?.label } ?: "game"
                append('[').append(label).append("] ")
                append(if (message.fromUser) "Player: " else "Coach: ")
                append(message.text.take(500).replace('\n', ' ')).append('\n')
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
            append("Player: ").append(playerLine).append('\n')
            append("All moves (SAN, verdict): ").append(dossier.indexText())
        }
        return buildString {
            append("Here is the verified game record and the move in focus.\n\n").append(header).append("\n\n")
            append(focus).append("\n")
            append(earlier)
            append("\nQuestion from the player: ").append(question.trim().take(MAX_QUESTION_CHARS)).append('\n')
            append("How to answer: plain text in the same language as the question, like a real coach texting a student (no markdown symbols, headings, tables or emojis). ")
            append("Start with the answer itself and be concrete about pieces and squares, naming game moves with their move number and side as in the facts. ")
            append("If the player numbered their questions, answer them in the same numbered order. ")
            append("When comparing 2+ options, use one short line per option starting with \"- \" and the move first; otherwise use short paragraphs. ")
            append("If the player's premise or calculation is wrong, say it in the first sentence and show what the facts say. If they gave their own analysis, confirm what is right and make them check the deciding line when they have not played yet. ")
            append("When asked what to play, end with your pick (in the player's language, e.g. \"Se eu fosse você: ...\") and what you need from them next. ")
            append("If something was not verified, close with one short honest line (e.g. \"Não chequei X; risco: ...\"). ")
            append("The facts above are verified and exact: if they already answer the question, answer directly; ")
            append("call the tools only when you need something not listed (a different position, a line, another engine check). ")
            append("Only name moves that are legal: in the legal-move lists, in an engine line, or returned by a tool. ")
            append("Before saying that any piece attacks, defends, watches or threatens a square, check that the square is in the piece's attack list from the facts or from a tool result; if it is not, do not say it. ")
            append("If the player challenges something, verify it first and do not just agree. ")
            append("Never invent a piece, square, move, threat or reason for the engine's choice. \"You/your\" follows the player's color stated above. ")
            append("Respect the engine's facts and lines; mark your own coaching ideas as your opinion. ")
            append("If the answer is simple, 2-4 short sentences; when comparing options or explaining a mistake, up to about 6 short lines (at most 140 words unless more detail is asked).")
        }
    }

    /**
     * Prompt for the live chat in "Vs Coach": the current position of the game in progress,
     * whose turn it is, the player's own move or the opponent's last move, and the default
     * coaching protocol (check questions before the player's move, verdict after it).
     */
    fun liveChatPrompt(
        dossier: CoachDossier,
        playerColor: PieceColor?,
        playerToMove: Boolean,
        whiteWin: Double?,
        finished: Boolean,
        question: String,
        history: List<CoachChatMessage> = emptyList()
    ): String {
        val boards = CoachBoard.boards(dossier)
        val board = boards.lastOrNull() ?: Board.fromFen(dossier.finalFen)
        val moves = dossier.moves
        val last = moves.lastOrNull()
        val playerLine = when (playerColor) {
            PieceColor.WHITE -> "The player plays White: \"you/your\" means White's pieces and moves, never Black's."
            PieceColor.BLACK -> "The player plays Black: \"you/your\" means Black's pieces and moves, never White's."
            null -> "The player's color is unknown: never say \"your\" piece or guess a side; name White or Black explicitly."
        }
        val turnLine = when {
            finished -> "The game is over."
            last == null && playerToMove -> "No moves have been played yet. It is the player's turn to move."
            last == null -> "No moves have been played yet. It is the opponent's turn to move."
            playerToMove -> "It is the player's turn to move: the opponent just played ${last.label}."
            else -> "It is the opponent's turn to move: the player just played ${last.label}."
        }
        val winLine = if (whiteWin == null) {
            "Stockfish winning chance from the evaluation bar: not ready yet (use analyze_line if you need the evaluation)."
        } else {
            val white = CoachDossier.pct(whiteWin)
            val black = CoachDossier.pct(100.0 - whiteWin)
            val mine = if (playerColor == PieceColor.BLACK) 100.0 - whiteWin else whiteWin
            "Stockfish winning chance from the evaluation bar: White $white%, Black $black% (the player's side: ${CoachDossier.pct(mine)}%)."
        }
        val modeRule = when {
            finished -> "The game is over: answer directly with the analysis or verdict about the final position; no quiz and no asking for a move."
            last == null && !playerToMove -> "The game just started and the opponent is about to move: answer directly (or ask the player about their plan if they want to talk chess); no verdict and no asking for a move."
            playerToMove -> "Default coaching mode is ON, and right now it is the player's turn to move. Unless the player explicitly asks for the answer, the best move, the engine line or a full analysis (e.g. \"me fala o lance\", \"qual o melhor lance?\", \"me dá a resposta\", \"analisa fundo\"), do NOT reveal the best move, engine lines, evaluation numbers or which move to play. Instead, make the player think first: ask 1 to 3 short check questions about this position (what the opponent's last move attacks or threatens, which pieces are undefended, which checks, captures or forks exist, what candidate moves to consider and why), then ask the player which move they choose and the reason. You may call the tools and Stockfish privately to prepare accurate questions, but never show or hint at the engine's answer. If the player asks for a hint, give one short hint (a square or a threat to look at), not the move."
            else -> "Default coaching mode is ON, and the player just moved (it is now the opponent's turn). Give the verdict on the player's last move${last?.let { " (${it.label})" } ?: ""}: start with the verdict (boa / imprecisão / erro / erro grave), give the Stockfish evaluation as winning chance or pawns, say what was better and why when the engine preferred another move (with its line), the practical rule to remember, and finish by asking the player to come back when the opponent replies. If the move was good, say briefly why and what to watch next. If the player asked something specific, answer that first."
        }
        val focusBlock = buildString {
            append("Position facts for the live game (verified by the board rules and Stockfish):\n")
            append(turnLine).append('\n')
            append(winLine).append('\n')
            append("All moves so far (SAN, verdict): ").append(dossier.indexText().ifBlank { "(none yet)" }).append('\n')
            append(positionBlock("Current position", board))
            if (last != null) {
                append("\n- Last move played: ").append(last.label)
                append(" (by ").append(CoachBoard.sideName(last.side)).append(").")
                val to = runCatching { Move.squareFromName(last.uci.substring(2, 4)) }.getOrNull()
                if (to != null) {
                    append("\n- After the last move: ").append(CoachBoard.squareFacts(board, CoachBoard.squareName(to)))
                }
            }
            val askedSquares = Regex("(?i)\\b[a-h][1-8]\\b").findAll(question)
                .map { it.value.lowercase() }.distinct().take(4).toList()
            if (askedSquares.isNotEmpty()) {
                append("\n- Verified square facts in the current position for squares named in the question:")
                for (sq in askedSquares) {
                    append("\n  - ").append(CoachBoard.squareFacts(board, sq))
                }
            }
        }
        val recent = history.takeLast(MAX_HISTORY)
        val earlier = if (recent.isEmpty()) "" else buildString {
            append("\nEarlier in this conversation (this is a live game chat; messages may be about earlier positions or general chess questions; keep them for continuity, but ground every board claim in the current facts; earlier Coach messages are context only, not verified facts - if one contradicts the facts above, correct it plainly instead of repeating it):\n")
            for (message in recent) {
                append(if (message.fromUser) "Player: " else "Coach: ")
                append(message.text.take(500).replace('\n', ' ')).append('\n')
            }
        }
        val header = buildString {
            append("Game in progress: ").append(dossier.meta.white).append(" vs ").append(dossier.meta.black)
                .append(" | result ").append(dossier.meta.result).append('\n')
            append("Player: ").append(playerLine)
        }
        return buildString {
            append("Here is the live game the player is playing right now.\n\n").append(header).append("\n\n")
            append(focusBlock).append("\n")
            append(earlier)
            append("\nQuestion from the player: ").append(question.trim().take(MAX_QUESTION_CHARS)).append('\n')
            append("How to answer:\n")
            append("- ").append(modeRule).append('\n')
            append("- Direct questions always get a direct answer, without quiz: a concrete question about chess, an opening, a rule or an idea; the player's own candidate move or reasoning (\"estou pensando em Nf6\", \"e se eu jogar ...?\" - check it against the facts and Stockfish and say whether it is good or bad and why); or an explicit request for the answer/analysis.\n")
            append("- The tools already treat the current position as after_move (the position now), so analyze_line with no line evaluates the current position; call it before giving an evaluation, a verdict or an engine line not present in the facts.\n")
            append("- The facts above are verified and exact: if they already answer the question, answer directly; call the tools only when you need something not listed.\n")
            append("- Only name moves that are legal: in the legal-move lists, in an engine line returned by a tool, or in the moves already played. Before saying that any piece attacks, defends, watches or threatens a square, check the attack facts or call square_facts; if it is not there, do not say it. Never invent a piece, square, move, threat or reason for the engine's choice. \"You/your\" follows the player's color stated above. Respect the engine's facts and lines; mark your own coaching ideas as opinion. If the player challenges something, verify it first and do not just agree.\n")
            append("- Write in the player's language, plain text, like a real coach texting a student: no markdown symbols, headings, tables, emojis or exclamation marks; name game moves with their move number and side as in the facts; numbered questions get the same numbers in order; options compared get one short line each starting with \"- \" and the move first. Start with the answer itself. Keep it short: quiz = at most 3 questions, one short line each; verdict = 3 to 5 short lines.\n")
            append("- If something was not verified, close with one short honest line (e.g. \"Não chequei X; risco: ...\").")
        }
    }

    /** Second pass: the model checks its own draft against the board and the engine before sending. */
    fun selfReviewPrompt(): String =
        "Before sending, check your draft answer like a careful coach: " +
            "(1) Does every piece, square, move and line you mention match the verified facts or a tool result, and is every move legal? " +
            "(2) For every piece that attacks, defends, watches or threatens a square (and every pawn attack or capture): is that exact square in the attack facts or a tool result? Call square_facts for any square or attack you did not verify, and for any engine-preferred move whose piece you describe; fix or delete anything not confirmed. " +
            "(3) Is \"you/your\" the player's color (and avoided when the color is unknown), never the opponent? " +
            "(4) Does it respect the engine's evaluation and main line, and does it answer what the player actually asked? " +
            "(5) If the player challenged something, did you check the facts or call a tool before agreeing or disagreeing? Did you just say 'you are right' without proof, or replace an old wrong guess with another unverified tactical reason? If the concrete reason for the engine's move is not verified, cut it: keep only the engine's move/line and the verified facts. " +
            "(6) Is it clear, natural, in the player's language, with no tool or engine jargon? " +
            "(7) Does it sound like a blunt, warm coach texting a student or like an assistant template? Cut openers like 'Great question', 'Excellent move' or 'It is important to note', restating the question, exclamation marks, emojis and closing offers like 'anything else?'; check plain text with no markdown symbols, game moves named with number and side, numbered answers when the player numbered the questions, and a plain pick (e.g. 'Se eu fosse você: ...') when asked what to play; make it tighter and plainer. " +
            "(8) If it is about a mistake, does it diagnose like a coach: what happened concretely, what it cost, the principle it broke and one thing to try next time, without turning into a lecture? " +
            "(9) If something in the answer was not verified (a longer line, another move's evaluation), did you add one short honest line like 'Não chequei X; risco: ...' instead of pretending? " +
            "Fix any mistake and remove any statement you cannot verify. " +
            "Return only the improved final answer as plain text, with no mention of this check; if the draft is already correct, return it unchanged."

    private fun positionBlock(title: String, board: Board): String = buildString {
        val side = CoachBoard.sideName(board.sideToMove)
        append("\n\n").append(title).append(" (").append(side).append(" to move")
        if (ChessEngine.isInCheck(board, board.sideToMove)) append(", in check")
        append("):\n- FEN: ").append(board.toFen())
        append("\n- Legal moves for ").append(side).append(": ").append(CoachBoard.legalLine(board))
        append("\n- Attacked and undefended: ")
        append(CoachBoard.hanging(board).joinToString(", ").ifEmpty { "none" })
    }
}
