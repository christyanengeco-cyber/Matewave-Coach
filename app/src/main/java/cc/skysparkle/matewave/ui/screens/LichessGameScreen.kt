package cc.skysparkle.matewave.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.clock.ClockState
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.ui.components.AppDialog
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.BoardScaffold
import cc.skysparkle.matewave.ui.components.ButtonIcon
import cc.skysparkle.matewave.ui.components.PlayerAvatar
import cc.skysparkle.matewave.ui.components.DialogAction
import cc.skysparkle.matewave.ui.components.ChessBoardView
import cc.skysparkle.matewave.ui.components.DialogText
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.MovesBar
import cc.skysparkle.matewave.ui.components.PromotionDialog
import cc.skysparkle.matewave.ui.components.resultBadges
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.PanelBorder
import cc.skysparkle.matewave.ui.theme.Surface1
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink
import cc.skysparkle.matewave.viewmodel.LichessGameState
import cc.skysparkle.matewave.viewmodel.LichessGameViewModel
import cc.skysparkle.matewave.viewmodel.LichessSide
import kotlinx.coroutines.flow.StateFlow

/**
 * A game played on Lichess. The board, clocks and move list look like every other game in the
 * app; Stockfish's marks, hints and the opening name stay hidden until the game is over.
 */
@Composable
fun LichessGameScreen(
    viewModel: LichessGameViewModel,
    gameId: String,
    onBack: () -> Unit,
    onReview: () -> Unit,
    onMenu: () -> Unit = onBack
) {
    val context = LocalContext.current
    LaunchedEffect(gameId) { viewModel.open(gameId) }
    val s by viewModel.state.collectAsState()
    var confirmResign by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(false) }
    var gameOverHidden by remember(gameId) { mutableStateOf(false) }

    val flipped = s.myColor == PieceColor.BLACK
    val topColor = if (flipped) PieceColor.WHITE else PieceColor.BLACK
    val bottomColor = if (flipped) PieceColor.BLACK else PieceColor.WHITE
    val material = remember(s.board) { cc.skysparkle.matewave.engine.Material.balance(s.board) }

    BoardScaffold(
        title = "",
        // Leaving does not end the game: it can be reopened from the Lichess screen.
        onBack = onBack,
        above = {
            if (s.reconnecting) StatusLine(stringResource(R.string.lichess_reconnecting))
            LichessPlayerRow(if (topColor == PieceColor.WHITE) s.white else s.black, topColor, s, material, viewModel.clock)
        },
        board = { modifier ->
            if (s.loading) {
                Box(modifier, contentAlignment = Alignment.Center) { CircularProgressIndicator(color = ink) }
            } else {
                ChessBoardView(
                    modifier = modifier,
                    board = s.board,
                    selectedSquare = s.selectedSquare,
                    legalTargets = s.legalTargets,
                    kingInCheckSquare = remember(s.board) { ChessEngine.checkedKingSquare(s.board) },
                    flipped = flipped,
                    onSquareClick = viewModel::onSquareClick,
                    lastMove = s.lastMove,
                    interactionEnabled = s.ongoing && s.pendingPromotion == null,
                    premove = s.premove,
                    dragSide = s.myColor,
                    kingBadges = remember(s.board, s.status, s.winner) {
                        val st = s.gameStatus
                        // An aborted game has no result to show on the kings.
                        if (s.status == "aborted" || s.status == "noStart") return@remember emptyList<cc.skysparkle.matewave.ui.components.SquareBadge>()
                        resultBadges(
                            s.board, st,
                            timedOutSide = if (st == cc.skysparkle.matewave.engine.GameStatus.TIMEOUT) s.loserSide else null,
                            resignedSide = if (st == cc.skysparkle.matewave.engine.GameStatus.RESIGNATION) s.loserSide else null
                        )
                    }
                )
            }
        }
    ) {
        LichessPlayerRow(s.me, bottomColor, s, material, viewModel.clock)
        // No opening name or move marks during the game: that would be outside help.
        MovesBar(sans = s.sans, startBoard = s.startBoard, opening = null)
        cc.skysparkle.matewave.ui.components.EBoardBridge(
            board = s.board,
            lastMove = s.lastMove,
            canMove = s.myTurn && !s.loading,
            onMove = viewModel::playBoardMove
        )

        s.opponentGoneSeconds?.let { secs ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppIcon(R.drawable.ic_signal_disconnected, size = 18.dp, tint = Color(0xFFFFB86B))
                Text(
                    if (secs > 0) stringResource(R.string.lichess_opponent_gone_wait, secs) else stringResource(R.string.lichess_opponent_gone),
                    color = ink,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f)
                )
            }
            if (secs == 0) {
                GlassButton(onClick = viewModel::claimVictory, modifier = Modifier.fillMaxWidth()) {
                    ButtonIcon(R.drawable.ic_trophy)
                    Text(stringResource(R.string.lichess_claim_victory), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        s.error?.let {
            LaunchedEffect(it) {
                kotlinx.coroutines.delay(2500)
                viewModel.clearError()
            }
            StatusLine(stringResource(if (it == "move") R.string.lichess_move_refused else R.string.lichess_action_failed), Color(0xFFFF6B6B))
        }

        if (s.ongoing && !s.loading) {
            // As in a game nearby: draw and resign side by side, both neutral, then the chat.
            val abort = s.moves.size < 2
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!abort) {
                    GlassOutlinedButton(onClick = viewModel::offerDraw, enabled = !s.drawOfferSent, modifier = Modifier.weight(1f)) {
                        ButtonIcon(R.drawable.ic_draw)
                        Text(
                            stringResource(if (s.drawOfferSent) R.string.draw_offer_waiting else R.string.offer_draw),
                            color = ink,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                GlassOutlinedButton(onClick = { confirmResign = true }, modifier = Modifier.weight(1f)) {
                    ButtonIcon(if (abort) R.drawable.ic_close else R.drawable.ic_flag)
                    Text(
                        stringResource(if (abort) R.string.lichess_abort else R.string.resign),
                        color = ink,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            }
            ChatButton(unreadCount = s.unreadChat, onClick = { viewModel.chatRead(); showChat = true })
        } else if (!s.loading && gameOverHidden) {
            // The result was closed to look at the board: one tap brings it back.
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.sans.size >= 2) {
                    GlassButton(onClick = onReview, modifier = Modifier.weight(1f)) {
                        ButtonIcon(R.drawable.ic_review)
                        Text(stringResource(R.string.review_button), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
                GlassOutlinedButton(onClick = { gameOverHidden = false }, modifier = Modifier.weight(1f)) {
                    ButtonIcon(R.drawable.ic_trophy)
                    Text(stringResource(R.string.game_over_title), color = ink, maxLines = 1)
                }
            }
        }
    }

    s.pendingPromotion?.let {
        PromotionDialog(color = s.myColor, onChoose = viewModel::choosePromotion, onDismiss = viewModel::cancelPromotion)
    }

    if (s.drawOfferFromOpponent) {
        AppDialog(
            onDismissRequest = { viewModel.answerDraw(false) },
            title = stringResource(R.string.draw_offer_received_title),
            actions = {
                DialogAction(stringResource(R.string.decline), { viewModel.answerDraw(false) }, color = ink.copy(alpha = 0.75f))
                DialogAction(stringResource(R.string.accept), { viewModel.answerDraw(true) })
            }
        ) { DialogText(stringResource(R.string.lichess_draw_offered, s.opponent.name)) }
    } else if (s.takebackFromOpponent) {
        AppDialog(
            onDismissRequest = { viewModel.answerTakeback(false) },
            title = stringResource(R.string.lichess_takeback),
            actions = {
                DialogAction(stringResource(R.string.decline), { viewModel.answerTakeback(false) }, color = ink.copy(alpha = 0.75f))
                DialogAction(stringResource(R.string.accept), { viewModel.answerTakeback(true) })
            }
        ) { DialogText(stringResource(R.string.lichess_takeback_offered, s.opponent.name)) }
    }

    // A game that ended meanwhile has nothing left to resign.
    if (confirmResign && s.ongoing) {
        val abort = s.moves.size < 2
        AppDialog(
            onDismissRequest = { confirmResign = false },
            title = stringResource(if (abort) R.string.lichess_abort_title else R.string.game_resign_title),
            actions = {
                DialogAction(stringResource(R.string.account_cancel), { confirmResign = false }, color = ink.copy(alpha = 0.75f))
                DialogAction(stringResource(if (abort) R.string.lichess_abort else R.string.resign), {
                    confirmResign = false
                    viewModel.resignOrAbort()
                })
            }
        ) {
            DialogText(stringResource(if (abort) R.string.lichess_abort_text else R.string.game_resign_text))
        }
    }

    // The state of a game opened before may still be there for a moment: wait for this one.
    if (!s.ongoing && !s.loading && !gameOverHidden && s.gameId == gameId) {
        GameOverDialog(
            s,
            onMenu = onMenu,
            onDismiss = { gameOverHidden = true },
            onReview = if (s.sans.size >= 2) ({ gameOverHidden = true; onReview() }) else null,
            onOpenSite = { openLink(context, "https://lichess.org/${s.gameId}") }
        )
    }

    if (showChat) {
        LichessChatDialog(s, onSend = viewModel::sendChat, onDismiss = { showChat = false; viewModel.chatRead() })
    }
}

@Composable
private fun StatusLine(text: String, color: Color = ink.copy(alpha = 0.7f)) {
    Text(text, color = color, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
}

/** The same player card as every other game: avatar ring, name, rating, captured pieces, clock. */
@Composable
private fun LichessPlayerRow(
    side: LichessSide,
    color: PieceColor,
    s: LichessGameState,
    material: cc.skysparkle.matewave.engine.MaterialBalance,
    clock: StateFlow<ClockState?>
) {
    val active = s.ongoing && s.board.sideToMove == color
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Surface1)
            .border(1.dp, if (active) ChessGreen.copy(alpha = 0.7f) else PanelBorder, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(CircleShape).background(if (active) ChessGreen else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            PlayerAvatar(name = side.name, size = 36.dp, lookUp = true)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                side.title?.let {
                    Text(it, color = Color(0xFFFFC35A), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                }
                Text(
                    side.name,
                    color = if (active) ink else ink.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            side.rating?.let {
                Text(
                    stringResource(R.string.friends_elo_value, it) + if (side.provisional) "?" else "",
                    color = ink.copy(alpha = 0.55f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
            cc.skysparkle.matewave.ui.components.CapturedPiecesRow(
                captured = if (color == PieceColor.WHITE) material.capturedByWhite else material.capturedByBlack,
                capturedColor = if (color == PieceColor.WHITE) PieceColor.BLACK else PieceColor.WHITE,
                advantage = if (color == PieceColor.WHITE) material.advantage else -material.advantage
            )
        }
        val cs by clock.collectAsState()
        cs?.let { BigClock(if (color == PieceColor.WHITE) it.whiteMillis else it.blackMillis, active && it.running == color) }
    }
}

/** The result, as at the end of every other game, with the way to the review and to Lichess. */
@Composable
private fun GameOverDialog(
    s: LichessGameState,
    onMenu: () -> Unit,
    onDismiss: () -> Unit,
    onReview: (() -> Unit)?,
    onOpenSite: () -> Unit
) {
    val result = when (s.winner) {
        null -> stringResource(R.string.lichess_result_draw)
        if (s.myColor == PieceColor.WHITE) "white" else "black" -> stringResource(R.string.lichess_result_win)
        else -> stringResource(R.string.lichess_result_loss)
    }
    val reason = when (s.status) {
        "mate" -> stringResource(R.string.lichess_end_mate)
        "resign" -> stringResource(R.string.lichess_end_resign)
        "outoftime", "timeout" -> stringResource(R.string.lichess_end_time)
        "stalemate" -> stringResource(R.string.lichess_end_stalemate)
        "aborted", "noStart" -> stringResource(R.string.lichess_end_aborted)
        "draw" -> stringResource(R.string.lichess_end_draw)
        else -> null
    }
    val aborted = s.status == "aborted" || s.status == "noStart"
    AppDialog(
        onDismissRequest = onDismiss,
        title = if (aborted) reason else result,
        actions = {
            DialogAction(stringResource(R.string.back_to_menu_short), onMenu, color = ink.copy(alpha = 0.75f))
            DialogAction(stringResource(R.string.lichess_open_site), onOpenSite)
        }
    ) {
        if (!aborted && reason != null) DialogText(reason)
        if (onReview != null) {
            GlassButton(onClick = onReview, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                ButtonIcon(R.drawable.ic_review)
                Text(stringResource(R.string.review_button), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
private fun LichessChatDialog(s: LichessGameState, onSend: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    AppDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.lichess_chat_title, s.opponent.name),
        actions = {
            DialogAction(stringResource(R.string.chat_close), onDismiss)
        }
    ) {
        if (s.chat.isEmpty()) DialogText(stringResource(R.string.lichess_chat_empty))
        for (line in s.chat.takeLast(50)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (line.mine) Arrangement.End else Arrangement.Start) {
                Text(
                    line.text,
                    color = ink,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (line.mine) ChessGreen.copy(alpha = 0.35f) else Surface2)
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(140) },
                singleLine = true,
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = ink, unfocusedTextColor = ink)
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).background(ChessGreen).clickable {
                    onSend(text)
                    text = ""
                },
                contentAlignment = Alignment.Center
            ) { AppIcon(R.drawable.ic_send, size = 20.dp, tint = cc.skysparkle.matewave.ui.theme.OnAccent) }
        }
    }
}

internal fun openLink(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(
            android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
