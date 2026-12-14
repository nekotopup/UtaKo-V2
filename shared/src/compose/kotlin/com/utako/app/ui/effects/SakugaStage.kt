package com.utako.app.ui.effects

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.zIndex

private val LocalFront = staticCompositionLocalOf<MutableList<DrawScope.() -> Unit>?> { null }

/** Like the gallery's front canvas, this layer paints above clipped lists and never handles input. */
@Composable
internal fun SakugaStage(modifier: Modifier, enabled: Boolean, content: @Composable BoxScope.() -> Unit) {
    val front = remember { mutableStateListOf<DrawScope.() -> Unit>() }
    CompositionLocalProvider(LocalFront provides if (enabled) front else null) {
        Box(modifier) {
            content()
            if (enabled) {
                var origin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
                Canvas(Modifier.matchParentSize().zIndex(Float.MAX_VALUE).onGloballyPositioned { origin = it.positionInRoot() }) {
                    translate(-origin.x, -origin.y) {
                        front.forEach { it(this) }
                    }
                }
            }
        }
    }
}

@Composable
internal fun Modifier.sakugaFront(active: Boolean, draw: DrawScope.() -> Unit): Modifier {
    val front = LocalFront.current ?: return drawWithContent { drawContent(); if (active) draw() }
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val current by rememberUpdatedState(draw)
    if (active) DisposableEffect(front) {
        val paint: DrawScope.() -> Unit = {
            val rect = bounds
            if (!rect.isEmpty) inset(rect.left, rect.top, size.width - rect.right, size.height - rect.bottom) { current(this) }
        }
        front.add(paint)
        onDispose { front.remove(paint) }
    }
    return onGloballyPositioned { bounds = Rect(it.positionInRoot(), it.size.toSize()) }
}
