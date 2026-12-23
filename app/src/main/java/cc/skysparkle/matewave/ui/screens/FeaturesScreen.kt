package cc.skysparkle.matewave.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.GlassCard
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.ink

private data class Feature(val icon: Int, val title: Int, val body: Int)

private val FEATURES = listOf(
    Feature(R.drawable.ic_play, R.string.features_play_title, R.string.features_play_body),
    Feature(R.drawable.ic_ai_app, R.string.features_ai_title, R.string.features_ai_body),
    Feature(R.drawable.ic_lightbulb, R.string.features_vscoach_title, R.string.features_vscoach_body),
    Feature(R.drawable.ic_friends, R.string.features_friends_title, R.string.features_friends_body),
    Feature(R.drawable.lichess_logo, R.string.features_lichess_title, R.string.features_lichess_body),
    Feature(R.drawable.ic_puzzle, R.string.features_puzzles_title, R.string.features_puzzles_body),
    Feature(R.drawable.ic_book, R.string.features_learn_title, R.string.features_learn_body),
    Feature(R.drawable.ic_review, R.string.features_coach_title, R.string.features_coach_body),
    Feature(R.drawable.ic_replay, R.string.features_arena_title, R.string.features_arena_body),
    Feature(R.drawable.ic_eboard, R.string.features_eboard_title, R.string.features_eboard_body),
    Feature(R.drawable.ic_palette, R.string.features_look_title, R.string.features_look_body),
    Feature(R.drawable.ic_backup, R.string.features_more_title, R.string.features_more_body)
)

/**
 * A reference of what the app can do and where to find it, opened from Settings. It is not the
 * first-run guide: it lists every feature, including the ones added after it.
 */
@Composable
fun FeaturesScreen(onBack: () -> Unit) {
    GlassScaffold(
        title = stringResource(R.string.features_title),
        onBack = onBack
    ) {
        Text(
            stringResource(R.string.features_intro),
            color = ink.copy(alpha = 0.7f),
            style = MaterialTheme.typography.bodyMedium
        )
        FEATURES.forEach { feature ->
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(ChessGreen.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        AppIcon(feature.icon, size = 20.dp)
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(
                        stringResource(feature.title),
                        color = ink,
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    stringResource(feature.body),
                    color = ink.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
