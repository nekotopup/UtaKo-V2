package com.utako.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

// Neo Brutalism after neobrutalism.dev/styling: flat page tinted from the accent picked in Colours,
// white cards, 2 dp ink borders, 4 dp hard offset shadows, 5 dp corners and DM Sans.
// MIT: licenses/neobrutalism-MIT.txt.
internal val NeoMain = Color(0xFF5294FF)
internal val NeoInk = Color(0xFF000000)
/** Blue is Neo's own accent: the default page and a colour the picker can return to. */
internal val NeoAccent = AccentChoice.BLUE.accent!!
internal val NeoShapes = RoundedCornerShape(5.dp).let { Shapes(it, it, it, it, it) }
internal val NeoRadius = 5.dp
internal val NeoBorderWidth = 2.dp
internal val NeoShadowOffset = 4.dp

/** The page behind the cards: a pale shade of [accent] in the light theme, a deep one in the dark. */
internal fun neoPage(accent: Color, dark: Boolean): Color {
    val (h, s, _) = hsv(accent)
    return if (dark) Color.hsv(h, (s * .3f).coerceAtMost(.25f), .075f) else Color.hsv(h, (s * .16f).coerceAtMost(.18f), .996f)
}

/** The selected fill: the page's tint a step stronger. */
internal fun neoHigh(accent: Color, dark: Boolean): Color {
    val (h, s, _) = hsv(accent)
    return if (dark) Color.hsv(h, (s * .35f).coerceAtMost(.3f), .17f) else Color.hsv(h, (s * .28f).coerceAtMost(.3f), .98f)
}

/** White cards and ink borders; the page and the accent follow the colour picked in Colours. */
internal fun neoColors(dark: Boolean, accent: Accent = NeoAccent): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val primary = accent.forTheme(dark)
    // Blue keeps neobrutalism.dev's exact page; other accents tint the page from their hue
    val blue = accent == NeoAccent
    val background = if (blue) Color(if (dark) 0xFF121212 else 0xFFDCEBFE) else neoPage(primary, dark)
    val surface = Color(if (dark) 0xFF1E1E1E else 0xFFFFFFFF)
    val high = if (blue) Color(if (dark) 0xFF2C2C2C else 0xFFC7DDFB) else neoHigh(primary, dark)
    val ink = Color(if (dark) 0xFFF5F5F5 else 0xFF000000)
    val muted = Color(if (dark) 0xFFC8C8C8 else 0xFF333333)
    val container = high
    val red = Color(if (dark) 0xFFFFB4AB else 0xFFB3261E)
    val green = Color(if (dark) 0xFF7FDBA8 else 0xFF0A6B43)
    return base.copy(
        primary = primary, onPrimary = onAccent(primary), primaryContainer = container, onPrimaryContainer = ink,
        secondary = red, onSecondary = onAccent(red), secondaryContainer = container, onSecondaryContainer = ink,
        tertiary = green, onTertiary = onAccent(green), tertiaryContainer = container, onTertiaryContainer = ink,
        background = background, onBackground = ink, surface = surface, onSurface = ink,
        surfaceVariant = high, onSurfaceVariant = muted, surfaceTint = Color.Transparent,
        surfaceDim = background, surfaceBright = surface, surfaceContainerLowest = background,
        surfaceContainerLow = surface, surfaceContainer = surface, surfaceContainerHigh = high, surfaceContainerHighest = high,
        outline = ink, outlineVariant = ink,
        inverseSurface = ink, inverseOnSurface = background,
        inversePrimary = accent.forTheme(!dark),
        error = Color(if (dark) 0xFFFFB4AB else 0xFFB3261E), onError = if (dark) Color(0xFF690005) else Color.White,
        errorContainer = Color(if (dark) 0xFF93000A else 0xFFF8DDD5),
        onErrorContainer = if (dark) Color(0xFFFFDAD6) else Color(0xFF5D1710),
        scrim = ink,
    )
}

/** The radius each theme gives a rounded shape: 0 for Paper, capped at 15 for Sakuga, 5 for Neo, the asked size otherwise. */
@Composable
internal fun uiShape(radius: androidx.compose.ui.unit.Dp) = RoundedCornerShape(
    when {
        LocalPaperStyle.current -> 0.dp
        LocalSakugaStyle.current -> radius.coerceAtMost(15.dp)
        LocalNeoStyle.current -> NeoRadius
        else -> radius
    },
)

/** Thick ink border, flat fill and a hard shadow shifted 4 dp right and down. Nothing is clipped, so the shadow shows. */
@Composable
internal fun Modifier.neoPanel(fill: Color = MaterialTheme.colorScheme.surface, shape: Shape = RoundedCornerShape(NeoRadius)): Modifier {
    val line = MaterialTheme.colorScheme.outline
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val stroke = NeoBorderWidth.toPx()
        val dx = NeoShadowOffset.toPx()
        val dy = NeoShadowOffset.toPx()
        onDrawWithContent {
            // shadow and fill sit behind the content; the border stays on top so a picture inside can't cover it
            translate(dx, dy) { drawOutline(outline, line) }
            drawOutline(outline, fill)
            drawContent()
            drawOutline(outline, line, style = Stroke(stroke))
        }
    }
}
