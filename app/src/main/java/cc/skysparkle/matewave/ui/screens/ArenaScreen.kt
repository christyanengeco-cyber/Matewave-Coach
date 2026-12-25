package cc.skysparkle.matewave.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.ArenaCard
import cc.skysparkle.matewave.coach.ArenaContext
import cc.skysparkle.matewave.coach.ArenaLesson
import cc.skysparkle.matewave.coach.CoachCause
import cc.skysparkle.matewave.coach.CoachTheme
import cc.skysparkle.matewave.coach.GamePhase
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.ui.components.BoardArrow
import cc.skysparkle.matewave.ui.components.BoardScaffold
import cc.skysparkle.matewave.ui.components.ChessBoardView
import cc.skysparkle.matewave.ui.components.CoachChatBox
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassCard
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.GlassProgress
import cc.skysparkle.matewave.ui.components.localLabel
import cc.skysparkle.matewave.ui.components.localName
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.ink
import cc.skysparkle.matewave.viewmodel.ArenaMode
import cc.skysparkle.matewave.viewmodel.ArenaViewModel
import cc.skysparkle.matewave.viewmodel.ArenaViewModel.ArenaUiState
import kotlin.math.roundToInt

private val ArenaWrongRed = Color(0xFFFF6B6B)

/**
 * Training arena hub: pick between fixing past mistakes (cards) and playing a stretch of a
 * reviewed game with AI comments at the end (lessons).
 */
@Composable
fun ArenaScreen(viewModel: ArenaViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    LaunchedEffect(Unit) {
        if (viewModel.state.value.loading) viewModel.load()
    }
    when (state.mode) {
        ArenaMode.HOME -> ArenaHub(state, viewModel, onBack)
        ArenaMode.CARDS -> ArenaCards(state, viewModel, onBack)
        ArenaMode.LESSONS -> ArenaLessonScreen(state, viewModel, onBack)
    }
}

