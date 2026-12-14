package com.utako.app.ui.effects

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.collect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

// Native adaptation of finktheartist/sakuga-vfx/button/button.js; MIT: licenses/sakuga-vfx-MIT.txt.
private val SakugaPrimary = Color(0xFF8F8DF7)
internal val SakugaSoft = Color(0xFFB8B3FF)
private val SakugaAccent = Color(0xFFFF5FA8)
private val impactInk = ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
    -2f, 0f, 0f, 0f, 315f,
    -2f, 0f, 0f, 0f, 312f,
    -1.6f, 0f, 0f, 0f, 303f,
    0f, 0f, 0f, 1f, 0f,
)))

internal fun Modifier.sakugaButton(fill: Color, ink: Color, dark: Boolean) = drawBehind {
    val corner = CornerRadius(15.dp.toPx())
    drawRoundRect(if (dark) Color(0xFF5954B4) else SakugaSoft, Offset(6.dp.toPx(), 7.dp.toPx()), size, corner)
    drawRoundRect(fill, cornerRadius = corner)
    drawRoundRect(ink, cornerRadius = corner, style = Stroke(3.2.dp.toPx()))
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

/** Event-driven only. Compose's host motion scale controls both springs and effects. */
@Composable
internal fun Modifier.sakugaImpact(source: MutableInteractionSource, primary: Boolean, dark: Boolean,
    face: Color, line: Color): Modifier {
    val scope = rememberCoroutineScope()
    val still = (scope.coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) <= 0f
    val squash = remember { Animatable(1f) }
    val life = if (primary) 1.45f else .5f
    val impact = remember(primary) { Animatable(life) }
    val press = remember { Animatable(.4f) }
    var particles by remember { mutableStateOf<SakugaParticles?>(null) }
    LaunchedEffect(source, still, primary) {
        squash.snapTo(1f)
        impact.snapTo(life)
        press.snapTo(.4f)
        val events = SakugaPressEvents()
        var movement: Job? = null
        var effect: Job? = null
        var windup: Job? = null
        source.interactions.collect { event ->
            val released = events.accept(event, !still)
            if (event is PressInteraction && !still) {
                if (primary && event is PressInteraction.Press) {
                    windup?.cancel()
                    windup = launch {
                        press.snapTo(0f)
                        press.animateTo(.4f, tween(400, easing = LinearEasing))
                    }
                } else if (event is PressInteraction.Cancel && !events.held) {
                    windup?.cancel()
                    press.snapTo(.4f)
                }
                movement?.cancel()
                movement = launch {
                    if (released) squash.snapTo(minOf(squash.value, if (primary) .6f else .8f))
                    squash.animateTo(if (events.held) if (primary) .5f else .72f else 1f,
                        spring(dampingRatio = .33f, stiffness = 520f))
                }
            }
            if (released) {
                // ponytail: latest impact replaces older particles; add a bounded pool only for overlapping FX.
                effect?.cancel()
                if (primary) particles = SakugaParticles(Random.nextInt())
                effect = launch {
                    impact.snapTo(0f)
                    impact.animateTo(life, tween(if (primary) 1450 else 500, easing = LinearEasing))
                    particles = null
                }
            }
        }
    }
    val contour = if (dark) SakugaSoft else Color(0xFF5A4FD8)
    val shade = if (dark) Color(0xFF302A4C) else SakugaSoft
    return sakugaFront(!still && (press.isRunning || impact.isRunning)) {
        val time = impact.value
        if (primary) {
            if (press.value < .4f) {
                ticks(Offset(center.x, -6.dp.toPx()), press.value / .4f, -1.57f, 14f, .5f)
                wob(press.value / .3f, 10f, line)
            }
            particles?.foreground(this, time, face, shade, line, contour)
        } else ticks(Offset(size.width - 8.dp.toPx(), -4.dp.toPx()), time / .5f, -1.05f, 17f, .36f)
    }.drawWithCache {
        onDrawBehind {
            if (!still && primary && impact.value < .48f) particles?.burst(this, impact.value, face, shade, contour)
        }
    }.graphicsLayer {
        val t = if (still || !primary) 1.45f else impact.value
        val pop = if (t < .85f) 1f + .24f * decay(t, 6f, 16.25f) else 1f
        val y = if (still) 1f else if (t in 0.2f..0.85f) squash.value + .22f * decay(t - .2f, 7.5f, 21.5f) else squash.value
        scaleY = y * pop
        scaleX = (1f + (1f - y) * if (primary) .24f else .3f) * pop
        rotationZ = if (t < 1f) -5f * decay(t, 5f, 15.33f) else 0f
        colorFilter = if (t < .19f) impactInk else null
    }
}

private fun decay(t: Float, damping: Float, frequency: Float) =
    exp(-damping * t) * (cos(frequency * t) + damping / frequency * sin(frequency * t))

private fun DrawScope.wob(q: Float, radius: Float, ink: Color) {
    if (q !in 0f..1f) return
    for (side in listOf(-1, 1)) repeat(2) {
        val r = (radius + it * 7 + out(q) * 8) * density
        val pivot = center + Offset(side * (size.width / 2 + (6 - radius) * density), 0f)
        drawArc(ink, if (side > 0) -26f else 154f, 52f, false, pivot - Offset(r, r), Size(r * 2, r * 2),
            style = Stroke(2.2.dp.toPx() * (1f - q)))
    }
}

internal fun DrawScope.ticks(origin: Offset, q: Float, direction: Float, length: Float, fan: Float, count: Int = 3) {
    val start = 4f + length * 1.25f * into((q - .4f) / .6f)
    val end = 4f + length * 1.25f * out(q / .5f)
    if (end - start < .6f) return
    val width = .07f + 2.2f / (end + 8f)
    fun point(a: Float, r: Float) = origin + Offset(cos(a), sin(a)) * (r * density)
    repeat(count) {
        val a = direction + (it - (count - 1) / 2f) * fan
        drawPath(polygon(listOf(point(a, start), point(a - width, end), point(a + width, end))), SakugaAccent)
    }
}

private fun word(name: String) = lazy {
    val data = SakugaPressEvents::class.java.getResourceAsStream("/sakuga/$name.path")?.bufferedReader()?.use { it.readText() }
    data?.let { PathParser().parsePathString(it.trim()).toPath() }
}
internal val don by word("don")
internal val shu by word("shu")

internal fun DrawScope.lettering(path: Path?, position: Offset, time: Float, life: Float, width: Float, ink: Color, edge: Color) {
    if (path == null || time >= life) return
    val factor = (1f - .8f * decay(time, 8.5f, 21.16f)) * (1f - into((time / life - .85f) / .15f)) * width * density / 520f
    if (factor <= .001f) return
    val bounds = path.getBounds()
    translate(position.x + sin(time * 31f) * .8f * density, position.y + cos(time * 27f) * .8f * density) {
        rotate(-6.88f + sin(time * 6f) * 1.72f, Offset.Zero) {
            scale(factor, factor, Offset.Zero) {
                translate(-bounds.center.x, -bounds.center.y) {
                    drawPath(path, edge, style = Stroke(37.44f, join = StrokeJoin.Round))
                    drawPath(path, ink)
                }
            }
        }
    }
}

private fun unit(value: Float) = value.coerceIn(0f, 1f)
internal fun out(value: Float): Float { val v = 1f - unit(value); return 1f - v * v * v }
internal fun into(value: Float): Float { val v = unit(value); return v * v * v }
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
    private val shards = List(15) { i ->
        val late = i >= 11
        val mesh = when (random.nextInt(100)) { in 0..44 -> pyramid; in 45..79 -> frustum; else -> cube }
        Shard(mesh, if (late) range(1.07f, 2.07f) else range(0f, 6.28f),
            (if (late) 20f else 260f) * range(.5f, 1.15f), (if (late) 6f else 9f) * range(.85f, 1.38f),
            (if (late) .75f else .95f) * range(.72f, 1.04f), range(0f, 6.28f), range(-6.2f, 6.2f),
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
        cel(inner, face, shade, contour, Offset(-2.1f, -3f) * density, alpha)
    }

    fun foreground(draw: DrawScope, time: Float, face: Color, shade: Color, ink: Color, contour: Color) = with(draw) {
        shards.forEachIndexed { i, shard ->
            val late = i >= 11
            val t = if (late) time - .2f else time
            val q = t / shard.life
            if (q in 0f..1f) {
                val radius = shard.size * back(t / .1f) * (1f - into((q - .58f) / .42f))
                if (radius > 1.2f) {
                    val origin = if (!late) Offset.Zero else Offset(if (i < 13) -30f else 34f, 30f)
                    val position = center + (origin + Offset(cos(shard.angle) * shard.speed * t,
                        sin(shard.angle) * shard.speed * t + (if (late) 380f else 300f) * t * t)) * density
                    // Upstream's stepped rotation (on twos), orthographic faceted crystal.
                    val frame = kotlin.math.floor(t * 16f) / 16f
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
                val cloud = Path()
                val arcs = Path()
                puff.lobes.forEach { (angle, distance, radius, phase, speed) ->
                    val a = angle + .9f * time * speed
                    val c = origin + Offset(cos(a) * distance * (.5f + .9f * out(q)),
                        sin(a) * distance * (.5f + .9f * out(q)) - 5f * speed * out(q)) * density
                    val r = radius * growth * (1f + .05f * sin(9f * time + phase)) * density
                    if (r > .3f) {
                        val bounds = androidx.compose.ui.geometry.Rect(c, r)
                        cloud.addOval(bounds)
                        if (r > 3.dp.toPx()) arcs.arcTo(bounds, -155f, 126f, true)
                    }
                }
                cel(cloud, face, shade, contour, Offset(.15f, -.39f) * (puff.size * growth * density))
                drawPath(arcs, contour, style = Stroke(1.125.dp.toPx()))
            }
        }
        lettering(don, center + Offset(10f, -84f) * density, time, 1.05f, 176f, ink, face)
        ticks(center + Offset(-96f, -70f) * density, time / .45f, -2.4f, 22f, .42f, 2)
        ticks(center + Offset(110f, -60f) * density, time / .45f, -.7f, 22f, .42f, 2)
        wob((time - .2f) / .45f, 16f, ink)
        fun ring(delay: Float, life: Float, r: Float, x: Float, y: Float, vx: Float, vy: Float) {
            val t = time - delay
            val q = t / life
            if (q !in 0f..1f) return
            val radius = r * density * back(t / .22f) * (1f - into((q - .6f) / .4f))
            if (radius < 1f) return
            val origin = center + (Offset(x, y) + Offset(vx, vy) * (out(q) * life)) * density
            val path = Path().apply {
                fillType = PathFillType.EvenOdd
                repeat(2) { edge ->
                    repeat(48) { i ->
                        val a = (2 * PI * i / 48).toFloat()
                        val bump = if (edge == 0) .09f else .05f
                        val rr = radius * (if (edge == 0) 1f else .42f + .22f * q) * (1f + bump * sin(a * 9 + rotation + t * 2))
                        val p = origin + Offset(cos(a), sin(a) * .52f) * rr
                        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
                    }
                    close()
                }
            }
            rotate(-14.32f, origin) { cel(path, face, shade, contour, Offset(.06f, -.2f) * (r * density)) }
        }
        ring(.2f, 1.25f, 30f, 6f, -44f, 22f, -52f)
        ring(.29f, 1.1f, 18f, 54f, -50f, 34f, -40f)
        ring(.37f, .95f, 10f, 86f, -46f, 40f, -30f)
    }
}

internal fun DrawScope.cel(path: Path, face: Color, shade: Color, contour: Color, offset: Offset, alpha: Float = 1f) {
    drawPath(path, contour, alpha, Stroke(3.dp.toPx(), join = StrokeJoin.Round))
    drawPath(path, shade, alpha)
    clipPath(path) { translate(offset.x, offset.y) { drawPath(path, face, alpha) } }
}

private data class Shard(val mesh: Mesh, val angle: Float, val speed: Float, val size: Float, val life: Float,
    val x: Float, val vx: Float, val y: Float, val vy: Float, val z: Float, val vz: Float)
private data class Puff(val dx: Float, val dy: Float, val size: Float, val life: Float, val lobes: List<FloatArray>)

private class Mesh(val vertices: List<FloatArray>, val faces: List<List<Int>>)
private val pyramid = Mesh(listOf(
    floatArrayOf(.06f, -1.25f, .04f), floatArrayOf(-.98f, .72f, -.92f),
    floatArrayOf(.96f, .72f, -.92f), floatArrayOf(.96f, .72f, .94f), floatArrayOf(-.98f, .72f, .94f),
), listOf(listOf(1, 4, 3, 2), listOf(0, 1, 2), listOf(0, 2, 3), listOf(0, 3, 4), listOf(0, 4, 1)))
private fun square(r: Float, y: Float) = listOf(floatArrayOf(-r, y, -r), floatArrayOf(r, y, -r),
    floatArrayOf(r, y, r), floatArrayOf(-r, y, r))
private val sides = listOf(listOf(0, 1, 2, 3), listOf(4, 7, 6, 5), listOf(0, 4, 5, 1),
    listOf(1, 5, 6, 2), listOf(2, 6, 7, 3), listOf(3, 7, 4, 0))
private val frustum = Mesh(square(.64f, -.82f) + square(1.04f, .92f), sides)
private val cube = Mesh(square(1f, -1f) + square(1f, 1f), sides)

private fun DrawScope.crystal(position: Offset, radius: Float, shard: Shard, time: Float,
    face: Color, shade: Color, ink: Color, alpha: Float) {
    val ax = shard.x + shard.vx * time; val ay = shard.y + shard.vy * time
    val vertices = shard.mesh.vertices.map { (x0, y0, z0) ->
        val x = x0 * (if (shard.mesh === pyramid) 1.05f else 1.08f)
        val y = y0 * (if (shard.mesh === pyramid) 1.15f else .88f); val z = z0 * .92f
        val y1 = y * cos(ax) - z * sin(ax); val z1 = y * sin(ax) + z * cos(ax)
        floatArrayOf(x * cos(ay) + z1 * sin(ay), y1, -x * sin(ay) + z1 * cos(ay))
    }
    val faces = shard.mesh.faces
        .map { indices -> indices.map { vertices[it] } }
        .filter { points ->
            val a = points[0]; val b = points[1]; val c = points[2]
            (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]) > .04f
        }.sortedBy { points -> points.sumOf { it[2].toDouble() } / points.size }
    translate(position.x, position.y) {
        rotate((shard.z + shard.vz * time) * 180f / PI.toFloat(), Offset.Zero) {
            faces.forEachIndexed { i, points ->
                val path = polygon(points.map { Offset(it[0], it[1]) * radius })
                drawPath(path, when (i) { faces.lastIndex -> face; 0 -> SakugaPrimary; else -> shade }, alpha)
                drawPath(path, ink, alpha, Stroke((radius * .21f).coerceIn(1.1.dp.toPx(), 1.85.dp.toPx())))
            }
        }
    }
}
