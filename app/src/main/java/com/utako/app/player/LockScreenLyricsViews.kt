package com.utako.app.player

import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToInt

/** A fixed-height lyric viewport: one past line, current line, then fading upcoming lines. */
@Composable
internal fun LockScreenLyricLines(
    snapshot: LockLyricsSnapshot, textSize: Int, spacing: Int, centered: Boolean, motion: Boolean, blur: Boolean,
    onSeek: (Long) -> Unit, modifier: Modifier = Modifier,
) {
    val lines = snapshot.lyrics?.lines ?: return
    val current = lockScreenLyricIndex(lines, snapshot.positionMs, snapshot.trimStartMs, snapshot.shiftMs)
    val resolver = LocalContext.current.contentResolver
    val reduced = remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    // Small synchronous steps follow the 50 ms player clock; a seek never animates through the entire song.
    val anchor = remember { intArrayOf(current) }
    val jump = abs(current - anchor[0]) > 1
    val focus by animateFloatAsState(current.toFloat(), tween(if (motion && !reduced && !jump) 220 else 0), label = "Lock lyric follow")
    androidx.compose.runtime.SideEffect { anchor[0] = current }
    BoxWithConstraints(modifier.fillMaxWidth().clipToBounds()) {
        val density = LocalDensity.current
        val lineHeight = with(density) { (textSize * 1.35f).sp.toDp() }
        // Screenshot's rows are about 72 dp apart. Increase slots for wrapped/large accessibility text.
        val row = maxOf(72.dp + (spacing - 14).dp, lineHeight * 2 + 8.dp)
        val origin = maxHeight * .22f
        val first = maxOf(0, minOf(current, focus.roundToInt()) - 2)
        val last = minOf(lines.lastIndex, maxOf(current, focus.roundToInt()) + 4)
        for (index in first..last) {
            val distance = index - focus
            val magnitude = abs(distance)
            val alpha = when {
                magnitude < 1f -> 1f - magnitude * .55f
                magnitude < 2f -> .45f - (magnitude - 1f) * .2f
                else -> (.25f - (magnitude - 2f) * .15f).coerceAtLeast(0f)
            }
            val line = lines[index]
            val position = (line.atMs - snapshot.trimStartMs - snapshot.shiftMs).coerceAtLeast(0)
            Box(
                Modifier.fillMaxWidth().offset(y = origin + row * distance).height(row).padding(horizontal = 22.dp)
                    .clickable(enabled = snapshot.canSeek, role = Role.Button) { onSeek(position) },
                contentAlignment = if (centered) Alignment.Center else Alignment.CenterStart,
            ) {
                Text(
                    line.text,
                    modifier = Modifier.fillMaxWidth().then(if (blur && !reduced && magnitude > .1f && density.fontScale < 1.3f) Modifier.blur((magnitude * 1.1f).coerceAtMost(3f).dp) else Modifier),
                    color = Color.White.copy(alpha = alpha), fontSize = textSize.sp, lineHeight = (textSize * 1.35f).sp,
                    fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal,
                    textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal enum class LockGlyph { LOCK, PLAY, PAUSE, PREVIOUS, NEXT }

/** Fixed music shapes; lock screen controls do not inherit the app's optional icon packs. */
@Composable
internal fun LockScreenGlyph(glyph: LockGlyph, description: String, modifier: Modifier = Modifier) {
    val ink = LocalContentColor.current
    Canvas(modifier.semantics { contentDescription = description }) {
        val unit = minOf(size.width, size.height) / 24f
        fun rect(x: Float, y: Float, width: Float, height: Float, radius: Float) = drawRoundRect(
            ink, Offset(x * unit, y * unit), Size(width * unit, height * unit), CornerRadius(radius * unit),
        )
        fun triangle(right: Boolean, start: Float, end: Float) {
            val path = Path().apply {
                moveTo((if (right) start else end) * unit, 5 * unit)
                lineTo((if (right) end else start) * unit, 12 * unit)
                lineTo((if (right) start else end) * unit, 19 * unit)
                close()
            }
            drawPath(path, ink)
        }
        when (glyph) {
            LockGlyph.PAUSE -> { rect(4f, 2f, 6f, 20f, 3f); rect(15f, 2f, 6f, 20f, 3f) }
            LockGlyph.PLAY -> triangle(true, 6f, 21f)
            LockGlyph.PREVIOUS -> { rect(3f, 4f, 2.4f, 16f, 1.2f); triangle(false, 7f, 21f) }
            LockGlyph.NEXT -> { triangle(true, 3f, 17f); rect(19f, 4f, 2.4f, 16f, 1.2f) }
            LockGlyph.LOCK -> {
                drawArc(ink, 180f, 180f, false, Offset(7f * unit, 1f * unit), Size(10f * unit, 14f * unit), style = androidx.compose.ui.graphics.drawscope.Stroke(2.5f * unit))
                rect(4f, 9f, 16f, 14f, 2.5f)
            }
        }
    }
}
