package cc.skysparkle.matewave.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.ButtonIcon
import cc.skysparkle.matewave.ui.components.SectionCaption
import cc.skysparkle.matewave.ui.components.TimeControlGrid
import cc.skysparkle.matewave.ui.components.displayName

import cc.skysparkle.matewave.ui.theme.ink

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import cc.skysparkle.matewave.ui.components.SetupSegmented
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.PanelBorder
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.ai.AiDifficulty
import cc.skysparkle.matewave.ai.OpponentLevel
import cc.skysparkle.matewave.clock.TimeControl
import cc.skysparkle.matewave.engine.PieceColor
import cc.skysparkle.matewave.engine.PieceType
import cc.skysparkle.matewave.settings.PieceSetState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassScaffold

@Composable
private fun difficultyLabel(difficulty: AiDifficulty): String = stringResource(difficultyName(difficulty))

@Composable
fun VsAiSetupScreen(
    onBack: () -> Unit,
    onStart: (AiDifficulty, PieceColor?, TimeControl, Int?) -> Unit,
    onStartLocal: (TimeControl) -> Unit,
    onStartCoach: (AiDifficulty, PieceColor?, TimeControl) -> Unit = { _, _, _ -> },
    initialCoach: Boolean = false
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val last = remember { cc.skysparkle.matewave.settings.LastGameSetup(context) }
    var difficulty by remember { mutableStateOf(last.aiDifficulty) }
    var maiaElo by remember { mutableStateOf(last.maiaElo.coerceIn(OpponentLevel.MIN_ELO, OpponentLevel.MAX_ELO)) }
    var delaySeconds by remember { mutableStateOf(last.aiDelaySeconds.coerceIn(0, 30)) }
    var color by remember { mutableStateOf(last.aiColor) }
    var timeControl by remember { mutableStateOf(last.aiTime) }
    // 0: against the computer, 1: Vs Coach, 2: two players on this phone.
    var tab by remember { mutableStateOf(if (initialCoach) 1 else if (last.localOpponent) 2 else 0) }
    val local = tab == 2
    val coach = tab == 1
    // Vs Coach always uses the classic computer opponent.
    val maiaActive = !coach && OpponentLevel.humanBot(maiaElo)
    var localTime by remember { mutableStateOf(last.localTime) }
    val levels = AiDifficulty.entries

    GlassScaffold(
        title = stringResource(
            when {
                local -> R.string.local_title
                coach -> R.string.vscoach_title
                else -> R.string.vsai_title
            }
        ),
        onBack = onBack,
        // The start button stays at the bottom, in reach of the thumb, with a summary of the choice.
        bottomBar = {
            Box(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                GlassButton(
                    onClick = {
                        last.localOpponent = local
                        if (local) {
                            last.localTime = localTime
                            onStartLocal(localTime)
                        } else {
                            last.aiDifficulty = difficulty
                            last.aiDelaySeconds = delaySeconds
                            if (!coach) {
                                last.maiaElo = maiaElo
                            }
                            last.aiColor = color
                            last.aiTime = timeControl
                            if (coach) onStartCoach(difficulty, color, timeControl) else onStart(difficulty, color, timeControl, maiaElo)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ButtonIcon(R.drawable.ic_play)
                    Text(
                        when {
                            local -> stringResource(R.string.local_play_summary, localTime.displayName())
                            coach -> stringResource(R.string.vscoach_play_summary, difficultyLabel(difficulty), timeControl.displayName())
                            else -> stringResource(
                                R.string.vsai_play_summary,
                                if (maiaActive) stringResource(R.string.maia_level_name, maiaElo)
                                else stringResource(R.string.game_ai_name, maiaElo.toString()),
                                timeControl.displayName()
                            )
                        },
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1
                    )
                }
            }
        }
    ) {
        // Computer, computer with coach, or a friend on this phone: one switch for offline games.
        SetupSegmented(
            options = listOf(
                stringResource(R.string.opponent_computer),
                stringResource(R.string.vscoach_tab),
                stringResource(R.string.opponent_same_phone)
            ),
            selectedIndex = tab
        ) { tab = it }

        if (local) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(52.dp).clip(CircleShape).background(ink.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    AppIcon(R.drawable.ic_friends, size = 28.dp)
                }
                Spacer(Modifier.width(14.dp))
                Text(stringResource(R.string.local_description), color = ink.copy(alpha = 0.75f), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            }
            SectionCaption(stringResource(R.string.time_control_label))
            TimeControlGrid(selected = localTime, onSelect = { localTime = it })
        } else {
            // Who you are playing: changes with the level.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(52.dp).clip(CircleShape).background(ink.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    AppIcon(R.drawable.ic_ai_app, size = 28.dp)
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        if (coach) {
                            stringResource(R.string.game_ai_name, difficultyLabel(difficulty)) + "  ≈" +
                                cc.skysparkle.matewave.data.ProfileStore.aiNominalElo(difficulty)
                        } else if (maiaActive) {
                            stringResource(R.string.maia_level_name, maiaElo) + "  ≈" + maiaElo
                        } else {
                            stringResource(R.string.game_ai_name, maiaElo.toString()) + "  ≈" + maiaElo
                        },
                        color = ink,
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        stringResource(
                            when {
                                coach -> aiDescription(difficulty)
                                maiaActive -> R.string.maia_desc
                                else -> R.string.opponent_weak_desc
                            }
                        ),
                        color = ink.copy(alpha = 0.65f),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (coach) {
                Text(
                    stringResource(R.string.vscoach_description),
                    color = ink.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.bodySmall
                )
            }

            if (coach) {
                SectionCaption(stringResource(R.string.difficulty_label))
                SetupSegmented(
                    options = levels.map { difficultyLabel(it) },
                    selectedIndex = levels.indexOf(difficulty)
                ) { difficulty = levels[it] }
                Row(modifier = Modifier.fillMaxWidth()) {
                    levels.forEach {
                        Text(
                            "≈" + cc.skysparkle.matewave.data.ProfileStore.aiNominalElo(it),
                            color = ink.copy(alpha = if (it == difficulty) 0.8f else 0.45f),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else {
                SectionCaption(stringResource(R.string.opponent_level_label))
                Slider(
                    value = maiaElo.toFloat(),
                    onValueChange = { maiaElo = (it / OpponentLevel.STEP).roundToInt() * OpponentLevel.STEP },
                    valueRange = OpponentLevel.MIN_ELO.toFloat()..OpponentLevel.MAX_ELO.toFloat(),
                    steps = (OpponentLevel.MAX_ELO - OpponentLevel.MIN_ELO) / OpponentLevel.STEP - 1,
                    colors = SliderDefaults.colors(
                        thumbColor = ChessGreen,
                        activeTrackColor = ChessGreen,
                        inactiveTrackColor = ink.copy(alpha = 0.15f)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text("${OpponentLevel.MIN_ELO}", color = ink.copy(alpha = 0.45f), style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.weight(1f))
                    Text("${OpponentLevel.MAIA_MIN_ELO}", color = ink.copy(alpha = 0.45f), style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.weight(1f))
                    Text("${OpponentLevel.MAX_ELO}", color = ink.copy(alpha = 0.45f), style = MaterialTheme.typography.labelSmall)
                }
            }

            SectionCaption(
                stringResource(R.string.response_delay_label) + " · " +
                    if (delaySeconds == 0) stringResource(R.string.response_delay_off)
                    else stringResource(R.string.response_delay_value, delaySeconds)
            )
            Slider(
                value = delaySeconds.toFloat(),
                onValueChange = { delaySeconds = it.roundToInt() },
                valueRange = 0f..30f,
                steps = 29,
                colors = SliderDefaults.colors(
                    thumbColor = ChessGreen,
                    activeTrackColor = ChessGreen,
                    inactiveTrackColor = ink.copy(alpha = 0.15f)
                ),
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                stringResource(R.string.response_delay_hint),
                color = ink.copy(alpha = 0.45f),
                style = MaterialTheme.typography.bodySmall
            )

            SectionCaption(stringResource(R.string.your_color))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ColorChip(listOf(PieceColor.WHITE), stringResource(R.string.color_white), color == PieceColor.WHITE) { color = PieceColor.WHITE }
                ColorChip(listOf(PieceColor.BLACK), stringResource(R.string.color_black), color == PieceColor.BLACK) { color = PieceColor.BLACK }
                ColorChip(listOf(PieceColor.WHITE, PieceColor.BLACK), stringResource(R.string.color_random), color == null) { color = null }
            }

            SectionCaption(stringResource(R.string.time_control_label))
            TimeControlGrid(selected = timeControl, onSelect = { timeControl = it })
        }
    }
}

private fun aiDescription(d: AiDifficulty): Int = when (d) {
    AiDifficulty.EASY -> R.string.ai_desc_easy
    AiDifficulty.MEDIUM -> R.string.ai_desc_medium
    AiDifficulty.HARD -> R.string.ai_desc_hard
    AiDifficulty.EXPERT -> R.string.ai_desc_expert
}

@Composable
private fun ColorChip(kings: List<PieceColor>, text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(if (selected) ChessGreen.copy(alpha = 0.35f) else ink.copy(alpha = 0.10f))
            .border(1.dp, if (selected) ChessGreen else PanelBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // The king from the board's own piece set; random is half white, half black
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(Color(0xFF9AA0A8)),
            contentAlignment = Alignment.Center
        ) {
            val set = PieceSetState.current
            kings.forEachIndexed { i, king ->
                Image(
                    painter = painterResource(set.res(PieceType.KING, king)),
                    contentDescription = null,
                    modifier = Modifier
                        .size(20.dp)
                        .then(if (kings.size > 1) Modifier.halfOf(left = i == 0) else Modifier)
                )
            }
        }
        Text(text, color = ink, style = MaterialTheme.typography.bodySmall)
    }
}

/** Draws only the left or the right half, for the half-white, half-black king. */
private fun Modifier.halfOf(left: Boolean): Modifier = drawWithContent {
    val mid = size.width / 2f
    clipRect(left = if (left) 0f else mid, right = if (left) mid else size.width) {
        this@drawWithContent.drawContent()
    }
}

