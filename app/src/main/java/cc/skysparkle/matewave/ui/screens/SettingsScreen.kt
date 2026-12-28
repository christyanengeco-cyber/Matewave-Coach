package cc.skysparkle.matewave.ui.screens

import cc.skysparkle.matewave.ui.components.ListDivider
import cc.skysparkle.matewave.ui.components.ListGroup
import cc.skysparkle.matewave.ui.components.ListRow
import cc.skysparkle.matewave.ui.components.SectionCaption

import cc.skysparkle.matewave.ui.theme.ink

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.ui.components.DialogAccent
import cc.skysparkle.matewave.ui.components.DialogAction
import cc.skysparkle.matewave.ui.components.AppDialog
import cc.skysparkle.matewave.audio.RadioState
import cc.skysparkle.matewave.audio.SoundManager
import cc.skysparkle.matewave.ui.components.AppBottomBar
import cc.skysparkle.matewave.ui.components.BottomTab
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.theme.ChessGreen
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onHomeClick: () -> Unit,
    onFriendsClick: () -> Unit,
    onAccountClick: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenLicenses: () -> Unit,
    onOpenShare: () -> Unit,
    onOpenGuide: () -> Unit,
    onOpenFeatures: () -> Unit = {},
    onOpenLichess: () -> Unit = {},
    onOpenEBoard: () -> Unit = {},
    onOpenCoach: () -> Unit = {}
) {
    var musicOn by remember { mutableStateOf(SoundManager.musicEnabled) }
    var sfxOn by remember { mutableStateOf(SoundManager.sfxEnabled) }
    val context = LocalContext.current

    val myProfile = remember { cc.skysparkle.matewave.data.ProfileStore.get() }
    val versionName = remember {
        runCatching {
            val pm = context.packageManager
            val info = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName
        }.getOrNull() ?: "—"
    }

    var showAbout by remember { mutableStateOf(false) }
    var latestRelease by remember { mutableStateOf(cc.skysparkle.matewave.data.UpdateChecker.cached(context)) }
    var checkingUpdate by remember { mutableStateOf(false) }
    val updateScope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        checkingUpdate = true
        latestRelease = cc.skysparkle.matewave.data.UpdateChecker.check(context)
        checkingUpdate = false
    }
    val newerRelease = latestRelease?.takeIf {
        cc.skysparkle.matewave.data.UpdateChecker.isNewer(it.tag, versionName)
    }
    val updateState by cc.skysparkle.matewave.data.AppUpdater.state.collectAsState()
    val updaterState = updateState.takeIf { it.tag == newerRelease?.tag }
    var statusTick by remember { mutableStateOf(0) }
    val status = remember(statusTick) {
        cc.skysparkle.matewave.network.NetworkRequirements.check(context)
    }
    // Wi-Fi alone used to count as "All set" even with the nearby permission denied
    val permissionsMissing = remember(statusTick) {
        !status.permissionsGranted ||
            (cc.skysparkle.matewave.presence.PresenceSettings(context).backgroundEnabled && !status.notificationsGranted)
    }
    LaunchedEffect(Unit) {
        while (true) { kotlinx.coroutines.delay(3_000); statusTick++ }
    }

    val feedback = remember { cc.skysparkle.matewave.settings.FeedbackSettings(context) }
    var vibrationOn by remember { mutableStateOf(feedback.vibrationEnabled) }
    val radioState by SoundManager.radioState.collectAsState()

    GlassScaffold(
        title = stringResource(R.string.nav_settings),
        onBack = null,
        bottomBar = {
            AppBottomBar(
                current = BottomTab.SETTINGS,
                onHomeClick = onHomeClick,
                onFriendsClick = onFriendsClick,
                onSettingsClick = { },
                onAccountClick = onAccountClick,
                accountAvatarBase64 = myProfile.avatarBase64
            )
        }
    ) {
        SectionCaption(stringResource(R.string.settings_section_sound))
        ListGroup {
            ListRow(
                title = stringResource(R.string.settings_radio),
                subtitle = stringResource(R.string.settings_radio_subtitle),
                icon = R.drawable.ic_music,
                // Radio status sits in the row instead of a stray line under it.
                value = if (!musicOn) null else when (radioState) {
                    RadioState.CONNECTING -> stringResource(R.string.settings_radio_connecting)
                    RadioState.ERROR -> stringResource(R.string.settings_radio_error)
                    else -> null
                },
                valueColor = if (radioState == RadioState.ERROR) Color(0xFFFF6B6B) else ink.copy(alpha = 0.55f),
                trailing = { SettingSwitch(musicOn) { musicOn = it; SoundManager.setMusicEnabled(it) } }
            )
            ListDivider()
            ListRow(
                title = stringResource(R.string.settings_sfx),
                subtitle = stringResource(R.string.settings_sfx_subtitle),
                icon = R.drawable.ic_sound_effect,
                trailing = { SettingSwitch(sfxOn) { sfxOn = it; SoundManager.setSfxEnabled(it) } }
            )
            ListDivider()
            ListRow(
                title = stringResource(R.string.settings_vibration),
                subtitle = stringResource(R.string.settings_vibration_subtitle),
                icon = R.drawable.ic_vibration,
                trailing = { SettingSwitch(vibrationOn) { vibrationOn = it; feedback.vibrationEnabled = it } }
            )
        }

        SectionCaption(stringResource(R.string.settings_section_game))
        ListGroup {
            ListRow(
                title = stringResource(R.string.appearance_title),
                subtitle = stringResource(R.string.appearance_subtitle),
                icon = R.drawable.ic_palette,
                chevron = true,
                onClick = onOpenAppearance
            )
            val lichessName by cc.skysparkle.matewave.lichess.LichessAccount.username.collectAsState()
            ListRow(
                title = "Lichess",
                subtitle = lichessName ?: stringResource(R.string.home_lichess_sign_in),
                icon = R.drawable.lichess_logo,
                chevron = true,
                onClick = onOpenLichess
            )
            val boardName by cc.skysparkle.matewave.eboard.EBoardManager.connectedName.collectAsState()
            ListRow(
                title = stringResource(R.string.eboard_title),
                subtitle = boardName?.let { stringResource(R.string.eboard_connected_to, it) } ?: stringResource(R.string.eboard_subtitle),
                icon = R.drawable.ic_eboard,
                chevron = true,
                onClick = onOpenEBoard
            )
            ListRow(
                title = stringResource(R.string.coach_title),
                subtitle = stringResource(R.string.coach_menu_subtitle),
                icon = R.drawable.ic_ai_app,
                chevron = true,
                onClick = onOpenCoach
            )
        }

        var coachMode by remember {
            mutableStateOf(cc.skysparkle.matewave.coach.CoachModeSettings.load(context))
        }
        SectionCaption(stringResource(R.string.vscoach_settings_section))
        ListGroup {
            CoachModeOptions(coachMode) { updated ->
                coachMode = updated
                cc.skysparkle.matewave.coach.CoachModeSettings.save(context, updated)
            }
        }

        SectionCaption(stringResource(R.string.settings_section_system))
        ListGroup {
            ListRow(
                title = stringResource(R.string.permissions_card_title),
                icon = if (permissionsMissing) R.drawable.ic_permissions else R.drawable.ic_check_permission,
                iconTint = if (permissionsMissing) Color(0xFFFF6B6B) else ChessGreen,
                value = stringResource(if (permissionsMissing) R.string.permissions_card_blocked_short else R.string.permissions_card_ok_short),
                valueColor = if (permissionsMissing) Color(0xFFFF6B6B) else ink.copy(alpha = 0.55f),
                chevron = true,
                onClick = onOpenPermissions
            )
            ListDivider()
            ListRow(
                title = stringResource(R.string.privacy_policy),
                icon = R.drawable.ic_policy,
                chevron = true,
                onClick = { cc.skysparkle.matewave.settings.AppLinks.open(context, cc.skysparkle.matewave.settings.AppLinks.PRIVACY_POLICY) }
            )
            ListDivider()
            ListRow(
                title = stringResource(R.string.features_menu),
                subtitle = stringResource(R.string.features_menu_subtitle),
                icon = R.drawable.ic_study,
                chevron = true,
                onClick = onOpenFeatures
            )
            ListDivider()
            ListRow(
                title = stringResource(R.string.guide_show),
                subtitle = stringResource(R.string.guide_show_subtitle),
                icon = R.drawable.ic_hint,
                chevron = true,
                onClick = onOpenGuide
            )
            ListDivider()
            ListRow(
                title = stringResource(R.string.about_section),
                icon = R.drawable.ic_info,
                value = versionName,
                chevron = true,
                onClick = { showAbout = true }
            )
            ListDivider()
            ListRow(
                title = when {
                    newerRelease != null -> stringResource(R.string.update_available, newerRelease.tag)
                    checkingUpdate -> stringResource(R.string.update_checking)
                    latestRelease != null -> stringResource(R.string.update_up_to_date)
                    else -> stringResource(R.string.update_check)
                },
                subtitle = when {
                    newerRelease == null -> latestRelease?.let { stringResource(R.string.update_latest, it.tag) }
                    updaterState?.phase == cc.skysparkle.matewave.data.AppUpdater.Phase.DOWNLOADING ->
                        if (updaterState.progress >= 0) stringResource(R.string.update_downloading, updaterState.progress)
                        else stringResource(R.string.update_downloading_unknown)
                    updaterState?.phase == cc.skysparkle.matewave.data.AppUpdater.Phase.DOWNLOADED ->
                        stringResource(R.string.update_downloaded)
                    updaterState?.phase == cc.skysparkle.matewave.data.AppUpdater.Phase.NEEDS_PERMISSION ->
                        stringResource(R.string.update_needs_permission)
                    updaterState?.phase == cc.skysparkle.matewave.data.AppUpdater.Phase.FAILED ->
                        updaterState.error ?: stringResource(R.string.update_tap_download)
                    else -> stringResource(R.string.update_tap_download)
                },
                icon = R.drawable.ic_sync,
                iconTint = if (newerRelease != null) ChessGreen else ink,
                chevron = newerRelease != null,
                onClick = {
                    val release = newerRelease
                    if (release != null) {
                        cc.skysparkle.matewave.data.AppUpdater.start(context, release)
                    } else {
                        updateScope.launch {
                            checkingUpdate = true
                            latestRelease = cc.skysparkle.matewave.data.UpdateChecker.check(context, force = true)
                            checkingUpdate = false
                        }
                    }
                }
            )
        }

        // Donation plaque, last on the screen so it never gets in the way. A heart rather than the
        // app icon: the logo already appears in the About dialog
        ListGroup {
            ListRow(
                title = stringResource(R.string.support_title),
                subtitle = stringResource(R.string.support_text),
                icon = R.drawable.ic_heart,
                iconTint = DonateRed,
                chevron = true,
                onClick = { cc.skysparkle.matewave.settings.AppLinks.open(context, cc.skysparkle.matewave.settings.AppLinks.DONATE) }
            )
        }
    }

    if (showAbout) {
        AppDialog(
            onDismissRequest = { showAbout = false },
            title = stringResource(R.string.about_section),
            actions = { DialogAction(stringResource(R.string.chat_close), onClick = { showAbout = false }) }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_card),
                    contentDescription = null,
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(16.dp))
                )
                Text(
                    stringResource(R.string.app_title),
                    color = ink,
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    stringResource(R.string.settings_version, versionName),
                    color = DialogAccent,
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    stringResource(R.string.settings_description),
                    color = ink.copy(alpha = 0.78f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }

            AboutRow(
                iconRes = R.drawable.ic_share,
                title = stringResource(R.string.share_row_title),
                subtitle = stringResource(R.string.share_row_subtitle),
                onClick = {
                    showAbout = false
                    onOpenShare()
                }
            )
            AboutRow(
                iconRes = R.drawable.ic_copyright,
                title = stringResource(R.string.licenses_title),
                subtitle = stringResource(R.string.licenses_subtitle),
                onClick = {
                    showAbout = false
                    onOpenLicenses()
                }
            )
            AboutRow(
                iconRes = R.drawable.ic_repo,
                title = stringResource(R.string.settings_repo_title),
                subtitle = cc.skysparkle.matewave.settings.AppLinks.REPOSITORY_LABEL,
                onClick = { cc.skysparkle.matewave.settings.AppLinks.open(context, cc.skysparkle.matewave.settings.AppLinks.REPOSITORY) }
            )
        }
    }
}

