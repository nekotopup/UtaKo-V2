package com.utako.desktop

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

// Native adaptation of finktheartist/sakuga-vfx/button/button.js; MIT: licenses/sakuga-vfx-MIT.txt.
internal val SakugaPrimary = Color(0xFF8F8DF7)
internal val SakugaInk = Color(0xFF1D1A4A)
private val SakugaSoft = Color(0xFFB8B3FF)
private val SakugaAccent = Color(0xFFFF5FA8)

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

/** CSS-like hard shadow outside the face; layout bounds and hit targets never squash. */
internal fun Modifier.sakugaPanel(fill: Color = Palette.surface): Modifier {
    val line = Palette.line
    val shade = if (Palette.dark) Color(0xFF302A4C) else SakugaSoft
    return drawWithCache {
        val radius = CornerRadius(15.dp.toPx())
        val width = 3.2.dp.toPx()
        onDrawBehind {
            drawRoundRect(shade, Offset(6.dp.toPx(), 7.dp.toPx()), size, radius)
            drawRoundRect(fill, cornerRadius = radius)
            drawRoundRect(line, Offset(width / 2, width / 2),
                Size((size.width - width).coerceAtLeast(0f), (size.height - width).coerceAtLeast(0f)),
                CornerRadius((radius.x - width / 2).coerceAtLeast(0f)), style = Stroke(width))
        }
    }
}

/** Match release to its press, not a sampled boolean: same-frame taps and cancellations differ. */
internal class SakugaPressEvents {
    private val presses = mutableSetOf<PressInteraction.Press>()
    val held get() = presses.isNotEmpty()
    fun accept(event: Interaction, motionEnabled: Boolean): Boolean = when (event) {
        is PressInteraction.Press -> { presses.add(event); false }
        is PressInteraction.Release -> presses.remove(event.press) && motionEnabled
        is PressInteraction.Cancel -> { presses.remove(event.press); false }
        else -> false
    }
}

/** Event-driven only. Compose's host motion scale controls both springs and the one-second FX. */
@Composable
internal fun Modifier.sakugaPress(source: MutableInteractionSource, primary: Boolean = false): Modifier {
    if (!Palette.sakugaStyle) return this
    val scope = rememberCoroutineScope()
    val still = (scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) <= 0f
    val squash = remember { Animatable(1f) }
    val impact = remember { Animatable(1f) }
    var particles by remember { mutableStateOf(SakugaParticles(0)) }
    LaunchedEffect(source, still, primary) {
        squash.snapTo(1f)
        impact.snapTo(1f)
        val events = SakugaPressEvents()
        var movement: Job? = null
        var effect: Job? = null
        source.interactions.collect { event ->
            val released = events.accept(event, !still)
            if (event is PressInteraction && !still) {
                movement?.cancel()
                movement = launch {
                    if (released) squash.snapTo(minOf(squash.value, if (primary) .6f else .8f))
                    squash.animateTo(if (events.held) if (primary) .5f else .72f else 1f,
                        spring(dampingRatio = 15f / (2f * sqrt(520f)), stiffness = 520f))
                }
            }
            if (released) {
                // ponytail: latest impact replaces older particles; add a bounded pool only for overlapping FX.
                effect?.cancel()
                particles = SakugaParticles(Random.nextInt())
                effect = launch {
                    impact.snapTo(0f)
                    impact.animateTo(1f, tween(1050, easing = LinearEasing))
                }
            }
        }
    }
    val face = Palette.surface
    val line = Palette.ink
    val contour = if (Palette.dark) SakugaSoft else Color(0xFF5A4FD8)
    val shade = if (Palette.dark) Color(0xFF302A4C) else SakugaSoft
    return drawWithCache {
        onDrawWithContent {
            val time = if (still) 1.05f else impact.value * 1.05f
            if (primary && time < .48f) particles.burst(this, time, face, shade, contour)
            drawContent()
            if (primary && time < 1.05f) particles.foreground(this, time, face, shade, line, contour)
            else if (!primary && time < .36f) {
                val progress = time / .36f
                val length = 17.dp.toPx() * (1f - progress)
                repeat(3) { i ->
                    val angle = (-PI / 2 + i * PI / 4).toFloat()
                    val direction = Offset(cos(angle), sin(angle))
                    val cross = Offset(-direction.y, direction.x)
                    val start = Offset(size.width - 3.dp.toPx(), 3.dp.toPx()) + direction * (8.dp.toPx() + progress * 25.dp.toPx())
                    drawPath(polygon(listOf(start - cross * length * .2f,
                        start + direction * length, start + cross * length * .2f)), SakugaAccent, 1f - progress)
                }
            }
        }
    }.graphicsLayer {
        scaleY = if (still) 1f else squash.value
        scaleX = if (still) 1f else 1f + (1f - squash.value) * if (primary) .24f else .3f
    }
}

