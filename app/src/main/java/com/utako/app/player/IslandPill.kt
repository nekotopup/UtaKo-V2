package com.utako.app.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utako.app.data.IslandContent
import com.utako.app.data.source.Song

/** The small pill shown over other apps by the Dynamic Island. */
@Composable
internal fun IslandPill(song: Song?, content: IslandContent, width: Int, height: Int, corner: Int, scale: Float) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size((width * scale).dp, (height * scale).dp)
            .clip(RoundedCornerShape((corner * scale).dp))
            .background(scheme.surfaceContainerHigh),
        Alignment.Center,
    ) {
        when (content) {
            IslandContent.COVER -> Box(
                Modifier.size((height * scale * .7f).dp).clip(CircleShape).background(scheme.primary),
            )
            IslandContent.TEXT -> Text(
                song?.title ?: "Utako",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = (8 * scale).dp),
            )
            IslandContent.BARS -> Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy((2 * scale).dp),
            ) {
                repeat(4) { i ->
                    Box(
                        Modifier.size(width = (3 * scale).dp, height = ((6 + i * 3) * scale).dp)
                            .background(scheme.primary),
                    )
                }
            }
        }
    }
}