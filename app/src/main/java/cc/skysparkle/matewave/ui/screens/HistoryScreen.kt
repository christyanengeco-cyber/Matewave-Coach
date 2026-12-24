package cc.skysparkle.matewave.ui.screens

import cc.skysparkle.matewave.ui.components.AppIcon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.analysis.ReviewSource
import cc.skysparkle.matewave.data.GameHistory
import cc.skysparkle.matewave.data.GameSource
import cc.skysparkle.matewave.data.HistoryEntry
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.GameStatus
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.lichess.LichessAccount
import cc.skysparkle.matewave.lichess.LichessAuth
import cc.skysparkle.matewave.lichess.LichessClient
import cc.skysparkle.matewave.ui.components.AppDialog
import cc.skysparkle.matewave.ui.components.ButtonIcon
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.Lime
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.PanelBorder
import cc.skysparkle.matewave.ui.theme.Surface1
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private enum class HistoryFilter(val titleRes: Int, val source: GameSource?) {
    ALL(R.string.history_filter_all, null),
    LICHESS(R.string.history_filter_lichess, GameSource.LICHESS),
    AI(R.string.history_filter_ai, GameSource.AI),
    NEARBY(R.string.history_filter_nearby, GameSource.NEARBY),
    LOCAL(R.string.history_filter_local, GameSource.LOCAL)
}

