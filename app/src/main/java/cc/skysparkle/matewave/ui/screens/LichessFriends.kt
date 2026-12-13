package cc.skysparkle.matewave.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.lichess.LichessAccount
import cc.skysparkle.matewave.lichess.LichessFriend
import cc.skysparkle.matewave.ui.components.AppDialog
import cc.skysparkle.matewave.ui.components.DialogAction
import cc.skysparkle.matewave.ui.components.ListDivider
import cc.skysparkle.matewave.ui.components.ListGroup
import cc.skysparkle.matewave.ui.components.ListRow
import cc.skysparkle.matewave.ui.components.PlayerAvatar
import cc.skysparkle.matewave.ui.components.SectionCaption
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.Lime
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.ink
import kotlinx.coroutines.launch

/** Players followed on Lichess, in the friends list: challenge them, watch them, stop following. */
@Composable
internal fun LichessFollowing(list: List<LichessFriend>, onChallenge: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var opened by remember { mutableStateOf<LichessFriend?>(null) }

    SectionCaption("Lichess")
    ListGroup {
        list.forEachIndexed { index, f ->
            if (index > 0) ListDivider(inset = 68)
            val rating = f.user.mainRating()?.rating
            val status = when {
                f.playing -> stringResource(R.string.lichess_playing_now)
                f.online -> stringResource(R.string.lichess_online)
                else -> null
            }
            ListRow(
                title = f.user.username,
                subtitle = listOfNotNull(rating?.toString(), status).joinToString(" · ").ifEmpty { null },
                subtitleColor = if (f.online || f.playing) ChessGreen else ink.copy(alpha = 0.6f),
                leading = { PlayerAvatar(name = f.user.username, size = 40.dp, flair = f.user.flair) },
                trailing = {
                    Text(
                        stringResource(R.string.lichess_challenge_short),
                        color = OnAccent,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Lime)
                            .clickable { onChallenge(f.user.username) }
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                },
                onClick = { opened = f }
            )
        }
    }

    opened?.let { f ->
        AppDialog(
            onDismissRequest = { opened = null },
            title = f.user.username,
            actions = {
                DialogAction(stringResource(R.string.lichess_unfollow), {
                    opened = null
                    scope.launch { runCatching { LichessAccount.unfollow(context, f.user.username) } }
                }, color = ink.copy(alpha = 0.75f))
                val watchId = f.playingId
                DialogAction(
                    stringResource(if (watchId != null) R.string.lichess_watch else R.string.lichess_profile),
                    {
                        opened = null
                        val path = watchId ?: "@/${f.user.username}"
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://lichess.org/$path")))
                        }
                    }
                )
            }
        ) {
            cc.skysparkle.matewave.ui.components.LichessRatingChips(f.user)
        }
    }
}
