package com.utako.app.ui.nowplaying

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.MusicApp
import com.utako.app.data.PlayerSliderStyle
import com.utako.app.ui.effects.sakugaSeek
import com.utako.app.ui.theme.LocalSakugaStyle
import kotlin.math.PI
import kotlin.math.sin

@Composable
private fun selectedSliderStyle(): PlayerSliderStyle {
    val context = LocalContext.current
    // Previews and isolated Compose tests don't need an application container.
    val settings = remember(context) { (context.applicationContext as? MusicApp)?.container?.settings }
        ?: return PlayerSliderStyle.CLASSIC
    return settings.playerSliderStyle.collectAsStateWithLifecycle().value
}

/** Material owns touch, keyboard and adjustable progress semantics; only its artwork changes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerSlider(
    fraction: Float, durationMs: Long, activeColor: Color, inactiveColor: Color,
    onValueChange: (Float) -> Unit, onValueChangeFinished: () -> Unit, onDragCancel: () -> Unit,
    songId: String?, style: PlayerSliderStyle = selectedSliderStyle(), modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val cancel by rememberUpdatedState(onDragCancel)
    val finish by rememberUpdatedState(onValueChangeFinished)
    val progress by rememberUpdatedState(fraction.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f)
    // Discard Material's in-flight drag too when the track or its seekable duration changes.
    key(songId, durationMs) {
        // Material calls onValueChangeFinished even when a drag is cancelled. Observe Cancel
        // synchronously before that callback, not in an asynchronously collected flow.
        val interaction = remember { SeekSliderInteractions() }
        val trackModifier = remember(style, activeColor, inactiveColor) {
            Modifier.fillMaxWidth().height(20.dp).drawWithCache {
                val thickness = (if (style == PlayerSliderStyle.SLIM) 2.dp else if (style == PlayerSliderStyle.WAVE) 2.5.dp else 6.dp).toPx()
                val mid = size.height / 2f
                // Static geometry: no frame clock; progress only invalidates drawing, not this cache.
                val wave = if (style == PlayerSliderStyle.WAVE) Path().apply {
                    val wavelength = 24.dp.toPx()
                    val amplitude = 3.dp.toPx()
                    val steps = (size.width / 2.dp.toPx()).toInt().coerceAtLeast(1)
                    for (i in 0..steps) {
                        val x = size.width * i / steps
                        val y = mid + sin(x / wavelength * (2 * PI).toFloat()) * amplitude
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                } else null
                val stroke = Stroke(thickness, cap = StrokeCap.Round)
                val rtl = layoutDirection == LayoutDirection.Rtl
                onDrawBehind {
                    val filled = progress
                    if (wave != null) {
                        drawPath(wave, inactiveColor, style = stroke)
                        val edge = size.width * if (rtl) 1f - filled else filled
                        clipRect(left = if (rtl) edge else 0f, right = if (rtl) size.width else edge) {
                            drawPath(wave, activeColor, style = stroke)
                        }
                    } else {
                        val top = (size.height - thickness) / 2f
                        val radius = CornerRadius(thickness / 2f)
                        drawRoundRect(inactiveColor, Offset(0f, top), Size(size.width, thickness), radius)
                        val width = size.width * filled
                        if (width > 0f) drawRoundRect(activeColor, Offset(if (rtl) size.width - width else 0f, top), Size(width, thickness), radius)
                    }
                }
            }
        }
        val sakuga = LocalSakugaStyle.current && enabled && durationMs > 0
        val neo = com.utako.app.ui.theme.LocalNeoStyle.current
        Slider(
            value = progress, onValueChange = onValueChange,
            onValueChangeFinished = {
                val wasCancelled = interaction.cancelled
                interaction.cancelled = false
                if (wasCancelled) cancel() else finish()
            }, enabled = enabled && durationMs > 0,
            interactionSource = interaction,
            colors = SliderDefaults.colors(thumbColor = activeColor, activeTrackColor = activeColor, inactiveTrackColor = inactiveColor),
            thumb = {
                if (neo && enabled) Box(Modifier.size(18.dp).clip(RoundedCornerShape(com.utako.app.ui.theme.NeoRadius)).background(activeColor).border(2.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(com.utako.app.ui.theme.NeoRadius)))
                else if (!sakuga && style == PlayerSliderStyle.SLIM) Box(Modifier.size(10.dp).clip(CircleShape).background(activeColor))
                else Spacer(Modifier.size(0.dp, 20.dp))
            },
            track = {
                val colors = androidx.compose.material3.MaterialTheme.colorScheme
                Box(if (sakuga) Modifier.sakugaSeek(interaction, progress, colors.surface, colors.onSurface).then(trackModifier) else trackModifier)
            },
            modifier = modifier.fillMaxWidth().height(20.dp).semantics {
                contentDescription = "Song position"
                stateDescription = "${formatTime(seekPosition(fraction, durationMs))} of ${formatTime(durationMs)}"
            },
        )
    }
}

private class SeekSliderInteractions(
    private val source: MutableInteractionSource = MutableInteractionSource(),
) : MutableInteractionSource by source {
    var cancelled = false
    private fun record(interaction: Interaction) {
        when (interaction) {
            is DragInteraction.Start -> cancelled = false
            is DragInteraction.Cancel -> cancelled = true
        }
    }
    override suspend fun emit(interaction: Interaction) { record(interaction); source.emit(interaction) }
    override fun tryEmit(interaction: Interaction): Boolean { record(interaction); return source.tryEmit(interaction) }
}

internal fun seekPosition(fraction: Float, durationMs: Long): Long {
    if (durationMs <= 0 || !fraction.isFinite()) return 0L
    return (fraction.coerceIn(0f, 1f).toDouble() * durationMs).toLong().coerceIn(0L, durationMs)
}

internal enum class CoverSwipeAction { NEXT, PREVIOUS }

/** Attach only to artwork/the mini player, never to a parent containing the seek slider. */
@Composable
internal fun Modifier.songSwipeGestures(
    songId: String, enabled: Boolean, onNext: () -> Unit, onPrev: (() -> Unit)?,
): Modifier {
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    val next by rememberUpdatedState(onNext)
    val previous by rememberUpdatedState(onPrev)
    return if (!enabled) this else pointerInput(songId, threshold) {
        val swipe = CoverSwipeGesture(threshold)
        // Native axis locking leaves vertical dismiss/scroll alone; touch slop is excluded.
        detectHorizontalDragGestures(
            onDragStart = { swipe.start() },
            onHorizontalDrag = { change, amount -> change.consume(); swipe.drag(amount) },
            onDragEnd = {
                when (swipe.finish()) {
                    CoverSwipeAction.NEXT -> next()
                    CoverSwipeAction.PREVIOUS -> previous?.invoke()
                    null -> Unit
                }
            },
            onDragCancel = swipe::cancel,
        )
    }
}

/** One release, one action. A cancelled or unfinished gesture never skips a song. */
internal class CoverSwipeGesture(private val thresholdPx: Float) {
    init { require(thresholdPx.isFinite() && thresholdPx > 0f) }
    private var active = false
    private var distance = 0f
    fun start() { distance = 0f; active = true }
    fun drag(delta: Float) { if (active && delta.isFinite()) distance += delta }
    fun cancel() { distance = 0f; active = false }
    fun finish(): CoverSwipeAction? {
        val action = when {
            !active -> null
            distance <= -thresholdPx -> CoverSwipeAction.NEXT
            distance >= thresholdPx -> CoverSwipeAction.PREVIOUS
            else -> null
        }
        cancel()
        return action
    }
}
