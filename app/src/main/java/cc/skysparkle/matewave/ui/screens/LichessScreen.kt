package cc.skysparkle.matewave.ui.screens

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.lichess.ChallengeSetup
import cc.skysparkle.matewave.lichess.LichessAccount
import cc.skysparkle.matewave.lichess.LichessChallenge
import cc.skysparkle.matewave.lichess.LichessClient
import cc.skysparkle.matewave.ui.components.AppDialog
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.ButtonIcon
import cc.skysparkle.matewave.ui.components.DialogAction
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.components.LichessLogo
import cc.skysparkle.matewave.ui.components.ListDivider
import cc.skysparkle.matewave.ui.components.ListGroup
import cc.skysparkle.matewave.ui.components.ListRow
import cc.skysparkle.matewave.ui.components.PlayerAvatar
import cc.skysparkle.matewave.ui.components.SectionCaption
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.Lime
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A clock for a challenge or a seek; [days] set means correspondence. */
internal data class ClockOption(val label: String, val minutes: Int, val increment: Int, val days: Int? = null)

/** The Board API allows blitz only in direct challenges; seeks start at rapid. */
internal val CHALLENGE_CLOCKS = listOf(
    ClockOption("3+0", 3, 0), ClockOption("3+2", 3, 2), ClockOption("5+0", 5, 0), ClockOption("5+3", 5, 3),
    ClockOption("10+0", 10, 0), ClockOption("10+5", 10, 5), ClockOption("15+10", 15, 10), ClockOption("30+0", 30, 0),
    ClockOption("1d", 0, 0, 1), ClockOption("3d", 0, 0, 3)
)
private val SEEK_CLOCKS = listOf(
    ClockOption("10+0", 10, 0), ClockOption("10+5", 10, 5), ClockOption("15+10", 15, 10),
    ClockOption("30+0", 30, 0), ClockOption("30+20", 30, 20), ClockOption("1d", 0, 0, 1), ClockOption("3d", 0, 0, 3)
)

/**
 * Playing on Lichess, laid out like playing nearby: the search in the middle, challenges and
 * games waiting below it, and the main button with the time control at the bottom.
 */
