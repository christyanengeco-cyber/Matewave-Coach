package cc.skysparkle.matewave.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import cc.skysparkle.matewave.ui.components.horizontalSafePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType
import cc.skysparkle.matewave.settings.PieceSetState
import cc.skysparkle.matewave.stats.Stats
import cc.skysparkle.matewave.ui.components.AppBottomBar
import cc.skysparkle.matewave.ui.components.AppDialog
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.BottomTab
import cc.skysparkle.matewave.ui.components.DialogAction
import cc.skysparkle.matewave.ui.components.DialogText
import cc.skysparkle.matewave.ui.components.SectionCaption
import cc.skysparkle.matewave.ui.components.displayName
import cc.skysparkle.matewave.ui.components.wavePattern
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.GlassShape
import cc.skysparkle.matewave.ui.theme.HeroTextStyle
import cc.skysparkle.matewave.ui.theme.Lime
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.PanelBorder
import cc.skysparkle.matewave.ui.theme.Surface1
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.TabletMaxContentWidth
import cc.skysparkle.matewave.ui.theme.ink
import cc.skysparkle.matewave.viewmodel.GameViewModel
import cc.skysparkle.matewave.viewmodel.ResumeInfo

@Composable
fun MainMenuScreen(
    viewModel: GameViewModel,
    studyViewModel: cc.skysparkle.matewave.viewmodel.OpeningStudyViewModel,
    onContinueGame: () -> Unit,
    onVsAiClick: () -> Unit,
    onPuzzlesClick: () -> Unit,
    onStudyClick: () -> Unit,
    onVsPlayerClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onAccountClick: () -> Unit,
    onFriendsClick: () -> Unit,
    onWatchLive: () -> Unit,
    onLichessClick: () -> Unit = {},
    onHistoryClick: () -> Unit = {},
    onCoachClick: () -> Unit = {},
    onArenaClick: () -> Unit = {},
    onVsCoachClick: () -> Unit = {},
    onOpenBroadcast: (cc.skysparkle.matewave.lichess.BroadcastSummary) -> Unit
) {
    val context = LocalContext.current
    val resumable by viewModel.resumable.collectAsState()
    val ongoing = resumable
    val profile = remember { cc.skysparkle.matewave.data.ProfileStore.get() }
    LaunchedEffect(Unit) { studyViewModel.init(context) }
    val study by studyViewModel.overview.collectAsState()

    // The update notice: checked at app start, dismissed per release.
    val latestRelease by cc.skysparkle.matewave.data.UpdateChecker.latest.collectAsState()
    val updateRelease = remember(latestRelease) {
        cc.skysparkle.matewave.data.UpdateChecker.updateAvailable(context)
    }
    val updateState by cc.skysparkle.matewave.data.AppUpdater.state.collectAsState()

    var showRatingGate by remember { mutableStateOf(false) }

    // A tablet held wide shows two columns side by side.
    val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 840
    Box(modifier = Modifier.fillMaxSize().horizontalSafePadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.fillMaxSize().widthIn(
                max = if (wide) cc.skysparkle.matewave.ui.theme.LandscapeMaxContentWidth else TabletMaxContentWidth
            )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 12.dp, start = 20.dp, end = 20.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(44.dp).clip(CircleShape).background(Surface2),
                    contentAlignment = Alignment.Center
                ) {
                    // The logo is white, so it sits on a dark circle in every style
                    Image(
                        painter = painterResource(R.drawable.logo_knight),
                        contentDescription = null,
                        modifier = Modifier.size(width = 22.dp, height = 29.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "matewave",
                    color = ink,
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 17.sp, letterSpacing = (-0.3).sp),
                    maxLines = 1
                )
                Spacer(Modifier.weight(1f))
                // The Lichess rating, once signed in; a tap opens the account.
                val chipUser by cc.skysparkle.matewave.lichess.LichessAccount.user.collectAsState()
                val chipName by cc.skysparkle.matewave.lichess.LichessAccount.username.collectAsState()
                val chipRating = chipUser?.mainRating()?.rating
                    ?: cc.skysparkle.matewave.data.LichessProfileCache.read(context)?.rating
                if (chipName != null && chipRating != null) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Surface2)
                            .clickable(onClick = onAccountClick)
                            .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppIcon(R.drawable.ic_rating, size = 18.dp, tint = Lime)
                        Spacer(Modifier.width(6.dp))
                        Text("$chipRating", color = ink, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }

            // Play and today's training; on a wide tablet the live games get a column of their own.
            val playBlocks: @Composable ColumnScope.() -> Unit = {
                updateRelease?.let { release ->
                    UpdateBanner(
                        release = release,
                        state = updateState.takeIf { it.tag == release.tag },
                        onDownload = { cc.skysparkle.matewave.data.AppUpdater.start(context, release) },
                        onDismiss = { cc.skysparkle.matewave.data.UpdateChecker.dismiss(context, release.tag) }
                    )
                }
                Hero()

                Row(
                    modifier = Modifier.fillMaxWidth().height(268.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AiCard(
                        subtitle = stringResource(R.string.mode_ai_subtitle),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = { if (profile.levelChosen) onVsAiClick() else showRatingGate = true }
                    )
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SmallModeCard(
                            iconRes = R.drawable.ic_versus,
                            title = stringResource(R.string.mode_online_title),
                            subtitle = stringResource(R.string.mode_online_subtitle),
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            onClick = { if (profile.levelChosen) onVsPlayerClick() else showRatingGate = true }
                        )
                        // An unfinished game appears here so it can be resumed.
                        if (ongoing != null) {
                            ContinueCard(ongoing, Modifier.weight(1f).fillMaxWidth(), onContinueGame)
                        }
                    }
                }

                // A game against the computer that explains each of your moves.
                Row(modifier = Modifier.fillMaxWidth().height(110.dp)) {
                    SmallModeCard(
                        iconRes = R.drawable.ic_ai_app,
                        title = stringResource(R.string.vscoach_title),
                        subtitle = stringResource(R.string.vscoach_menu_subtitle),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        onClick = onVsCoachClick
                    )
                }

                SectionCaption(stringResource(R.string.home_today))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val due = study.dueCards > 0
                    LearnCard(
                        iconRes = if (due) R.drawable.ic_review else R.drawable.ic_study,
                        title = stringResource(if (due) R.string.study_review_title else R.string.learn_title),
                        subtitle = if (due) {
                            stringResource(R.string.study_review_summary, study.dueCards, study.dueCourses)
                        } else {
                            stringResource(R.string.learn_menu_subtitle)
                        },
                        highlighted = due,
                        modifier = Modifier.weight(1f),
                        onClick = onStudyClick
                    )
                    LearnCard(
                        iconRes = R.drawable.ic_puzzle,
                        title = stringResource(R.string.puzzles_title),
                        subtitle = stringResource(R.string.puzzle_solved_count, Stats.solvedPuzzles().size),
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                        onClick = onPuzzlesClick
                    )
                }

                // Lichess (sign in, play online, sync) and every finished game.
                val lichessName by cc.skysparkle.matewave.lichess.LichessAccount.username.collectAsState()
                val challenges by cc.skysparkle.matewave.lichess.LichessAccount.challenges.collectAsState()
                val ongoingLichess by cc.skysparkle.matewave.lichess.LichessAccount.ongoing.collectAsState()
                val history by cc.skysparkle.matewave.data.GameHistory.entries.collectAsState()
                val waiting = challenges.count { it.incoming } + ongoingLichess.count { it.isMyTurn }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LearnCard(
                        iconRes = R.drawable.lichess_logo,
                        title = "Lichess",
                        subtitle = when {
                            lichessName == null -> stringResource(R.string.home_lichess_sign_in)
                            waiting > 0 -> stringResource(R.string.home_lichess_waiting, waiting)
                            else -> stringResource(R.string.home_lichess_play)
                        },
                        highlighted = waiting > 0,
                        modifier = Modifier.weight(1f),
                        onClick = onLichessClick
                    )
                    LearnCard(
                        iconRes = R.drawable.ic_history,
                        title = stringResource(R.string.history_title),
                        subtitle = stringResource(R.string.home_history_count, history.size),
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                        onClick = onHistoryClick
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LearnCard(
                        iconRes = R.drawable.ic_ai_app,
                        title = stringResource(R.string.coach_title),
                        subtitle = stringResource(R.string.coach_menu_subtitle),
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                        onClick = onCoachClick
                    )
                    LearnCard(
                        iconRes = R.drawable.ic_puzzle,
                        title = stringResource(R.string.arena_title),
                        subtitle = stringResource(R.string.arena_menu_subtitle),
                        highlighted = false,
                        modifier = Modifier.weight(1f),
                        onClick = onArenaClick
                    )
                }

            }
            if (wide) {
                Row(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        content = playBlocks
                    )
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        LichessLiveSection(onWatch = onWatchLive, onOpenBroadcast = onOpenBroadcast)
                        Spacer(Modifier.height(4.dp))
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    playBlocks()
                    LichessLiveSection(onWatch = onWatchLive, onOpenBroadcast = onOpenBroadcast)
                    Spacer(Modifier.height(4.dp))
                }
            }

            Box(modifier = Modifier.navigationBarsPadding()) {
                AppBottomBar(
                    current = BottomTab.HOME,
                    onHomeClick = { },
                    onFriendsClick = onFriendsClick,
                    onSettingsClick = onSettingsClick,
                    onAccountClick = onAccountClick,
                    accountAvatarBase64 = profile.avatarBase64
                )
            }
        }
    }

    if (showRatingGate) {
        RatingGateDialog(
            onOpenAccount = { showRatingGate = false; onAccountClick() },
            onDismiss = { showRatingGate = false }
        )
    }
}

