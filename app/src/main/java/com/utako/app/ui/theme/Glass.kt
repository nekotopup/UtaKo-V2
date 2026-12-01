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
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import com.utako.app.ui.components.rememberStill
import kotlin.math.sin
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
    const val NAV_ALPHA = LIQUID_ALPHA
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

/** Soft chromatic reflections stay behind controls; only navigation animates, respecting Remove animations. */
@Composable
private fun Modifier.glassReflections(animated: Boolean = false): Modifier {
    if (!LocalLiquidGlass.current) return this
    val phase = remember { Animatable(0f) }
    val still = rememberStill()
    LaunchedEffect(animated, still) {
        if (animated && !still) phase.animateTo(1f, infiniteRepeatable(tween(10000, easing = LinearEasing)))
        else phase.snapTo(0f)
    }
    return drawBehind {
        val drift = sin(phase.value * 2f * Math.PI).toFloat() * size.width * .15f
        listOf(Color(0xFFFF646F), Color(0xFF6FE3AE), Color(0xFF729CFF)).forEachIndexed { i, color ->
            drawRect(Brush.radialGradient(
                listOf(color.copy(alpha = .02f), Color.Transparent),
                center = Offset(size.width * (.12f + i * .38f) + drift, if (i == 1) size.height else 0f),
                radius = size.width * .48f,
            ))
        }
        val x = size.width * (.45f + sin(phase.value * 2f * Math.PI).toFloat() * .45f)
        drawRect(Brush.linearGradient(
            listOf(Color.Transparent, Color.White.copy(alpha = .04f), Color.Transparent),
            start = Offset(x - size.width * .18f, 0f), end = Offset(x + size.width * .18f, size.height),
        ))
    }
}

/** White rim with red, green and blue refraction; no tint over text. */
@Composable
private fun Modifier.liquidEdge(shape: Shape, chromatic: Boolean): Modifier {
    val dark = isDark()
    if (!chromatic) return background(Brush.linearGradient(listOf(Color.White.copy(alpha = GlassTint.SHEEN_ALPHA), Color.Transparent)))
        .border(1.dp, Brush.linearGradient(listOf(
            Color.White.copy(alpha = if (dark) .32f else .80f),
            MaterialTheme.colorScheme.onSurface.copy(alpha = .08f),
            Color.White.copy(alpha = if (dark) .12f else .45f),
        )), shape)
    return border(1.dp, Brush.linearGradient(listOf(
            Color.White.copy(alpha = if (dark) .55f else .90f),
            Color(0xFFFF646F).copy(alpha = .28f),
            Color(0xFF6FE3AE).copy(alpha = .22f),
            Color(0xFF729CFF).copy(alpha = .32f),
            Color.White.copy(alpha = if (dark) .22f else .60f),
        )), shape)
}

/** ponytail: cards use static tint; add backdrop blur only to a few fixed panels if profiling allows it. */
@Composable
fun Modifier.liquidSurface(shape: Shape, backdrop: HazeState? = null, animated: Boolean = false, alpha: Float = GlassTint.LIQUID_ALPHA): Modifier {
    if (!LocalLiquidGlass.current) return this
    val base = MaterialTheme.colorScheme.background
    val tint = base.copy(alpha = alpha)
    val chromatic = backdrop != null
    val clipped = clip(shape)
    val fill = if (backdrop == null) clipped.background(tint) else clipped.hazeEffect(backdrop) {
        style = HazeStyle(backgroundColor = base, tint = HazeTint(tint), blurRadius = 24.dp)
    }
    return fill.then(if (chromatic) Modifier.glassReflections(animated) else Modifier).liquidEdge(shape, chromatic)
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
