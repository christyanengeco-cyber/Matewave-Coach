package cc.skysparkle.matewave.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

val PanelFill: Color get() = Surface1

/** Hairline around every card: a faint tint of the style's accent, never pure white. */
val PanelBorder: Color get() = AppThemeState.palette.accent.copy(alpha = 0.14f)

/** Border of a glass panel, brighter on the top edge where the light falls. */
val PanelEdge: Brush get() = Brush.verticalGradient(
    listOf(
        AppThemeState.palette.accent.copy(alpha = 0.30f),
        AppThemeState.palette.accent.copy(alpha = 0.05f)
    )
)

/** Gloss on the main action pill: a lit top edge and a shaded bottom one. */
val PillGloss: Brush get() = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.22f),
        Color.Transparent,
        AppThemeState.palette.onAccent.copy(alpha = 0.10f)
    )
)

val UiCornerRadius = 22.dp
val GlassShape: Shape = RoundedCornerShape(UiCornerRadius)

val TabletMaxContentWidth = 600.dp
/** Landscape board screens: board and side panel together. */
val LandscapeMaxContentWidth = 1200.dp

/** Frosted panel: darker towards the bottom, lit at the top, like glass under the aurora. */
fun Modifier.glass(): Modifier = this
    .clip(GlassShape)
    .background(
        Brush.verticalGradient(
            0f to Surface2,
            0.55f to Surface1,
            1f to Surface1
        )
    )

val DialogScrimColor = Color.Black.copy(alpha = 0.70f)

val FloatingBarFill: Color get() = Surface2
