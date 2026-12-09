package com.utako.app.player

import androidx.compose.foundation.Canvas
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt

/** Reuses timed word highlighting, smooth following and reduced-motion handling from Now playing. */
@Composable
internal fun LockScreenLyricLines(
    snapshot: LockLyricsSnapshot, textSize: Int, spacing: Int, centered: Boolean, motion: Boolean, blur: Boolean,
    onSeek: (Long) -> Unit, modifier: Modifier = Modifier,
) {
    val lyrics = snapshot.lyrics ?: return
    val latest by androidx.compose.runtime.rememberUpdatedState(snapshot)
    com.utako.app.ui.nowplaying.LyricsLines(
        state = PlayerUiState(isPlaying = snapshot.playing, trim = Trim(startMs = snapshot.trimStartMs)),
        position = { latest.positionMs }, lyrics = lyrics,
        onSeek = onSeek, modifier = modifier, speed = snapshot.speed, shift = snapshot.shiftMs,
        textSize = (24f * (textSize / 24f).coerceIn(.75f, 1.35f)).roundToInt(),
        lineSpacing = spacing, centered = centered, motion = motion, blur = blur, seekEnabled = snapshot.canSeek,
    )
}

internal enum class LockGlyph { PLAY, PAUSE, PREVIOUS, NEXT }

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
        }
    }
}