@Composable
fun LichessScreen(onBack: () -> Unit, onOpenGame: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val username by LichessAccount.username.collectAsState()

    if (username == null) {
        GlassScaffold(
            title = "Lichess",
            onBack = onBack,
            bottomBar = {
                Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    GlassButton(onClick = { cc.skysparkle.matewave.NavRequests.go("lichessLogin") }, modifier = Modifier.fillMaxWidth()) {
                        ButtonIcon(R.drawable.ic_login, size = 20.dp)
                        Text(stringResource(R.string.lichess_sign_in), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    }
                }
            }
        ) {
            LichessHero(searching = false, caption = stringResource(R.string.lichess_sign_in_short))
        }
        return
    }

    LaunchedEffect(username) { LichessAccount.refreshIfStale(context) }
    val user by LichessAccount.user.collectAsState()
    val challenges by LichessAccount.challenges.collectAsState()
    val ongoing by LichessAccount.ongoing.collectAsState()

    var seekClock by remember { mutableStateOf(SEEK_CLOCKS[2]) }
    var seekRated by remember { mutableStateOf(true) }
    var pickClock by remember { mutableStateOf(false) }
    var challengeTarget by remember { mutableStateOf(LichessAccount.takePendingChallenge()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var waitingFor by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    LaunchedEffect(Unit) {
        LichessAccount.declined.collect { name -> notice = context.getString(R.string.lichess_challenge_declined, name) }
    }
    val searching = job?.isActive == true

    fun cancelSearch() {
        job?.cancel()
        job = null
        waitingFor = null
    }

    fun seek() {
        val option = seekClock
        LichessAccount.expectGame()
        waitingFor = null
        job = scope.launch {
            val error = runCatching {
                LichessClient.seek(context, option.minutes, option.increment, seekRated, option.days).collect { }
            }.exceptionOrNull()
            if (isActive) {
                // A correspondence seek stays listed on Lichess until someone joins.
                if (error != null) {
                    notice = lichessErrorText(context, error)
                } else if (option.days != null) {
                    notice = context.getString(R.string.lichess_seek_posted)
                }
                job = null
            }
        }
    }

    fun challenge(name: String, setup: ChallengeSetup) {
        LichessAccount.expectGame()
        if (setup.days != null) {
            scope.launch {
                val error = runCatching { LichessClient.challenge(context, name, setup) }.exceptionOrNull()
                notice = if (error == null) context.getString(R.string.lichess_challenge_sent) else lichessErrorText(context, error)
            }
            return
        }
        // A real-time challenge lives as long as this stream stays open.
        waitingFor = name
        job = scope.launch {
            val error = runCatching { LichessClient.challengeStream(context, name, setup).collect { } }.exceptionOrNull()
            if (isActive) {
                if (error != null) notice = lichessErrorText(context, error)
                job = null
                waitingFor = null
            }
        }
    }

    GlassScaffold(
        title = "Lichess",
        onBack = onBack,
        bottomBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (searching) {
                    GlassOutlinedButton(onClick = ::cancelSearch, modifier = Modifier.weight(1f)) {
                        ButtonIcon(R.drawable.ic_close, size = 20.dp)
                        Text(stringResource(R.string.lichess_cancel), color = ink, style = MaterialTheme.typography.titleMedium)
                    }
                } else {
                    GlassButton(onClick = ::seek, modifier = Modifier.weight(1f)) {
                        ButtonIcon(R.drawable.ic_search, size = 20.dp)
                        Text(stringResource(R.string.lichess_find_opponent), style = MaterialTheme.typography.titleMedium, maxLines = 1)
                    }
                    GlassOutlinedButton(onClick = { pickClock = true }) {
                        Text(clockLabel(seekClock), color = ink, maxLines = 1)
                        AppIcon(R.drawable.ic_expand, size = 20.dp)
                    }
                }
            }
        }
    ) {
        val rating = user?.mainRating()
        LichessHero(
            searching = searching,
            caption = when {
                waitingFor != null -> stringResource(R.string.lichess_waiting_for, waitingFor ?: "")
                searching -> stringResource(R.string.lichess_seeking, clockLabel(seekClock))
                else -> listOfNotNull(username, rating?.let { "${perfNameOf(it.key)} ${it.rating}" }).joinToString(" · ")
            }
        )
        notice?.let {
            LaunchedEffect(it) {
                kotlinx.coroutines.delay(3500)
                notice = null
            }
            Text(it, color = Lime, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }

        val incoming = challenges.filter { it.incoming }
        val outgoing = challenges.filter { !it.incoming }
        if (incoming.isNotEmpty() || outgoing.isNotEmpty()) {
            SectionCaption(stringResource(R.string.lichess_challenges))
            ListGroup {
                (incoming + outgoing).forEachIndexed { index, c ->
                    if (index > 0) ListDivider(inset = 68)
                    ChallengeRow(
                        c,
                        onAccept = {
                            LichessAccount.expectGame()
                            scope.launch {
                                val error = runCatching { LichessClient.acceptChallenge(context, c.id) }.exceptionOrNull()
                                // The challenge's id becomes the game's id.
                                if (error == null) {
                                    onOpenGame(c.id)
                                } else {
                                    notice = lichessErrorText(context, error)
                                }
                            }
                        },
                        onDecline = {
                            scope.launch {
                                runCatching {
                                    if (c.incoming) LichessClient.declineChallenge(context, c.id) else LichessClient.cancelChallenge(context, c.id)
                                }
                            }
                        }
                    )
                }
            }
        }

        val playable = ongoing.filter { it.boardCompatible }
        if (playable.isNotEmpty()) {
            SectionCaption(stringResource(R.string.lichess_ongoing))
            ListGroup {
                playable.forEachIndexed { index, g ->
                    if (index > 0) ListDivider(inset = 68)
                    ListRow(
                        title = g.opponent,
                        subtitle = listOfNotNull(
                            g.opponentRating?.toString(),
                            stringResource(if (g.isMyTurn) R.string.lichess_your_turn else R.string.lichess_their_turn)
                        ).joinToString(" · "),
                        subtitleColor = if (g.isMyTurn) ChessGreen else ink.copy(alpha = 0.6f),
                        leading = { PlayerAvatar(name = g.opponent, size = 40.dp, lookUp = true) },
                        trailing = { Pill(stringResource(R.string.players_play)) { onOpenGame(g.gameId) } }
                    )
                }
            }
        }

        // One search or challenge at a time: the row comes back once it is over.
        if (!searching) {
            ListGroup {
                ListRow(
                    title = stringResource(R.string.lichess_challenge_friend),
                    icon = R.drawable.ic_versus,
                    chevron = true,
                    onClick = { challengeTarget = "" }
                )
            }
        }
    }

    if (pickClock) {
        AppDialog(
            onDismissRequest = { pickClock = false },
            title = stringResource(R.string.time_control_label),
            actions = { DialogAction(stringResource(R.string.chat_close), { pickClock = false }) }
        ) {
            ClockChips(SEEK_CLOCKS, seekClock) { seekClock = it }
            RatedSwitch(seekRated) { seekRated = it }
        }
    }

    challengeTarget?.let { initial ->
        ChallengeDialog(
            initialName = initial,
            onDismiss = { challengeTarget = null },
            onSend = { name, setup ->
                challengeTarget = null
                challenge(name, setup)
            }
        )
    }
}

/** What went wrong, in words: too many requests, Lichess's own reason, or no connection. */
internal fun lichessErrorText(context: android.content.Context, error: Throwable): String = when {
    error is cc.skysparkle.matewave.lichess.LichessError && error.code == 429 -> context.getString(R.string.lichess_too_often)
    error is cc.skysparkle.matewave.lichess.LichessError && error.message?.startsWith("HTTP ") == false -> "Lichess: ${error.message}"
    else -> context.getString(R.string.lichess_action_failed)
}

@Composable
private fun perfNameOf(key: String): String = cc.skysparkle.matewave.ui.components.perfName(key)

@Composable
private fun clockLabel(o: ClockOption): String = if (o.days != null) stringResource(R.string.lichess_days, o.days) else o.label

/** The Lichess knight in pulsing rings while a game is searched for, as on the nearby screen. */
@Composable
private fun LichessHero(searching: Boolean, caption: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(modifier = Modifier.size(120.dp), contentAlignment = Alignment.Center) {
            // The rings move only while searching, so an idle screen does not keep redrawing.
            if (searching) {
                PulseRings()
            } else {
                Spacer(
                    modifier = Modifier.size(120.dp).drawWithCache {
                        val ring = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                        onDrawBehind {
                            drawCircle(color = ChessGreen.copy(alpha = 0.25f), radius = size.minDimension / 2.6f, style = ring)
                        }
                    }
                )
            }
            LichessLogo(size = 46.dp)
        }
        Text(caption, color = ink, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun PulseRings() {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "pulse")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1800, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "phase"
    )
    Spacer(
        modifier = Modifier.size(120.dp).drawWithCache {
            val ring = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
            onDrawBehind {
                for (k in 0 until 3) {
                    val p = (phase + k / 3f) % 1f
                    drawCircle(
                        color = ChessGreen.copy(alpha = (1f - p) * 0.45f),
                        radius = size.minDimension / 2f * (0.3f + 0.7f * p),
                        style = ring
                    )
                }
            }
        }
    )
}

@Composable
private fun Pill(text: String, onClick: () -> Unit) {
    Text(
        text,
        color = OnAccent,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Lime)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    )
}

