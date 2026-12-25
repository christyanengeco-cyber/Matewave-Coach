package cc.skysparkle.matewave.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.coach.CoachSettings
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.coach.CoachChatMessage
import cc.skysparkle.matewave.coach.CoachDossier
import cc.skysparkle.matewave.coach.CoachMove
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassCard
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.components.localName
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.DisplayFont
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.PanelBorder
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink
import cc.skysparkle.matewave.ui.theme.whiteOutlinedTextFieldColors
import cc.skysparkle.matewave.viewmodel.CoachViewModel

/**
 * The chess coach: paste a PGN (or come from the Review screen), let Stockfish check every move,
 * then read the summary and per-move comments (offline templates, or AI when configured) and ask
 * questions about any move.
 */
@Composable
fun CoachScreen(
    viewModel: CoachViewModel,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onTrainMistakes: (cc.skysparkle.matewave.analysis.GameReview) -> Unit = {},
    onTrainLessons: (cc.skysparkle.matewave.analysis.GameReview) -> Unit = {}
) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var pgn by rememberSaveable { mutableStateOf("") }
    val dossier = state.dossier

    GlassScaffold(
        title = stringResource(R.string.coach_title),
        onBack = onBack,
        actions = {
            IconButton(onClick = onOpenSettings) {
                AppIcon(
                    R.drawable.ic_settings,
                    size = 24.dp,
                    tint = ink,
                    contentDescription = stringResource(R.string.coach_settings_title)
                )
            }
        }
    ) {
        if (dossier == null) {
            ImportPgnCard(
                pgn = pgn,
                onPgnChange = { pgn = it },
                analyzing = state.analyzing,
                progress = state.progress,
                error = state.error,
                onAnalyze = { viewModel.importPgn(pgn) }
            )
            return@GlassScaffold
        }

        CoachHeader(dossier)
        CoachSummaryCard(state.summary)
        if (state.review?.done == false) {
            LinearProgressIndicator(
                progress = { state.progress },
                modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(50)),
                color = ChessGreen,
                trackColor = Surface2
            )
        }
        if (!CoachSettings.isReady(context)) {
            Text(
                stringResource(R.string.coach_ai_off),
                color = ink.copy(alpha = 0.45f),
                style = MaterialTheme.typography.bodySmall
            )
        }
        GlassOutlinedButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
            AppIcon(R.drawable.ic_key, size = 18.dp, tint = ink)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.coach_settings_title), color = ink, style = MaterialTheme.typography.titleSmall)
        }
        GlassOutlinedButton(
            onClick = { state.review?.takeIf { it.done }?.let(onTrainMistakes) },
            enabled = state.review?.done == true,
            modifier = Modifier.fillMaxWidth()
        ) {
            AppIcon(R.drawable.ic_puzzle, size = 18.dp, tint = ink)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.arena_train_mistakes), color = ink, style = MaterialTheme.typography.titleSmall)
        }
        GlassOutlinedButton(
            onClick = { state.review?.takeIf { it.done }?.let(onTrainLessons) },
            enabled = state.review?.done == true,
            modifier = Modifier.fillMaxWidth()
        ) {
            AppIcon(R.drawable.ic_puzzle, size = 18.dp, tint = ink)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.arena_play_lessons), color = ink, style = MaterialTheme.typography.titleSmall)
        }

        Text(
            stringResource(R.string.coach_moves_title),
            color = ink.copy(alpha = 0.6f),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(start = 4.dp, top = 4.dp)
        )
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            if (dossier.moves.isEmpty()) {
                Text(stringResource(R.string.coach_no_moves), color = ink.copy(alpha = 0.6f))
            }
            dossier.moves.forEachIndexed { index, move ->
                if (index > 0) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(ink.copy(alpha = 0.07f)))
                }
                val selected = state.selectedPly == move.ply
                MoveRow(
                    move = move,
                    comment = state.comments[move.ply],
                    selected = selected,
                    onClick = { viewModel.selectMove(if (selected) null else move.ply) }
                )
                if (selected) {
                    MoveChat(
                        move = move,
                        chat = state.chat,
                        dossier = dossier,
                        busy = state.chatBusy,
                        onAsk = { question -> viewModel.ask(question) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ImportPgnCard(
    pgn: String,
    onPgnChange: (String) -> Unit,
    analyzing: Boolean,
    progress: Float,
    error: String?,
    onAnalyze: () -> Unit
) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.getOrNull()
            if (!text.isNullOrBlank()) onPgnChange(text)
        }
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.coach_import_title),
            color = ink,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.coach_import_hint),
            color = ink.copy(alpha = 0.65f),
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = pgn,
            onValueChange = onPgnChange,
            modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp),
            enabled = !analyzing,
            placeholder = {
                Text(
                    stringResource(R.string.coach_import_placeholder),
                    color = ink.copy(alpha = 0.35f),
                    style = MaterialTheme.typography.bodySmall
                )
            },
            textStyle = MaterialTheme.typography.bodySmall,
            colors = whiteOutlinedTextFieldColors()
        )
        Spacer(Modifier.height(10.dp))
        GlassOutlinedButton(
            onClick = {
                picker.launch(arrayOf("application/x-chess-pgn", "application/vnd.chess-pgn", "text/plain", "*/*"))
            },
            enabled = !analyzing,
            modifier = Modifier.fillMaxWidth()
        ) {
            AppIcon(R.drawable.ic_upload, size = 18.dp, tint = ink)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.coach_open_pgn), color = ink, style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(8.dp))
        GlassButton(
            onClick = onAnalyze,
            enabled = !analyzing && pgn.isNotBlank(),
            modifier = Modifier.fillMaxWidth()
        ) {
            AppIcon(R.drawable.ic_review, size = 20.dp, tint = OnAccent)
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(if (analyzing) R.string.coach_analyzing else R.string.coach_analyze),
                color = OnAccent,
                fontWeight = FontWeight.Bold
            )
        }
        if (analyzing) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
                color = ChessGreen,
                trackColor = Surface2
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "${(progress * 100).toInt()}%",
                color = ink.copy(alpha = 0.6f),
                style = MaterialTheme.typography.bodySmall
            )
        }
        error?.let {
            Spacer(Modifier.height(10.dp))
            Text(it, color = Color(0xFFFF6B6B), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun CoachHeader(dossier: CoachDossier) {
    val meta = dossier.meta
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            "${meta.white} vs ${meta.black}",
            color = ink,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        val details = buildList {
            add(meta.result)
            val opening = listOfNotNull(meta.eco, meta.opening).joinToString(" ")
            if (opening.isNotBlank()) add(opening)
            meta.date?.let { add(it) }
        }.joinToString(" · ")
        Text(details, color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.height(12.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AccuracyTile(
                name = meta.white.takeIf { it != "White" } ?: stringResource(R.string.color_white),
                accuracy = dossier.whiteAccuracy,
                highlight = true,
                modifier = Modifier.weight(1f)
            )
            AccuracyTile(
                name = meta.black.takeIf { it != "Black" } ?: stringResource(R.string.color_black),
                accuracy = dossier.blackAccuracy,
                highlight = false,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun AccuracyTile(name: String, accuracy: Double?, highlight: Boolean, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (highlight) ink else Surface2)
            .border(1.dp, PanelBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        val color = if (highlight) OnAccent else ink
        Text(
            name,
            color = color.copy(alpha = 0.65f),
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            accuracy?.let { CoachDossier.pct(it) } ?: "—",
            color = color,
            fontFamily = DisplayFont,
            fontSize = MaterialTheme.typography.headlineSmall.fontSize,
            fontWeight = FontWeight.Bold
        )
        Text(
            stringResource(R.string.review_accuracy),
            color = color.copy(alpha = 0.65f),
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun CoachSummaryCard(summary: String) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppIcon(R.drawable.ic_chat, size = 20.dp, tint = ChessGreen)
            Text(
                stringResource(R.string.coach_summary_title),
                color = ink,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(summary, color = ink.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun MoveRow(move: CoachMove, comment: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) ChessGreen.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        val mark = move.mark
        if (mark != null) {
            Image(
                painter = painterResource(mark.badgeRes),
                contentDescription = null,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Box(Modifier.size(22.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    move.label,
                    color = ink,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.weight(1f))
                Text(
                    mark.localName(),
                    color = if (mark != null) coachMarkColor(mark) else ink.copy(alpha = 0.5f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
            Spacer(Modifier.height(2.dp))
            Text(
                comment ?: "",
                color = ink.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodySmall
            )
        }
        Spacer(Modifier.width(6.dp))
        AppIcon(
            R.drawable.ic_chat,
            size = 16.dp,
            tint = if (selected) ChessGreen else ink.copy(alpha = 0.35f)
        )
    }
}

@Composable
private fun MoveChat(
    move: CoachMove,
    chat: List<CoachChatMessage>,
    dossier: CoachDossier,
    busy: Boolean,
    onAsk: (String) -> Unit
) {
    // Keyed by the move so each move starts with an empty input; the chat history stays.
    var draft by remember(move.ply) { mutableStateOf("") }
    val chatScroll = rememberScrollState()
    // Show the latest exchange first; older messages stay reachable by scrolling up.
    LaunchedEffect(chat.size, busy, move.ply) {
        withFrameNanos { }
        chatScroll.animateScrollTo(chatScroll.maxValue)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 30.dp, bottom = 10.dp, top = 2.dp, end = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (chat.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(chatScroll),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (message in chat) {
                    val about = message.ply?.takeIf { it != move.ply }?.let { dossier.moveAt(it)?.label }
                    if (about != null) {
                        Text(
                            stringResource(R.string.coach_chat_about, about),
                            color = ink.copy(alpha = 0.45f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    val bubbleColor = if (message.fromUser) ChessGreen.copy(alpha = 0.25f) else Surface2
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(bubbleColor)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            message.text,
                            color = ink,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(color = ChessGreen, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Text(
                    stringResource(R.string.coach_chat_thinking),
                    color = ink.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        stringResource(R.string.coach_chat_placeholder),
                        color = ink.copy(alpha = 0.35f),
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                colors = whiteOutlinedTextFieldColors()
            )
            IconButton(
                onClick = {
                    val question = draft.trim()
                    if (question.isNotEmpty()) {
                        draft = ""
                        onAsk(question)
                    }
                },
                enabled = draft.isNotBlank() && !busy
            ) {
                AppIcon(
                    R.drawable.ic_send,
                    size = 22.dp,
                    tint = if (draft.isNotBlank() && !busy) ChessGreen else ink.copy(alpha = 0.3f),
                    contentDescription = stringResource(R.string.coach_chat_send)
                )
            }
        }
    }
}

private fun coachMarkColor(mark: MoveMark): Color = when (mark) {
    MoveMark.BRILLIANT -> Color(0xFF26C2A3)
    MoveMark.GREAT -> Color(0xFF5B8BF7)
    MoveMark.BEST, MoveMark.EXCELLENT -> Color(0xFF96BC4B)
    MoveMark.GOOD -> Color(0xFF97AF8B)
    MoveMark.BOOK -> Color(0xFFA88865)
    MoveMark.INACCURACY -> Color(0xFFF7C631)
    MoveMark.MISTAKE -> Color(0xFFFFA459)
    MoveMark.MISS -> Color(0xFFFF7769)
    MoveMark.BLUNDER -> Color(0xFFFA412D)
}
