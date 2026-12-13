package cc.skysparkle.matewave.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.data.ProfileStore
import cc.skysparkle.matewave.lessons.LearnPath
import cc.skysparkle.matewave.lessons.LearnSection
import cc.skysparkle.matewave.lessons.LessonNode
import cc.skysparkle.matewave.lessons.LessonProgress
import cc.skysparkle.matewave.lessons.NodeState
import cc.skysparkle.matewave.lessons.OpeningNode
import cc.skysparkle.matewave.lessons.PathNode
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.ButtonIcon
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink
import cc.skysparkle.matewave.viewmodel.OpeningStudyViewModel

private fun sectionColor(section: LearnSection): Color = when (section) {
    LearnSection.PLAY -> Color(0xFF3DDC84)
    LearnSection.BEGINNER -> Color(0xFF4FA3FF)
    LearnSection.INTERMEDIATE -> Color(0xFFFFA64D)
    LearnSection.ADVANCED -> Color(0xFFB36BFF)
}

/** The decorative piece beside each section header, growing in strength with the level. */
private fun sectionPiece(section: LearnSection): Int = when (section) {
    LearnSection.PLAY -> R.drawable.path_piece_pawn
    LearnSection.BEGINNER -> R.drawable.path_piece_knight
    LearnSection.INTERMEDIATE -> R.drawable.path_piece_rook
    LearnSection.ADVANCED -> R.drawable.path_piece_queen
}

private fun sectionTitle(section: LearnSection): Int = when (section) {
    LearnSection.PLAY -> R.string.learn_section_play
    LearnSection.BEGINNER -> R.string.learn_section_beginner
    LearnSection.INTERMEDIATE -> R.string.learn_section_intermediate
    LearnSection.ADVANCED -> R.string.learn_section_advanced
}