private fun unit(value: Float) = value.coerceIn(0f, 1f)
private fun out(value: Float): Float { val v = 1f - unit(value); return 1f - v * v * v }
private fun into(value: Float): Float { val v = unit(value); return v * v * v }
private fun back(value: Float): Float { val v = unit(value) - 1f; return 1f + 2.70158f * v * v * v + 1.70158f * v * v }
private fun polygon(points: List<Offset>) = Path().apply {
    moveTo(points[0].x, points[0].y)
    points.drop(1).forEach { lineTo(it.x, it.y) }
    close()
}

/** Geometry sampled once per release; no randomness, timers or work while idle. */
private class SakugaParticles(seed: Int) {
    private val random = Random(seed)
    private fun range(low: Float, high: Float) = low + random.nextFloat() * (high - low)
    private val rotation = range(0f, (2 * PI).toFloat())
    private val spikes = List(34) { if (it % 2 == 0) range(.75f, 1.15f) else range(.34f, .5f) }
    private val needles = List(8) { floatArrayOf((2 * PI * it / 8).toFloat() + range(0f, .5f), range(1.25f, 1.75f), range(.03f, .055f)) }
    private val shards = List(11) {
        Shard(range(0f, (2 * PI).toFloat()), 260f * range(.5f, 1.15f), 9f * range(.85f, 1.38f),
            .95f * range(.72f, 1.04f), range(0f, 6.28f), range(-6.2f, 6.2f),
            range(0f, 6.28f), range(-6.2f, 6.2f), range(0f, 6.28f), range(-5f, 5f))
    }
    private val puffs = List(4) { i ->
        val size = range(12f, 16f)
        Puff(if (i % 2 == 0) -1f else 1f, floatArrayOf(-.5f, -1f, .9f, 1f)[i], size, range(.75f, 1.05f),
            List(6) { n -> if (n == 0) floatArrayOf(0f, 0f, size, 0f, 1f) else
                floatArrayOf((2 * PI * n / 5).toFloat() + range(0f, .6f), range(.25f, .9f) * size,
                    range(.55f, 1f) * size, range(0f, 6.28f), range(.6f, 1.3f)) })
    }

    fun burst(draw: DrawScope, time: Float, face: Color, shade: Color, contour: Color) = with(draw) {
        val q = time / .48f
        val r = 98.dp.toPx() * out(q / .3f)
        val hollow = 1f + 1.3f * into((q - .35f) / .65f)
        val alpha = 1f - into(q)
        fun star(multiplier: Float, turn: Float) = polygon(spikes.mapIndexed { i, jitter ->
            val a = rotation + turn + (2 * PI * i / 34).toFloat()
            val radius = r * multiplier * jitter * if (i % 2 == 0) 1f else hollow
            center + Offset(cos(a), sin(a)) * radius
        })
        needles.forEach { (a, length, width) ->
            val base = .6f * r * minOf(1.9f, hollow)
            val tip = r * length
            if (tip > base) drawPath(polygon(listOf(
                center + Offset(cos(a - width), sin(a - width)) * base,
                center + Offset(cos(a), sin(a)) * tip,
                center + Offset(cos(a + width), sin(a + width)) * base)), SakugaAccent, alpha)
        }
        val outer = star(1.16f, .19f)
        drawPath(outer, shade, alpha)
        drawPath(outer, contour, alpha, Stroke(1.2.dp.toPx()))
        val inner = star(.84f, 0f)
        drawPath(inner, face, alpha)
        drawPath(inner, contour, alpha, Stroke(2.8.dp.toPx()))
    }

