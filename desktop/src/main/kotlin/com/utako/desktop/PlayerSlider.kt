package com.utako.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.utako.app.data.PlayerSliderStyle
import com.utako.app.ui.effects.sakugaSeek
import kotlin.math.PI
import kotlin.math.sin

/** Same artwork and cancellation rules as Android; Material owns keyboard and progress semantics. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSlider(
    fraction: Float, durationMs: Long, songId: String?, style: PlayerSliderStyle,
    onChange: (Float) -> Unit, onFinish: () -> Unit, onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress by rememberUpdatedState(fraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f)
    val finish by rememberUpdatedState(onFinish)
    val cancel by rememberUpdatedState(onCancel)
    val active = Palette.accent
    val inactive = Palette.ink.copy(alpha = .14f)
    key(songId, durationMs) {
        val interaction = remember { SeekSliderInteractions() }
        val track = remember(style, active, inactive) {
            Modifier.fillMaxWidth().height(20.dp).drawWithCache {
                val thickness = (when (style) { PlayerSliderStyle.SLIM -> 2.dp; PlayerSliderStyle.WAVE -> 2.5.dp; else -> 6.dp }).toPx()
                val mid = size.height / 2f
                val wave = if (style == PlayerSliderStyle.WAVE) Path().apply {
                    val steps = (size.width / 2.dp.toPx()).toInt().coerceAtLeast(1)
                    for (i in 0..steps) {
                        val x = size.width * i / steps
                        val y = mid + sin(x / 24.dp.toPx() * (2 * PI).toFloat()) * 3.dp.toPx()
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                } else null
                val stroke = Stroke(thickness, cap = StrokeCap.Round)
                val rtl = layoutDirection == LayoutDirection.Rtl
                onDrawBehind {
                    val edge = size.width * if (rtl) 1f - progress else progress
                    if (wave != null) {
                        drawPath(wave, inactive, style = stroke)
                        clipRect(left = if (rtl) edge else 0f, right = if (rtl) size.width else edge) { drawPath(wave, active, style = stroke) }
                    } else {
                        val top = (size.height - thickness) / 2f
                        val radius = CornerRadius(thickness / 2f)
                        drawRoundRect(inactive, Offset(0f, top), Size(size.width, thickness), radius)
                        val width = size.width * progress
                        if (width > 0f) drawRoundRect(active, Offset(if (rtl) edge else 0f, top), Size(width, thickness), radius)
                    }
                }
            }
        }
        val sakuga = Palette.sakugaStyle && durationMs > 0
        val neo = Palette.neoStyle
        Slider(
            value = progress, onValueChange = onChange, enabled = durationMs > 0,
            onValueChangeFinished = { if (interaction.takeCancelled()) cancel() else finish() },
            interactionSource = interaction,
            colors = SliderDefaults.colors(thumbColor = active, activeTrackColor = active, inactiveTrackColor = inactive),
            thumb = {
                if (neo && durationMs > 0) Box(Modifier.size(18.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(NeoRadius)).background(active).border(2.dp, Palette.line, androidx.compose.foundation.shape.RoundedCornerShape(NeoRadius)))
                else if (!sakuga && style == PlayerSliderStyle.SLIM) Box(Modifier.size(10.dp).clip(CircleShape).background(active))
                else Spacer(Modifier.size(0.dp, 20.dp))
            },
            track = { Box(if (sakuga) Modifier.sakugaSeek(interaction, progress, Palette.surface, Palette.ink).then(track) else track) },
            modifier = modifier.fillMaxWidth().height(20.dp).semantics {
                contentDescription = "Song position"
                stateDescription = "${clock(seekPosition(progress, durationMs))} of ${clock(durationMs.coerceAtLeast(0))}"
            },
        )
    }
}

/** Material also finishes cancelled drags: record Cancel before its synchronous finish callback. */
internal class SeekSliderInteractions(
    private val source: MutableInteractionSource = MutableInteractionSource(),
) : MutableInteractionSource by source {
    private var cancelled = false
    private fun record(interaction: Interaction) {
        when (interaction) {
            is DragInteraction.Start -> cancelled = false
            is DragInteraction.Cancel -> cancelled = true
        }
    }
    fun takeCancelled(): Boolean = cancelled.also { cancelled = false }
    override suspend fun emit(interaction: Interaction) { record(interaction); source.emit(interaction) }
    override fun tryEmit(interaction: Interaction): Boolean { record(interaction); return source.tryEmit(interaction) }
}

internal fun seekPosition(fraction: Float, durationMs: Long): Long =
    if (durationMs <= 0 || !fraction.isFinite()) 0L
    else (fraction.coerceIn(0f, 1f).toDouble() * durationMs).toLong().coerceIn(0L, durationMs)

internal fun coverSwipeAction(distance: Float, threshold: Float): Int = when {
    !distance.isFinite() -> 0
    distance <= -threshold -> 1
    distance >= threshold -> -1
    else -> 0
}

/** Artwork only: never put this on a parent of the seek slider. */
@Composable
internal fun Modifier.songSwipeGestures(songId: String, enabled: Boolean, onNext: () -> Unit, onPrevious: () -> Unit): Modifier {
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    val next by rememberUpdatedState(onNext)
    val previous by rememberUpdatedState(onPrevious)
    return if (!enabled) this else pointerInput(songId, threshold) {
        var distance = 0f
        detectHorizontalDragGestures(
            onDragStart = { distance = 0f },
            onHorizontalDrag = { change, amount -> change.consume(); if (amount.isFinite()) distance += amount },
            onDragEnd = {
                when (coverSwipeAction(distance, threshold)) { 1 -> next(); -1 -> previous() }
                distance = 0f
            },
            onDragCancel = { distance = 0f },
        )
    }
}