/** One scrolling learning path: Learn to play, Beginner, Intermediate, Advanced. */
@Composable
fun LearnScreen(
    studyViewModel: OpeningStudyViewModel,
    onBack: () -> Unit,
    onOpenLesson: (String) -> Unit,
    onOpenTrainer: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { studyViewModel.init(context) }
    val overview by studyViewModel.overview.collectAsState()
    // Read again each time this screen is shown, so a lesson finished just now gets its check.
    val completed = remember { LessonProgress.completed(context) }
    val start = remember {
        val profile = ProfileStore.get()
        LearnPath.startSection(profile.elo, profile.levelChosen)
    }
    // Built once the courses are read: a path built without them first would reflow and jump.
    val nodes = remember(overview, completed) {
        if (overview.loaded) LearnPath.build(completed, overview.courses, start) else emptyList()
    }
    val nextLesson = remember(nodes) { LearnPath.nextLesson(nodes) }
    val due = overview.dueCards

    // Finished steps open new piece sets; a set opened just now is announced once.
    var unlocked by remember { androidx.compose.runtime.mutableStateOf<List<cc.skysparkle.matewave.settings.PieceSet>>(emptyList()) }
    LaunchedEffect(nodes) {
        if (overview.courses.isNotEmpty()) {
            val done = nodes.count { it.state == NodeState.DONE }
            val opened = cc.skysparkle.matewave.settings.PieceSetRewards.update(context, done)
            if (opened.isNotEmpty()) unlocked = opened
        }
    }

    val scroll = rememberScrollState()
    var currentY by remember { mutableIntStateOf(-1) }
    var scrolled by remember { mutableIntStateOf(0) }
    LaunchedEffect(currentY) {
        if (currentY >= 0 && scrolled == 0) {
            scrolled = 1
            scroll.scrollTo((currentY - 220).coerceAtLeast(0))
        }
    }
    // The path shows up already scrolled to the current step, instead of jumping there.
    val hasCurrent = nodes.any { it.state == NodeState.CURRENT }
    val pathAlpha by androidx.compose.animation.core.animateFloatAsState(
        if (nodes.isNotEmpty() && (scrolled == 1 || !hasCurrent)) 1f else 0f,
        label = "path"
    )

    val lockedToast = stringResource(R.string.study_locked_toast, overview.learning?.course?.name.orEmpty())

    Box(Modifier.fillMaxSize()) {
        // The diamond pattern behind the whole path
        Image(
            painter = painterResource(R.drawable.learn_path_background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        GlassScaffold(
            title = stringResource(R.string.learn_title),
            onBack = onBack,
            scrollState = scroll,
            bottomBar = {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // When reviews are waiting, Review is the main button so spaced repetition is not forgotten.
                    val reviewButton: @Composable (Boolean) -> Unit = { main ->
                        val action: () -> Unit = { if (studyViewModel.reviewNext()) onOpenTrainer() }
                        val label = if (due > 0) stringResource(R.string.learn_review_count, due) else stringResource(R.string.study_review_button)
                        if (main) {
                            GlassButton(onClick = action, modifier = Modifier.weight(1f)) {
                                ButtonIcon(R.drawable.ic_review)
                                Text(label, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                            }
                        } else {
                            GlassOutlinedButton(onClick = action, enabled = due > 0, modifier = Modifier.weight(1f)) {
                                ButtonIcon(R.drawable.ic_review, tint = ink)
                                Text(label, color = ink, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    val lessonButton: @Composable (Boolean) -> Unit = { main ->
                        val action: () -> Unit = { nextLesson?.let { onOpenLesson(it.id) } }
                        val label = stringResource(if (nextLesson != null) R.string.learn_next_lesson else R.string.learn_all_lessons_done)
                        if (main) {
                            GlassButton(onClick = action, enabled = nextLesson != null, modifier = Modifier.weight(1f)) {
                                ButtonIcon(R.drawable.ic_next)
                                Text(label, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                            }
                        } else {
                            GlassOutlinedButton(onClick = action, enabled = nextLesson != null, modifier = Modifier.weight(1f)) {
                                ButtonIcon(R.drawable.ic_next, tint = ink)
                                Text(label, color = ink, maxLines = 1, style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                    if (due > 0) {
                        reviewButton(true)
                        lessonButton(false)
                    } else {
                        lessonButton(true)
                        reviewButton(false)
                    }
                }
            }
        ) {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = pathAlpha },
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                NextRewardLine()
                var lastSection: LearnSection? = null
                var column = 0
                nodes.forEach { node ->
                    if (node.section != lastSection) {
                        lastSection = node.section
                        column = 0
                        SectionBanner(node.section)
                    }
                    val isCurrent = node.state == NodeState.CURRENT
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isCurrent) Modifier.onGloballyPositioned { currentY = it.positionInParent().y.toInt() } else Modifier
                            ),
                        contentAlignment = when (column % 4) {
                            1 -> Alignment.CenterEnd
                            3 -> Alignment.CenterStart
                            else -> Alignment.Center
                        }
                    ) {
                        PathTile(
                            node = node,
                            onClick = {
                                when (node) {
                                    is LessonNode -> onOpenLesson(node.lesson.id)
                                    is OpeningNode -> {
                                        if (studyViewModel.open(node.info.course)) {
                                            onOpenTrainer()
                                        } else {
                                            Toast.makeText(context, lockedToast, Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        )
                    }
                    column++
                }
            }
        }
    }

    unlocked.firstOrNull()?.let { set ->
        cc.skysparkle.matewave.ui.components.AppDialog(
            onDismissRequest = { unlocked = unlocked.drop(1) },
            title = stringResource(R.string.reward_title),
            actions = {
                cc.skysparkle.matewave.ui.components.DialogAction(
                    stringResource(R.string.reward_later), { unlocked = unlocked.drop(1) }, color = ink.copy(alpha = 0.75f)
                )
                cc.skysparkle.matewave.ui.components.DialogAction(stringResource(R.string.reward_use), {
                    cc.skysparkle.matewave.settings.PieceSetState.select(context, set)
                    unlocked = unlocked.drop(1)
                })
            }
        ) {
            cc.skysparkle.matewave.ui.components.DialogText(stringResource(R.string.reward_text, stringResource(set.titleRes)))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    cc.skysparkle.matewave.engine.PieceType.KING to cc.skysparkle.matewave.engine.PieceColor.WHITE,
                    cc.skysparkle.matewave.engine.PieceType.QUEEN to cc.skysparkle.matewave.engine.PieceColor.BLACK,
                    cc.skysparkle.matewave.engine.PieceType.KNIGHT to cc.skysparkle.matewave.engine.PieceColor.WHITE,
                    cc.skysparkle.matewave.engine.PieceType.PAWN to cc.skysparkle.matewave.engine.PieceColor.BLACK
                ).forEach { (type, color) ->
                    Image(
                        painter = painterResource(set.res(type, color)),
                        contentDescription = null,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }
        }
    }
}

/** How far the next piece set is: a small reward to aim for on the path. */
@Composable
private fun NextRewardLine() {
    val next = cc.skysparkle.matewave.settings.PieceSetRewards.nextLocked() ?: return
    val left = next.stepsToUnlock - cc.skysparkle.matewave.settings.PieceSetRewards.stepsDone
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Surface2)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Image(
            painter = painterResource(next.res(cc.skysparkle.matewave.engine.PieceType.KNIGHT, cc.skysparkle.matewave.engine.PieceColor.WHITE)),
            contentDescription = null,
            modifier = Modifier.size(36.dp)
        )
        Text(
            stringResource(R.string.reward_next, stringResource(next.titleRes), left),
            color = ink,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SectionBanner(section: LearnSection) {
    val color = sectionColor(section)
    Box(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(color)
                .padding(start = 16.dp, end = 84.dp, top = 12.dp, bottom = 12.dp)
        ) {
            Text(stringResource(sectionTitle(section)), color = OnAccent, style = MaterialTheme.typography.titleMedium)
        }
        // The piece stands on the banner and rises above it
        Image(
            painter = painterResource(sectionPiece(section)),
            contentDescription = null,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp)
                .size(72.dp)
        )
    }
}

@Composable
private fun PathTile(node: PathNode, onClick: () -> Unit) {
    val color = sectionColor(node.section)
    val locked = node.state == NodeState.LOCKED
    val title = when (node) {
        is LessonNode -> stringResource(node.lesson.titleRes)
        is OpeningNode -> node.info.course.name
    }
    val icon = when {
        locked -> R.drawable.ic_encrypted
        node.state == NodeState.DONE -> R.drawable.ic_approve
        node is LessonNode && node.lesson.practice -> R.drawable.ic_puzzle
        node is LessonNode -> R.drawable.ic_study
        else -> R.drawable.ic_book
    }
    val filled = node.state == NodeState.DONE || node.state == NodeState.CURRENT
    Column(
        modifier = Modifier.widthIn(max = 150.dp).alpha(if (locked) 0.55f else 1f),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(if (node.state == NodeState.CURRENT) 76.dp else 64.dp)
                .clip(CircleShape)
                .background(if (filled) color else Surface2)
                .border(
                    BorderStroke(if (node.state == NodeState.CURRENT) 4.dp else 2.dp, if (node.state == NodeState.CURRENT) ink else color),
                    CircleShape
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            AppIcon(icon, size = 30.dp, tint = if (filled) OnAccent else ink)
        }
        Text(
            title,
            color = ink,
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}
