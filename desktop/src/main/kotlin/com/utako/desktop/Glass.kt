package com.utako.desktop

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

internal const val LIQUID_TINT_ALPHA = .90f
internal val LiquidSheen = Color.White.copy(alpha = .04f)
internal fun liquidTint(dark: Boolean): Color =
    Color(if (dark) 0xFF0C0D10 else 0xFFF4F5F7).copy(alpha = LIQUID_TINT_ALPHA)

// Keep broad reflections quiet enough for secondary text, even over white/black artwork.
internal fun liquidChromeTint(dark: Boolean): Color = liquidTint(dark).copy(alpha = if (dark) .86f else .88f)
internal val LiquidReflections = listOf(
    Color(0xFFFF6464).copy(alpha = .025f),
    Color(0xFF6EEBAA).copy(alpha = .025f),
    Color(0xFF69A5FF).copy(alpha = .025f),
    LiquidSheen,
)

/** Navbar and player share the existing backdrop; reflections are drawn behind, never over controls. */
@Composable
internal fun Modifier.liquidChrome(haze: HazeState?, shape: Shape, animated: Boolean = false): Modifier {
    if (Palette.neoStyle) return neoPanel(Palette.surface, shape)
    if (!Palette.liquidGlass) return this
    val dark = Palette.dark
    val tint = liquidChromeTint(dark)
    // Compose's infinite transition already respects the host's MotionDurationScale (zero holds still).
    val drift = if (animated) rememberInfiniteTransition(label = "glass").animateFloat(
        0f, 1f, infiniteRepeatable(tween(12000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "reflection",
    ) else null
    val frost = if (haze == null) Modifier.background(tint) else Modifier.hazeEffect(haze) {
        style = HazeStyle(backgroundColor = Color.Transparent, tint = HazeTint(tint), blurRadius = 28.dp)
    }
    return clip(shape).then(frost).drawWithCache {
        val red = Brush.radialGradient(listOf(LiquidReflections[0], Color.Transparent), center = Offset(size.width * .16f, 0f), radius = size.width * .4f)
        val green = Brush.radialGradient(listOf(LiquidReflections[1], Color.Transparent), center = Offset(size.width * .52f, size.height), radius = size.width * .35f)
        val blue = Brush.radialGradient(listOf(LiquidReflections[2], Color.Transparent), center = Offset(size.width * .85f, 0f), radius = size.width * .4f)
        val white = Brush.radialGradient(listOf(LiquidReflections[3], Color.Transparent), center = Offset(size.width * .4f, 0f), radius = size.width * .3f)
        onDrawBehind {
            val offset = (drift?.value ?: .5f) - .5f
            translate(left = size.width * .18f * offset) {
                // Overscan the moving washes so their bounds never reveal a hard vertical seam.
                val start = Offset(-size.width * .1f, 0f)
                val area = Size(size.width * 1.2f, size.height)
                drawRect(red, topLeft = start, size = area)
                drawRect(green, topLeft = start, size = area)
                drawRect(blue, topLeft = start, size = area)
                drawRect(white, topLeft = start, size = area)
            }
        }
    }.border(1.dp, Brush.linearGradient(listOf(
        Color.White.copy(alpha = if (dark) .24f else .7f),
        LiquidReflections[2].copy(alpha = .10f),
        LiquidReflections[1].copy(alpha = .08f),
        LiquidReflections[0].copy(alpha = .12f),
        Color.White.copy(alpha = if (dark) .12f else .5f),
    )), shape)
}

/** ponytail: static glass on cards/small controls avoids transition flashes; add blur only after profiling. */
fun Modifier.liquidSurface(fallback: Color, shape: Shape = RectangleShape, border: Color? = null): Modifier =
    if (Palette.sakugaStyle) sakugaPanel(fallback.compositeOver(Palette.surface))
    // glass tints have no meaning in Neo: a see-through fallback becomes the flat card fill
    else if (Palette.neoStyle) neoPanel(if (fallback.alpha < 1f) Palette.surface else fallback, shape)
    else if (!Palette.liquidGlass) background(fallback).then(if (border == null) Modifier else Modifier.border(1.dp, border, shape))
    else background(liquidTint(Palette.dark)).liquidSheen(shape)

/** The right-side panel's face: flat white/dark card in Neo, a see-through wash everywhere else. */
fun Modifier.sideSurface(): Modifier =
    if (Palette.neoStyle) background(Palette.surface)
    else liquidSurface(if (Palette.dark) Color.Black.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.45f))

/** Filled primary/accent buttons keep their semantic colour; the sheen does not cover content. */
internal fun Modifier.liquidSheen(shape: Shape): Modifier = if (!Palette.liquidGlass || Palette.neoStyle) this else
    background(LiquidSheen).border(1.dp, Brush.linearGradient(listOf(
        Color.White.copy(alpha = if (Palette.dark) .22f else .65f),
        Palette.ink.copy(alpha = .06f),
        Palette.ink.copy(alpha = .14f),
    )), shape)
