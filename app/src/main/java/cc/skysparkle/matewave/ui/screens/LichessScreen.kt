package cc.skysparkle.matewave.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.lichess.ChallengeSetup
import cc.skysparkle.matewave.lichess.LichessAccount
import cc.skysparkle.matewave.lichess.LichessAuth
import cc.skysparkle.matewave.lichess.LichessChallenge
import cc.skysparkle.matewave.lichess.LichessClient
import cc.skysparkle.matewave.lichess.LichessFriend
import cc.skysparkle.matewave.lichess.LichessPuzzleSync
import cc.skysparkle.matewave.lichess.LichessTraining
import cc.skysparkle.matewave.lichess.LichessUser
import cc.skysparkle.matewave.lichess.RatingSeries
import cc.skysparkle.matewave.puzzles.Puzzle
import cc.skysparkle.matewave.ui.components.AppDialog
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.ButtonIcon
import cc.skysparkle.matewave.ui.components.DialogText
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassCard
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.components.SetupSectionLabel
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.Lime
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.PanelBorder
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A clock choice for a challenge or a seek. */
private data class ClockOption(val label: String, val minutes: Int, val increment: Int, val days: Int? = null)

/** The Board API allows blitz only in direct challenges; seeks start at rapid. */
private val CHALLENGE_CLOCKS = listOf(
    ClockOption("3+0", 3, 0), ClockOption("3+2", 3, 2), ClockOption("5+0", 5, 0), ClockOption("5+3", 5, 3),
    ClockOption("10+0", 10, 0), ClockOption("10+5", 10, 5), ClockOption("15+10", 15, 10), ClockOption("30+0", 30, 0),
    ClockOption("1d", 0, 0, 1), ClockOption("3d", 0, 0, 3)
)
private val SEEK_CLOCKS = listOf(
    ClockOption("10+0", 10, 0), ClockOption("10+5", 10, 5), ClockOption("15+10", 15, 10),
    ClockOption("30+0", 30, 0), ClockOption("30+20", 30, 20), ClockOption("1d", 0, 0, 1), ClockOption("3d", 0, 0, 3)
)

/**
 * Everything Lichess in one place: sign in, ratings and their history, challenges, games going
 * on, playing a friend or a random opponent, followed players, and puzzles.
 */