/** "My games": every finished game, from this phone and from Lichess, each one open to review. */
@Composable
fun HistoryScreen(onBack: () -> Unit, onReview: (ReviewSource) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { GameHistory.load(context) }
    val entries by GameHistory.entries.collectAsState()
    val syncing by LichessAccount.syncing.collectAsState()
    var filter by remember { mutableStateOf(HistoryFilter.ALL) }
    var menuFor by remember { mutableStateOf<HistoryEntry?>(null) }
    var shown by remember { mutableIntStateOf(60) }

    GlassScaffold(title = stringResource(R.string.history_title), onBack = onBack) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (f in HistoryFilter.entries) {
                if (f != HistoryFilter.ALL && entries.none { it.source == f.source }) continue
                val on = f == filter
                Text(
                    stringResource(f.titleRes),
                    color = if (on) OnAccent else ink,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Lime else Surface2)
                        .clickable { filter = f }.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
        if (LichessAuth.signedIn(context)) {
            GlassOutlinedButton(onClick = { LichessAccount.refresh(context) }, enabled = !syncing, modifier = Modifier.fillMaxWidth()) {
                ButtonIcon(R.drawable.ic_sync)
                Text(stringResource(if (syncing) R.string.history_syncing else R.string.history_sync), color = ink)
            }
        }
        val list = entries.filter { filter.source == null || it.source == filter.source }
        if (list.isEmpty()) {
            Text(stringResource(R.string.history_empty), color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyMedium)
        }
        for (e in list.take(shown)) {
            HistoryRow(e, onClick = { onReview(reviewSourceOf(e)) }, onLongClick = { menuFor = e })
        }
        if (list.size > shown) {
            GlassOutlinedButton(onClick = { shown += 60 }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.history_more), color = ink)
            }
        }
    }

    menuFor?.let { e ->
        var working by remember(e.id) { mutableStateOf(false) }
        AppDialog(
            onDismissRequest = { menuFor = null },
            title = "${e.whiteName} – ${e.blackName}",
            actions = {
                GlassOutlinedButton(onClick = { menuFor = null }) { Text(stringResource(R.string.lichess_close), color = ink) }
            }
        ) {
            GlassButton(onClick = { menuFor = null; onReview(reviewSourceOf(e)) }, modifier = Modifier.fillMaxWidth()) {
                ButtonIcon(R.drawable.ic_review)
                Text(stringResource(R.string.review_button), style = MaterialTheme.typography.labelLarge)
            }
            GlassOutlinedButton(onClick = {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType("application/x-chess-pgn")
                    .putExtra(android.content.Intent.EXTRA_TEXT, GameHistory.pgn(e))
                runCatching { context.startActivity(android.content.Intent.createChooser(send, null)) }
            }, modifier = Modifier.fillMaxWidth()) {
                ButtonIcon(R.drawable.ic_share)
                Text(stringResource(R.string.history_share_pgn), color = ink)
            }
            // Following the opponent on Lichess puts them in the friends list.
            val opponent = when (e.myColor) {
                "white" -> e.blackName
                "black" -> e.whiteName
                else -> null
            }
            if (e.source == GameSource.LICHESS && opponent != null && LichessAuth.signedIn(context)) {
                val friends by LichessAccount.friends.collectAsState()
                val following = friends.any { it.user.username.equals(opponent, ignoreCase = true) }
                GlassOutlinedButton(onClick = {
                    working = true
                    scope.launch {
                        runCatching {
                            if (following) LichessAccount.unfollow(context, opponent) else LichessAccount.follow(context, opponent)
                        }
                        working = false
                    }
                }, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                    ButtonIcon(if (following) R.drawable.ic_person_remove else R.drawable.ic_person_add)
                    Text(
                        stringResource(if (following) R.string.lichess_unfollow_name else R.string.lichess_follow_name, opponent),
                        color = ink,
                        maxLines = 1
                    )
                }
            }
            val url = e.lichessUrl
            if (url != null) {
                GlassOutlinedButton(onClick = { openLink(context, url) }, modifier = Modifier.fillMaxWidth()) {
                    ButtonIcon(R.drawable.ic_open_in_new)
                    Text(stringResource(R.string.lichess_open_site), color = ink)
                }
            } else if (LichessAuth.signedIn(context)) {
                // A game played here goes up as an imported game: unrated, there to analyse and share.
                GlassOutlinedButton(onClick = {
                    working = true
                    scope.launch {
                        val link = runCatching { LichessClient.importGame(context, GameHistory.pgn(e)) }.getOrNull()
                        working = false
                        if (link != null) {
                            GameHistory.update(context, e.id) { it.copy(lichessUrl = link) }
                            menuFor = null
                            openLink(context, link)
                        }
                    }
                }, enabled = !working, modifier = Modifier.fillMaxWidth()) {
                    ButtonIcon(R.drawable.ic_upload)
                    Text(stringResource(R.string.history_upload), color = ink)
                }
            }
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun HistoryRow(e: HistoryEntry, onClick: () -> Unit, onLongClick: () -> Unit) {
    val score = e.myScore
    val badge = when {
        e.result == "1/2-1/2" -> R.drawable.result_draw
        score == 1.0 -> R.drawable.result_win
        score == 0.0 -> when (e.ending) {
            "mate" -> R.drawable.result_mate
            "outoftime", "timeout" -> R.drawable.result_timeout
            else -> R.drawable.result_resign
        }
        else -> if (e.result == "1-0" || e.result == "0-1") R.drawable.result_win else R.drawable.result_draw
    }
    val sourceLabel = when (e.source) {
        GameSource.LICHESS -> "Lichess"
        GameSource.AI -> stringResource(R.string.history_filter_ai)
        GameSource.NEARBY -> stringResource(R.string.history_filter_nearby)
        GameSource.LOCAL -> stringResource(R.string.history_filter_local)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Surface1)
            .border(1.dp, PanelBorder, RoundedCornerShape(18.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(painterResource(badge), contentDescription = null, modifier = Modifier.size(30.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            val white = e.whiteName + (e.whiteRating?.let { " ($it)" } ?: "")
            val black = e.blackName + (e.blackRating?.let { " ($it)" } ?: "")
            Text("$white – $black", color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    sourceLabel,
                    e.speed,
                    e.opening,
                    DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.playedAt))
                ).joinToString(" · "),
                color = ink.copy(alpha = 0.6f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(e.result.replace("1/2", "½"), color = ink, style = MaterialTheme.typography.titleSmall)
            e.ratingDiff?.let {
                Text(
                    (if (it > 0) "+" else "") + it,
                    color = if (it >= 0) ChessGreen else Color(0xFFFF6B6B),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        // The menu (share, follow the opponent, open on Lichess) without a long press.
        Box(
            modifier = Modifier.padding(start = 4.dp).size(36.dp).clip(CircleShape).clickable(onClick = onLongClick),
            contentAlignment = Alignment.Center
        ) { AppIcon(R.drawable.ic_more_vert, size = 20.dp, tint = ink.copy(alpha = 0.7f)) }
    }
}

/** A game from the history for the review screen. */
fun reviewSourceOf(e: HistoryEntry): ReviewSource {
    val start = e.initialFen?.let { runCatching { Board.fromFen(it) }.getOrNull() } ?: Board.startPosition()
    val loser = when (e.result) {
        "1-0" -> PieceColor.BLACK
        "0-1" -> PieceColor.WHITE
        else -> null
    }
    val status = when (e.ending) {
        "mate" -> GameStatus.CHECKMATE
        "resign" -> GameStatus.RESIGNATION
        "outoftime", "timeout" -> if (loser != null) GameStatus.TIMEOUT else GameStatus.TIMEOUT_DRAW
        "stalemate" -> GameStatus.STALEMATE
        "repetition" -> GameStatus.DRAW_REPETITION
        "fifty" -> GameStatus.DRAW_50_MOVES
        "material" -> GameStatus.DRAW_MATERIAL
        else -> if (loser != null) GameStatus.RESIGNATION else GameStatus.DRAW_AGREEMENT
    }
    return ReviewSource(
        startBoard = start,
        sans = e.sans,
        finalStatus = status,
        timedOutSide = if (status == GameStatus.TIMEOUT) loser else null,
        resignedSide = if (status == GameStatus.RESIGNATION) loser else null,
        whiteName = e.whiteName,
        blackName = e.blackName,
        flipped = e.myColor == "black",
        playerColor = when (e.myColor) {
            "white" -> cc.skysparkle.matewave.engine.PieceColor.WHITE
            "black" -> cc.skysparkle.matewave.engine.PieceColor.BLACK
            else -> null
        },
        key = "history:" + e.id
    )
}
