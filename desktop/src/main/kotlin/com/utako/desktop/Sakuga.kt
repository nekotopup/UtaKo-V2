package com.utako.desktop

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.utako.app.ui.effects.sakugaImpact

internal val SakugaPrimary = Color(0xFF8F8DF7)
internal val SakugaInk = Color(0xFF1D1A4A)

internal fun sakugaColors(dark: Boolean): androidx.compose.material3.ColorScheme {
    val background = Color(if (dark) 0xFF0F0D1D else 0xFFFAF9FF)
    val card = Color(if (dark) 0xFF18152C else 0xFFFFFFFF)
    val ink = Color(if (dark) 0xFFF3F0FF else 0xFF1D1A4A)
    val muted = Color(if (dark) 0xFFBDB6DB else 0xFF625B80)
    val lavender = Color(if (dark) 0xFF302A4C else 0xFFE8E5FF)
    // Semantic text/link colors stay darker than the original pastel action fills.
    val primary = Color(if (dark) 0xFF9E9CFF else 0xFF5954B4)
    val pink = Color(if (dark) 0xFFFF80AC else 0xFFB91C53)
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = primary, onPrimary = if (dark) Color(0xFF15181C) else Color.White,
        primaryContainer = lavender, onPrimaryContainer = ink,
        secondary = pink, onSecondary = if (dark) Color(0xFF15181C) else Color.White,
        secondaryContainer = lavender, onSecondaryContainer = ink,
        tertiary = primary, onTertiary = if (dark) Color(0xFF15181C) else Color.White,
        tertiaryContainer = lavender, onTertiaryContainer = ink,
        background = background, onBackground = ink, surface = card, onSurface = ink,
        surfaceVariant = lavender, onSurfaceVariant = muted, surfaceTint = Color.Transparent,
        surfaceDim = background, surfaceBright = card, surfaceContainerLowest = background,
        surfaceContainerLow = card, surfaceContainer = card, surfaceContainerHigh = lavender, surfaceContainerHighest = lavender,
        outline = Color(if (dark) 0xFF9E9CFF else 0xFF1D1A4A), outlineVariant = muted,
        inverseSurface = ink, inverseOnSurface = background,
        inversePrimary = Color(if (dark) 0xFF5954B4 else 0xFF9E9CFF),
        error = Color(if (dark) 0xFFFFB4AB else 0xFF9C3027), onError = if (dark) Color(0xFF5D1710) else Color.White,
        errorContainer = Color(if (dark) 0xFF5D1710 else 0xFFF8DDD5), onErrorContainer = if (dark) Color(0xFFF8DDD5) else Color(0xFF5D1710),
    )
}

/** Quiet outline and shallow shadow; content and hit targets retain their full bounds. */
internal fun Modifier.sakugaPanel(fill: Color = Palette.surface): Modifier {
    val line = Palette.line.copy(alpha = .3f)
    val shade = Palette.accent.copy(alpha = .14f)
    return drawWithCache {
        val radius = CornerRadius(15.dp.toPx())
        val width = 1.dp.toPx()
        onDrawBehind {
            drawRoundRect(shade, Offset(0f, 2.dp.toPx()), size, radius)
            drawRoundRect(fill, cornerRadius = radius)
            drawRoundRect(line, Offset(width / 2, width / 2),
                Size((size.width - width).coerceAtLeast(0f), (size.height - width).coerceAtLeast(0f)),
                CornerRadius((radius.x - width / 2).coerceAtLeast(0f)), style = Stroke(width))
        }
    }
}

@Composable
internal fun Modifier.sakugaPress(source: MutableInteractionSource, primary: Boolean = false): Modifier =
    if (Palette.sakugaStyle) sakugaImpact(source, primary, Palette.dark, Palette.surface, Palette.ink) else this
