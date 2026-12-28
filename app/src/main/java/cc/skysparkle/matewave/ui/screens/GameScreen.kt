package cc.skysparkle.matewave.ui.screens

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape

import androidx.compose.foundation.layout.padding

import cc.skysparkle.matewave.ui.theme.ink

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.ai.OpponentLevel
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.clock.ClockState
import cc.skysparkle.matewave.coach.CoachChatMessage
import cc.skysparkle.matewave.coach.CoachModePrefs
import cc.skysparkle.matewave.coach.CoachModeSettings
import cc.skysparkle.matewave.coach.CoachTemplates
import cc.skysparkle.matewave.coach.VsCoachHistory
import cc.skysparkle.matewave.coach.VsCoachNote
import cc.skysparkle.matewave.ui.components.CoachChatBox
import cc.skysparkle.matewave.ui.components.DialogText
import cc.skysparkle.matewave.ui.components.DialogAction
import cc.skysparkle.matewave.ui.components.AppDialog
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.ButtonIcon
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.network.ConnectionState
import cc.skysparkle.matewave.ui.components.ChatDialog
import cc.skysparkle.matewave.ui.components.ChessBoardView
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.components.PromotionDialog
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.viewmodel.GameMode
import cc.skysparkle.matewave.viewmodel.GameUiState
import cc.skysparkle.matewave.viewmodel.GameViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt

