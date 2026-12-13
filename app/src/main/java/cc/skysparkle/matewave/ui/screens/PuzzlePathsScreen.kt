package cc.skysparkle.matewave.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.data.ProfileStore
import cc.skysparkle.matewave.puzzles.PuzzlePath
import cc.skysparkle.matewave.puzzles.PuzzlePaths
import cc.skysparkle.matewave.stats.Stats
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.ButtonIcon
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.PanelBorder
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink

/** Path colours, the same ones the learning path uses for its sections. */
internal fun pathColor(path: PuzzlePath): Color = when (path) {
    PuzzlePath.EASY -> Color(0xFF3DDC84)
    PuzzlePath.MEDIUM -> Color(0xFFFFA64D)
    PuzzlePath.HARD -> Color(0xFFB36BFF)
}

/**
 * Puzzles: a puzzle for your rating at the top, then three paths of 100 levels each. Every level
 * is one puzzle; solving it opens the next. The path scrolls to the current level.
 */
@Composable
fun PuzzlePathsScreen(
    onBack: () -> Unit,
    onRatedPuzzle: () -> Unit,
    onOpenLevel: (PuzzlePath, Int) -> Boolean
) {
    val context = LocalContext.current
    val elo = remember { cc.skysparkle.matewave.lichess.LichessTraining.puzzleRating() }
    val lichessRated = remember { cc.skysparkle.matewave.lichess.LichessAccount.username.value != null }
    var selectedKey by rememberSaveable {
        mutableStateOf(
            when {
                elo < 1000 -> PuzzlePath.EASY
                elo < 1400 -> PuzzlePath.MEDIUM
                else -> PuzzlePath.HARD
            }.key
        )
    }
    val selected = PuzzlePath.entries.first { it.key == selectedKey }
    // Read again whenever this screen is shown, so a level solved just now is ticked.
    val solved = remember { PuzzlePath.entries.associateWith { PuzzlePaths.solved(context, it) } }
    val totals = remember { PuzzlePath.entries.associateWith { PuzzlePaths.levelCount(context, it) } }

    val scroll = rememberScrollState()
    var currentY by remember(selectedKey) { mutableIntStateOf(-1) }
    // On opening the path appears already at the current level; switching paths glides there.
    var positioned by remember { mutableStateOf(false) }
    LaunchedEffect(currentY) {
        if (currentY < 0) return@LaunchedEffect
        val target = (currentY - 360).coerceAtLeast(0)
        if (positioned) {
            scroll.animateScrollTo(target)
        } else {
            scroll.scrollTo(target)
            positioned = true
        }
    }
    val levelsAlpha by androidx.compose.animation.core.animateFloatAsState(if (positioned) 1f else 0f, label = "levels")

    val lockedText = stringResource(R.string.puzzle_level_locked)

    Box(Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.learn_path_background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        GlassScaffold(
            title = stringResource(R.string.puzzles_title),
            onBack = onBack,
            scrollState = scroll
        ) {
            GlassButton(onClick = onRatedPuzzle, modifier = Modifier.fillMaxWidth()) {
                ButtonIcon(R.drawable.ic_puzzle)
                Text(
                    // The number is the Lichess puzzle rating; without Lichess there is only the level.
                    if (lichessRated) stringResource(R.string.puzzle_rated_button, elo) else stringResource(R.string.puzzle_level_button),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1
                )
            }
            Text(
                stringResource(R.string.puzzle_solved_count, Stats.solvedPuzzles().size),
                color = ink.copy(alpha = 0.55f),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PuzzlePath.entries.forEach { path ->
                    PathChoice(
                        path = path,
                        solved = solved[path] ?: 0,
                        total = totals[path] ?: 0,
                        selected = path == selected,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedKey = path.key }
                    )
                }
            }

            PathBanner(selected)

            val done = solved[selected] ?: 0
            val total = totals[selected] ?: 0
            for (level in 1..total) {
                val state = when {
                    level <= done -> LevelState.DONE
                    level == done + 1 -> LevelState.CURRENT
                    else -> LevelState.LOCKED
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = if (done >= total) 1f else levelsAlpha }
                        .then(
                            if (state == LevelState.CURRENT) {
                                Modifier.onGloballyPositioned { currentY = it.positionInParent().y.toInt() }
                            } else Modifier
                        ),
                    // The same winding line as the learning path
                    contentAlignment = when ((level - 1) % 4) {
                        1 -> Alignment.CenterEnd
                        3 -> Alignment.CenterStart
                        else -> Alignment.Center
                    }
                ) {
                    LevelTile(level, state, pathColor(selected)) {
                        if (state == LevelState.LOCKED || !onOpenLevel(selected, level)) {
                            Toast.makeText(context, lockedText, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
    }
}

private enum class LevelState { DONE, CURRENT, LOCKED }

/** One of the three paths: its piece, name and how many levels are solved. */
@Composable
private fun PathChoice(
    path: PuzzlePath,
    solved: Int,
    total: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val color = pathColor(path)
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) color.copy(alpha = 0.18f) else Surface2)
            .border(if (selected) 2.dp else 1.dp, if (selected) color else PanelBorder, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(painter = painterResource(path.pieceRes), contentDescription = null, modifier = Modifier.size(44.dp))
        Text(stringResource(path.titleRes), color = ink, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Text(
            stringResource(R.string.puzzle_path_progress, solved, total),
            color = if (selected) color else ink.copy(alpha = 0.55f),
            style = MaterialTheme.typography.labelMedium
        )
    }
}

/** The coloured banner at the start of a path, with its piece standing on it. */
@Composable
private fun PathBanner(path: PuzzlePath) {
    val color = pathColor(path)
    Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(color)
                .padding(start = 16.dp, end = 84.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Text(stringResource(path.titleRes), color = OnAccent, style = MaterialTheme.typography.titleMedium)
            Text(stringResource(path.rangeRes), color = OnAccent.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
        }
        Image(
            painter = painterResource(path.pieceRes),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp)
                .size(72.dp)
        )
    }
}

/** A level on the path: a tick when solved, its number when open, a lock until then. */
@Composable
private fun LevelTile(level: Int, state: LevelState, color: Color, onClick: () -> Unit) {
    val current = state == LevelState.CURRENT
    val filled = state != LevelState.LOCKED
    Box(
        modifier = Modifier
            .alpha(if (state == LevelState.LOCKED) 0.55f else 1f)
            .size(if (current) 76.dp else 64.dp)
            .clip(CircleShape)
            .background(if (filled) color else Surface2)
            .border(BorderStroke(if (current) 4.dp else 2.dp, if (current) ink else color), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        when (state) {
            LevelState.DONE -> AppIcon(R.drawable.ic_approve, size = 30.dp, tint = OnAccent)
            LevelState.CURRENT -> Text(level.toString(), color = OnAccent, style = MaterialTheme.typography.titleLarge)
            LevelState.LOCKED -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AppIcon(R.drawable.ic_encrypted, size = 18.dp, tint = ink)
                Text(level.toString(), color = ink, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
