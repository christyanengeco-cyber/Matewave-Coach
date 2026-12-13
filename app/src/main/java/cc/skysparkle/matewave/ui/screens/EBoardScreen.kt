package cc.skysparkle.matewave.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import cc.skysparkle.matewave.eboard.EBoardStatus
import cc.skysparkle.matewave.eboard.EBoardSync
import cc.skysparkle.matewave.engine.Board
import cc.skysparkle.matewave.network.AppPermissions
import cc.skysparkle.matewave.ui.components.AppIcon
import cc.skysparkle.matewave.ui.components.ButtonIcon
import cc.skysparkle.matewave.ui.components.GlassButton
import cc.skysparkle.matewave.ui.components.GlassCard
import cc.skysparkle.matewave.ui.components.GlassOutlinedButton
import cc.skysparkle.matewave.ui.components.GlassScaffold
import cc.skysparkle.matewave.ui.components.SetupSectionLabel
import cc.skysparkle.matewave.ui.components.rememberPermissionRequester
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.PanelBorder
import cc.skysparkle.matewave.ui.theme.Surface1
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink

/**
 * Connects an electronic chessboard: Chessnut, Millennium (ChessLink) or DGT Pegasus. Once
 * connected, moves made on it are played in games against the AI, on one phone, in puzzles and
 * on Lichess, and its LEDs show the other side's moves.
 */
@Composable
fun EBoardScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val status by EBoardManager.status.collectAsState()
    val found by EBoardManager.found.collectAsState()
    val name by EBoardManager.connectedName.collectAsState()
    val reading by EBoardManager.reading.collectAsState()
    var leds by remember { mutableStateOf(EBoardManager.ledsEnabled(context)) }
    val remembered = remember(status) { EBoardManager.remembered(context) }

    val enableBluetooth = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    val requestPermissions = rememberPermissionRequester(
        permissions = AppPermissions.nearby,
        rationaleTitle = stringResource(R.string.eboard_permission_title),
        rationaleText = stringResource(R.string.eboard_permission_text),
        onResult = { granted ->
            if (!granted) return@rememberPermissionRequester
            if (!EBoardManager.bluetoothOn(context)) {
                runCatching { enableBluetooth.launch(android.content.Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_ENABLE)) }
            } else {
                EBoardManager.startScan(context)
            }
        }
    )
    DisposableEffect(Unit) { onDispose { EBoardManager.stopScan(context) } }

    GlassScaffold(title = stringResource(R.string.eboard_title), onBack = onBack) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).background(ChessGreen.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center
                ) { AppIcon(R.drawable.ic_eboard, size = 24.dp, tint = ChessGreen) }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        when (status) {
                            EBoardStatus.CONNECTED -> stringResource(R.string.eboard_connected_to, name ?: "")
                            EBoardStatus.CONNECTING -> stringResource(R.string.eboard_connecting)
                            EBoardStatus.SCANNING -> stringResource(R.string.eboard_scanning)
                            EBoardStatus.FAILED -> stringResource(R.string.eboard_failed)
                            EBoardStatus.OFF -> stringResource(R.string.eboard_not_connected)
                        },
                        color = ink, style = MaterialTheme.typography.titleMedium
                    )
                    if (status == EBoardStatus.CONNECTED) {
                        val inStart = reading?.let { EBoardSync.matches(Board.startPosition(), it) } == true
                        Text(
                            stringResource(if (inStart) R.string.eboard_ready else R.string.eboard_reading),
                            color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (status == EBoardStatus.SCANNING || status == EBoardStatus.CONNECTING) {
                    CircularProgressIndicator(color = ink, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                }
            }
            if (status == EBoardStatus.CONNECTED) {
                reading?.let { MiniBoard(it.occupied) }
            }
        }

        if (status == EBoardStatus.CONNECTED) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.eboard_leds), color = ink, style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.eboard_leds_hint), color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = leds, onCheckedChange = { leds = it; EBoardManager.setLedsEnabled(context, it) })
            }
            GlassOutlinedButton(onClick = { EBoardManager.disconnect() }, modifier = Modifier.fillMaxWidth()) {
                ButtonIcon(R.drawable.ic_close)
                Text(stringResource(R.string.eboard_disconnect), color = ink)
            }
        } else {
            GlassButton(onClick = requestPermissions, modifier = Modifier.fillMaxWidth(), enabled = status != EBoardStatus.SCANNING) {
                ButtonIcon(R.drawable.ic_bluetooth_searching)
                Text(stringResource(R.string.eboard_search), style = MaterialTheme.typography.titleMedium)
            }
            remembered?.let { r ->
                GlassOutlinedButton(onClick = { EBoardManager.connect(context, r) }, modifier = Modifier.fillMaxWidth()) {
                    ButtonIcon(R.drawable.ic_bluetooth)
                    Text(stringResource(R.string.eboard_reconnect, r.kind), color = ink)
                }
            }
        }

        if (found.isNotEmpty() && status != EBoardStatus.CONNECTED) {
            SetupSectionLabel(stringResource(R.string.eboard_found))
            for (b in found) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Surface1)
                        .border(1.dp, PanelBorder, RoundedCornerShape(16.dp))
                        .clickable { EBoardManager.connect(context, b) }
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppIcon(R.drawable.ic_eboard, size = 20.dp, tint = ChessGreen)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(b.kind, color = ink, style = MaterialTheme.typography.titleSmall)
                        Text(b.name, color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
                    }
                    AppIcon(R.drawable.ic_chevron_right, size = 20.dp, tint = ink.copy(alpha = 0.5f))
                }
            }
        }

        SetupSectionLabel(stringResource(R.string.eboard_supported))
        for (line in listOf(R.string.eboard_support_chessnut, R.string.eboard_support_millennium, R.string.eboard_support_pegasus)) {
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 2.dp)) {
                AppIcon(R.drawable.ic_approve, size = 16.dp, tint = ChessGreen)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(line), color = ink.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(stringResource(R.string.eboard_how), color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
    }
}

/** The squares the board sees as taken, so the player can check every piece is read. */
@Composable
private fun MiniBoard(occupied: BooleanArray) {
    Column(modifier = Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (rank in 7 downTo 0) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                for (file in 0 until 8) {
                    val sq = rank * 8 + file
                    Box(
                        Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if ((rank + file) % 2 == 0) Surface2 else Surface2.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (occupied[sq]) Box(Modifier.size(10.dp).clip(CircleShape).background(Color.White))
                    }
                }
            }
        }
    }
}