@Composable
private fun ArenaHub(state: ArenaUiState, viewModel: ArenaViewModel, onBack: () -> Unit) {
    BoardScaffold(
        title = stringResource(R.string.arena_title),
        onBack = onBack,
        board = null
    ) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.arena_hub_title),
                color = ink,
                style = MaterialTheme.typography.titleMedium
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.arena_hub_text),
                color = ink.copy(alpha = 0.65f),
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(14.dp))
            GlassButton(onClick = { viewModel.openCards() }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.arena_mode_cards, state.cards.size),
                    color = OnAccent,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.arena_mode_cards_hint),
                color = ink.copy(alpha = 0.6f),
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(16.dp))
            GlassButton(onClick = { viewModel.openLessons() }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.arena_mode_lessons, state.lessons.size),
                    color = OnAccent,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.arena_mode_lessons_hint),
                color = ink.copy(alpha = 0.6f),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun ArenaCards(state: ArenaUiState, viewModel: ArenaViewModel, onBack: () -> Unit) {
    val card = state.card
    val board = remember(card?.fen) { card?.let { runCatching { Board.fromFen(it.fen) }.getOrNull() } }
    val bestMove = remember(card?.id) { card?.let { runCatching { Move.fromUci(it.bestUci) }.getOrNull() } }

    BoardScaffold(
        title = stringResource(R.string.arena_title),
        onBack = onBack,
        above = {
            if (card != null && board != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.arena_progress, state.index + 1, state.cards.size),
                        color = ink.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelMedium
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        stringResource(R.string.arena_accuracy_label, state.sessionCorrect, state.sessionDone),
                        color = ink.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Spacer(Modifier.height(6.dp))
                val progress = (state.index + if (state.solved) 1 else 0).toFloat() / state.cards.size.coerceAtLeast(1)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = ChessGreen,
                    trackColor = ink.copy(alpha = 0.12f)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(
                        if (board.sideToMove == PieceColor.WHITE) R.string.arena_find_best_white
                        else R.string.arena_find_best_black
                    ),
                    color = ink,
                    style = MaterialTheme.typography.titleMedium
                )
                card.gameLabel?.let {
                    Text(
                        stringResource(R.string.arena_from_game, it),
                        color = ink.copy(alpha = 0.55f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        board = { boardModifier ->
            if (card != null && board != null) {
                val arrows = if (state.solved && !state.correct && bestMove != null) {
                    listOf(BoardArrow(bestMove.from, bestMove.to, ChessGreen))
                } else emptyList()
                ChessBoardView(
                    board = board,
                    selectedSquare = state.selectedSquare,
                    legalTargets = state.legalTargets,
                    kingInCheckSquare = remember(board) { ChessEngine.checkedKingSquare(board) },
                    flipped = board.sideToMove == PieceColor.BLACK,
                    onSquareClick = viewModel::onSquareClick,
                    modifier = boardModifier,
                    lastMove = if (state.solved && state.correct && bestMove != null) bestMove else null,
                    hintSquare = state.hintSquare,
                    interactionEnabled = !state.solved,
                    flashSquare = state.flashSquare,
                    flashColor = if (state.flashCorrect == true) {
                        ChessGreen.copy(alpha = 0.55f)
                    } else {
                        ArenaWrongRed.copy(alpha = 0.55f)
                    },
                    arrows = arrows
                )
            }
        }
    ) {
        when {
            state.loading -> GlassProgress(stringResource(R.string.arena_loading))
            state.finished -> {
                ArenaMessage(
                    title = stringResource(R.string.arena_done_title),
                    text = stringResource(R.string.arena_done_text, state.sessionCorrect, state.sessionDone)
                )
                GlassButton(onClick = { viewModel.reload() }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.arena_reload),
                        color = OnAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            card == null -> {
                ArenaMessage(
                    title = stringResource(
                        if (state.added == 0) R.string.arena_no_mistakes else R.string.arena_empty_title
                    ),
                    text = stringResource(R.string.arena_empty_text)
                )
            }
            else -> {
                if (board != null) {
                    val moveLabel = ArenaContext.moveTag(card.fen) + " " + card.playedSan
                    ArenaContextCard(
                        gameLabel = card.gameLabel,
                        moveLabel = moveLabel,
                        phase = ArenaContext.phaseOf(card.fen, card.phase),
                        theme = card.theme,
                        cause = card.cause,
                        mark = card.mark,
                        lossPct = card.lossPct
                    )
                }
                val solvedText = if (state.correct) R.string.arena_correct else R.string.arena_answer
                if (state.solved) {
                    Text(
                        stringResource(solvedText, card.bestSan),
                        color = if (state.correct) ChessGreen else ink,
                        style = MaterialTheme.typography.titleMedium
                    )
                    ArenaNotes(state.considerationsBusy, card.considerations)
                    GlassButton(onClick = { viewModel.next() }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(
                                if (state.index + 1 < state.cards.size) R.string.arena_next else R.string.arena_finish
                            ),
                            color = OnAccent,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    val suggestion = stringResource(R.string.arena_chat_suggestion, card.bestSan)
                    if (state.chat.isEmpty() && !state.chatBusy) {
                        GlassOutlinedButton(
                            onClick = { viewModel.ask(suggestion) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(suggestion, color = ink)
                        }
                    }
                    CoachChatBox(
                        chat = state.chat,
                        busy = state.chatBusy,
                        placeholder = stringResource(R.string.arena_chat_placeholder),
                        onAsk = viewModel::ask
                    )
                } else {
                    Text(
                        if (state.attempts > 0) stringResource(R.string.arena_wrong)
                        else stringResource(R.string.arena_howto),
                        color = if (state.attempts > 0) ArenaWrongRed else ink.copy(alpha = 0.65f),
                        style = MaterialTheme.typography.bodySmall
                    )
                    state.hintSquare?.let { square ->
                        Text(
                            stringResource(R.string.arena_hint, Move.squareName(square)),
                            color = ChessGreen,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassOutlinedButton(
                            onClick = { viewModel.hint() },
                            enabled = state.hintSquare == null,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.arena_hint_button), color = ink)
                        }
                        GlassOutlinedButton(
                            onClick = { viewModel.giveUp() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.arena_show_solution), color = ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArenaLessonScreen(state: ArenaUiState, viewModel: ArenaViewModel, onBack: () -> Unit) {
    val lesson = state.lesson
    val board = state.lessonBoard

    BoardScaffold(
        title = stringResource(R.string.arena_title),
        onBack = onBack,
        above = {
            if (lesson != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        stringResource(R.string.arena_progress, state.lessonIndex + 1, state.lessons.size),
                        color = ink.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelMedium
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        stringResource(R.string.arena_mode_lessons_short),
                        color = ink.copy(alpha = 0.7f),
                        style = MaterialTheme.typography.labelMedium
                    )
                }
                Spacer(Modifier.height(6.dp))
                val progress = (state.lessonIndex + if (state.lessonFinished) 1 else 0).toFloat() /
                    state.lessons.size.coerceAtLeast(1)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(6.dp),
                    color = ChessGreen,
                    trackColor = ink.copy(alpha = 0.12f)
                )
                Spacer(Modifier.height(8.dp))
                val moveLabel = "${lesson.moveNumber}" +
                    (if (lesson.playerColor == PieceColor.WHITE) ". " else "... ") + lesson.playedSan
                ArenaContextCard(
                    gameLabel = lesson.gameLabel,
                    moveLabel = moveLabel,
                    phase = lesson.phase,
                    theme = lesson.theme,
                    cause = lesson.cause,
                    mark = lesson.mark,
                    lossPct = lesson.lossPct
                )
            }
        },
        board = { boardModifier ->
            if (lesson != null && board != null) {
                ChessBoardView(
                    board = board,
                    selectedSquare = state.lessonSelected,
                    legalTargets = state.lessonTargets,
                    kingInCheckSquare = remember(board) { ChessEngine.checkedKingSquare(board) },
                    flipped = lesson.playerColor == PieceColor.BLACK,
                    onSquareClick = viewModel::onLessonSquareClick,
                    modifier = boardModifier,
                    lastMove = state.lessonLastMove,
                    interactionEnabled = !state.lessonFinished && !state.lessonThinking &&
                        board.sideToMove == lesson.playerColor
                )
            }
        }
    ) {
        when {
            lesson == null && state.lessons.isEmpty() -> {
                ArenaMessage(
                    title = stringResource(R.string.arena_lessons_empty_title),
                    text = stringResource(R.string.arena_lessons_empty_text)
                )
            }
            lesson == null -> {
                ArenaMessage(
                    title = stringResource(R.string.arena_done_title),
                    text = stringResource(R.string.arena_lessons_done_text, state.lessons.size)
                )
                GlassButton(onClick = { viewModel.openLessons() }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.arena_reload),
                        color = OnAccent,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
            else -> {
                val playedLine = state.lessonMoves.joinToString(" ") { it.san }
                if (playedLine.isNotEmpty()) {
                    Text(
                        stringResource(R.string.arena_lesson_line, playedLine),
                        color = ink.copy(alpha = 0.65f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (state.lessonFinished) {
                    Text(
                        if (state.lessonFirstGood == true) {
                            stringResource(R.string.arena_lesson_good_title)
                        } else {
                            stringResource(R.string.arena_lesson_bad_title, lesson.bestSan)
                        },
                        color = if (state.lessonFirstGood == true) ChessGreen else ink,
                        style = MaterialTheme.typography.titleMedium
                    )
                    val playerMoves = state.lessonMoves.filter { it.byPlayer }
                    if (playerMoves.isNotEmpty()) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                stringResource(R.string.arena_lesson_moves_title),
                                color = ink.copy(alpha = 0.6f),
                                style = MaterialTheme.typography.labelMedium
                            )
                            Spacer(Modifier.height(4.dp))
                            for (move in playerMoves) {
                                val loss = move.lossPct?.takeIf { it >= 0.5 }?.let {
                                    stringResource(R.string.arena_context_loss, it.roundToInt())
                                }
                                val parts = listOfNotNull(move.san, move.mark.localName(), loss).joinToString(" • ")
                                val best = move.bestSan?.takeIf { it != move.san }?.let {
                                    stringResource(R.string.arena_lesson_move_best, it)
                                }
                                Text(
                                    if (best != null) "$parts — $best" else parts,
                                    color = ink,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                    ArenaNotes(state.lessonConsiderationsBusy, state.lessonConsiderations)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        GlassOutlinedButton(
                            onClick = { viewModel.repeatLesson() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(stringResource(R.string.arena_repeat_lesson), color = ink)
                        }
                        GlassButton(
                            onClick = { viewModel.nextLesson() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                stringResource(
                                    if (state.lessonIndex + 1 < state.lessons.size) R.string.arena_next
                                    else R.string.arena_finish
                                ),
                                color = OnAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    val suggestion = stringResource(R.string.arena_lesson_chat_suggestion)
                    if (state.chat.isEmpty() && !state.chatBusy) {
                        GlassOutlinedButton(
                            onClick = { viewModel.askLesson(suggestion) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(suggestion, color = ink)
                        }
                    }
                    CoachChatBox(
                        chat = state.chat,
                        busy = state.chatBusy,
                        placeholder = stringResource(R.string.arena_lesson_chat_placeholder),
                        onAsk = viewModel::askLesson
                    )
                } else {
                    if (state.lessonThinking) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(
                                color = ChessGreen,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                stringResource(R.string.arena_lesson_thinking),
                                color = ink.copy(alpha = 0.7f),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    } else {
                        Text(
                            stringResource(R.string.arena_lesson_your_turn),
                            color = ink,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                    state.lessonError?.let {
                        Text(
                            it,
                            color = ArenaWrongRed,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    Text(
                        stringResource(R.string.arena_lesson_hint),
                        color = ink.copy(alpha = 0.55f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

/** Title, "writing..." row or the AI considerations text. Hidden when there is nothing yet. */
@Composable
private fun ArenaNotes(busy: Boolean, text: String?) {
    if (busy) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CircularProgressIndicator(
                color = ChessGreen,
                strokeWidth = 2.dp,
                modifier = Modifier.size(16.dp)
            )
            Text(
                stringResource(R.string.arena_notes_thinking),
                color = ink.copy(alpha = 0.6f),
                style = MaterialTheme.typography.bodySmall
            )
        }
    } else if (!text.isNullOrBlank()) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.arena_notes_title),
                color = ChessGreen,
                style = MaterialTheme.typography.titleSmall
            )
            Spacer(Modifier.height(4.dp))
            Text(text, color = ink, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ArenaContextCard(
    gameLabel: String?,
    moveLabel: String,
    phase: GamePhase,
    theme: CoachTheme,
    cause: CoachCause?,
    mark: MoveMark?,
    lossPct: Double?
) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.arena_context_title),
            color = ink.copy(alpha = 0.55f),
            style = MaterialTheme.typography.labelMedium
        )
        Spacer(Modifier.height(4.dp))
        Text(
            stringResource(
                R.string.arena_context_game,
                gameLabel ?: stringResource(R.string.arena_context_unknown_game)
            ),
            color = ink,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            stringResource(R.string.arena_context_move, moveLabel, phase.localLabel()),
            color = ink,
            style = MaterialTheme.typography.bodySmall
        )
        val reason = buildList {
            add(theme.localLabel())
            cause?.localLabel()?.let { add(it) }
            mark?.localName()?.let { add(it) }
        }.joinToString(" — ")
        Text(
            stringResource(R.string.arena_context_reason, reason),
            color = ink,
            style = MaterialTheme.typography.bodySmall
        )
        lossPct?.let {
            Text(
                stringResource(R.string.arena_context_loss_sentence, it.roundToInt()),
                color = ink.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun ArenaMessage(title: String, text: String) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(title, color = ink, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(text, color = ink.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
    }
}
