package cc.skysparkle.matewave.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.eboard.EBoardManager
import cc.skysparkle.matewave.eboard.EBoardState
import cc.skysparkle.matewave.eboard.EBoardStatus
import cc.skysparkle.matewave.eboard.EBoardSync
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.engine.Move
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink
import kotlinx.coroutines.delay

/**
 * Ties the electronic board to a game on screen: a move made on the board is played in the app,
 * a move made by the other side lights its squares until it is made on the board, and a board
 * that differs from the screen is pointed out. Shows a short status line; nothing without a board.
 */
@Composable
fun EBoardBridge(board: Board, lastMove: Move?, canMove: Boolean, onMove: (Move) -> Unit) {
    val context = LocalContext.current
    val status by EBoardManager.status.collectAsState()
    val reading by EBoardManager.reading.collectAsState()
    LaunchedEffect(Unit) { EBoardManager.reconnect(context) }
    if (status != EBoardStatus.CONNECTED) return

    // The position before the last move, to tell "the other side's move is not on the board yet".
    val track = remember { PositionTrack(board) }
    track.update(board)
    var shown by remember { mutableStateOf<EBoardState>(EBoardState.InSync) }
    val leds = remember { EBoardManager.ledsEnabled(context) }

    LaunchedEffect(reading, board, canMove) {
        val r = reading ?: return@LaunchedEffect
        // Pieces in the hand pass over squares: wait for the board to settle.
        delay(350)
        val state = EBoardSync.compare(board, track.previous, lastMove, r, canMove)
        shown = state
        when (state) {
            is EBoardState.Played -> {
                EBoardManager.setLeds(emptySet())
                onMove(state.move)
            }
            is EBoardState.MakeMove -> if (leds) EBoardManager.setLeds(setOf(state.move.from, state.move.to))
            is EBoardState.Differs -> if (leds) EBoardManager.setLeds(if (state.squares.size <= 6) state.squares else emptySet())
            EBoardState.InSync -> EBoardManager.setLeds(emptySet())
        }
    }
    DisposableEffect(Unit) { onDispose { EBoardManager.setLeds(emptySet()) } }

    val (text, warn) = when (val s = shown) {
        EBoardState.InSync, is EBoardState.Played -> stringResource(R.string.eboard_in_sync) to false
        is EBoardState.MakeMove -> stringResource(
            R.string.eboard_make_move,
            Move.squareName(s.move.from) + "–" + Move.squareName(s.move.to)
        ) to false
        is EBoardState.Differs -> stringResource(
            R.string.eboard_differs,
            s.squares.sorted().take(6).joinToString(" ") { Move.squareName(it) }
        ) to true
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Surface2)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIcon(R.drawable.ic_eboard, size = 18.dp, tint = if (warn) Color(0xFFFFB04D) else ChessGreen)
        Spacer(Modifier.width(8.dp))
        Text(text, color = ink.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall)
    }
}

/** Remembers the position before the current one, without causing recomposition. */
private class PositionTrack(var current: Board) {
    var previous: Board? = null

    fun update(board: Board) {
        if (board !== current) {
            previous = current
            current = board
        }
    }
}
