package cc.skysparkle.matewave.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import cc.skysparkle.matewave.coach.CoachTheme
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
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.ink
import cc.skysparkle.matewave.viewmodel.ArenaViewModel

private val ArenaWrongRed = Color(0xFFFF6B6B)

/**
 * Training arena: shows one position from a real mistake and asks for the best move. The answer
 * is checked against Stockfish's best move recorded in the card; right and wrong answers update
 * the spaced repetition store.
 */
@Composable
fun ArenaScreen(viewModel: ArenaViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val card = state.card
    val board = remember(card?.fen) { card?.let { runCatching { Board.fromFen(it.fen) }.getOrNull() } }
    val bestMove = remember(card?.id) { card?.let { runCatching { Move.fromUci(it.bestUci) }.getOrNull() } }

    LaunchedEffect(Unit) {
        if (viewModel.state.value.loading) viewModel.load()
    }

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
                val solvedText = if (state.correct) R.string.arena_correct else R.string.arena_answer
                if (state.solved) {
                    Text(
                        stringResource(solvedText, card.bestSan),
                        color = if (state.correct) ChessGreen else ink,
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (card.theme != CoachTheme.POSITIONAL && card.theme != CoachTheme.OPENING) {
                        Text(
                            stringResource(R.string.arena_theme, card.theme.localLabel()),
                            color = ink.copy(alpha = 0.65f),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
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
                }

                if (state.solved) {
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
private fun ArenaMessage(title: String, text: String) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(title, color = ink, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(text, color = ink.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium)
    }
}
