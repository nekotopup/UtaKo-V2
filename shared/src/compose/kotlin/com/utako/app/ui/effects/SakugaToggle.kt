package com.utako.app.ui.effects

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Only replace the artwork. Material keeps switch semantics, focus and input. */
@Composable
internal fun Modifier.sakugaToggle(checked: Boolean, enabled: Boolean, sheet: Lazy<ImageBitmap?>): Modifier {
    val image by produceState<ImageBitmap?>(null, sheet) {
        value = withContext(Dispatchers.Default) { sheet.value }
    }
    val frame = remember { Animatable(if (checked) 42f else 0f) }
    LaunchedEffect(checked) {
        val end = if (checked) 42f else 0f
        if (frame.value != end) {
            frame.snapTo(if (checked) 0f else 11f)
            frame.animateTo(end, tween(if (checked) 1400 else 367, easing = LinearEasing))
        }
    }
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }.drawWithContent {
        val bitmap = image
        if (bitmap == null) { drawContent(); return@drawWithContent }
        val i = frame.value.roundToInt().coerceIn(0, 42)
        val w = bitmap.width / 8
        val h = bitmap.height / 6f
        val scale = 52.dp.toPx() / 108f
        drawImage(bitmap, srcOffset = IntOffset(i % 8 * w, (i / 8 * h).roundToInt()),
            srcSize = IntSize(w, h.toInt()), dstSize = IntSize((150 * scale).roundToInt(), (162.5f * scale).roundToInt()),
            dstOffset = IntOffset((center.x - 75 * scale).roundToInt(), (center.y - 115.6f * scale).roundToInt()),
            alpha = if (enabled) 1f else .45f)
        if (focused) drawRoundRect(Color(0xFFFF5FA8), cornerRadius = CornerRadius(20.dp.toPx()), style = Stroke(2.dp.toPx()))
    }
}
