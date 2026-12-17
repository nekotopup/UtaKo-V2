package com.utako.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import com.utako.app.ui.Icon
import com.utako.app.ui.components.SakugaIconButton as IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utako.app.data.source.isRadio
import com.utako.app.player.PlayerUiState
import com.utako.app.ui.Icons
import com.utako.app.ui.nowplaying.songSwipeGestures
import com.utako.app.ui.theme.GlassSurface
import com.utako.app.ui.theme.GlassTint
import com.utako.app.ui.theme.LocalLiquidGlass
import com.utako.app.ui.theme.glass
import kotlinx.coroutines.launch

/** Stops at the current angle on pause; no frame loop while paused, hidden or animations are disabled. */
@Composable
internal fun rememberDiscRotation(playing: Boolean, songId: String): State<Float> {
    val angle = remember(songId) { Animatable(0f) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val reducedMotion = animationsOff(androidx.compose.ui.platform.LocalContext.current)
    LaunchedEffect(playing, lifecycle, reducedMotion, angle) {
        if (!playing || !lifecycle.isAtLeast(Lifecycle.State.RESUMED) || reducedMotion) return@LaunchedEffect
        while (true) {
            angle.animateTo(360f, tween(((360f - angle.value) / 360f * 12_000).toInt().coerceAtLeast(1), easing = LinearEasing))
            angle.snapTo(0f)
        }
    }
    return angle.asState()
}

/** Glass element 1 of 2. Sits above the bottom bar on every tab; pulled down, it closes. */
@Composable
fun MiniPlayer(state: PlayerUiState, position: () -> Long, onToggle: () -> Unit, onNext: () -> Unit, onOpen: () -> Unit, modifier: Modifier = Modifier, onPrev: (() -> Unit)? = null, onClose: (() -> Unit)? = null) {
    val song = state.current ?: return
    val shape = RoundedCornerShape(if (com.utako.app.ui.theme.LocalNeoStyle.current) com.utako.app.ui.theme.NeoRadius else 28.dp)
    val liquid = LocalLiquidGlass.current
    val pullDown = with(androidx.compose.ui.platform.LocalDensity.current) { 56.dp.toPx() }
    var dragged by remember(song.id) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val close by rememberUpdatedState(onClose)
    // springs the bar back under the finger after a pull that did not close it
    suspend fun settle(from: Float) {
        androidx.compose.animation.core.animate(from, 0f, animationSpec = androidx.compose.animation.core.spring(stiffness = 900f)) { v, _ -> dragged = v }
    }
    val surfaceModifier = modifier.fillMaxWidth().height(com.utako.app.ui.FadeBarSpec.MINI)
        .graphicsLayer { translationY = dragged; alpha = 1f - (dragged / (pullDown * 1.5f)).coerceIn(0f, .5f) }
        .then(if (liquid) Modifier else Modifier.glass(shape))
        .pointerInput(song.id, pullDown) {
            if (close == null) return@pointerInput
            detectVerticalDragGestures(
                onVerticalDrag = { change, amount ->
                    if (amount > 0f || dragged > 0f) {
                        change.consume()
                        dragged = (dragged + amount).coerceIn(0f, pullDown * 1.5f)
                    }
                },
                onDragEnd = {
                    val start = dragged
                    if (start >= pullDown) close?.invoke()
                    scope.launch { settle(start) }
                },
                onDragCancel = {
                    val start = dragged
                    scope.launch { settle(start) }
                },
            )
        }
        .songSwipeGestures(song.id, !song.isRadio, onNext, onPrev)
        .clickable(onClickLabel = "Open player", onClick = onOpen)
    val content: @Composable BoxScope.() -> Unit = {
        Row(Modifier.padding(start = 7.dp, end = 4.dp).height(com.utako.app.ui.FadeBarSpec.MINI), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            val rotation = rememberDiscRotation(state.isPlaying, song.id)
            Cover(song.id, song.thumbnailUrl, song.localThumbPath, 42.dp,
                modifier = Modifier.graphicsLayer { rotationZ = rotation.value }, radius = 21.dp, label = song.title)
            Column(Modifier.weight(1f)) {
                Text(song.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (rememberSlow(state.loading)) SLOW_TEXT else song.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onToggle, Modifier.size(48.dp), primary = true) { PlayGlyph(state, 24.dp, MaterialTheme.colorScheme.onSurface) }
            // a live station has nothing to skip to
            if (!song.isRadio) IconButton(onNext, Modifier.size(48.dp)) { Icon(Icons.Next, "Next song") }
        }
        val color = MaterialTheme.colorScheme.primary
        // position is read while drawing, so each tick only repaints this line
        Box(Modifier.align(Alignment.BottomStart).padding(horizontal = 26.dp).fillMaxWidth().height(2.dp).drawBehind {
            val fraction = if (state.durationMs > 0) (position().toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            drawRect(color, size = size.copy(width = size.width * fraction))
        })
    }
    if (liquid) GlassSurface(shape, surfaceModifier, alpha = GlassTint.NAV_ALPHA, content = content)
    else Box(surfaceModifier, content = content)
}