@Composable
private fun ChallengeRow(c: LichessChallenge, onAccept: () -> Unit, onDecline: () -> Unit) {
    val clock = when {
        c.days != null -> stringResource(R.string.lichess_days, c.days)
        c.limitSeconds != null -> "${c.limitSeconds / 60}+${c.incrementSeconds ?: 0}"
        else -> "∞"
    }
    val who = if (c.incoming) c.challenger else c.destUser ?: "?"
    ListRow(
        title = who,
        subtitle = listOfNotNull(
            c.challengerRating?.takeIf { c.incoming }?.toString(),
            clock,
            stringResource(if (c.rated) R.string.lichess_rated else R.string.lichess_casual)
        ).joinToString(" · "),
        leading = { PlayerAvatar(name = who, size = 40.dp, lookUp = true) },
        trailing = {
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(Surface2).clickable(onClick = onDecline),
                contentAlignment = Alignment.Center
            ) { AppIcon(R.drawable.ic_close, size = 18.dp, tint = ink) }
            if (c.incoming && c.playable) {
                Spacer(Modifier.width(8.dp))
                Pill(stringResource(R.string.lichess_accept), onAccept)
            }
        }
    )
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
                        Text(clockLabel(o), color = if (on) OnAccent else ink, style = MaterialTheme.typography.labelLarge)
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
internal fun ChallengeDialog(initialName: String, onDismiss: () -> Unit, onSend: (String, ChallengeSetup) -> Unit) {
    var name by remember { mutableStateOf(initialName) }
    var clock by remember { mutableStateOf(CHALLENGE_CLOCKS[5]) }
    var rated by remember { mutableStateOf(false) }
    var color by remember { mutableStateOf("random") }
    AppDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.lichess_challenge_friend),
        actions = {
            DialogAction(stringResource(R.string.lichess_cancel), onDismiss, color = ink.copy(alpha = 0.75f))
            DialogAction(stringResource(R.string.lichess_send_challenge), {
                if (name.isNotBlank()) onSend(name.trim(), ChallengeSetup(clock.minutes * 60, clock.increment, clock.days, rated, color))
            })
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
