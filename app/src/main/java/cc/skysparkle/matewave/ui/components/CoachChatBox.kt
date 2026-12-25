package cc.skysparkle.matewave.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.coach.CoachChatMessage
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink
import cc.skysparkle.matewave.ui.theme.whiteOutlinedTextFieldColors

/**
 * Scrollable coach chat: bubbles, thinking indicator and the question field. Shows the latest
 * message first; older ones stay reachable by scrolling up.
 */
@Composable
fun CoachChatBox(
    chat: List<CoachChatMessage>,
    busy: Boolean,
    placeholder: String,
    onAsk: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var draft by remember { mutableStateOf("") }
    val chatScroll = rememberScrollState()
    LaunchedEffect(chat.size, busy) {
        withFrameNanos { }
        chatScroll.animateScrollTo(chatScroll.maxValue)
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (chat.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(chatScroll),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (message in chat) {
                    val bubbleColor = if (message.fromUser) ChessGreen.copy(alpha = 0.25f) else Surface2
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(bubbleColor)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            message.text,
                            color = ink,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
        if (busy) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CircularProgressIndicator(color = ChessGreen, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                Text(
                    stringResource(R.string.coach_chat_thinking),
                    color = ink.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        placeholder,
                        color = ink.copy(alpha = 0.35f),
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                textStyle = MaterialTheme.typography.bodySmall,
                maxLines = 3,
                colors = whiteOutlinedTextFieldColors()
            )
            IconButton(
                onClick = {
                    val question = draft.trim()
                    if (question.isNotEmpty()) {
                        draft = ""
                        onAsk(question)
                    }
                },
                enabled = draft.isNotBlank() && !busy
            ) {
                AppIcon(
                    R.drawable.ic_send,
                    size = 22.dp,
                    tint = if (draft.isNotBlank() && !busy) ChessGreen else ink.copy(alpha = 0.3f),
                    contentDescription = stringResource(R.string.coach_chat_send)
                )
            }
        }
    }
}