    fun foreground(draw: DrawScope, time: Float, face: Color, shade: Color, ink: Color, contour: Color) = with(draw) {
        shards.forEach { shard ->
            val q = time / shard.life
            if (q < 1f) {
                val radius = shard.size * back(time / .1f) * (1f - into((q - .58f) / .42f))
                if (radius > 1.2f) {
                    val position = center + Offset(cos(shard.angle) * shard.speed * time,
                        sin(shard.angle) * shard.speed * time + 300f * time * time) * density
                    // Upstream's stepped rotation (on twos), orthographic faceted crystal.
                    val frame = kotlin.math.floor(time * 16f) / 16f
                    crystal(position, radius.dp.toPx(), shard, frame, face, shade, ink, 1f - into(q))
                }
            }
        }
        puffs.forEach { puff ->
            val q = time / puff.life
            if (q < 1f) {
                val growth = back(time / .22f) * (1f - into((q - .55f) / .45f))
                val origin = center + Offset(puff.dx * (size.width / 2f + 6.dp.toPx()), 26.dp.toPx() * puff.dy) +
                    Offset(46f * puff.dx, 30f * puff.dy - 6f) * (out(q) * puff.life * density)
                var cloud = Path()
                puff.lobes.forEach { (angle, distance, radius, phase, speed) ->
                    val a = angle + .9f * time * speed
                    val c = origin + Offset(cos(a) * distance * (.5f + .9f * out(q)),
                        sin(a) * distance * (.5f + .9f * out(q)) - 5f * speed * out(q)) * density
                    val r = radius * growth * (1f + .05f * sin(9f * time + phase)) * density
                    if (r > .3f) cloud = Path.combine(PathOperation.Union, cloud, Path().apply {
                        addOval(androidx.compose.ui.geometry.Rect(c - Offset(r, r), c + Offset(r, r)))
                    })
                }
                val alpha = 1f - into(q)
                drawPath(cloud, shade, alpha)
                // Inset highlight follows the same lobed silhouette, not overlapping circle outlines.
                clipPath(cloud) {
                    translate(.15f * puff.size * growth * density, -.39f * puff.size * growth * density) {
                        drawPath(cloud, face, alpha)
                    }
                }
                drawPath(cloud, contour, alpha, Stroke(3.dp.toPx()))
            }
        }
    }
}

private data class Shard(val angle: Float, val speed: Float, val size: Float, val life: Float,
    val x: Float, val vx: Float, val y: Float, val vy: Float, val z: Float, val vz: Float)
private data class Puff(val dx: Float, val dy: Float, val size: Float, val life: Float, val lobes: List<FloatArray>)

private fun DrawScope.crystal(position: Offset, radius: Float, shard: Shard, time: Float,
    face: Color, shade: Color, ink: Color, alpha: Float) {
    val ax = shard.x + shard.vx * time; val ay = shard.y + shard.vy * time
    // ponytail: pyramid mesh only; add upstream cubes/frustums when distinct crystal silhouettes are needed.
    val vertices = listOf(
        floatArrayOf(.06f, -1.25f, .04f), floatArrayOf(-.98f, .72f, -.92f),
        floatArrayOf(.96f, .72f, -.92f), floatArrayOf(.96f, .72f, .94f), floatArrayOf(-.98f, .72f, .94f),
    ).map { (x0, y0, z0) ->
        val x = x0 * 1.05f; val y = y0 * 1.15f; val z = z0 * .92f
        val y1 = y * cos(ax) - z * sin(ax); val z1 = y * sin(ax) + z * cos(ax)
        floatArrayOf(x * cos(ay) + z1 * sin(ay), y1, -x * sin(ay) + z1 * cos(ay))
    }
    val faces = listOf(listOf(1, 4, 3, 2), listOf(0, 1, 2), listOf(0, 2, 3), listOf(0, 3, 4), listOf(0, 4, 1))
        .map { indices -> indices.map { vertices[it] } }
        .filter { points ->
            val a = points[0]; val b = points[1]; val c = points[2]
            (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]) > .04f
        }.sortedBy { points -> points.sumOf { it[2].toDouble() } / points.size }
    translate(position.x, position.y) {
        rotate((shard.z + shard.vz * time) * 180f / PI.toFloat(), Offset.Zero) {
            faces.forEachIndexed { i, points ->
                val path = polygon(points.map { Offset(it[0], it[1]) * radius })
                drawPath(path, when (i) { 0 -> SakugaPrimary; faces.lastIndex -> face; else -> shade }, alpha)
                drawPath(path, ink, alpha, Stroke((radius * .21f).coerceIn(1.1.dp.toPx(), 1.85.dp.toPx())))
            }
        }
    }
}
