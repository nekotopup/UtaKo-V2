package com.utako.app.ui.effects

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.*

/** Follow Material's drag events only. Playback ticks, cancelled drags and song changes never fire a slash. */
@Composable
internal fun Modifier.sakugaSeek(source: InteractionSource, fraction: Float, face: Color, ink: Color): Modifier {
    val progress by rememberUpdatedState(fraction)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val still = (rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f) <= 0f
    val follow = remember { Animatable(fraction) }
    val release = remember { Animatable(1f) }
    var dragging by remember { mutableStateOf(false) }
    var direction by remember { mutableFloatStateOf(1f) }
    var dragSpeed by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(source, still, rtl) {
        dragging = false
        dragSpeed = 0f
        release.snapTo(1f)
        if (still) return@LaunchedEffect
        var motion: Job? = null
        var peak = 0f
        source.interactions.collect { event ->
            when (event) {
                is DragInteraction.Start -> {
                    motion?.cancel()
                    release.snapTo(1f)
                    follow.snapTo(progress)
                    dragging = true
                    peak = 0f
                    motion = launch {
                        snapshotFlow { progress }.collectLatest { target ->
                            follow.animateTo(target, spring(dampingRatio = .73f, stiffness = 420f, visibilityThreshold = .0005f)) {
                                dragSpeed = velocity * if (rtl) -1f else 1f
                                if (abs(dragSpeed) > abs(peak)) peak = dragSpeed
                            }
                        }
                    }
                }
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    if (!dragging) return@collect
                    motion?.cancel()
                    dragging = false
                    dragSpeed = 0f
                    if (event is DragInteraction.Stop && abs(peak) > 1.3f) {
                        direction = peak.sign
                        motion = launch {
                            release.snapTo(0f)
                            release.animateTo(1f, tween(1000, easing = LinearEasing))
                        }
                    }
                }
            }
        }
    }
    fun DrawScope.thumb(): Offset {
        val f = if (dragging) follow.value.coerceIn(0f, 1f) else progress
        return Offset(size.width * (if (rtl) 1f - f else f), center.y)
    }
    return sakugaFront(!still && (dragging || release.isRunning)) {
        val t = release.value
        val speed = abs(dragSpeed)
        val dir = if (dragging) dragSpeed.sign else direction
        val p = thumb()
        if (dragging && speed < .35f) return@sakugaFront
        if (t < .5f) {
            val head = out(t / .21f)
            val tail = into((t - .11f) / .39f)
            translate(p.x + dir * 34.dp.toPx(), p.y) {
                scale(dir * density, density, Offset.Zero) {
                    fun crescent(width: Float) = Path().apply {
                        for (i in 0..56) {
                            val ratio = min(i, 56 - i) / 28f
                            val angle = (tail + (head - tail) * ratio - .5f) * 1.32f
                            val radius = 135f - if (i < 28) 0f else width * sin(PI.toFloat() * ratio)
                            val x = sin(angle) * radius; val y = 116f - cos(angle) * radius
                            if (i == 0) moveTo(x, y) else lineTo(x, y)
                        }
                        close()
                    }
                    val arc = crescent(12f)
                    drawPath(arc, SakugaSoft)
                    drawPath(crescent(5.3f), face)
                    drawPath(arc, ink, style = Stroke(1.8f))
                }
            }
            ticks(p + Offset(dir * 52f, -30f) * density, t / .4f, if (dir > 0) -.6f else -2.5f, 10f, .42f)
        }
        val strength = if (dragging) min(1f, speed / 2.4f) else 1f - into(t)
        val drift = if (dragging) 0f else out(t)
        if (dragging || t < 1f) repeat(3) { i ->
            val origin = p - Offset(dir * (22 + i * 17 + 22 * drift), 4 + i * 6 + 24 * drift) * density
            val radius = (8 + i * 2) * strength * density
            val cloud = Path().apply {
                addOval(Rect(origin, radius))
                addOval(Rect(origin + Offset(.8f, -.4f) * radius, .72f * radius))
                addOval(Rect(origin - Offset(.8f, .2f) * radius, .65f * radius))
            }
            cel(cloud, face, SakugaSoft, ink, Offset(.15f, -.39f) * radius)
            if (dragging) drawLine(ink, p - Offset(dir * 16, 6f * i) * density,
                p - Offset(dir * (40 + 36 * strength), 6f * i) * density, 1.5.dp.toPx())
        }
        if (t < .75f) lettering(shu, p - Offset(dir * 6, 72f) * density, t, .75f, 104f, Color(0xFF5A4FD8), Color.White)
    }.drawWithContent {
        drawContent()
        val stretch = 1f + min(1.5f, abs(dragSpeed) * .3f)
        val p = thumb()
        scale(stretch, 1f / sqrt(stretch), p + Offset(dragSpeed.sign * 9.dp.toPx(), 0f)) {
            drawCircle(face, 9.dp.toPx(), p)
            drawCircle(ink, 9.dp.toPx(), p, style = Stroke(2.5.dp.toPx()))
        }
    }
}
