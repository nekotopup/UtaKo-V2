package com.utako.app.ui.theme

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import com.utako.app.ui.effects.sakugaImpact
import com.utako.app.ui.effects.sakugaToggle

// Native port of finktheartist/sakuga-vfx/button. MIT: licenses/sakuga-vfx-MIT.txt.
internal val SakugaAccent = Accent(Color(0xFF9E9CFF), Color(0xFF5954B4))
internal val SakugaShapes = RoundedCornerShape(15.dp).let { Shapes(it, it, it, it, it) }
internal val SakugaButtonFill = Color(0xFF8F8DF7)
internal val SakugaButtonInk = Color(0xFF1D1A4A)

private val toggleSheet = lazy {
    com.utako.app.MusicApp::class.java.getResourceAsStream("/sakuga/toggle.webp")?.use {
        android.graphics.BitmapFactory.decodeStream(it, null, android.graphics.BitmapFactory.Options().apply {
            inSampleSize = 2
        })?.asImageBitmap()
    }
}

@Composable
internal fun SakugaSwitch(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier,
    enabled: Boolean = true, colors: androidx.compose.material3.SwitchColors = androidx.compose.material3.SwitchDefaults.colors()) {
    val artwork = if (LocalSakugaStyle.current) modifier.sakugaToggle(checked, enabled, toggleSheet) else modifier
    androidx.compose.material3.Switch(checked, onCheckedChange, artwork, enabled = enabled, colors = colors)
}

internal fun sakugaColors(dark: Boolean): androidx.compose.material3.ColorScheme {
    val base = if (dark) darkColors else lightColors
    val background = Color(if (dark) 0xFF0F0D1D else 0xFFFAF9FF)
    val card = Color(if (dark) 0xFF18152C else 0xFFFFFFFF)
    val ink = Color(if (dark) 0xFFF3F0FF else 0xFF1D1A4A)
    val muted = Color(if (dark) 0xFFBDB6DB else 0xFF625B80)
    val lavender = Color(if (dark) 0xFF302A4C else 0xFFE8E5FF)
    // Keep semantic links darker than upstream's decorative lavender for text contrast.
    val primary = SakugaAccent.forTheme(dark)
    val pink = Color(if (dark) 0xFFFF80AC else 0xFFB91C53)
    return base.copy(
        primary = primary, onPrimary = onAccent(primary), primaryContainer = lavender, onPrimaryContainer = ink,
        secondary = pink, onSecondary = onAccent(pink), secondaryContainer = lavender, onSecondaryContainer = ink,
        tertiary = primary, onTertiary = onAccent(primary), tertiaryContainer = lavender, onTertiaryContainer = ink,
        background = background, onBackground = ink, surface = card, onSurface = ink,
        surfaceVariant = lavender, onSurfaceVariant = muted, surfaceTint = Color.Transparent,
        surfaceDim = background, surfaceBright = card, surfaceContainerLowest = background,
        surfaceContainerLow = card, surfaceContainer = card, surfaceContainerHigh = lavender, surfaceContainerHighest = lavender,
        outline = Color(if (dark) 0xFF9E9CFF else 0xFF1D1A4A), outlineVariant = muted,
        inverseSurface = ink, inverseOnSurface = background,
        inversePrimary = if (dark) SakugaAccent.light else SakugaAccent.dark,
        error = Color(if (dark) 0xFFFFB4AB else 0xFF9C3027), onError = if (dark) Color(0xFF5D1710) else Color.White,
        errorContainer = Color(if (dark) 0xFF5D1710 else 0xFFF8DDD5), onErrorContainer = if (dark) Color(0xFFF8DDD5) else Color(0xFF5D1710),
    )
}

/** Preserve each surface's shape and content bounds; comic detail stays quiet at rest. */
@Composable
internal fun Modifier.sakugaPanel(
    fill: Color = MaterialTheme.colorScheme.surface, shape: Shape = RoundedCornerShape(15.dp),
): Modifier {
    if (!LocalSakugaStyle.current) return this
    val line = MaterialTheme.colorScheme.outline.copy(alpha = .3f)
    val shade = MaterialTheme.colorScheme.primary.copy(alpha = .14f)
    return drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val width = 1.dp.toPx()
        onDrawBehind {
            translate(0f, 2.dp.toPx()) { drawOutline(outline, shade) }
            drawOutline(outline, fill)
            drawOutline(outline, line, style = Stroke(width))
        }
    }
}

@Composable
internal fun Modifier.sakugaPress(source: MutableInteractionSource, primary: Boolean = true): Modifier {
    if (!LocalSakugaStyle.current) return this
    return sakugaImpact(source, primary, isDark(), MaterialTheme.colorScheme.surface,
        MaterialTheme.colorScheme.onBackground)
}