private val DonateRed = Color(0xFFFF6B8A)

@Composable
private fun AboutRow(iconRes: Int, title: String, subtitle: String, onClick: () -> Unit) {
    val rowShape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(rowShape)
            .background(ink.copy(alpha = 0.07f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        cc.skysparkle.matewave.ui.components.AppIcon(iconRes, size = 28.dp)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = ink, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, color = ink.copy(alpha = 0.65f), style = MaterialTheme.typography.bodySmall)
        }
        cc.skysparkle.matewave.ui.components.AppIcon(
            R.drawable.ic_arrow_forward, size = 20.dp, tint = ink.copy(alpha = 0.7f)
        )
    }
}

/** The "Vs Coach" display switches; shared by the Settings section and the in-game dialog. */
@Composable
internal fun CoachModeOptions(
    prefs: cc.skysparkle.matewave.coach.CoachModePrefs,
    onChange: (cc.skysparkle.matewave.coach.CoachModePrefs) -> Unit
) {
    CoachModeRow(R.string.vscoach_opt_eval, R.string.vscoach_opt_eval_sub, R.drawable.ic_leaderboard, prefs.evalBar) {
        onChange(prefs.copy(evalBar = it))
    }
    ListDivider()
    CoachModeRow(R.string.vscoach_opt_note, R.string.vscoach_opt_note_sub, R.drawable.ic_ai_app, prefs.coachNote) {
        onChange(prefs.copy(coachNote = it))
    }
    ListDivider()
    CoachModeRow(R.string.vscoach_opt_opponent, R.string.vscoach_opt_opponent_sub, R.drawable.ic_hint, prefs.opponentWarnings) {
        onChange(prefs.copy(opponentWarnings = it))
    }
    ListDivider()
    CoachModeRow(R.string.vscoach_opt_class, R.string.vscoach_opt_class_sub, R.drawable.ic_star_badge, prefs.moveClass) {
        onChange(prefs.copy(moveClass = it))
    }
    ListDivider()
    CoachModeRow(R.string.vscoach_opt_undo, R.string.vscoach_opt_undo_sub, R.drawable.ic_undo, prefs.undoRedo) {
        onChange(prefs.copy(undoRedo = it))
    }
    ListDivider()
    CoachModeRow(R.string.vscoach_opt_movelist, R.string.vscoach_opt_movelist_sub, R.drawable.ic_move_list, prefs.moveList) {
        onChange(prefs.copy(moveList = it))
    }
    ListDivider()
    CoachModeRow(R.string.vscoach_opt_confirm, R.string.vscoach_opt_confirm_sub, R.drawable.ic_check_permission, prefs.confirmRead) {
        onChange(prefs.copy(confirmRead = it))
    }
}

@Composable
private fun CoachModeRow(
    @androidx.annotation.StringRes title: Int,
    @androidx.annotation.StringRes subtitle: Int,
    icon: Int,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    ListRow(
        title = stringResource(title),
        subtitle = stringResource(subtitle),
        icon = icon,
        trailing = { SettingSwitch(checked, onChange) }
    )
}

@Composable
private fun SettingSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedTrackColor = ChessGreen,
            checkedThumbColor = cc.skysparkle.matewave.ui.theme.OnAccent,
            uncheckedTrackColor = ink.copy(alpha = 0.15f),
            uncheckedThumbColor = Color.White.copy(alpha = 0.7f)
        )
    )
}