@Composable
fun LichessScreen(
    onBack: () -> Unit,
    onOpenGame: (String) -> Unit,
    onStartPuzzle: (Puzzle) -> Unit,
    onOpenHistory: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val username by LichessAccount.username.collectAsState()

    LaunchedEffect(username) { if (username != null) LichessAccount.refresh(context) }

    GlassScaffold(title = "Lichess", onBack = onBack) {
        if (username == null) {
            SignInCard { LichessAuth.startSignIn(context) }
            return@GlassScaffold
        }
        val user by LichessAccount.user.collectAsState()
        val syncing by LichessAccount.syncing.collectAsState()
        val challenges by LichessAccount.challenges.collectAsState()
        val ongoing by LichessAccount.ongoing.collectAsState()
        val friends by LichessAccount.friends.collectAsState()
        val history by LichessAccount.ratingHistory.collectAsState()
        val daily by LichessAccount.dailyPuzzle.collectAsState()
        val dashboard by LichessAccount.puzzleDashboard.collectAsState()

        var challengeTarget by remember { mutableStateOf<String?>(null) }
        var showSeek by remember { mutableStateOf(false) }
        var seekJob by remember { mutableStateOf<Job?>(null) }
        var seekLabel by remember { mutableStateOf("") }
        var waitingForPlayer by remember { mutableStateOf(false) }
        var confirmSignOut by remember { mutableStateOf(false) }
        var notice by remember { mutableStateOf<String?>(null) }
        DisposableEffect(Unit) { onDispose { seekJob?.cancel() } }
        LaunchedEffect(Unit) {
            LichessAccount.declined.collect { name ->
                notice = context.getString(R.string.lichess_challenge_declined, name)
            }
        }

        ProfileCard(username ?: "", user, syncing) { LichessAccount.refresh(context) }

        notice?.let {
            LaunchedEffect(it) {
                kotlinx.coroutines.delay(3000)
                notice = null
            }
            Text(it, color = Lime, style = MaterialTheme.typography.bodyMedium)
        }

        // Challenges and games waiting for the player come first.
        val incoming = challenges.filter { it.incoming }
        val outgoing = challenges.filter { !it.incoming }
        if (incoming.isNotEmpty() || outgoing.isNotEmpty()) {
            SetupSectionLabel(stringResource(R.string.lichess_challenges))
            for (c in incoming) ChallengeRow(c,
                onAccept = {
                    LichessAccount.expectGame()
                    scope.launch {
                        val ok = runCatching { LichessClient.acceptChallenge(context, c.id) }.isSuccess
                        // The challenge's id becomes the game's id.
                        if (ok) {
                            onOpenGame(c.id)
                        } else {
                            notice = context.getString(R.string.lichess_action_failed)
                        }
                    }
                },
                onDecline = { scope.launch { runCatching { LichessClient.declineChallenge(context, c.id) } } }
            )
            for (c in outgoing) ChallengeRow(c, onAccept = null,
                onDecline = { scope.launch { runCatching { LichessClient.cancelChallenge(context, c.id) } } })
        }
        val playable = ongoing.filter { it.boardCompatible }
        if (playable.isNotEmpty()) {
            SetupSectionLabel(stringResource(R.string.lichess_ongoing))
            for (g in playable) {
                ListRow(
                    title = g.opponent + (g.opponentRating?.let { " ($it)" } ?: ""),
                    subtitle = stringResource(if (g.isMyTurn) R.string.lichess_your_turn else R.string.lichess_their_turn),
                    highlight = g.isMyTurn,
                    icon = R.drawable.ic_play
                ) { onOpenGame(g.gameId) }
            }
        }

        SetupSectionLabel(stringResource(R.string.lichess_play))
        if (seekJob?.isActive == true) {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = ink, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(if (waitingForPlayer) R.string.lichess_waiting_for else R.string.lichess_seeking, seekLabel),
                        color = ink, modifier = Modifier.weight(1f)
                    )
                    // Closing the stream withdraws the seek or the challenge.
                    GlassOutlinedButton(onClick = { seekJob?.cancel(); seekJob = null; waitingForPlayer = false }) {
                        Text(stringResource(R.string.lichess_cancel), color = ink)
                    }
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlassButton(onClick = { showSeek = true }, modifier = Modifier.weight(1f)) {
                    ButtonIcon(R.drawable.ic_search)
                    Text(stringResource(R.string.lichess_find_opponent), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                }
                GlassOutlinedButton(onClick = { challengeTarget = "" }, modifier = Modifier.weight(1f)) {
                    ButtonIcon(R.drawable.ic_versus)
                    Text(stringResource(R.string.lichess_challenge_friend), color = ink, maxLines = 1)
                }
            }
        }

        SetupSectionLabel(stringResource(R.string.lichess_friends))
        FriendsBlock(friends, onChallenge = { challengeTarget = it }, onWatch = { id -> openLink(context, "https://lichess.org/$id") })

        SetupSectionLabel(stringResource(R.string.lichess_puzzles))
        daily?.let { p ->
            ListRow(
                title = stringResource(R.string.lichess_daily_puzzle),
                subtitle = stringResource(R.string.lichess_puzzle_rating, p.rating),
                highlight = true,
                icon = R.drawable.ic_today
            ) { onStartPuzzle(LichessPuzzleSync.toPuzzle(p)) }
        }
        val weak = dashboard?.weakest(3).orEmpty()
        if (weak.isNotEmpty()) {
            Text(stringResource(R.string.lichess_weak_themes), color = ink.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall)
            for (t in weak) {
                ListRow(
                    title = t.name,
                    subtitle = stringResource(R.string.lichess_theme_stats, t.played, (t.winRate * 100).toInt()),
                    icon = R.drawable.ic_puzzle
                ) {
                    scope.launch {
                        val first = runCatching { LichessTraining.start(context, t.key) }.getOrNull()
                        if (first != null) {
                    onStartPuzzle(first)
                } else {
                    notice = context.getString(R.string.lichess_action_failed)
                }
                    }
                }
            }
        }
        ListRow(title = stringResource(R.string.lichess_puzzle_mix), subtitle = stringResource(R.string.lichess_puzzle_mix_hint), icon = R.drawable.ic_puzzle) {
            scope.launch {
                val first = runCatching { LichessTraining.start(context, "mix") }.getOrNull()
                if (first != null) {
                    onStartPuzzle(first)
                } else {
                    notice = context.getString(R.string.lichess_action_failed)
                }
            }
        }
        val pending = remember(syncing) { LichessPuzzleSync.pending(context) }
        if (pending > 0) {
            Text(stringResource(R.string.lichess_puzzles_pending, pending), color = ink.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall)
        }

        if (history.any { it.points.size >= 2 }) {
            SetupSectionLabel(stringResource(R.string.lichess_rating_history))
            RatingHistoryCard(history)
        }

        ListRow(title = stringResource(R.string.history_title), subtitle = stringResource(R.string.history_subtitle), icon = R.drawable.ic_history, onClick = onOpenHistory)

        GlassOutlinedButton(onClick = { confirmSignOut = true }, modifier = Modifier.fillMaxWidth()) {
            ButtonIcon(R.drawable.ic_logout)
            Text(stringResource(R.string.lichess_sign_out), color = ink)
        }

        challengeTarget?.let { initial ->
            ChallengeDialog(
                initialName = initial,
                onDismiss = { challengeTarget = null },
                onSend = { name, setup ->
                    challengeTarget = null
                    LichessAccount.expectGame()
                    if (setup.days != null) {
                        scope.launch {
                            val ok = runCatching { LichessClient.challenge(context, name, setup) }.isSuccess
                            notice = context.getString(if (ok) R.string.lichess_challenge_sent else R.string.lichess_action_failed)
                        }
                    } else {
                        // A real-time challenge lives as long as this stream is open.
                        seekLabel = name
                        waitingForPlayer = true
                        seekJob = scope.launch {
                            val ok = runCatching { LichessClient.challengeStream(context, name, setup).collect { } }.isSuccess
                            // Cancelled by the player: no error to show.
                            if (!ok && isActive) notice = context.getString(R.string.lichess_action_failed)
                            if (isActive) {
                                seekJob = null
                                waitingForPlayer = false
                            }
                        }
                    }
                }
            )
        }
        if (showSeek) {
            SeekDialog(onDismiss = { showSeek = false }) { option, rated ->
                showSeek = false
                seekLabel = option.label
                waitingForPlayer = false
                LichessAccount.expectGame()
                seekJob = scope.launch {
                    val ok = runCatching {
                        LichessClient.seek(context, option.minutes, option.increment, rated, option.days).collect { }
                    }.isSuccess
                    if (isActive) {
                        // A correspondence seek stays open on the server; it is listed there until joined.
                        if (!ok) notice = context.getString(R.string.lichess_action_failed)
                        else if (option.days != null) notice = context.getString(R.string.lichess_seek_posted)
                        seekJob = null
                    }
                }
            }
        }
        if (confirmSignOut) {
            AppDialog(
                onDismissRequest = { confirmSignOut = false },
                title = stringResource(R.string.lichess_sign_out),
                actions = {
                    GlassOutlinedButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.lichess_cancel), color = ink) }
                    GlassButton(onClick = {
                        confirmSignOut = false
                        scope.launch { LichessAccount.signOut(context) }
                    }) { Text(stringResource(R.string.lichess_sign_out), style = MaterialTheme.typography.labelLarge) }
                }
            ) { DialogText(stringResource(R.string.lichess_sign_out_text)) }
        }
    }
}

