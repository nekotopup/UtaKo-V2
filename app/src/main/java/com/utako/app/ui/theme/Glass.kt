package com.utako.app.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.utako.app.data.EffectLevel

object GlassTint {
    val dark = darkColors.background.copy(alpha = 0.84f)
    val light = lightColors.background.copy(alpha = 0.86f)
    // Lowest alphas that keep secondary text at 4.5:1 over black, white and bright artwork.
    const val LIQUID_ALPHA = 0.86f
    const val NAV_ALPHA = 0.87f
    // Cards and controls inside a page sit on the app backdrop, not on artwork, so they can be clearer.
    const val INNER_ALPHA = 0.55f
    const val SHEEN_ALPHA = 0.04f
    // Backdrop glow share of the theme glow: strong stays under 0.21, where page text keeps 4.5:1.
    const val BACKDROP_GLOW = 0.35f
}

/** Ambient layer for inline controls. Floating bars receive a separate source containing the scrolling page. */
val LocalGlassBackdrop = compositionLocalOf<Backdrop?> { null }

fun contrastRatio(fg: Color, bg: Color): Double {
    val a = fg.luminance().toDouble() + 0.05
    val b = bg.luminance().toDouble() + 0.05
    return maxOf(a, b) / minOf(a, b)
}

internal fun themeGlowAlpha(level: EffectLevel, dark: Boolean) = when (level) {
    EffectLevel.OFF -> 0f
    EffectLevel.SOFT -> if (dark) .30f else .40f
    EffectLevel.STRONG -> if (dark) .48f else .60f
}

@Composable
fun LiquidGlassBackdrop(state: LayerBackdrop, glow: EffectLevel, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.fillMaxSize().layerBackdrop(state).background(scheme.background).background(
        Brush.linearGradient(listOf(
            scheme.primary.copy(alpha = themeGlowAlpha(glow, isDark()) * GlassTint.BACKDROP_GLOW),
            Color.Transparent,
        )),
    ))
}

/** Backdrop blur with optical refraction on Android 13+, and a tinted fallback below Android 12. */
@Composable
fun Modifier.liquidSurface(shape: Shape, backdrop: Backdrop? = null, alpha: Float = GlassTint.LIQUID_ALPHA): Modifier {
    if (!LocalLiquidGlass.current) return this
    val base = MaterialTheme.colorScheme.background
    val blurLevel = LocalGlassBlur.current
    val blurRadius = when (blurLevel) {
        EffectLevel.OFF -> 0.dp
        EffectLevel.SOFT -> 16.dp
        EffectLevel.STRONG -> 34.dp
    }
    return frostedBackdrop(backdrop, shape, base.copy(alpha = alpha), blurRadius, LocalGlassLens.current)
        .glassRim(shape)
}

@Composable
private fun Modifier.frostedBackdrop(
    backdrop: Backdrop?, shape: Shape, tint: Color, blurRadius: Dp, refract: Boolean,
): Modifier {
    val base = MaterialTheme.colorScheme.background
    val clipped = clip(shape)
    val lensShape = shape as? CornerBasedShape
    if (backdrop == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return clipped.background(tint)
    return clipped.drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
            if (refract) vibrancy()
            if (blurRadius > 0.dp) blur(blurRadius.toPx())
            if (refract && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && lensShape != null) {
                val radius = minOf(
                    lensShape.topStart.toPx(size, this), lensShape.topEnd.toPx(size, this),
                    lensShape.bottomStart.toPx(size, this), lensShape.bottomEnd.toPx(size, this),
                ).coerceAtMost(size.minDimension / 2f)
                lens(
                    refractionHeight = minOf(10.dp.toPx(), radius),
                    refractionAmount = minOf(14.dp.toPx(), size.minDimension),
                )
            }
        },
        // Keep the existing rim and avoid adding a second shadow/highlight around every control.
        highlight = null,
        shadow = null,
        onDrawBehind = { drawRect(base) },
        onDrawSurface = { drawRect(tint) },
    )
}

/** Lens rim and sheen, or a plain hairline when the lens is off. */
@Composable
private fun Modifier.glassRim(shape: Shape): Modifier {
    val scheme = MaterialTheme.colorScheme
    if (!LocalGlassLens.current) return border(1.dp, scheme.onSurface.copy(alpha = .12f), shape)
    return background(Brush.verticalGradient(listOf(Color.White.copy(alpha = GlassTint.SHEEN_ALPHA), Color.Transparent)))
        .border(1.dp, Brush.linearGradient(listOf(
            Color.White.copy(alpha = if (isDark()) .56f else .94f),
            scheme.onSurface.copy(alpha = .12f),
            scheme.primary.copy(alpha = .35f),
            Color.White.copy(alpha = .42f),
        )), shape)
}

/**
 * Cards and controls inside a page or inside another glass panel: [fill] made clear, with the lens rim.
 * Without Liquid Glass it is the plain [fill].
 * ponytail: no blur pass per card; they sit on the smooth app backdrop. Add a backdrop only if they float over artwork.
 */
@Composable
fun Modifier.innerGlass(shape: Shape, fill: Color, alpha: Float = GlassTint.INNER_ALPHA): Modifier =
    if (!LocalLiquidGlass.current) clip(shape).background(fill)
    else clip(shape).background(fill.copy(alpha = fill.alpha * alpha)).glassRim(shape)

/** Mini-player backdrop blur, with the original material unchanged when Liquid Glass is off. */
@Composable
fun Modifier.glass(state: Backdrop, shape: Shape): Modifier {
    if (LocalLiquidGlass.current) return liquidSurface(shape, state, alpha = GlassTint.NAV_ALPHA)
    val dark = isDark()
    val base = MaterialTheme.colorScheme.background
    val tint = base.copy(alpha = if (dark) GlassTint.dark.alpha else GlassTint.light.alpha)
    val edge = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
    return frostedBackdrop(state, shape, tint, 22.dp, refract = false)
        .border(1.dp, edge, shape)
}