@Composable
fun GameScreen(viewModel: GameViewModel, onExit: () -> Unit, onReview: () -> Unit = {}) {
    val exitGame = {
        viewModel.leaveNetworkGame()
        onExit()
    }
    val state by viewModel.uiState.collectAsState()
    var showChat by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val showOpeningBar = remember { cc.skysparkle.matewave.settings.BoardAppearance(context).showOpening }
    // On one phone the player across the table sees their pieces and clock the right way up.
    val faceToFace = remember { cc.skysparkle.matewave.settings.BoardAppearance(context).faceToFace }
    var showAnalysis by remember { mutableStateOf(cc.skysparkle.matewave.analysis.AnalysisSettings.enabled(context)) }
    val coachMode = state.mode == GameMode.VS_COACH
    var coachPrefs by remember { mutableStateOf(CoachModeSettings.load(context)) }
    val saveCoachPrefs: (CoachModePrefs) -> Unit = { updated ->
        coachPrefs = updated
        CoachModeSettings.save(context, updated)
        viewModel.refreshCoachMode()
    }
    var showCoachSettings by remember { mutableStateOf(false) }
    var showCoachChat by remember { mutableStateOf(false) }
    var showCoachHistory by remember { mutableStateOf(false) }
    val coachChat by viewModel.coachChat.collectAsState()
    val coachChatBusy by viewModel.coachChatBusy.collectAsState()
    // In Vs Coach the mark badges follow the "Move classification" switch; other modes keep the eye toggle.
    val marks = when {
        state.mode == GameMode.PUZZLE -> emptyList()
        coachMode -> if (coachPrefs.moveClass) state.moveMarks else emptyList()
        showAnalysis -> state.moveMarks
        else -> emptyList()
    }
    val lastMark = marks.getOrNull(state.moveSans.size - 1)
    val coachFocus = if (coachMode) {
        VsCoachHistory.lastPlayerPly(state.moveSans.size, state.startBoard.sideToMove, state.myColor)
    } else -1
    val coachPair = if (coachMode) {
        VsCoachHistory.lastPair(
            notes = state.coachNotes,
            plies = state.moveSans.size,
            startSide = state.startBoard.sideToMove,
            playerColor = state.myColor
        ) { n ->
            if (VsCoachHistory.isPlayerPly(n.ply, state.startBoard.sideToMove, state.myColor)) {
                coachPrefs.coachNote
            } else coachPrefs.opponentWarnings
        }
    } else null
    val coachAskSan = if (state.moveSans.isEmpty()) null else
        state.moveSans.getOrNull(if (coachFocus >= 0) coachFocus else state.moveSans.lastIndex)
    val coachAskQuestion = when {
        coachAskSan == null -> ""
        coachFocus >= 0 -> stringResource(R.string.vscoach_ask_my_move, coachAskSan)
        else -> stringResource(R.string.vscoach_ask_coach_move, coachAskSan)
    }

    // Leaving an ongoing network game counts as a loss, so ask first; a game against the AI is saved.
    var confirmLeave by remember { mutableStateOf(false) }
    var confirmResign by remember { mutableStateOf(false) }
    val requestExit: () -> Unit = {
        val ongoing = state.status == GameStatus.ONGOING && state.gameStarted
        if (ongoing && state.mode == GameMode.VS_PLAYER_NETWORK) {
            confirmLeave = true
        } else {
            exitGame()
        }
    }
    androidx.activity.compose.BackHandler(onBack = requestExit)

    // Kept across a visit to the review screen, so coming back shows the board, not the dialog again.
    var gameOverHidden by androidx.compose.runtime.saveable.rememberSaveable(state.status, state.opponentLeft) { mutableStateOf(false) }
    // A finished game with a few moves can be gone through with Stockfish.
    val canReview = state.mode != GameMode.PUZZLE && state.moveSans.size >= 2

    // Opening shown in the top bar: "A40 · Englund Gambit" with a THEORY / out-of-book badge.
    val start = state.startBoard
    val sans = state.moveSans
    val showOpening = showOpeningBar && state.mode != GameMode.PUZZLE
    val fromStart = remember(start) { cc.skysparkle.matewave.engine.Notation.isStandardStart(start) }
    val opening = remember(sans, fromStart) {
        if (fromStart) cc.skysparkle.matewave.openings.OpeningBook.openingName(sans) else null
    }
    val bookPlies = remember(sans, fromStart) {
        if (fromStart) cc.skysparkle.matewave.openings.OpeningBook.bookDepth(sans) else 0
    }
    val inBook = sans.isNotEmpty() && bookPlies >= sans.size
    val bookStatus = when {
        !fromStart || sans.isEmpty() -> null
        inBook -> stringResource(R.string.opening_in_theory)
        bookPlies < cc.skysparkle.matewave.openings.OpeningBook.MAX_TREE_PLY ->
            stringResource(R.string.opening_out_of_book, bookPlies / 2 + 1)
        else -> null
    }

    val material = remember(state.board) { cc.skysparkle.matewave.engine.Material.balance(state.board) }
    val bottomColor = state.myColor
    val topColor = if (bottomColor == PieceColor.WHITE) PieceColor.BLACK else PieceColor.WHITE
    val kingInCheckSquare = remember(state.board) { ChessEngine.checkedKingSquare(state.board) }
    val kingBadges = remember(state.board, state.status, state.timedOutSide, state.resignedSide) {
        cc.skysparkle.matewave.ui.components.resultBadges(state.board, state.status, state.timedOutSide, state.resignedSide)
    }

    // Portrait: opponent, board, you and the controls one under another.
    // Landscape: the board on the left, players and controls on the right.
    cc.skysparkle.matewave.ui.components.BoardScaffold(
        title = "",
        onBack = requestExit,
        actions = {
            if (state.mode == GameMode.VS_PLAYER_NETWORK && state.spectatorCount > 0) {
                cc.skysparkle.matewave.ui.components.SpectatorBadge(state.spectatorCount)
            }
            // Vs Coach: take back / replay my move with the coach's reply, and its display settings.
            if (coachMode && coachPrefs.undoRedo) {
                IconButton(onClick = { viewModel.undoMove() }, enabled = state.canUndo) {
                    AppIcon(
                        R.drawable.ic_undo,
                        size = 22.dp,
                        tint = if (state.canUndo) ink else ink.copy(alpha = 0.25f),
                        contentDescription = stringResource(R.string.vscoach_undo)
                    )
                }
                IconButton(onClick = { viewModel.redoMove() }, enabled = state.canRedo) {
                    AppIcon(
                        R.drawable.ic_undo,
                        size = 22.dp,
                        tint = if (state.canRedo) ink else ink.copy(alpha = 0.25f),
                        modifier = Modifier.rotate(180f),
                        contentDescription = stringResource(R.string.vscoach_redo)
                    )
                }
            }
            if (coachMode) {
                IconButton(onClick = { showCoachSettings = true }) {
                    AppIcon(
                        R.drawable.ic_settings,
                        size = 22.dp,
                        tint = ink,
                        contentDescription = stringResource(R.string.vscoach_gear)
                    )
                }
            }
            // Quick switch for the marks (? ! !! and the board badge): they only appear after a move.
            if (state.mode != GameMode.PUZZLE && !coachMode) {
                IconButton(
                    onClick = {
                        showAnalysis = !showAnalysis
                        cc.skysparkle.matewave.analysis.AnalysisSettings.setEnabled(context, showAnalysis)
                    }
                ) {
                    AppIcon(
                        R.drawable.ic_visibility,
                        size = 24.dp,
                        tint = if (showAnalysis) ChessGreen else ink.copy(alpha = 0.45f),
                        contentDescription = stringResource(R.string.game_marks_toggle)
                    )
                }
            }
        },
        titleContent = if (showOpening && opening != null) {
            { OpeningTitle("${opening.eco} · ${opening.name}", bookStatus, inBook) }
        } else null,
        above = {
            if (state.mode == GameMode.VS_PLAYER_NETWORK) ConnectionBanner(state)
            TrustBanners(state)
            val acrossTable = faceToFace && state.mode == GameMode.LOCAL
            Box(Modifier.fillMaxWidth().rotate(if (acrossTable) 180f else 0f)) {
                PlayerRow(state, topColor, isMe = false, material = material, clock = viewModel.clockState)
            }
        },
        board = { boardModifier ->
            val boardContent: @Composable (Modifier) -> Unit = { mod ->
                ChessBoardView(
                    modifier = mod,
                    board = state.board,
                    selectedSquare = state.selectedSquare,
                    legalTargets = state.legalTargetsFromSelected,
                    kingInCheckSquare = kingInCheckSquare,
                    flipped = state.myColor == PieceColor.BLACK,
                    onSquareClick = viewModel::onSquareClicked,
                    lastMove = state.lastMove,
                    badgeSquare = if (lastMark != null) state.lastMove?.to else null,
                    badgeRes = lastMark?.badgeRes,
                    premove = state.premove,
                    dragSide = if (state.mode == GameMode.VS_AI || state.mode == GameMode.VS_COACH ||
                        state.mode == GameMode.VS_PLAYER_NETWORK) state.myColor else null,
                    upsideDownSide = if (faceToFace && state.mode == GameMode.LOCAL) topColor else null,
                    kingBadges = kingBadges,
                    interactionEnabled = state.status == GameStatus.ONGOING && state.pendingPromotion == null &&
                        (state.mode != GameMode.VS_PLAYER_NETWORK ||
                            (state.connectionState == ConnectionState.CONNECTED &&
                                state.handshake == cc.skysparkle.matewave.viewmodel.HandshakeState.PLAYING))
                )
            }
            // Vs Coach: the Stockfish evaluation bar sits beside the board.
            if (coachMode && coachPrefs.evalBar) {
                Box(modifier = boardModifier, contentAlignment = Alignment.Center) {
                    boardContent(Modifier.fillMaxWidth().padding(start = EVAL_BAR_INSET))
                    EvalBar(
                        whiteWin = state.whiteWin,
                        flipped = state.myColor == PieceColor.BLACK,
                        modifier = Modifier.matchParentSize()
                    )
                }
            } else {
                boardContent(boardModifier)
            }
        }
    ) {
        PlayerRow(state, bottomColor, isMe = true, material = material, clock = viewModel.clockState)

        // Vs Coach: my last move's mark, the on-demand AI button and the coach's line.
        if (coachMode) {
            if (coachPrefs.moveClass || state.moveSans.isNotEmpty()) {
                CoachLastMoveCard(
                    state = state,
                    lastMine = coachFocus,
                    showMark = coachPrefs.moveClass,
                    canAsk = state.moveSans.isNotEmpty(),
                    onAsk = {
                        if (coachAskQuestion.isNotEmpty()) {
                            viewModel.resetCoachChat()
                            viewModel.askCoach(coachAskQuestion)
                        }
                        showCoachChat = true
                    }
                )
            }
            // Never a dialog, so the game and the clock go on. Tapping the card opens the full history.
            if (coachPrefs.coachNote || coachPrefs.opponentWarnings) {
                state.coachNote?.let {
                    CoachNoteCard(
                        note = it,
                        pair = coachPair,
                        onSelect = viewModel::selectCoachNote,
                        onDismiss = viewModel::dismissCoachNote,
                        onOpenHistory = { showCoachHistory = true }
                    )
                }
            }
        }

        // The move ribbon: only moves here, the opening name lives in the top bar.
        if (showOpening && (!coachMode || coachPrefs.moveList)) {
            cc.skysparkle.matewave.ui.components.MovesBar(
                sans = sans,
                startBoard = start,
                opening = null,
                bookPlies = bookPlies,
                marks = marks
            )
        }

        androidx.compose.animation.AnimatedVisibility(
            visible = state.opponentNotice == cc.skysparkle.matewave.viewmodel.OpponentNotice.DRAW_DECLINED,
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically()
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppIcon(R.drawable.ic_draw, size = 18.dp, tint = Color(0xFFFFB86B))
                Text(stringResource(R.string.draw_declined_notice), color = ink, style = MaterialTheme.typography.bodyMedium)
            }
        }
        androidx.compose.runtime.LaunchedEffect(state.opponentNotice) {
            if (state.opponentNotice == cc.skysparkle.matewave.viewmodel.OpponentNotice.DRAW_DECLINED) {
                kotlinx.coroutines.delay(NOTICE_VISIBLE_MS)
                viewModel.dismissOpponentNotice()
            }
        }

        if (state.mode == GameMode.LOCAL && state.status == GameStatus.ONGOING) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassOutlinedButton(onClick = { viewModel.agreeLocalDraw() }, modifier = Modifier.weight(1f)) {
                    ButtonIcon(R.drawable.ic_draw)
                    Text(stringResource(R.string.local_draw), color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                GlassOutlinedButton(onClick = { confirmResign = true }, modifier = Modifier.weight(1f)) {
                    ButtonIcon(R.drawable.ic_flag)
                    Text(stringResource(R.string.resign), color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
        }

        if (state.mode == GameMode.VS_PLAYER_NETWORK && state.status == GameStatus.ONGOING) {
            // Both actions neutral: resigning must not look like the main action.
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassOutlinedButton(
                    onClick = { viewModel.offerDraw() },
                    modifier = Modifier.weight(1f),
                    enabled = !state.drawOfferSentByMe
                ) {
                    ButtonIcon(R.drawable.ic_draw)
                    Text(
                        if (state.drawOfferSentByMe) stringResource(R.string.draw_offer_waiting) else stringResource(R.string.offer_draw),
                        color = ink,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                GlassOutlinedButton(onClick = { confirmResign = true }, modifier = Modifier.weight(1f)) {
                    ButtonIcon(R.drawable.ic_flag)
                    Text(stringResource(R.string.resign), color = ink, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
            }
            ChatButton(
                unreadCount = state.unreadChatCount,
                onClick = { viewModel.markChatRead(); showChat = true }
            )
        }

        cc.skysparkle.matewave.ui.components.EBoardBridge(
            board = state.board,
            lastMove = state.lastMove,
            canMove = state.status == GameStatus.ONGOING && state.pendingPromotion == null &&
                (state.mode == GameMode.LOCAL || state.board.sideToMove == state.myColor),
            onMove = viewModel::playBoardMove
        )

        // The result dialog was closed to look at the board: one tap brings it back.
        if (state.status != GameStatus.ONGOING && gameOverHidden) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canReview) {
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

    if (confirmLeave) {
        AppDialog(
            onDismissRequest = { confirmLeave = false },
            title = stringResource(R.string.game_leave_title),
            actions = {
                DialogAction(stringResource(R.string.account_cancel), { confirmLeave = false }, color = ink.copy(alpha = 0.75f))
                DialogAction(stringResource(R.string.game_leave_confirm), { confirmLeave = false; exitGame() })
            }
        ) {
            DialogText(stringResource(R.string.game_leave_network))
        }
    }

    if (confirmResign) {
        AppDialog(
            onDismissRequest = { confirmResign = false },
            title = stringResource(R.string.game_resign_title),
            actions = {
                DialogAction(stringResource(R.string.account_cancel), { confirmResign = false }, color = ink.copy(alpha = 0.75f))
                DialogAction(stringResource(R.string.resign), { confirmResign = false; viewModel.resign() })
            }
        ) {
            DialogText(
                if (state.mode == GameMode.LOCAL) {
                    stringResource(
                        R.string.local_resign_text,
                        stringResource(if (state.board.sideToMove == PieceColor.WHITE) R.string.color_white else R.string.color_black)
                    )
                } else {
                    stringResource(R.string.game_resign_text)
                }
            )
        }
    }

    state.pendingPromotion?.let {
        PromotionDialog(
            color = state.board.sideToMove,
            onChoose = viewModel::choosePromotion,
            onDismiss = viewModel::cancelPromotion
        )
    }

    if (state.drawOfferFromOpponent) {
        IncomingDrawOfferDialog(
            onAccept = { viewModel.respondToDrawOffer(true) },
            onDecline = { viewModel.respondToDrawOffer(false) }
        )
    }

    if (showChat) {
        ChatDialog(
            messages = state.chatMessages,
            onSendText = viewModel::sendChatMessage,
            onSendImage = viewModel::sendChatImage,
            onDismiss = { showChat = false }
        )
    }

    if (state.status != GameStatus.ONGOING && !gameOverHidden) {
        GameOverDialog(
            state.status, state,
            onRematch = {
                if (state.mode == GameMode.LOCAL) viewModel.rematchLocal() else viewModel.rematchVsAi()
            },
            onExit = exitGame,
            onDismiss = { gameOverHidden = true },
            onOfferRematch = { viewModel.offerRematch() },
            onReview = if (canReview) ({ gameOverHidden = true; onReview() }) else null
        )
    }

    if (state.rematchOfferFromOpponent) {
        RematchOfferDialog(
            onAccept = { viewModel.acceptRematch() },
            onDecline = { viewModel.declineRematch() }
        )
    }

    if (showCoachSettings) {
        AppDialog(
            onDismissRequest = { showCoachSettings = false },
            title = stringResource(R.string.vscoach_gear),
            actions = {
                DialogAction(stringResource(R.string.chat_close), { showCoachSettings = false })
            }
        ) {
            CoachModeOptions(coachPrefs, saveCoachPrefs)
        }
    }

    if (showCoachChat) {
        CoachAskDialog(
            chat = coachChat,
            busy = coachChatBusy,
            onAsk = viewModel::askCoach,
            onDismiss = {
                showCoachChat = false
                viewModel.resetCoachChat()
            }
        )
    }

    if (showCoachHistory) {
        CoachHistoryDialog(
            notes = state.coachNotes,
            sans = state.moveSans,
            marks = state.moveMarks,
            startSide = state.startBoard.sideToMove,
            myColor = state.myColor,
            onDismiss = { showCoachHistory = false }
        )
    }
}

/** Everything the coach said in this game, move by move, with the mark of each move. */
@Composable
private fun CoachHistoryDialog(
    notes: List<VsCoachNote?>,
    sans: List<String>,
    marks: List<MoveMark?>,
    startSide: PieceColor,
    myColor: PieceColor,
    onDismiss: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.vscoach_history_title),
        actions = { DialogAction(stringResource(R.string.chat_close), onDismiss) }
    ) {
        val entries = notes.mapIndexedNotNull { i, n -> n?.let { i to it } }
        if (entries.isEmpty()) {
            Text(
                stringResource(R.string.vscoach_history_empty),
                color = ink.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            val res = androidx.compose.ui.platform.LocalContext.current.resources
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                entries.forEach { (ply, note) ->
                    val mine = VsCoachHistory.isPlayerPly(ply, startSide, myColor)
                    val san = sans.getOrNull(ply).orEmpty()
                    val mark = note.mark ?: marks.getOrNull(ply)
                    val tone = if (note.alert) Color(0xFFFFC107) else ChessGreen
                    val moveNo = "${ply / 2 + 1}${if (ply % 2 == 0) "." else "…"}"
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "$moveNo $san · " + stringResource(
                                    if (mine) R.string.vscoach_history_you else R.string.vscoach_history_coach
                                ),
                                color = ink,
                                style = MaterialTheme.typography.labelMedium
                            )
                            if (mark != null) {
                                AppIcon(mark.badgeRes, size = 16.dp, contentDescription = null)
                                Text(
                                    CoachTemplates.markName(mark, res),
                                    color = ink.copy(alpha = 0.65f),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        Text(note.text, color = tone, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

/** On-demand AI chat about the current "Vs Coach" game. */
@Composable
private fun CoachAskDialog(
    chat: List<CoachChatMessage>,
    busy: Boolean,
    onAsk: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.vscoach_ask_title),
        actions = { DialogAction(stringResource(R.string.chat_close), onDismiss) }
    ) {
        CoachChatBox(
            chat = chat,
            busy = busy,
            placeholder = stringResource(R.string.vscoach_ask_placeholder),
            onAsk = onAsk
        )
    }
}

/** Vertical bar with each side's winning chance: white fills from White's side of the board. */
@Composable
private fun EvalBar(whiteWin: Double?, flipped: Boolean, modifier: Modifier = Modifier) {
    val fraction = ((whiteWin ?: 50.0) / 100.0).coerceIn(0.0, 1.0).toFloat()
    Box(modifier = modifier, contentAlignment = Alignment.CenterStart) {
        Column(
            modifier = Modifier
                .width(EVAL_BAR_INSET)
                .fillMaxHeight()
                .padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "${(fraction * 100).roundToInt()}%",
                color = ink.copy(alpha = 0.7f),
                fontSize = 9.sp,
                maxLines = 1,
                softWrap = false
            )
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .width(10.dp)
                    .weight(1f)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF2A2D34))
                    .border(1.dp, cc.skysparkle.matewave.ui.theme.PanelBorder, RoundedCornerShape(5.dp))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(fraction.coerceAtLeast(0.02f))
                        .align(if (flipped) Alignment.TopCenter else Alignment.BottomCenter)
                        .background(Color(0xFFF4F6F8))
                )
            }
        }
    }
}

/** My last move in "Vs Coach": mark and label from Stockfish, its best move, and the AI ask button. */
@Composable
private fun CoachLastMoveCard(
    state: GameUiState,
    lastMine: Int,
    showMark: Boolean,
    canAsk: Boolean,
    onAsk: () -> Unit
) {
    if (lastMine < 0 && !canAsk) return
    val shape = RoundedCornerShape(16.dp)
    val res = androidx.compose.ui.platform.LocalContext.current.resources
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cc.skysparkle.matewave.ui.theme.Surface1)
            .border(1.dp, cc.skysparkle.matewave.ui.theme.PanelBorder, shape)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (lastMine >= 0) {
            val san = state.moveSans[lastMine]
            val mark = state.moveMarks.getOrNull(lastMine)
            val best = state.moveBestSans.getOrNull(lastMine)
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (showMark && mark != null) {
                        AppIcon(mark.badgeRes, size = 20.dp, contentDescription = null)
                    }
                    val text = when {
                        !showMark -> stringResource(R.string.vscoach_last_move, san)
                        mark != null -> stringResource(R.string.vscoach_last_move, san) + " · " +
                            CoachTemplates.markName(mark, res)
                        else -> stringResource(R.string.vscoach_last_move, san) + " · " +
                            stringResource(R.string.vscoach_analyzing)
                    }
                    Text(text, color = ink, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                }
                val showBest = showMark && mark != null && best != null && best != san &&
                    mark != MoveMark.BEST && mark != MoveMark.GREAT && mark != MoveMark.BRILLIANT &&
                    mark != MoveMark.BOOK
                if (showBest) {
                    Text(
                        stringResource(R.string.vscoach_best_move, best!!),
                        color = ink.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        if (canAsk) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(ChessGreen.copy(alpha = 0.16f))
                    .clickable(onClick = onAsk)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AppIcon(
                    R.drawable.ic_ai_app,
                    size = 16.dp,
                    tint = ChessGreen,
                    contentDescription = stringResource(R.string.vscoach_ask)
                )
                Text(
                    stringResource(R.string.vscoach_ask),
                    color = ink,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun RematchOfferDialog(onAccept: () -> Unit, onDecline: () -> Unit) {
    AppDialog(
        onDismissRequest = onDecline,
        title = stringResource(R.string.rematch_offer_title),
        actions = {
            DialogAction(stringResource(R.string.rematch_decline), onDecline, color = ink.copy(alpha = 0.75f))
            DialogAction(stringResource(R.string.rematch_accept), onAccept)
        }
    ) {
        DialogText(stringResource(R.string.rematch_offer_text))
    }
}

@Composable
internal fun ChatButton(unreadCount: Int, onClick: () -> Unit) {
    Box {
        GlassOutlinedButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
            ButtonIcon(R.drawable.ic_chat)
            Text(stringResource(R.string.chat_button), color = ink)
        }
        if (unreadCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(ChessGreen),
                contentAlignment = Alignment.Center
            ) {
                Text(unreadCount.toString(), color = OnAccent, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun IncomingDrawOfferDialog(onAccept: () -> Unit, onDecline: () -> Unit) {
    AppDialog(
        onDismissRequest = onDecline,
        title = stringResource(R.string.draw_offer_received_title),
        actions = {
            DialogAction(stringResource(R.string.decline), onDecline, color = ink.copy(alpha = 0.75f))
            DialogAction(stringResource(R.string.accept), onAccept)
        }
    ) {
        DialogText(stringResource(R.string.draw_offer_received_text))
    }
}

@Composable
private fun GameOverDialog(
    status: GameStatus,
    state: GameUiState,
    onRematch: () -> Unit,
    onExit: () -> Unit,
    onDismiss: () -> Unit,
    onOfferRematch: () -> Unit = {},
    onReview: (() -> Unit)? = null
) {
    val colorWhite = stringResource(R.string.color_white)
    val colorBlack = stringResource(R.string.color_black)
    val message = when (status) {
        GameStatus.CHECKMATE -> {
            val winner = if (state.board.sideToMove == PieceColor.WHITE) colorBlack else colorWhite
            stringResource(R.string.checkmate_winner, winner)
        }
        GameStatus.STALEMATE -> stringResource(R.string.stalemate)
        GameStatus.DRAW_50_MOVES -> stringResource(R.string.draw_50_moves)
        GameStatus.DRAW_REPETITION -> stringResource(R.string.draw_repetition)
        GameStatus.DRAW_MATERIAL -> stringResource(R.string.draw_material)
        GameStatus.TIMEOUT -> {
            val winner = if (state.timedOutSide == PieceColor.WHITE) colorBlack else colorWhite
            stringResource(R.string.timeout_winner, winner)
        }
        GameStatus.TIMEOUT_DRAW -> stringResource(R.string.timeout_draw)
        GameStatus.RESIGNATION -> {
            val winner = if (state.resignedSide == PieceColor.WHITE) colorBlack else colorWhite
            stringResource(R.string.resignation_winner, winner)
        }
        GameStatus.DRAW_AGREEMENT -> stringResource(R.string.draw_agreement)
        GameStatus.ONGOING -> return
    }

    val waitingForRematch = state.mode == GameMode.VS_PLAYER_NETWORK && !state.opponentLeft && state.rematchOfferedByMe

    val shownMessage = if (state.opponentLeftMidGame) stringResource(R.string.opponent_left_win) else message
    AppDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.game_over_title),
        actions = {
            DialogAction(stringResource(R.string.back_to_menu_short), onExit, color = ink.copy(alpha = 0.75f))
            if (state.mode == GameMode.VS_AI || state.mode == GameMode.VS_COACH || state.mode == GameMode.LOCAL) {
                DialogAction(stringResource(R.string.play_again), onRematch)
            } else if (state.mode == GameMode.VS_PLAYER_NETWORK && !state.opponentLeft && !waitingForRematch) {
                DialogAction(stringResource(R.string.rematch_offer), onOfferRematch)
            }
        }
    ) {
        DialogText(shownMessage)
        if (onReview != null) {
            GlassButton(onClick = onReview, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
                ButtonIcon(R.drawable.ic_review)
                Text(stringResource(R.string.review_button), style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
        if (waitingForRematch) {
            DialogText(stringResource(R.string.rematch_waiting))
        }

        if (state.opponentNotice == cc.skysparkle.matewave.viewmodel.OpponentNotice.REMATCH_DECLINED) {
            Text(
                stringResource(R.string.rematch_declined_notice),
                color = Color(0xFFFFB86B),
                style = MaterialTheme.typography.bodyMedium
            )
        }

        if (state.opponentLeft && !state.opponentLeftMidGame) {
            Text(
                stringResource(R.string.opponent_left_after_game),
                color = Color(0xFFFFB86B),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

private const val NO_LIMIT_THRESHOLD_SECONDS = 365L * 24 * 3600

private const val NOTICE_VISIBLE_MS = 4_000L

private val EVAL_BAR_INSET = 26.dp

@Composable
private fun SideCaptured(material: cc.skysparkle.matewave.engine.MaterialBalance, side: PieceColor) {
    cc.skysparkle.matewave.ui.components.CapturedPiecesRow(
        captured = if (side == PieceColor.WHITE) material.capturedByWhite else material.capturedByBlack,
        capturedColor = if (side == PieceColor.WHITE) PieceColor.BLACK else PieceColor.WHITE,
        advantage = if (side == PieceColor.WHITE) material.advantage else -material.advantage
    )
}

/** Opening name in the top bar with a small status badge underneath. */
@Composable
private fun OpeningTitle(name: String, status: String?, inBook: Boolean) {
    Column(modifier = Modifier.padding(start = 4.dp)) {
        Text(
            name,
            color = ink,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
        if (status != null) {
            val tint = if (inBook) ChessGreen else Color(0xFFFFB86B)
            Text(
                status.uppercase(),
                color = tint,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(tint.copy(alpha = 0.15f))
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            )
        }
    }
}

/**
 * A player strip: activity dot, name and rating, captured pieces, and a large clock. The side to
 * move gets a bright clock on a soft plate; the other side is dimmed. No cards around it.
 */
@Composable
private fun PlayerRow(
    state: GameUiState,
    side: PieceColor,
    isMe: Boolean,
    material: cc.skysparkle.matewave.engine.MaterialBalance,
    clock: StateFlow<ClockState?>
) {
    val active = state.status == GameStatus.ONGOING && state.board.sideToMove == side
    // Re-read after the game: the rating changes when it ends.
    val profile = remember(state.status) { cc.skysparkle.matewave.data.ProfileStore.get() }
    val (name, elo, avatar) = when {
        // Two people on one phone: the sides are simply White and Black.
        state.mode == GameMode.LOCAL -> Triple(
            stringResource(if (side == PieceColor.WHITE) R.string.color_white else R.string.color_black),
            null,
            null
        )
        // Ratings shown are Lichess ones; without Lichess only the name.
        isMe -> Triple(profile.name, profile.elo.takeIf { profile.rated }, profile.avatarBase64)
        state.mode == GameMode.VS_AI || state.mode == GameMode.VS_COACH -> when {
            state.mode == GameMode.VS_AI && state.humanBot -> Triple(
                stringResource(R.string.game_maia_name, state.maiaElo ?: OpponentLevel.MAIA_MIN_ELO),
                state.maiaElo,
                null
            )
            state.mode == GameMode.VS_AI && state.maiaElo != null -> Triple(
                stringResource(R.string.game_ai_name, state.maiaElo.toString()),
                state.maiaElo,
                null
            )
            else -> Triple(
                stringResource(R.string.game_ai_name, stringResource(difficultyName(state.aiDifficulty))),
                cc.skysparkle.matewave.data.ProfileStore.aiNominalElo(state.aiDifficulty),
                null
            )
        }
        else -> Triple(
            state.opponentProfile?.name ?: stringResource(R.string.game_opponent),
            state.opponentProfile?.takeIf { it.rated }?.elo,
            state.opponentProfile?.avatarBase64
        )
    }
    // A card per player; the side to move gets a neon outline and ring.
    val cardShape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(cc.skysparkle.matewave.ui.theme.Surface1)
            .border(1.dp, if (active) ChessGreen.copy(alpha = 0.7f) else cc.skysparkle.matewave.ui.theme.PanelBorder, cardShape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (active) ChessGreen else Color.Transparent),
            contentAlignment = Alignment.Center
        ) {
            AvatarCircle(base64 = avatar, size = 36.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    name,
                    color = if (active) ink else ink.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                )
                if (!isMe && state.mode == GameMode.VS_PLAYER_NETWORK &&
                    state.handshake == cc.skysparkle.matewave.viewmodel.HandshakeState.PLAYING &&
                    !state.opponentUntrusted && !state.opponentUnverified
                ) {
                    AppIcon(R.drawable.ic_encrypted, size = 14.dp, tint = ChessGreen)
                }
            }
            if (elo != null) {
                Text(stringResource(R.string.friends_elo_value, elo), color = ink.copy(alpha = 0.55f), style = MaterialTheme.typography.labelSmall)
            }
            SideCaptured(material, side)
        }
        PlayerClock(clock, side, active)
    }
}

/**
 * The coach's line about the latest move pair; when both notes exist a small switch picks mine
 * or the coach's, and tapping the card opens the full history.
 */
@Composable
private fun CoachNoteCard(
    note: VsCoachNote,
    pair: VsCoachHistory.CoachPair?,
    onSelect: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onOpenHistory: () -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val tone = if (note.alert) Color(0xFFFFC107) else ChessGreen
    val both = pair?.mine != null && pair.opponent != null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(cc.skysparkle.matewave.ui.theme.Surface1)
            .border(1.dp, tone.copy(alpha = 0.5f), shape)
            .clickable(onClick = onOpenHistory)
            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(
            if (note.opponent || note.alert) R.drawable.ic_hint else R.drawable.ic_ai_app,
            size = 18.dp,
            tint = tone
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (both && pair != null) {
                val showingMine = note == pair.mine
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    NoteTab(
                        label = stringResource(R.string.vscoach_note_tab_mine),
                        selected = showingMine,
                        onClick = { onSelect(true) }
                    )
                    NoteTab(
                        label = stringResource(R.string.vscoach_note_tab_coach),
                        selected = !showingMine,
                        onClick = { onSelect(false) }
                    )
                }
                Spacer(Modifier.size(3.dp))
            }
            Text(
                note.text,
                color = ink,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onDismiss)
                .padding(8.dp),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(
                R.drawable.ic_close,
                size = 14.dp,
                tint = ink.copy(alpha = 0.5f),
                contentDescription = stringResource(R.string.vscoach_note_dismiss)
            )
        }
    }
}

@Composable
private fun NoteTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        color = if (selected) ink else ink.copy(alpha = 0.55f),
        style = MaterialTheme.typography.labelSmall,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) ChessGreen.copy(alpha = 0.28f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    )
}

/** Collects the clock here, so its ticks recompose only the clock. */
@Composable
private fun PlayerClock(clock: StateFlow<ClockState?>, side: PieceColor, active: Boolean) {
    val clockState by clock.collectAsState()
    clockState?.let { cs ->
        BigClock(if (side == PieceColor.WHITE) cs.whiteMillis else cs.blackMillis, active)
    }
}

@Composable
internal fun BigClock(millis: Long, active: Boolean) {
    val totalSeconds = millis / 1000
    val low = active && totalSeconds < 20
    val color = when {
        low -> Color(0xFFFF6B6B)
        active -> ink
        else -> ink.copy(alpha = 0.45f)
    }
    // The running clock is a lime pill, like the main action; a low clock turns red.
    val fill = when {
        low -> Color(0xFFFF6B6B)
        active -> cc.skysparkle.matewave.ui.theme.Lime
        else -> ink.copy(alpha = 0.06f)
    }
    val textColor = if (active) cc.skysparkle.matewave.ui.theme.OnAccent else color
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(fill)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        if (totalSeconds >= NO_LIMIT_THRESHOLD_SECONDS) {
            AppIcon(R.drawable.ic_infinity, size = 26.dp, tint = textColor)
        } else {
            Text(
                "%d:%02d".format(totalSeconds / 60, totalSeconds % 60),
                color = textColor,
                style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum")
            )
        }
    }
}

@Composable
private fun ConnectionBanner(state: GameUiState) {
    when (state.connectionState) {
        ConnectionState.CONNECTING -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator(color = ink, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
            Text(stringResource(R.string.connecting_to_opponent), color = ink, style = MaterialTheme.typography.bodyMedium)
        }
        ConnectionState.FAILED -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AppIcon(R.drawable.ic_error, size = 18.dp, tint = Color(0xFFFF6B6B))
            Text(stringResource(R.string.connection_failed), color = Color(0xFFFF6B6B), style = MaterialTheme.typography.bodyMedium)
        }
        ConnectionState.DISCONNECTED -> if (state.gameStarted) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppIcon(R.drawable.ic_signal_disconnected, size = 18.dp, tint = Color(0xFFFF6B6B))
                Text(stringResource(R.string.connection_lost), color = Color(0xFFFF6B6B), style = MaterialTheme.typography.bodyMedium)
            }
        }
        ConnectionState.CONNECTED -> Unit
    }
}

@Composable
private fun TrustBanners(state: GameUiState) {
    val (icon, text, color) = when {
        state.opponentUntrusted -> Triple(R.drawable.ic_no_encryption, stringResource(R.string.trust_impersonation), Color(0xFFFF6B6B))
        state.opponentUnverified -> Triple(R.drawable.ic_no_encryption, stringResource(R.string.trust_unverified), Color(0xFFFFC46B))
        else -> Triple(0, null, Color.Unspecified)
    }
    if (text != null) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AppIcon(icon, size = 16.dp, tint = color)
            Text(text, color = color, style = MaterialTheme.typography.bodySmall)
        }
    }
    state.newPeerFingerprint?.let { fingerprint ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AppIcon(R.drawable.ic_key, size = 16.dp, tint = Color(0xFFFFC46B))
            Text(stringResource(R.string.trust_first_meeting, fingerprint), color = Color(0xFFFFC46B), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Name of an AI level, shared by the setup, game and home screens. */
internal fun difficultyName(d: cc.skysparkle.matewave.ai.AiDifficulty): Int = when (d) {
    cc.skysparkle.matewave.ai.AiDifficulty.EASY -> R.string.difficulty_easy
    cc.skysparkle.matewave.ai.AiDifficulty.MEDIUM -> R.string.difficulty_medium
    cc.skysparkle.matewave.ai.AiDifficulty.HARD -> R.string.difficulty_hard
    cc.skysparkle.matewave.ai.AiDifficulty.EXPERT -> R.string.difficulty_expert
}
