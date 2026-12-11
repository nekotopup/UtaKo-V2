package com.utako.app.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// Native port of finktheartist/sakuga-vfx/button. MIT: licenses/sakuga-vfx-MIT.txt.
internal val SakugaAccent = Accent(Color(0xFF9E9CFF), Color(0xFF5954B4))
internal val SakugaShapes = RoundedCornerShape(15.dp).let { Shapes(it, it, it, it, it) }
internal val SakugaButtonFill = Color(0xFF8F8DF7)
internal val SakugaButtonInk = Color(0xFF1D1A4A)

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

/** Upstream's hard lavender shadow, ink stroke and rounded card; bounds stay unchanged. */
@Composable
internal fun Modifier.sakugaPanel(fill: Color = MaterialTheme.colorScheme.surface): Modifier {
    if (!LocalSakugaStyle.current) return this
    val line = MaterialTheme.colorScheme.onBackground
    val shade = if (isDark()) Color(0xFF5954B4) else Color(0xFFB8B3FF)
    return drawWithCache {
        val shadow = Offset(6.dp.toPx(), 7.dp.toPx())
        val radius = CornerRadius(15.dp.toPx())
        val panel = Size((size.width - shadow.x).coerceAtLeast(0f), (size.height - shadow.y).coerceAtLeast(0f))
        val width = 3.2.dp.toPx()
        onDrawBehind {
            drawRoundRect(shade, shadow, panel, radius)
            drawRoundRect(fill, size = panel, cornerRadius = radius)
            drawRoundRect(line, Offset(width / 2, width / 2),
                Size((panel.width - width).coerceAtLeast(0f), (panel.height - width).coerceAtLeast(0f)), radius, style = Stroke(width))
        }
    }
}

/** Squashy spring plus release-only VFX. Cancelled drags never explode; no idle clock. */
@Composable
internal fun Modifier.sakugaPress(source: MutableInteractionSource, primary: Boolean = true): Modifier {
    if (!LocalSakugaStyle.current) return this
    val scope = rememberCoroutineScope()
    val still = (scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) == 0f
    val squash = remember { Animatable(1f) }
    val impact = remember { Animatable(1f) }
    LaunchedEffect(source, still, primary) {
        var active: PressInteraction.Press? = null
        var effect: Job? = null
        var movement: Job? = null
        squash.snapTo(1f)
        impact.snapTo(1f)
        source.interactions.collect { interaction ->
            val release = interaction is PressInteraction.Release && interaction.press === active
            when (interaction) {
                is PressInteraction.Press -> active = interaction
                is PressInteraction.Cancel -> if (interaction.press === active) active = null
                is PressInteraction.Release -> if (release) active = null
            }
            if (interaction is PressInteraction && !still) {
                movement?.cancel()
                movement = launch {
                    if (release) squash.snapTo(minOf(squash.value, if (primary) .6f else .8f))
                    squash.animateTo(if (active != null) { if (primary) .5f else .72f } else 1f,
                        spring(dampingRatio = 15f / (2f * sqrt(520f)), stiffness = 520f))
                }
            }
            if (release && !still) {
                effect?.cancel()
                effect = launch {
                    impact.snapTo(0f)
                    impact.animateTo(1f, tween(1050, easing = androidx.compose.animation.core.LinearEasing))
                }
            }
        }
    }
    val ink = MaterialTheme.colorScheme.onBackground
    val paper = MaterialTheme.colorScheme.surface
    val soft = if (isDark()) Color(0xFF5954B4) else Color(0xFFB8B3FF)
    val accent = Color(0xFFFF5FA8)
    // ponytail: native Canvas uses burst, smoke and shards; upstream vector lettering/3D meshes need an asset port.
    return drawWithCache {
        val path = Path()
        val unit = 1.dp.toPx()
        onDrawWithContent {
            val t = if (still) 1f else impact.value
            if (primary && t < .46f) {
                val fade = (1f - t / .46f).coerceIn(0f, 1f)
                val radius = (42f + 56f * t / .46f) * unit
                path.reset()
                repeat(34) { i ->
                    val angle = i * Math.PI / 17
                    val r = radius * if (i % 2 == 0) 1f else .56f
                    val x = center.x + cos(angle).toFloat() * r
                    val y = center.y + sin(angle).toFloat() * r * .7f
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path, soft.copy(alpha = fade))
                drawPath(path, ink.copy(alpha = fade), style = Stroke(2f * unit))
            }
            drawContent()
            if (t < 1f && primary) {
                val fade = (1f - t).coerceIn(0f, 1f)
                // Four lobed smoke puffs, shaded below, with separate white highlights.
                repeat(4) { i ->
                    val side = if (i % 2 == 0) -1f else 1f
                    val up = if (i < 2) -1f else 1f
                    val origin = center + Offset(side * (size.width / 2 + (6f + 46f * t) * unit), up * (20f + 30f * t) * unit)
                    val r = (6f + 10f * t) * unit
                    repeat(5) { lobe ->
                        val a = lobe * Math.PI * 2 / 5
                        val p = origin + Offset(cos(a).toFloat(), sin(a).toFloat()) * r * .65f
                        drawCircle(soft.copy(alpha = fade), r, p)
                        drawCircle(paper.copy(alpha = fade), r * .74f, p - Offset(unit, 2f * unit))
                    }
                }
                // Cel-shaded debris; deterministic directions prevent recomposition jitter.
                repeat(11) { i ->
                    val angle = i * Math.PI * 2 / 11 - .3
                    val x = cos(angle).toFloat() * (18f + 145f * t)
                    val y = sin(angle).toFloat() * (18f + 115f * t) + 150f * t * t
                    val p = center + Offset(x, y) * unit
                    val r = (4f + i % 3) * unit * (1f - .6f * t)
                    path.reset()
                    path.moveTo(p.x, p.y - r)
                    path.lineTo(p.x + r, p.y + r * .6f)
                    path.lineTo(p.x - r, p.y + r)
                    path.close()
                    drawPath(path, (if (i % 3 == 0) accent else soft).copy(alpha = fade))
                    drawPath(path, ink.copy(alpha = fade), style = Stroke(unit))
                    drawLine(ink.copy(alpha = fade), p, Offset(p.x, p.y - r), unit)
                }
            } else if (t < .48f) {
                // Upstream secondary controls flick three small corner wedges, not a full explosion.
                val fade = 1f - t / .48f
                repeat(3) { i ->
                    val angle = -1.05 + (i - 1) * .36
                    val direction = Offset(cos(angle).toFloat(), sin(angle).toFloat())
                    val p = Offset(size.width - 8f * unit, 0f) + direction * ((5f + 24f * t) * unit)
                    val normal = Offset(-direction.y, direction.x) * (3f * unit)
                    path.reset()
                    path.moveTo(p.x + normal.x, p.y + normal.y)
                    path.lineTo(p.x + direction.x * 17f * unit, p.y + direction.y * 17f * unit)
                    path.lineTo(p.x - normal.x, p.y - normal.y)
                    path.close()
                    drawPath(path, accent.copy(alpha = fade))
                }
            }
        }
    }.graphicsLayer {
        scaleY = if (still) 1f else squash.value
        scaleX = if (still) 1f else 1f + (1f - squash.value) * if (primary) .24f else .3f
    }
}
