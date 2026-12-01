package com.utako.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.utako.app.data.EffectLevel
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

object GlassTint {
    val dark = darkColors.background.copy(alpha = 0.84f)
    val light = lightColors.background.copy(alpha = 0.86f)
    // Keep secondary labels readable even when bright artwork passes behind the blur.
    const val LIQUID_ALPHA = 0.90f
    const val NAV_ALPHA = LIQUID_ALPHA
    const val SHEEN_ALPHA = 0.04f
}

/** Ambient layer for inline controls. Floating bars receive a separate source containing the scrolling page. */
val LocalGlassBackdrop = compositionLocalOf<HazeState?> { null }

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
fun LiquidGlassBackdrop(state: HazeState, glow: EffectLevel, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Box(modifier.fillMaxSize().hazeSource(state).background(scheme.background).background(
        Brush.linearGradient(listOf(
            scheme.primary.copy(alpha = themeGlowAlpha(glow, isDark()) * .7f),
            Color.Transparent,
        )),
    ))
}

/** ponytail: layered highlights imitate a lens; true optical distortion needs a dedicated backdrop shader. */
@Composable
fun Modifier.liquidSurface(shape: Shape, backdrop: HazeState? = null, alpha: Float = GlassTint.LIQUID_ALPHA): Modifier {
    if (!LocalLiquidGlass.current) return this
    val scheme = MaterialTheme.colorScheme
    val base = scheme.background
    val tint = base.copy(alpha = alpha)
    val blur = LocalGlassBlur.current
    val lens = LocalGlassLens.current
    val clipped = clip(shape)
    val fill = if (backdrop == null || blur == EffectLevel.OFF) clipped.background(tint) else clipped.hazeEffect(backdrop) {
        style = HazeStyle(
            backgroundColor = base, tint = HazeTint(tint), fallbackTint = HazeTint(tint),
            blurRadius = if (blur == EffectLevel.STRONG) 34.dp else 16.dp,
            noiseFactor = 0f,
        )
    }
    return if (!lens) fill.border(1.dp, scheme.onSurface.copy(alpha = .12f), shape) else fill
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = GlassTint.SHEEN_ALPHA), Color.Transparent)))
        .border(1.dp, Brush.linearGradient(listOf(
            Color.White.copy(alpha = if (isDark()) .56f else .94f),
            scheme.onSurface.copy(alpha = .12f),
            scheme.primary.copy(alpha = .35f),
            Color.White.copy(alpha = .42f),
        )), shape)
}

/** Mini-player backdrop blur, with the original material unchanged when Liquid Glass is off. */
@Composable
fun Modifier.glass(state: HazeState, shape: Shape): Modifier {
    if (LocalLiquidGlass.current) return liquidSurface(shape, state, alpha = GlassTint.NAV_ALPHA)
    val dark = isDark()
    val base = MaterialTheme.colorScheme.background
    val tint = base.copy(alpha = if (dark) GlassTint.dark.alpha else GlassTint.light.alpha)
    val edge = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
    return clip(shape)
        .hazeEffect(state) { style = HazeStyle(backgroundColor = base, tint = HazeTint(tint), blurRadius = 22.dp) }
        .border(1.dp, edge, shape)
}
