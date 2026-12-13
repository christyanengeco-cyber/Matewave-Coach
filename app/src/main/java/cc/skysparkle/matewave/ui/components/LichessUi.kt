package cc.skysparkle.matewave.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.lichess.LichessUser
import cc.skysparkle.matewave.lichess.RatingSeries
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.Lime
import cc.skysparkle.matewave.ui.theme.OnAccent
import cc.skysparkle.matewave.ui.theme.PanelBorder
import cc.skysparkle.matewave.ui.theme.Surface2
import cc.skysparkle.matewave.ui.theme.ink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Lichess has no profile pictures; a player's flair (a small emoji picture) stands in for one. */
internal object LichessFlairs {
    private val memory = HashMap<String, ImageBitmap>()
    private val SAFE = Regex("[a-z0-9.-]{1,60}")

    // Where lichess.org itself loads flairs from (the flair collection, and the site's assets).
    private val SOURCES = listOf(
        "https://lichess1.org/assets/lifat/flair/img/",
        "https://lichess1.org/assets/flair/img/"
    )

    private fun fetch(url: String): ByteArray? = runCatching {
        val conn = URL(url).openConnection() as HttpsURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 8_000
        try {
            if (conn.responseCode != 200) return@runCatching null
            conn.inputStream.use { it.readBytes() }.takeIf { it.size in 1..256 * 1024 }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private val userFlairs = HashMap<String, String?>()

    /** The flair of a Lichess player, looked up once per name. */
    suspend fun flairOf(context: Context, username: String): String? {
        val key = username.lowercase()
        synchronized(userFlairs) { if (userFlairs.containsKey(key)) return userFlairs[key] }
        val own = cc.skysparkle.matewave.lichess.LichessAccount.user.value
        val flair = if (own != null && own.username.lowercase() == key) {
            own.flair
        } else {
            runCatching { cc.skysparkle.matewave.lichess.LichessClient.user(context, username).flair }.getOrElse { return null }
        }
        synchronized(userFlairs) { userFlairs[key] = flair }
        return flair
    }

    suspend fun load(context: Context, flair: String): ImageBitmap? {
        if (!SAFE.matches(flair)) return null
        synchronized(memory) { memory[flair]?.let { return it } }
        val bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "lichess_flair").apply { mkdirs() }
                val file = File(dir, "$flair.webp")
                if (!file.exists()) {
                    val bytes = SOURCES.firstNotNullOfOrNull { base -> fetch("$base$flair.webp") } ?: return@runCatching null
                    file.writeBytes(bytes)
                }
                BitmapFactory.decodeFile(file.path)?.asImageBitmap()
            }.getOrNull()
        }
        // A failed download is tried again next time; only pictures are remembered.
        if (bitmap != null) synchronized(memory) { memory[flair] = bitmap }
        return bitmap
    }
}

/**
 * A round picture for a player: their own photo when there is one, otherwise their Lichess flair,
 * otherwise the first letter of the name.
 */
