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
import cc.skysparkle.matewave.ui.components.ChessBoardView
import cc.skysparkle.matewave.ui.components.DialogText
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassCard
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
    onReview: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(gameId) { viewModel.open(gameId) }
    val s by viewModel.state.collectAsState()
    var confirmResign by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(false) }


    val flipped = s.myColor == PieceColor.BLACK
    val topColor = if (flipped) PieceColor.WHITE else PieceColor.BLACK
    val bottomColor = if (flipped) PieceColor.BLACK else PieceColor.WHITE

    BoardScaffold(
        title = stringResource(R.string.lichess_game_title),
        // Leaving does not end the game: it can be reopened from the Lichess screen.
        onBack = onBack,
        actions = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { showChat = true; viewModel.chatRead() },
                contentAlignment = Alignment.Center
            ) {
                AppIcon(R.drawable.ic_chat, size = 22.dp, tint = ink)
                if (s.unreadChat > 0) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF6B6B))
                    )
                }
            }
        },
        above = {
            LichessPlayerRow(if (topColor == PieceColor.WHITE) s.white else s.black, topColor, s, viewModel.clock)
            if (s.reconnecting) StatusLine(stringResource(R.string.lichess_reconnecting))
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
        LichessPlayerRow(s.me, bottomColor, s, viewModel.clock)
        cc.skysparkle.matewave.ui.components.EBoardBridge(
            board = s.board,
            lastMove = s.lastMove,
            canMove = s.myTurn && !s.loading,
            onMove = viewModel::playBoardMove
        )
        // No opening name or move marks during the game: that would be outside help.
        MovesBar(sans = s.sans, startBoard = s.startBoard, opening = null)

        if (s.drawOfferFromOpponent) {
            OfferCard(stringResource(R.string.lichess_draw_offered, s.opponent.name),
                onAccept = { viewModel.answerDraw(true) }, onDecline = { viewModel.answerDraw(false) })
        }
        if (s.takebackFromOpponent) {
            OfferCard(stringResource(R.string.lichess_takeback_offered, s.opponent.name),
                onAccept = { viewModel.answerTakeback(true) }, onDecline = { viewModel.answerTakeback(false) })
        }
        s.opponentGoneSeconds?.let { secs ->
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    if (secs > 0) stringResource(R.string.lichess_opponent_gone_wait, secs)
                    else stringResource(R.string.lichess_opponent_gone),
                    color = ink, style = MaterialTheme.typography.bodyMedium
                )
                if (secs == 0) {
                    Spacer(Modifier.size(8.dp))
                    GlassButton(onClick = viewModel::claimVictory, modifier = Modifier.fillMaxWidth()) {
                        ButtonIcon(R.drawable.ic_trophy)
                        Text(stringResource(R.string.lichess_claim_victory), style = MaterialTheme.typography.labelLarge)
                    }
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val abort = s.moves.size < 2
                GlassOutlinedButton(onClick = { confirmResign = true }, modifier = Modifier.weight(1f)) {
                    ButtonIcon(if (abort) R.drawable.ic_close else R.drawable.ic_flag)
                    Text(stringResource(if (abort) R.string.lichess_abort else R.string.resign), color = ink, maxLines = 1)
                }
                if (!abort) {
                    GlassOutlinedButton(onClick = viewModel::offerDraw, enabled = !s.drawOfferSent, modifier = Modifier.weight(1f)) {
                        ButtonIcon(R.drawable.ic_draw)
                        Text(stringResource(R.string.lichess_draw), color = ink, maxLines = 1)
                    }
                    GlassOutlinedButton(onClick = viewModel::proposeTakeback, enabled = !s.takebackSent, modifier = Modifier.weight(1f)) {
                        ButtonIcon(R.drawable.ic_undo)
                        Text(stringResource(R.string.lichess_takeback), color = ink, maxLines = 1)
                    }
                }
            }
        } else if (!s.loading) {
            GameResultCard(s)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (s.sans.size >= 2) {
                    GlassButton(onClick = onReview, modifier = Modifier.weight(1f)) {
                        ButtonIcon(R.drawable.ic_review)
                        Text(stringResource(R.string.review_button), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                }
                GlassOutlinedButton(onClick = {
                    openLink(context, "https://lichess.org/${s.gameId}")
                }, modifier = Modifier.weight(1f)) {
                    ButtonIcon(R.drawable.ic_open_in_new)
                    Text(stringResource(R.string.lichess_open_site), color = ink, maxLines = 1)
                }
            }
        }
    }

    s.pendingPromotion?.let {
        PromotionDialog(color = s.myColor, onChoose = viewModel::choosePromotion, onDismiss = viewModel::cancelPromotion)
    }

    if (confirmResign) {
        val abort = s.moves.size < 2
        AppDialog(
            onDismissRequest = { confirmResign = false },
            title = stringResource(if (abort) R.string.lichess_abort_title else R.string.lichess_resign_title),
            actions = {
                GlassOutlinedButton(onClick = { confirmResign = false }) {
                    Text(stringResource(R.string.lichess_keep_playing), color = ink)
                }
                GlassButton(onClick = {
                    confirmResign = false
                    viewModel.resignOrAbort()
                }) {
                    Text(stringResource(if (abort) R.string.lichess_abort else R.string.resign), style = MaterialTheme.typography.labelLarge)
                }
            }
        ) {
            DialogText(stringResource(if (abort) R.string.lichess_abort_text else R.string.lichess_resign_text))
        }
    }

    if (showChat) {
        LichessChatDialog(s, onSend = viewModel::sendChat, onDismiss = { showChat = false; viewModel.chatRead() })
    }
}