@Composable
private fun Hero() {
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val greeting = when (hour) {
        in 5..11 -> stringResource(R.string.greeting_morning)
        in 12..17 -> stringResource(R.string.greeting_afternoon)
        in 18..22 -> stringResource(R.string.greeting_evening)
        else -> stringResource(R.string.greeting_night)
    }
    Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Text("$greeting 👋", color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(2.dp))
        Text(
            stringResource(R.string.home_hero),
            color = ink,
            style = HeroTextStyle,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** The main mode: a tall neon card with a big piece, like the hero tile of the mockup. */
@Composable
private fun AiCard(subtitle: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier
            .clip(GlassShape)
            .background(ChessGreen)
            .wavePattern(OnAccent.copy(alpha = 0.16f))
            .clickable(onClick = onClick)
    ) {
        Image(
            painter = painterResource(PieceSetState.current.res(PieceType.KING, PieceColor.BLACK)),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 4.dp)
                .size(108.dp)
                .rotate(10f)
        )
        Column(
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(16.dp)
        ) {
            Text(
                stringResource(R.string.mode_ai_title),
                color = OnAccent,
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 19.sp, lineHeight = 24.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                subtitle,
                color = OnAccent.copy(alpha = 0.7f),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SmallModeCard(
    iconRes: Int,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .clip(GlassShape)
            .background(Surface1)
            .border(1.dp, PanelBorder, GlassShape)
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(ChessGreen.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(iconRes, size = 18.dp, tint = ChessGreen)
            }
            Spacer(Modifier.weight(1f))
            ArrowBubble(fill = Surface2, tint = ink)
        }
        Spacer(Modifier.weight(1f))
        Text(title, color = ink, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(subtitle, color = ink.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** An unfinished game, against the AI or on one phone: move number, whose turn and the clock. */
@Composable
private fun ContinueCard(info: ResumeInfo, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val turn = stringResource(
        when {
            info.local && info.myTurn -> R.string.home_white_move
            info.local -> R.string.home_black_move
            info.myTurn -> R.string.home_your_move
            else -> R.string.home_ai_move
        }
    )
    val clock = info.myMillis?.let { ms ->
        val s = ms.coerceAtLeast(0) / 1000
        "%d:%02d".format(s / 60, s % 60)
    }
    val details = stringResource(R.string.home_continue_details, info.moveNumber, turn) + (clock?.let { " · $it" } ?: "")
    Column(
        modifier = modifier
            .clip(GlassShape)
            .background(Lime)
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(34.dp).clip(CircleShape).background(OnAccent.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                AppIcon(R.drawable.ic_play, size = 18.dp, tint = OnAccent)
            }
            Spacer(Modifier.weight(1f))
            ArrowBubble(fill = OnAccent, tint = Lime)
        }
        Spacer(Modifier.weight(1f))
        Text(
            stringResource(if (info.local) R.string.continue_local_title else R.string.continue_game_title),
            color = OnAccent,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Text(details, color = OnAccent.copy(alpha = 0.7f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ArrowBubble(fill: Color, tint: Color) {
    Box(
        modifier = Modifier.size(30.dp).clip(CircleShape).background(fill),
        contentAlignment = Alignment.Center
    ) {
        AppIcon(R.drawable.ic_arrow_forward, size = 16.dp, tint = tint)
    }
}

@Composable
private fun LearnCard(
    iconRes: Int,
    title: String,
    subtitle: String,
    highlighted: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier = modifier
            .height(148.dp)
            .clip(GlassShape)
            .background(Surface1)
            .border(1.dp, if (highlighted) ChessGreen.copy(alpha = 0.7f) else PanelBorder, GlassShape)
            .clickable(onClick = onClick)
            .padding(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (highlighted) ChessGreen else Surface2),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(iconRes, size = 22.dp, tint = if (highlighted) OnAccent else ChessGreen)
        }
        Spacer(Modifier.weight(1f))
        Text(title, color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(subtitle, color = ink.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** Games, wins and streak, as three equal tiles. */
@Composable
internal fun StatTiles(lichess: cc.skysparkle.matewave.lichess.LichessUser? = null) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (lichess != null) {
            // Signed in: the counts of all games on Lichess.
            StatTile(R.drawable.ic_play, stringResource(R.string.stat_games), "${lichess.gamesAll}", Modifier.weight(1f))
            StatTile(R.drawable.ic_trophy, stringResource(R.string.stat_wins), "${lichess.wins}", Modifier.weight(1f))
            StatTile(R.drawable.ic_draw, stringResource(R.string.lichess_result_draw), "${lichess.draws}", Modifier.weight(1f))
        } else {
            StatTile(R.drawable.ic_play, stringResource(R.string.stat_games), "${Stats.gamesPlayed()}", Modifier.weight(1f))
            StatTile(R.drawable.ic_trophy, stringResource(R.string.stat_wins), "${Stats.wins()}", Modifier.weight(1f))
            StatTile(R.drawable.ic_speed, stringResource(R.string.stat_streak), "${Stats.streak()}", Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatTile(iconRes: Int, label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Surface2)
            .padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppIcon(iconRes, size = 18.dp, tint = ChessGreen)
        Spacer(Modifier.height(6.dp))
        Text(label, color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(value, color = ink, style = MaterialTheme.typography.titleMedium, maxLines = 1)
    }
}

@Composable
private fun RatingGateDialog(onOpenAccount: () -> Unit, onDismiss: () -> Unit) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.rating_gate_title),
        actions = {
            DialogAction(stringResource(R.string.account_cancel), onDismiss, color = ink.copy(alpha = 0.75f))
            DialogAction(stringResource(R.string.rating_gate_open), onOpenAccount)
        }
    ) {
        DialogText(stringResource(R.string.rating_gate_text))
    }
}

/** A small notice when the GitHub release is newer than the app; downloads and installs in-app, or is dismissed. */
@Composable
private fun UpdateBanner(
    release: cc.skysparkle.matewave.data.UpdateChecker.Release,
    state: cc.skysparkle.matewave.data.AppUpdater.State?,
    onDownload: () -> Unit,
    onDismiss: () -> Unit
) {
    val phase = state?.phase ?: cc.skysparkle.matewave.data.AppUpdater.Phase.IDLE
    val downloading = phase == cc.skysparkle.matewave.data.AppUpdater.Phase.DOWNLOADING
    val progress = state?.progress ?: -1
    val status = when (phase) {
        cc.skysparkle.matewave.data.AppUpdater.Phase.DOWNLOADING -> if (progress >= 0) {
            stringResource(R.string.update_downloading, progress)
        } else {
            stringResource(R.string.update_downloading_unknown)
        }
        cc.skysparkle.matewave.data.AppUpdater.Phase.DOWNLOADED ->
            stringResource(R.string.update_downloaded)
        cc.skysparkle.matewave.data.AppUpdater.Phase.NEEDS_PERMISSION ->
            stringResource(R.string.update_needs_permission)
        cc.skysparkle.matewave.data.AppUpdater.Phase.FAILED ->
            state?.error ?: stringResource(R.string.update_tap_download)
        else -> stringResource(R.string.update_tap_download)
    }
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Surface2)
            .border(1.dp, ChessGreen.copy(alpha = 0.45f), shape)
            .clickable(enabled = !downloading, onClick = onDownload)
            .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(R.drawable.ic_sync, size = 20.dp, tint = ChessGreen)
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                stringResource(R.string.update_available, release.tag),
                color = ink,
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                status,
                color = if (phase == cc.skysparkle.matewave.data.AppUpdater.Phase.FAILED) {
                    ChessGreen
                } else {
                    ink.copy(alpha = 0.6f)
                },
                style = MaterialTheme.typography.bodySmall
            )
            if (downloading) {
                Spacer(Modifier.height(6.dp))
                if (progress >= 0) {
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = ChessGreen,
                        trackColor = ink.copy(alpha = 0.12f)
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(4.dp),
                        color = ChessGreen,
                        trackColor = ink.copy(alpha = 0.12f)
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(R.drawable.ic_close, size = 18.dp, tint = ink.copy(alpha = 0.5f))
        }
    }
}