@Composable
fun PlayerAvatar(
    name: String,
    size: Dp,
    flair: String? = null,
    photoBase64: String? = null,
    modifier: Modifier = Modifier,
    /** Look the flair up on Lichess by [name] when none is given. */
    lookUp: Boolean = false
) {
    if (photoBase64 != null) {
        cc.skysparkle.matewave.ui.screens.AvatarCircle(base64 = photoBase64, size = size, modifier = modifier)
        return
    }
    val context = LocalContext.current
    var image by remember(flair, name) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(flair, name, lookUp) {
        val f = flair ?: if (lookUp && name.isNotBlank() && name != "?") LichessFlairs.flairOf(context, name) else null
        if (f != null) image = LichessFlairs.load(context, f)
    }
    Box(
        modifier = modifier.size(size).clip(CircleShape).background(Surface2).border(2.dp, PanelBorder, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        val img = image
        if (img != null) {
            Image(bitmap = img, contentDescription = null, modifier = Modifier.size(size * 0.62f))
        } else {
            Text(
                name.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?",
                color = ink,
                style = if (size >= 40.dp) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
internal fun perfName(key: String): String = when (key) {
    "bullet" -> stringResource(R.string.time_cat_bullet)
    "blitz" -> stringResource(R.string.time_cat_blitz)
    "rapid" -> stringResource(R.string.time_cat_rapid)
    "classical" -> stringResource(R.string.time_cat_classical)
    "correspondence" -> stringResource(R.string.lichess_perf_correspondence)
    "puzzle" -> stringResource(R.string.lichess_perf_puzzle)
    else -> key
}

/** The player's Lichess ratings, one chip per kind of game they have played. */
@Composable
fun LichessRatingChips(user: LichessUser) {
    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (key in LichessUser.SHOWN_PERFS) {
            val perf = user.rating(key) ?: continue
            if (perf.games == 0 && key != "puzzle") continue
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Surface2)
                    .border(1.dp, PanelBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(perfName(key), color = ink.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(if (perf.provisional) "${perf.rating}?" else "${perf.rating}", color = ink, style = MaterialTheme.typography.titleMedium)
                    if (perf.progress != 0) {
                        Spacer(Modifier.width(4.dp))
                        Text(
                            (if (perf.progress > 0) "+" else "") + perf.progress,
                            color = if (perf.progress > 0) ChessGreen else Color(0xFFFF6B6B),
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
    }
}

/** The rating over time for one kind of game, picked with the chips above the chart. */
@Composable
fun LichessRatingHistory(history: List<RatingSeries>) {
    val usable = history.filter { it.points.size >= 2 }
    var selected by remember(usable.size) { mutableStateOf(usable.maxByOrNull { it.points.size }?.name) }
    val series = usable.firstOrNull { it.name == selected } ?: usable.firstOrNull() ?: return
    GlassCard(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (s in usable) {
                val on = s.name == series.name
                Text(
                    historyName(s.name),
                    color = if (on) OnAccent else ink,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Lime else Surface2)
                        .clickable { selected = s.name }.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        val pts = series.points.takeLast(200)
        val minR = pts.minOf { it.second }
        val maxR = pts.maxOf { it.second }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${pts.last().second}", color = ink, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.width(8.dp))
            Text("$minR – $maxR", color = ink.copy(alpha = 0.55f), style = MaterialTheme.typography.bodySmall)
        }
        val line = Lime
        Canvas(modifier = Modifier.fillMaxWidth().height(120.dp).padding(top = 8.dp)) {
            val t0 = pts.first().first
            val t1 = pts.last().first
            val span = (t1 - t0).coerceAtLeast(1L).toFloat()
            val range = (maxR - minR).coerceAtLeast(10).toFloat()
            fun x(t: Long) = (t - t0) / span * size.width
            fun y(r: Int) = size.height - (r - minR) / range * size.height
            val path = Path()
            pts.forEachIndexed { i, (t, r) -> if (i == 0) path.moveTo(x(t), y(r)) else path.lineTo(x(t), y(r)) }
            drawPath(path, line, style = Stroke(width = 2.5.dp.toPx()))
            drawCircle(line, radius = 4.dp.toPx(), center = Offset(x(pts.last().first), y(pts.last().second)))
        }
    }
}

/** Lichess names its rating histories in English; the usual ones are shown in the app's words. */
@Composable
private fun historyName(name: String): String = when (name.lowercase()) {
    "bullet" -> perfName("bullet")
    "blitz" -> perfName("blitz")
    "rapid" -> perfName("rapid")
    "classical" -> perfName("classical")
    "correspondence" -> perfName("correspondence")
    "puzzles" -> perfName("puzzle")
    else -> name
}

/** The Lichess knight, tinted like the app's other icons. */
@Composable
fun LichessLogo(size: Dp, tint: Color = ink, modifier: Modifier = Modifier) {
    AppIcon(R.drawable.lichess_logo, size = size, tint = tint, modifier = modifier)
}