@Composable
private fun SignInCard(onSignIn: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.lichess_intro_title), color = ink, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.lichess_intro_text), color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        for (line in listOf(R.string.lichess_intro_play, R.string.lichess_intro_sync, R.string.lichess_intro_puzzles, R.string.lichess_intro_friends)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                AppIcon(R.drawable.ic_approve, size = 18.dp, tint = ChessGreen)
                Spacer(Modifier.width(10.dp))
                Text(stringResource(line), color = ink, style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(16.dp))
        GlassButton(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) {
            ButtonIcon(R.drawable.ic_login)
            Text(stringResource(R.string.lichess_sign_in), style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.lichess_sign_in_privacy), color = ink.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ProfileCard(username: String, user: LichessUser?, syncing: Boolean, onRefresh: () -> Unit) {
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    user?.title?.let { Text(it, color = Color(0xFFFFC35A), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge) }
                    Text(user?.username ?: username, color = ink, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (user != null) {
                    Text(
                        stringResource(R.string.lichess_games_count, user.gamesAll, user.wins, user.draws, user.losses),
                        color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(Surface2).clickable(enabled = !syncing, onClick = onRefresh),
                contentAlignment = Alignment.Center
            ) {
                if (syncing) CircularProgressIndicator(color = ink, strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                else AppIcon(R.drawable.ic_sync, size = 20.dp, tint = ink)
            }
        }
        if (user != null) {
            Spacer(Modifier.height(12.dp))
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (key in LichessUser.SHOWN_PERFS) {
                    val perf = user.rating(key) ?: continue
                    if (perf.games == 0 && key != "puzzle") continue
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Surface2)
                            .border(1.dp, PanelBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(perfName(key), color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(if (perf.provisional) "${perf.rating}?" else "${perf.rating}", color = ink, style = MaterialTheme.typography.titleMedium)
                            if (perf.progress != 0) {
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    (if (perf.progress > 0) "+" else "") + perf.progress,
                                    color = if (perf.progress > 0) ChessGreen else Color(0xFFFF6B6B),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun perfName(key: String): String = when (key) {
    "bullet" -> stringResource(R.string.time_cat_bullet)
    "blitz" -> stringResource(R.string.time_cat_blitz)
    "rapid" -> stringResource(R.string.time_cat_rapid)
    "classical" -> stringResource(R.string.time_cat_classical)
    "correspondence" -> stringResource(R.string.lichess_perf_correspondence)
    "puzzle" -> stringResource(R.string.puzzles_title)
    else -> key
}

@Composable
private fun ChallengeRow(c: LichessChallenge, onAccept: (() -> Unit)?, onDecline: () -> Unit) {
    val clock = when {
        c.days != null -> stringResource(R.string.lichess_days, c.days)
        c.limitSeconds != null -> "${c.limitSeconds / 60}+${c.incrementSeconds ?: 0}"
        else -> "∞"
    }
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Text(
            if (c.incoming) c.challenger + (c.challengerRating?.let { " ($it)" } ?: "") else stringResource(R.string.lichess_waiting_for, c.destUser ?: "?"),
            color = ink, style = MaterialTheme.typography.titleMedium
        )
        Text(
            listOf(clock, stringResource(if (c.rated) R.string.lichess_rated else R.string.lichess_casual)).joinToString(" · ") +
                if (!c.playable) " · " + stringResource(R.string.lichess_not_playable) else "",
            color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onAccept != null && c.playable) {
                GlassButton(onClick = onAccept, modifier = Modifier.weight(1f)) {
                    ButtonIcon(R.drawable.ic_approve)
                    Text(stringResource(R.string.lichess_accept), style = MaterialTheme.typography.labelLarge)
                }
            }
            GlassOutlinedButton(onClick = onDecline, modifier = Modifier.weight(1f)) {
                ButtonIcon(R.drawable.ic_close)
                Text(stringResource(if (c.incoming) R.string.lichess_decline else R.string.lichess_cancel), color = ink)
            }
        }
    }
}

@Composable
private fun ListRow(title: String, subtitle: String?, icon: Int, highlight: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cc.skysparkle.matewave.ui.theme.Surface1)
            .border(1.dp, if (highlight) ChessGreen.copy(alpha = 0.6f) else PanelBorder, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(ChessGreen.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            AppIcon(icon, size = 18.dp, tint = ChessGreen)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            subtitle?.let { Text(it, color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall, maxLines = 2) }
        }
        AppIcon(R.drawable.ic_chevron_right, size = 20.dp, tint = ink.copy(alpha = 0.5f))
    }
}

@Composable
private fun FriendsBlock(friends: List<LichessFriend>, onChallenge: (String) -> Unit, onWatch: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var addName by remember { mutableStateOf("") }
    if (friends.isEmpty()) {
        Text(stringResource(R.string.lichess_no_friends), color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
    }
    for (f in friends.take(50)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(cc.skysparkle.matewave.ui.theme.Surface1)
                .border(1.dp, PanelBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (f.online) ChessGreen else ink.copy(alpha = 0.2f)))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(f.user.username, color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val best = listOf("blitz", "rapid", "classical", "bullet").firstNotNullOfOrNull { f.user.rating(it) }
                Text(
                    listOfNotNull(
                        best?.let { "${perfName(it.key)} ${it.rating}" },
                        if (f.playing) stringResource(R.string.lichess_playing_now) else if (f.online) stringResource(R.string.lichess_online) else null
                    ).joinToString(" · "),
                    color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall
                )
            }
            if (f.playing && f.playingId != null) {
                SmallIconButton(R.drawable.ic_visibility) { onWatch(f.playingId) }
            }
            SmallIconButton(R.drawable.ic_versus) { onChallenge(f.user.username) }
            SmallIconButton(R.drawable.ic_person_remove) {
                scope.launch {
                    runCatching { LichessClient.unfollow(context, f.user.username) }
                    runCatching { LichessAccount.refreshFriends(context) }
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = addName,
            onValueChange = { addName = it.filter { c -> c.isLetterOrDigit() || c == '_' || c == '-' }.take(30) },
            singleLine = true,
            placeholder = { Text(stringResource(R.string.lichess_follow_hint), color = ink.copy(alpha = 0.4f)) },
            modifier = Modifier.weight(1f),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = ink, unfocusedTextColor = ink)
        )
        Spacer(Modifier.width(8.dp))
        SmallIconButton(R.drawable.ic_person_add) {
            val name = addName.trim()
            if (name.isNotEmpty()) scope.launch {
                runCatching { LichessClient.follow(context, name) }
                addName = ""
                runCatching { LichessAccount.refreshFriends(context) }
            }
        }
    }
}

@Composable
private fun SmallIconButton(icon: Int, onClick: () -> Unit) {
    Box(
        modifier = Modifier.padding(start = 6.dp).size(38.dp).clip(CircleShape).background(Surface2).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { AppIcon(icon, size = 18.dp, tint = ink) }
}

@Composable
private fun ClockChips(options: List<ClockOption>, selected: ClockOption, onSelect: (ClockOption) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                for (o in row) {
                    val on = o == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (on) Lime else Surface2)
                            .clickable { onSelect(o) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            if (o.days != null) stringResource(R.string.lichess_days, o.days) else o.label,
                            color = if (on) OnAccent else ink,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun RatedSwitch(rated: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.lichess_rated), color = ink, modifier = Modifier.weight(1f))
        Switch(checked = rated, onCheckedChange = onChange)
    }
}

@Composable
private fun ChallengeDialog(initialName: String, onDismiss: () -> Unit, onSend: (String, ChallengeSetup) -> Unit) {
    var name by remember { mutableStateOf(initialName) }
    var clock by remember { mutableStateOf(CHALLENGE_CLOCKS[5]) }
    var rated by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf("random") }
    AppDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.lichess_challenge_friend),
        actions = {
            GlassOutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.lichess_cancel), color = ink) }
            GlassButton(onClick = {
                if (name.isNotBlank()) onSend(
                    name.trim(),
                    ChallengeSetup(clock.minutes * 60, clock.increment, clock.days, rated, color)
                )
            }, enabled = name.isNotBlank()) {
                ButtonIcon(R.drawable.ic_send)
                Text(stringResource(R.string.lichess_send_challenge), style = MaterialTheme.typography.labelLarge)
            }
        }
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.filter { c -> c.isLetterOrDigit() || c == '_' || c == '-' }.take(30) },
            singleLine = true,
            label = { Text(stringResource(R.string.lichess_username)) },
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(focusedTextColor = ink, unfocusedTextColor = ink)
        )
        ClockChips(CHALLENGE_CLOCKS, clock) { clock = it }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            for ((key, label) in listOf("white" to R.string.color_white, "random" to R.string.lichess_color_random, "black" to R.string.color_black)) {
                val on = color == key
                Box(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (on) Lime else Surface2)
                        .clickable { color = key }.padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) { Text(stringResource(label), color = if (on) OnAccent else ink, style = MaterialTheme.typography.labelLarge) }
            }
        }
        RatedSwitch(rated) { rated = it }
    }
}

