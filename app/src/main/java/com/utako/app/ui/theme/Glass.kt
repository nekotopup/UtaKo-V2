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
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import dev.chrisbanes.haze.hazeSource

/** Alphas keep primary and secondary text readable even over white or black artwork. */
object GlassTint {
    val dark = darkColors.background.copy(alpha = 0.84f)
    val light = lightColors.background.copy(alpha = 0.86f)
    const val LIQUID_ALPHA = 0.90f
    const val SHEEN_ALPHA = 0.04f
}

/** Only the ambient background, never the foreground card that samples it. */
val LocalGlassBackdrop = compositionLocalOf<HazeState?> { null }

/** WCAG 2 contrast ratio between two opaque colors. */
fun contrastRatio(fg: Color, bg: Color): Double {
    val a = fg.luminance().toDouble() + 0.05
    val b = bg.luminance().toDouble() + 0.05
    return maxOf(a, b) / minOf(a, b)
}

/** One static backdrop, shared by glass navigation; no animation or per-row blur. */
@Composable
fun LiquidGlassBackdrop(state: HazeState) {
    val scheme = MaterialTheme.colorScheme
    val black = scheme.background == Color.Black
    Box(Modifier.fillMaxSize().hazeSource(state).background(scheme.background).background(
        Brush.linearGradient(listOf(
            scheme.primary.copy(alpha = if (black) 0f else 0.12f),
            Color.Transparent,
            scheme.primary.copy(alpha = if (black) 0f else 0.05f),
        )),
    ))
}

/** Static edge lighting, clipped before content is drawn; text itself is never blurred. */
@Composable
private fun Modifier.liquidEdge(shape: Shape): Modifier {
    val dark = isDark()
    return background(Brush.linearGradient(listOf(Color.White.copy(alpha = GlassTint.SHEEN_ALPHA), Color.Transparent)))
        .border(1.dp, Brush.linearGradient(listOf(
            Color.White.copy(alpha = if (dark) 0.32f else 0.80f),
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
            Color.White.copy(alpha = if (dark) 0.12f else 0.45f),
        )), shape)
}

/** ponytail: cards use static tint; add backdrop blur only to a few fixed panels if profiling allows it. */
@Composable
fun Modifier.liquidSurface(shape: Shape, backdrop: HazeState? = null): Modifier {
    if (!LocalLiquidGlass.current) return this
    val base = MaterialTheme.colorScheme.background
    val tint = base.copy(alpha = GlassTint.LIQUID_ALPHA)
    val clipped = clip(shape)
    val fill = if (backdrop == null) clipped.background(tint) else clipped.hazeEffect(backdrop) {
        style = HazeStyle(backgroundColor = base, tint = HazeTint(tint), blurRadius = 24.dp)
    }
    return fill.liquidEdge(shape)
}

/** Mini-player backdrop blur, with the original material unchanged when Liquid Glass is off. */
@Composable
fun Modifier.glass(state: HazeState, shape: Shape): Modifier {
    if (LocalLiquidGlass.current) return liquidSurface(shape, state)
    val dark = isDark()
    val base = MaterialTheme.colorScheme.background
    val tint = base.copy(alpha = if (dark) GlassTint.dark.alpha else GlassTint.light.alpha)
    val edge = if (dark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.08f)
    return clip(shape)
        .hazeEffect(state) { style = HazeStyle(backgroundColor = base, tint = HazeTint(tint), blurRadius = 22.dp) }
        .border(1.dp, edge, shape)
}