@Composable
private fun StatusLine(text: String, color: Color = ink.copy(alpha = 0.7f)) {
    Text(text, color = color, style = MaterialTheme.typography.bodySmall, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun LichessPlayerRow(side: LichessSide, color: PieceColor, s: LichessGameState, clock: StateFlow<ClockState?>) {
    val active = s.ongoing && s.board.sideToMove == color
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Surface1)
            .border(1.dp, if (active) ChessGreen.copy(alpha = 0.7f) else PanelBorder, shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(if (color == PieceColor.WHITE) Color.White else Color(0xFF2B2B30))
                .border(1.dp, ink.copy(alpha = 0.4f), CircleShape)
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                side.title?.let {
                    Text(it, color = Color(0xFFFFC35A), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                }
                Text(side.name, color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            side.rating?.let {
                Text(
                    if (side.provisional) "$it?" else it.toString(),
                    color = ink.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
            // Pieces this side has taken and the material lead, as in every other game.
            val material = remember(s.board) { cc.skysparkle.matewave.engine.Material.balance(s.board) }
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

@Composable
private fun OfferCard(text: String, onAccept: () -> Unit, onDecline: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(text, color = ink, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.size(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(onClick = onAccept, modifier = Modifier.weight(1f)) {
                ButtonIcon(R.drawable.ic_approve)
                Text(stringResource(R.string.lichess_accept), style = MaterialTheme.typography.labelLarge)
            }
            GlassOutlinedButton(onClick = onDecline, modifier = Modifier.weight(1f)) {
                ButtonIcon(R.drawable.ic_close)
                Text(stringResource(R.string.lichess_decline), color = ink)
            }
        }
    }
}

@Composable
private fun GameResultCard(s: LichessGameState) {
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
        "aborted" -> stringResource(R.string.lichess_end_aborted)
        "draw" -> stringResource(R.string.lichess_end_draw)
        else -> s.status
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(if (s.status == "aborted") reason else result, color = ink, style = MaterialTheme.typography.titleLarge)
        if (s.status != "aborted") Text(reason, color = ink.copy(alpha = 0.65f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun LichessChatDialog(s: LichessGameState, onSend: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    AppDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.lichess_chat_title, s.opponent.name),
        actions = {
            GlassOutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.lichess_close), color = ink) }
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
