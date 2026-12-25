package cc.skysparkle.matewave.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.analysis.MoveMark
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.ChessEngine
import cc.skysparkle.matewave.engine.Notation
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.BoardArrow
import cc.skysparkle.matewave.ui.components.BoardScaffold
import cc.skysparkle.matewave.ui.components.ChessBoardView
import cc.skysparkle.matewave.ui.components.GlassCard
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.DisplayFont
import cc.skysparkle.matewave.ui.theme.Lime
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.PanelBorder
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink
import cc.skysparkle.matewave.ui.theme.whiteOutlinedTextFieldColors
import cc.skysparkle.matewave.analysis.GameReview
import cc.skysparkle.matewave.viewmodel.ReviewViewModel
import cc.skysparkle.matewave.viewmodel.CoachViewModel

/**
 * The finished game move by move: Stockfish's mark for every move, the better move where one
 * was missed, how the advantage swung and how accurately each side played.
 */
@Composable
fun ReviewScreen(
    viewModel: ReviewViewModel,
    coachViewModel: CoachViewModel,
    onBack: () -> Unit,
    onCoach: (GameReview) -> Unit = {},
    onTrainMistakes: (GameReview) -> Unit = {},
    onTrainLessons: (GameReview) -> Unit = {}
) {
    val review by viewModel.review.collectAsState()

    val r = review
    val count = r?.moves?.size ?: 0
    // Starts on the last move, as the game ended.
    var ply by rememberSaveable { mutableIntStateOf(-1) }
    LaunchedEffect(count) { if (ply < 0 || ply > count) ply = count }
    val shown = ply.coerceIn(0, count)

    // The coach panel works on the same game: sync it as Stockfish scores positions, keeping the
    // chat and the comments already shown, so comments appear move by move while the review runs.
    LaunchedEffect(r) {
        val current = r ?: return@LaunchedEffect
        coachViewModel.syncReview(current)
    }

    val flipped = r?.flipped ?: false

    BoardScaffold(
        title = stringResource(R.string.review_title),
        onBack = onBack,
        above = {
            if (r != null && !r.done) AnalysisProgress(r.progress)
        },
        board = { boardModifier ->
            if (r != null) {
                val board = r.boards[shown]
                val played = r.moves.getOrNull(shown - 1)
                val mark = r.marks.getOrNull(shown - 1)
                val better = remember(r, shown) { betterMoveArrow(r, shown) }
                ChessBoardView(
                    modifier = boardModifier,
                    board = board,
                    selectedSquare = null,
                    legalTargets = emptyList(),
                    kingInCheckSquare = remember(board) { ChessEngine.checkedKingSquare(board) },
                    flipped = flipped,
                    onSquareClick = {},
                    lastMove = played,
                    interactionEnabled = false,
                    highlightLastMove = true,
                    arrows = listOfNotNull(better),
                    badgeSquare = if (mark != null) played?.to else null,
                    badgeRes = mark?.badgeRes,
                    // The final position shows the result on the kings, like the game did.
                    kingBadges = remember(board, shown) {
                        if (shown == count) cc.skysparkle.matewave.ui.components.resultBadges(board, r.finalStatus, r.timedOutSide, r.resignedSide)
                        else cc.skysparkle.matewave.ui.components.resultBadges(board, cc.skysparkle.matewave.engine.GameStatus.ONGOING)
                    }
                )
            }
        }
    ) {
        if (r == null) return@BoardScaffold
        // The essentials stay together above the fold: the move, the arrows and the coach's
        // comment and chat. Everything else scrolls below them.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MoveVerdict(r, shown)
            StepButtons(shown, count) { ply = it }
            CoachPanel(coachViewModel, shown, ready = r.done)
        }
        AccuracyRow(r, flipped)
        EvalGraph(r, shown) { ply = it }
        ReviewMoveList(r, shown) { ply = it }
        MarkTable(r)
        if (r.done) {
            cc.skysparkle.matewave.ui.components.GlassButton(
                onClick = { onCoach(r) },
                modifier = Modifier.fillMaxWidth()
            ) {
                AppIcon(R.drawable.ic_ai_app, size = 20.dp, tint = OnAccent)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.coach_review_button),
                    color = OnAccent,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                cc.skysparkle.matewave.ui.components.GlassOutlinedButton(
                    onClick = { onTrainMistakes(r) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.arena_train_mistakes), color = ink, style = MaterialTheme.typography.bodySmall)
                }
                cc.skysparkle.matewave.ui.components.GlassOutlinedButton(
                    onClick = { onTrainLessons(r) },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.arena_play_lessons), color = ink, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Where the engine would have gone instead of a move that was not the best, as an arrow. */
private fun betterMoveArrow(r: GameReview, ply: Int): BoardArrow? {
    if (ply == 0) return null
    val mark = r.marks.getOrNull(ply - 1) ?: return null
    if (mark in GOOD_ENOUGH) return null
    val before = r.boards[ply - 1]
    val best = r.bestMoves.getOrNull(ply - 1)?.let { Notation.fromUci(before, it) } ?: return null
    if (best.toUci() == r.moves[ply - 1].toUci()) return null
    return BoardArrow(best.from, best.to, BestArrow)
}

private fun bestSan(r: GameReview, ply: Int): String? {
    if (ply == 0) return null
    val mark = r.marks.getOrNull(ply - 1) ?: return null
    if (mark in GOOD_ENOUGH) return null
    val before = r.boards[ply - 1]
    val best = r.bestMoves.getOrNull(ply - 1)?.let { Notation.fromUci(before, it) } ?: return null
    if (best.toUci() == r.moves[ply - 1].toUci()) return null
    return Notation.toSan(before, best)
}

private val GOOD_ENOUGH = setOf(MoveMark.BRILLIANT, MoveMark.GREAT, MoveMark.BEST, MoveMark.BOOK)

/**
 * The coach's comment for the shown move and a chat about it, right next to the review board.
 * The chat keeps its history across moves, tagging messages asked about other moves. Uses the
 * same Coach state as the Coach screen.
 */
@Composable
private fun CoachPanel(coachViewModel: CoachViewModel, shown: Int, ready: Boolean) {
    val state by coachViewModel.state.collectAsState()
    if (shown <= 0) return
    val ply = shown - 1
    val recent = state.chat
    var draft by remember(ply) { mutableStateOf("") }
    val chatScroll = rememberScrollState()
    // Show the latest exchange first; older messages stay reachable by scrolling up.
    LaunchedEffect(recent.size, state.chatBusy, ply) {
        withFrameNanos { }
        chatScroll.animateScrollTo(chatScroll.maxValue)
    }

    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIcon(R.drawable.ic_ai_app, size = 18.dp, tint = ChessGreen)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.coach_title), color = ink, style = MaterialTheme.typography.titleMedium)
        }
        state.comments[ply]?.let { comment ->
            Spacer(Modifier.height(6.dp))
            Text(comment, color = ink.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
        }
        if (!ready) {
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.coach_analyzing), color = ink.copy(alpha = 0.5f), style = MaterialTheme.typography.bodySmall)
        }
        if (recent.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(chatScroll),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                recent.forEach { message ->
                    val about = message.ply?.takeIf { it != ply }?.let { state.dossier?.moveAt(it)?.label }
                    if (about != null) {
                        Text(
                            stringResource(R.string.coach_chat_about, about),
                            color = ink.copy(alpha = 0.45f),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    Text(
                        if (message.fromUser) "${stringResource(R.string.review_coach_you)}: ${message.text}" else message.text,
                        color = if (message.fromUser) ink.copy(alpha = 0.55f) else ink.copy(alpha = 0.85f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
        if (state.chatBusy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(color = ChessGreen, strokeWidth = 2.dp, modifier = Modifier.size(14.dp))
                Text(stringResource(R.string.coach_chat_thinking), color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                placeholder = {
                    Text(
                        stringResource(R.string.review_coach_ask),
                        color = ink.copy(alpha = 0.35f),
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                colors = whiteOutlinedTextFieldColors()
            )
            IconButton(
                onClick = {
                    if (state.selectedPly != ply) coachViewModel.selectMove(ply)
                    coachViewModel.ask(draft)
                    draft = ""
                },
                enabled = ready && draft.isNotBlank() && !state.chatBusy
            ) {
                AppIcon(
                    R.drawable.ic_send,
                    size = 22.dp,
                    tint = if (ready && draft.isNotBlank()) ChessGreen else ink.copy(alpha = 0.3f),
                    contentDescription = stringResource(R.string.coach_chat_send)
                )
            }
        }
    }
}

/** Both players' accuracy side by side; the player at the bottom of the board on the right. */
@Composable
private fun AccuracyRow(r: GameReview?, flipped: Boolean) {
    val sides = if (flipped) listOf(PieceColor.WHITE, PieceColor.BLACK) else listOf(PieceColor.BLACK, PieceColor.WHITE)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        for (side in sides) {
            val accuracy = if (side == PieceColor.WHITE) r?.whiteAccuracy else r?.blackAccuracy
            val white = side == PieceColor.WHITE
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (white) ink else Surface2)
                    .border(1.dp, PanelBorder, RoundedCornerShape(18.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                val text = if (white) OnAccent else ink
                Text(
                    (if (white) r?.whiteName else r?.blackName)
                        ?: stringResource(if (white) R.string.color_white else R.string.color_black),
                    color = text.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    accuracy?.let { "%.1f".format(it) } ?: "—",
                    color = text,
                    fontFamily = DisplayFont,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.review_accuracy),
                    color = text.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun AnalysisProgress(progress: Float) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            stringResource(R.string.review_analysing, (progress * 100).toInt()),
            color = ink.copy(alpha = 0.75f),
            style = MaterialTheme.typography.bodySmall
        )
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape),
            color = Lime,
            trackColor = Surface2
        )
    }
}

/** The shown move with its mark, and the engine's move where a better one was there. */
@Composable
private fun MoveVerdict(r: GameReview, ply: Int) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        if (ply == 0) {
            Text(stringResource(R.string.review_start), color = ink, style = MaterialTheme.typography.titleMedium)
            return@GlassCard
        }
        val mark = r.marks.getOrNull(ply - 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (mark != null) {
                Image(painterResource(mark.badgeRes), contentDescription = null, modifier = Modifier.size(28.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    moveLabel(r.startBoard, ply - 1, r.sans[ply - 1]),
                    color = ink,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    mark?.let { stringResource(markName(it)) } ?: stringResource(R.string.review_not_scored),
                    color = mark?.let(::markColor) ?: ink.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        val best = remember(r, ply) { bestSan(r, ply) }
        if (best != null) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Image(painterResource(MoveMark.BEST.badgeRes), contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.review_best_was, best), color = ink.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun moveLabel(start: Board, index: Int, san: String): String {
    val blackFirst = start.sideToMove == PieceColor.BLACK
    val number = start.fullmoveNumber + (index + if (blackFirst) 1 else 0) / 2
    val whiteMove = (start.sideToMove == PieceColor.WHITE) == (index % 2 == 0)
    return if (whiteMove) "$number. $san" else "$number… $san"
}

/**
 * White's winning chance over the game: the light area is White's share. Tap or drag to jump
 * to a move; mistakes and blunders are dotted in their colours.
 */
@Composable
private fun EvalGraph(r: GameReview, ply: Int, onSelect: (Int) -> Unit) {
    val count = r.moves.size
    val values = remember(r) {
        var last = 50.0
        r.whiteWin.map { w -> (w ?: last).also { last = it } }
    }
    val lime = Lime
    fun plyAt(x: Float, width: Int): Int =
        if (count == 0 || width == 0) 0 else ((x / width) * count).toInt().coerceIn(0, count)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Surface2)
            .border(1.dp, PanelBorder, RoundedCornerShape(16.dp))
            .pointerInput(count) {
                detectTapGestures { onSelect(plyAt(it.x, size.width)) }
            }
            .pointerInput(count) {
                detectHorizontalDragGestures { change, _ -> onSelect(plyAt(change.position.x, size.width)) }
            }
    ) {
        if (count == 0) return@Canvas
        val step = size.width / count
        fun y(v: Double) = (size.height * (1.0 - v / 100.0)).toFloat()
        val area = Path().apply {
            moveTo(0f, size.height)
            values.forEachIndexed { i, v -> lineTo(i * step, y(v)) }
            lineTo(size.width, size.height)
            close()
        }
        drawPath(area, Color.White.copy(alpha = 0.88f))
        drawLine(Color.Gray.copy(alpha = 0.5f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 1.dp.toPx())
        r.marks.forEachIndexed { i, mark ->
            if (mark == null || mark !in DOTTED) return@forEachIndexed
            drawCircle(markColor(mark), radius = 3.5.dp.toPx(), center = Offset((i + 1) * step, y(values[i + 1])))
        }
        val x = ply * step
        drawLine(lime, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
    }
}

private val DOTTED = setOf(MoveMark.BRILLIANT, MoveMark.GREAT, MoveMark.MISS, MoveMark.INACCURACY, MoveMark.MISTAKE, MoveMark.BLUNDER)

@Composable
private fun StepButtons(ply: Int, count: Int, onSelect: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StepButton(R.drawable.ic_first, ply > 0) { onSelect(0) }
        StepButton(R.drawable.ic_chevron_left, ply > 0) { onSelect(ply - 1) }
        StepButton(R.drawable.ic_chevron_right, ply < count) { onSelect(ply + 1) }
        StepButton(R.drawable.ic_last, ply < count) { onSelect(count) }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.StepButton(icon: Int, enabled: Boolean, onClick: () -> Unit) {
    GlassOutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.weight(1f)) {
        AppIcon(icon, size = 22.dp, tint = ink)
    }
}

/** Every move in one scrolling line, each with its mark; tap one to show it. */
@Composable
private fun ReviewMoveList(r: GameReview, ply: Int, onSelect: (Int) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(ply) { if (ply > 0) listState.animateScrollToItem((ply - 3).coerceAtLeast(0)) }
    LazyRow(state = listState, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        itemsIndexed(r.sans) { i, san ->
            val current = i == ply - 1
            val mark = r.marks.getOrNull(i)?.takeIf { it != MoveMark.BOOK }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (current) ChessGreen.copy(alpha = 0.45f) else Surface2)
                    .clickable { onSelect(i + 1) }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Text(
                    moveLabel(r.startBoard, i, san),
                    color = if (i < r.bookPlies) ink.copy(alpha = 0.6f) else ink,
                    fontWeight = if (current) FontWeight.Bold else FontWeight.Medium,
                    style = MaterialTheme.typography.bodyMedium
                )
                if (mark != null) {
                    Spacer(Modifier.width(4.dp))
                    Image(painterResource(mark.badgeRes), contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/** How many moves of each kind both sides played. */
@Composable
private fun MarkTable(r: GameReview) {
    val counts = remember(r) {
        MoveMark.entries.associateWith { mark ->
            var white = 0
            var black = 0
            r.marks.forEachIndexed { i, m ->
                if (m != mark) return@forEachIndexed
                if (r.boards[i].sideToMove == PieceColor.WHITE) white++ else black++
            }
            white to black
        }
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Spacer(Modifier.weight(1f))
            Text(stringResource(R.string.color_white), color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
            Text(stringResource(R.string.color_black), color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(64.dp))
        }
        for (mark in MoveMark.entries) {
            val (white, black) = counts[mark] ?: (0 to 0)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
            ) {
                Image(painterResource(mark.badgeRes), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(markName(mark)), color = ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                CountCell(white, mark)
                CountCell(black, mark)
            }
        }
    }
}

@Composable
private fun CountCell(n: Int, mark: MoveMark) {
    Box(modifier = Modifier.width(64.dp)) {
        Text(
            n.toString(),
            color = if (n > 0) markColor(mark) else ink.copy(alpha = 0.35f),
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}

private fun markName(mark: MoveMark): Int = when (mark) {
    MoveMark.BRILLIANT -> R.string.review_mark_brilliant
    MoveMark.GREAT -> R.string.review_mark_great
    MoveMark.BEST -> R.string.review_mark_best
    MoveMark.EXCELLENT -> R.string.review_mark_excellent
    MoveMark.GOOD -> R.string.review_mark_good
    MoveMark.BOOK -> R.string.review_mark_book
    MoveMark.INACCURACY -> R.string.review_mark_inaccuracy
    MoveMark.MISTAKE -> R.string.review_mark_mistake
    MoveMark.MISS -> R.string.review_mark_miss
    MoveMark.BLUNDER -> R.string.review_mark_blunder
}

/** The colours of the move badges, for text and graph dots. */
private fun markColor(mark: MoveMark): Color = when (mark) {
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

private val BestArrow = Color(0xCC96BC4B)