@Composable
private fun SeekDialog(onDismiss: () -> Unit, onSeek: (ClockOption, Boolean) -> Unit) {
    var clock by remember { mutableStateOf(SEEK_CLOCKS[2]) }
    var rated by remember { mutableStateOf(true) }
    AppDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.lichess_find_opponent),
        actions = {
            GlassOutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.lichess_cancel), color = ink) }
            GlassButton(onClick = { onSeek(clock, rated) }) {
                ButtonIcon(R.drawable.ic_search)
                Text(stringResource(R.string.lichess_search), style = MaterialTheme.typography.labelLarge)
            }
        }
    ) {
        DialogText(stringResource(R.string.lichess_seek_hint))
        ClockChips(SEEK_CLOCKS, clock) { clock = it }
        RatedSwitch(rated) { rated = it }
    }
}

/** The rating over time for one kind of game, picked with the chips above the chart. */
@Composable
private fun RatingHistoryCard(history: List<RatingSeries>) {
    val usable = history.filter { it.points.size >= 2 }
    var selected by remember(usable.size) { mutableStateOf(usable.maxByOrNull { it.points.size }?.name) }
    val series = usable.firstOrNull { it.name == selected } ?: usable.firstOrNull() ?: return
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (s in usable) {
                val on = s.name == series.name
                Text(
                    s.name,
                    color = if (on) OnAccent else ink,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Lime else Surface2)
                        .clickable { selected = s.name }.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        val pts = series.points.takeLast(200)
        val minR = pts.minOf { it.second }
        val maxR = pts.maxOf { it.second }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${pts.last().second}", color = ink, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(8.dp))
            Text("$minR – $maxR", color = ink.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall)
        }
        val line = Lime
        Canvas(modifier = Modifier.fillMaxWidth().height(120.dp).padding(top = 8.dp)) {
            val t0 = pts.first().first
            val t1 = pts.last().first
            val span = (t1 - t0).coerceAtLeast(1L).toFloat()
            val range = (maxR - minR).coerceAtLeast(10).toFloat()
            fun x(t: Long) = (t - t0) / span * size.width
            fun y(r: Int) = size.height - (r - minR) / range * size.height
            val path = Path()
            pts.forEachIndexed { i, (t, r) -> if (i == 0) path.moveTo(x(t), y(r)) else path.lineTo(x(t), y(r)) }
            drawPath(path, line, style = Stroke(width = 2.5.dp.toPx()))
            drawCircle(line, radius = 4.dp.toPx(), center = Offset(x(pts.last().first), y(pts.last().second)))
        }
    }
}
