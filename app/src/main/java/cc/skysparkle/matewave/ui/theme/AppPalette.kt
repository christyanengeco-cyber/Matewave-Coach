package cc.skysparkle.matewave.ui.theme

import android.content.Context
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import cc.skysparkle.matewave.R

/** The colours every screen is drawn with. The app stays dark in every style. */
data class AppPalette(
    /** Highlights, selected states, progress. */
    val accent: Color,
    /** The one main action on a screen. */
    val action: Color,
    /** Text and icons on top of [accent] or [action]. */
    val onAccent: Color,
    val background: Color,
    val surface1: Color,
    val surface2: Color,
    /** The forest backdrop keeps its green cast only with the original colours. */
    val greenBackdrop: Boolean = false
)

enum class AppStyle(val titleRes: Int) {
    MATEWAVE(R.string.app_style_matewave),
    LAVENDER(R.string.app_style_lavender),
    PEACH(R.string.app_style_peach),
    MINT(R.string.app_style_mint),
    SKY(R.string.app_style_sky),
    DEVICE(R.string.app_style_device);

    companion object {
        /** Wallpaper colours exist from Android 12. */
        val deviceSupported: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        val available: List<AppStyle> get() = entries.filter { it != DEVICE || deviceSupported }
    }
}

// Graphite, ivory and champagne: the black and white knight logo, warmed by candlelight.
private val MatewavePalette = AppPalette(
    accent = Color(0xFFEDE9E0),
    action = Color(0xFFE7D6AE),
    onAccent = Color(0xFF0B0C0E),
    background = Color(0xFF07080A),
    surface1 = Color(0xFF101216),
    surface2 = Color(0xFF1A1D23)
)

// Night violet with lavender and rose.
private val LavenderPalette = AppPalette(
    accent = Color(0xFFCDBBFF),
    action = Color(0xFFFFC4E1),
    onAccent = Color(0xFF191026),
    background = Color(0xFF0C0A12),
    surface1 = Color(0xFF15121F),
    surface2 = Color(0xFF201B2C)
)

// Ember and apricot over warm charcoal.
private val PeachPalette = AppPalette(
    accent = Color(0xFFFFB49B),
    action = Color(0xFFFFD98F),
    onAccent = Color(0xFF26120C),
    background = Color(0xFF0F0C0A),
    surface1 = Color(0xFF1A1613),
    surface2 = Color(0xFF26201B)
)

// Jade and lime over deep green-black.
private val MintPalette = AppPalette(
    accent = Color(0xFF96E8C6),
    action = Color(0xFFD7F5A4),
    onAccent = Color(0xFF0B2018),
    background = Color(0xFF0A100D),
    surface1 = Color(0xFF131A16),
    surface2 = Color(0xFF1D2621)
)

// Glacier blue and aqua over midnight.
private val SkyPalette = AppPalette(
    accent = Color(0xFFA3C9FF),
    action = Color(0xFFB0F0EC),
    onAccent = Color(0xFF0B1626),
    background = Color(0xFF0A0D12),
    surface1 = Color(0xFF131820),
    surface2 = Color(0xFF1D232D)
)

/** The selected style, kept in compose state so every screen recolours at once. */
object AppThemeState {
    private const val PREFS = "app_theme"
    private const val KEY_STYLE = "style"

    var style by mutableStateOf(AppStyle.MATEWAVE)
        private set

    var palette by mutableStateOf(MatewavePalette)
        private set

    /** Reads the saved style; call once before the first frame. */
    fun load(context: Context) {
        val saved = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_STYLE, null)
        val style = AppStyle.entries.firstOrNull { it.name == saved } ?: AppStyle.MATEWAVE
        applyStyle(context, style)
    }

    fun select(context: Context, style: AppStyle) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_STYLE, style.name).apply()
        applyStyle(context, style)
    }

    private fun applyStyle(context: Context, requested: AppStyle) {
        val style = if (requested == AppStyle.DEVICE && !AppStyle.deviceSupported) AppStyle.MATEWAVE else requested
        this.style = style
        palette = paletteFor(context, style)
    }

    /** Preview colours for the style picker. */
    fun paletteFor(context: Context, style: AppStyle): AppPalette = when (style) {
        AppStyle.MATEWAVE -> MatewavePalette
        AppStyle.LAVENDER -> LavenderPalette
        AppStyle.PEACH -> PeachPalette
        AppStyle.MINT -> MintPalette
        AppStyle.SKY -> SkyPalette
        AppStyle.DEVICE -> devicePalette(context)
    }

    private fun devicePalette(context: Context): AppPalette {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return MatewavePalette
        val scheme = dynamicDarkColorScheme(context)
        return AppPalette(
            accent = scheme.primary,
            action = scheme.tertiary,
            onAccent = scheme.onPrimary,
            background = scheme.background,
            surface1 = scheme.surfaceContainer,
            surface2 = scheme.surfaceContainerHigh
        )
    }
}
