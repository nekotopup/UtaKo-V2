package com.utako.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.utako.app.R
import kotlinx.coroutines.withTimeoutOrNull

// ponytail: the new bitmap fades intact; use vector animation only if new artwork needs it.
enum class SplashPage { HOME, WELCOME }

class SplashStart {
    val icon = mutableStateOf<Offset?>(null)
}

fun shouldPlaySplash(fresh: Boolean, playedBefore: Boolean, animationsOff: Boolean) = fresh && !playedBefore && !animationsOff

// Existing screens report their positions here while the splash is visible.
internal object SplashTargets {
    @Volatile var active = false
    val rects = mutableStateMapOf<String, Rect>()
    fun start() { rects.clear(); active = true }
    fun report(key: String, rect: Rect) { if (active) rects[key] = rect }
}

fun Modifier.splashTarget(key: String?): Modifier = if (key == null) this else onGloballyPositioned {
    if (SplashTargets.active) SplashTargets.report(key, Rect(it.localToRoot(Offset.Zero), it.localToRoot(Offset(it.size.width.toFloat(), it.size.height.toFloat()))))
}

internal object SplashTime {
    const val HOLD = 200L
    const val FADE = 300
    const val END = HOLD + FADE
    const val CAP_MS = 2500L
}

@Composable
@Suppress("UNUSED_PARAMETER")
fun SplashHost(start: SplashStart?, page: () -> SplashPage?, content: @Composable BoxScope.() -> Unit) {
    var done by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        if (start == null || done) return@pointerInput
        awaitPointerEventScope { awaitPointerEvent(PointerEventPass.Initial) }
        done = true
    }) {
        content()
        if (start != null && !done) SplashOverlay(start) { done = true }
    }
}

@Composable
private fun SplashOverlay(start: SplashStart, onDone: () -> Unit) {
    val alpha = remember { Animatable(1f) }
    val image = ImageBitmap.imageResource(R.drawable.utako_logo)
    remember { SplashTargets.start() }
    LaunchedEffect(Unit) {
        try {
            withTimeoutOrNull(SplashTime.CAP_MS) {
                alpha.animateTo(1f, tween(SplashTime.HOLD.toInt()))
                alpha.animateTo(0f, tween(SplashTime.FADE))
            }
        } finally {
            SplashTargets.active = false
        }
        onDone()
    }
    // Decorative only: touches and screen readers reach the screen underneath.
    Canvas(Modifier.fillMaxSize()) {
        val c = start.icon.value ?: center
        val side = 160.dp.roundToPx()
        drawRect(Color(0xFF0C0D10), alpha = alpha.value)
        drawImage(image, dstOffset = IntOffset((c.x - side / 2f).toInt(), (c.y - side / 2f).toInt()), dstSize = IntSize(side, side), alpha = alpha.value)
    }
}
