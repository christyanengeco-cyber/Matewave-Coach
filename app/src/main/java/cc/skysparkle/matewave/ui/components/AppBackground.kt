package cc.skysparkle.matewave.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cc.skysparkle.matewave.R
import cc.skysparkle.matewave.ui.theme.AppBackground
import cc.skysparkle.matewave.ui.theme.AppThemeState
import cc.skysparkle.matewave.ui.theme.ChessGreen
import cc.skysparkle.matewave.ui.theme.Lime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

private object BackgroundAssetCache {
    @Volatile private var bitmap: ImageBitmap? = null

    fun cached(): ImageBitmap? = bitmap

    fun load(context: Context): ImageBitmap? {
        bitmap?.let { return it }
        synchronized(this) {
            bitmap?.let { return it }
            val metrics = context.resources.displayMetrics
            val target = maxOf(metrics.widthPixels, metrics.heightPixels).coerceAtLeast(1)

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, R.drawable.bg_forest, bounds)

            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / sample > target * 2) sample *= 2

            val options = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
            }
            val decoded = runCatching {
                BitmapFactory.decodeResource(context.resources, R.drawable.bg_forest, options)
                    ?.asImageBitmap()
            }.getOrNull()
            bitmap = decoded
            return decoded
        }
    }
}

/** Slight green cast so the grey mist matches the accent colours. */
private val ForestTint = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            0.80f, 0f, 0f, 0f, 0f,
            0f, 0.95f, 0f, 0f, 6f,
            0f, 0f, 0.85f, 0f, 2f,
            0f, 0f, 0f, 1f, 0f
        )
    )
)

/** For the other styles the forest turns almost grey, so it never fights their colours. */
private val NeutralForestTint = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.12f) })

/**
 * The Matewave waves across the lower half of the screen, one fading into the next.
 * Cached per size by [drawWithCache]; only the colours change with the style.
 */
private fun wavePaths(width: Float, height: Float, lines: Int): List<Path> {
    val amplitude = height * 0.012f
    val wavelength = width * 0.85f
    val gap = height * 0.42f / lines
    val step = 6f
    return List(lines) { i ->
        val baseY = height * 0.55f + gap * i
        val phase = i * 0.55f
        Path().apply {
            var x = 0f
            moveTo(x, baseY + amplitude * sin(phase))
            while (x <= width) {
                x += step
                lineTo(x, baseY + amplitude * sin(2f * PI.toFloat() * x / wavelength + phase))
            }
        }
    }
}

/**
 * The misty chess forest under the style's aurora: the artwork is veiled by a deep
 * vertical shade, lit by two soft glows, crossed by the Matewave waves and finally
 * vignetted, so the content in the middle stays the brightest thing on screen.
 */
@Composable
fun AppBackdrop() {
    val context = LocalContext.current
    var bitmap by remember { mutableStateOf(BackgroundAssetCache.cached()) }

    LaunchedEffect(Unit) {
        if (bitmap == null) {
            bitmap = withContext(Dispatchers.IO) { BackgroundAssetCache.load(context) }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(AppBackground)) {
        bitmap?.let { image ->
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                colorFilter = if (AppThemeState.palette.greenBackdrop) ForestTint else NeutralForestTint
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawWithCache {
                    val shade = Brush.verticalGradient(
                        0.00f to AppBackground.copy(alpha = 0.68f),
                        0.30f to AppBackground.copy(alpha = 0.80f),
                        0.62f to AppBackground.copy(alpha = 0.90f),
                        1.00f to AppBackground.copy(alpha = 0.96f)
                    )
                    val aurora = Brush.radialGradient(
                        colors = listOf(ChessGreen.copy(alpha = 0.18f), ChessGreen.copy(alpha = 0f)),
                        center = Offset(size.width * 0.85f, size.height * 0.05f),
                        radius = size.maxDimension * 0.6f
                    )
                    val ember = Brush.radialGradient(
                        colors = listOf(Lime.copy(alpha = 0.09f), Lime.copy(alpha = 0f)),
                        center = Offset(0f, size.height * 0.85f),
                        radius = size.maxDimension * 0.5f
                    )
                    val vignette = Brush.radialGradient(
                        colors = listOf(Color.Transparent, AppBackground.copy(alpha = 0.6f)),
                        center = Offset(size.width * 0.5f, size.height * 0.42f),
                        radius = size.maxDimension * 0.8f
                    )
                    val waves = wavePaths(size.width, size.height, lines = 5)
                    val waveStroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                    val waveColor = ChessGreen.copy(alpha = 0.06f)
                    onDrawBehind {
                        drawRect(shade)
                        drawRect(aurora)
                        drawRect(ember)
                        waves.forEachIndexed { i, path ->
                            drawPath(
                                path,
                                color = waveColor.copy(alpha = waveColor.alpha * (1f - i * 0.18f)),
                                style = waveStroke
                            )
                        }
                        drawRect(vignette)
                    }
                }
        )
    }
}
