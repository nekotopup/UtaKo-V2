package com.utako.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.utako.app.data.IconStyle
import com.utako.app.ui.theme.LocalIconStyle

private fun glyph(name: String, path: String, line: Boolean): ImageVector {
    val ink = SolidColor(Color.Black)
    return ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(path), fill = if (line) null else ink, stroke = if (line) ink else null,
        strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()
}

private val lineIcons by lazy {
    mapOf(
        Icons.Home to "M3 11L12 3L21 11M5 10V21H10V15H14V21H19V10",
        Icons.Saved to "M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18ZM12 7V16M9 13l3 3 3-3",
        Icons.List to "M3 6H14M3 11H13M3 16H10M17 16V6H21M15 16a2 2 0 1 0 0 4 2 2 0 0 0 0-4Z",
        Icons.Search to "M10 4a6 6 0 1 0 0 12 6 6 0 0 0 0-12ZM14.5 14.5L21 21",
        Icons.Play to "M8 5L19 12L8 19Z",
        Icons.Pause to "M6 5H10V19H6ZM14 5H18V19H14Z",
        Icons.Next to "M5 6l10 6-10 6ZM19 6V18",
        Icons.Prev to "M19 6L9 12l10 6ZM5 6V18",
        Icons.Shuffle to "M3 6h2c6 0 8 12 14 12h2M18 15l3 3-3 3M3 18h2c2 0 3-1 5-4M14 10c2-3 3-4 5-4h2M18 3l3 3-3 3",
        Icons.Repeat to "M4 10V7H20M17 4l3 3-3 3M20 14v3H4M7 14l-3 3 3 3",
        Icons.RepeatOne to "M4 10V7H20M17 4l3 3-3 3M20 14v3H4M7 14l-3 3 3 3M11 11l2-1v4",
        Icons.Back to "M20 12H4M11 5l-7 7 7 7",
        Icons.Down to "M6 9l6 6 6-6",
        Icons.Chevron to "M9 6l6 6-6 6",
        Icons.More to "M12 5v.5M12 12v.5M12 19v.5",
        Icons.Dots to "M5 12h.5M12 12h.5M19 12h.5",
        Icons.Close to "M5 5l14 14M5 19L19 5",
        Icons.Plus to "M12 5v14M5 12h14",
        Icons.Check to "M4 12l5 5L20 6",
        Icons.Download to "M12 4v12M7 11l5 5 5-5M4 17v3h16v-3",
        Icons.Queue to "M3 6h18M3 11h12M3 16h9M16 14l5 3-5 3Z",
        Icons.Trash to "M4 6h16M9 6V3h6v3M6 6l1 15h10l1-15M10 10v7M14 10v7",
        Icons.Note to "M13 16V5h6M9.5 14a3.5 3 0 1 0 0 6 3.5 3 0 0 0 0-6Z",
        Icons.Settings to "M10 3h4l1 3 3-1 2 3-2 3v2l2 3-2 3-3-1-1 3h-4l-1-3-3 1-2-3 2-3v-2L4 8l2-3 3 1ZM12 9a3 3 0 1 0 0 6 3 3 0 0 0 0-6Z",
        Icons.LyricsBubble to "M6 4h12a3 3 0 0 1 3 3v7a3 3 0 0 1-3 3h-7l-5 4v-4a3 3 0 0 1-3-3V7a3 3 0 0 1 3-3ZM9 9v3M15 9v3",
        Icons.Star to "M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1.1 5.9L12 16.9 6.7 19.7l1.1-5.9L3.5 9.7l5.9-.8Z",
    ).mapValues { (icon, path) -> glyph("${icon.name}_line", path, true) }
}

private val iosIcons by lazy {
    mapOf(
        Icons.Home to "M2.6 10.4L10.8 3a1.8 1.8 0 0 1 2.4 0l8.2 7.4a1.15 1.15 0 0 1-1.6 1.65l-.8-.72V19a2 2 0 0 1-2 2h-2a1 1 0 0 1-1-1v-4h-4v4a1 1 0 0 1-1 1H7a2 2 0 0 1-2-2v-7.67l-.8.72a1.15 1.15 0 0 1-1.6-1.65Z",
        Icons.Play to "M7 5.3c0-1.2 1.3-1.95 2.34-1.32l10.1 6.7c.94.62.94 2.02 0 2.64l-10.1 6.7C8.3 20.65 7 19.9 7 18.7Z",
        Icons.Pause to "M6 5q0-1.4 1.4-1.4h1.8q1.4 0 1.4 1.4v14q0 1.4-1.4 1.4H7.4Q6 20.4 6 19ZM13.4 5q0-1.4 1.4-1.4h1.8Q18 3.6 18 5v14q0 1.4-1.4 1.4h-1.8q-1.4 0-1.4-1.4Z",
        Icons.Next to "M2 6.7q0-1.5 1.3-.7L11 11V6.7q0-1.5 1.3-.7l8.7 5.5q.8.5 0 1l-8.7 5.5q-1.3.8-1.3-.7V13l-7.7 5Q2 18.8 2 17.3Z",
        Icons.Prev to "M22 6.7q0-1.5-1.3-.7L13 11V6.7q0-1.5-1.3-.7L3 11.5q-.8.5 0 1l8.7 5.5q1.3.8 1.3-.7V13l7.7 5q1.3.8 1.3-.7Z",
    ).mapValues { (icon, path) -> glyph("${icon.name}_ios", path, false) } +
        mapOf(Icons.Back to lineIcons.getValue(Icons.Back), Icons.Down to lineIcons.getValue(Icons.Down), Icons.Chevron to lineIcons.getValue(Icons.Chevron))
}

/** ponytail: keep specialist and brand glyphs unchanged in Line/iOS until matching artwork exists. */
@Composable
internal fun Icon(
    imageVector: ImageVector, contentDescription: String?, modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    val style = LocalIconStyle.current
    if (style == IconStyle.ROUND && imageVector.defaultWidth == 24.dp && imageVector != Icons.Discord && tint != Color.Unspecified) {
        Box(modifier.size(24.dp), Alignment.Center) {
            Box(Modifier.matchParentSize().background(tint.copy(alpha = tint.alpha * .16f), CircleShape))
            MaterialIcon(imageVector, contentDescription, Modifier.fillMaxSize(.74f), tint)
        }
    } else {
        val vector = when (style) {
            IconStyle.LINE -> lineIcons[imageVector]
            IconStyle.IOS -> iosIcons[imageVector]
            IconStyle.ROUND -> null
        }
        MaterialIcon(vector ?: imageVector, contentDescription, modifier, tint)
    }
}
