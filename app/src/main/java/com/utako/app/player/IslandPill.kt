package com.utako.app.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.utako.app.data.IslandContent
import com.utako.app.data.source.Song

/** Auvalys-style glass capsule: dark gradient, accent halo and thin rim. */
@Composable
internal fun IslandPill(song: Song?, content: IslandContent, width: Int, height: Int, corner: Int, scale: Float) {
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape((corner * scale).dp)
    val coverSide = ((height - 8) * scale).coerceAtLeast(1f).dp
    Box(
        Modifier
            .size((width * scale).dp, (height * scale).dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(listOf(Color(0xFF383A43), Color(0xFF1B1C22), Color(0xFF0F1014))),
            ),
        Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0.05f), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = 600f,
                    ),
                ),
        )
        Box(
            Modifier
                .fillMaxSize()
                .clip(shape)
                .background(Brush.verticalGradient(listOf(Color(0x24FFFFFF), Color(0x12FFFFFF), Color(0x0AFFFFFF)))),
        )

        if (song != null) {
            Box(
                Modifier
                    .size(coverSide)
                    .clip(CircleShape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF2A2B30), Color(0xFF16171B)))),
            ) {
                Text(
                    song.title.take(1).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }
        when (content) {
            IslandContent.COVER -> Unit
            IslandContent.TEXT -> Text(
                song?.title ?: "Utako",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = (8 * scale).dp),
            )
            IslandContent.BARS -> Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy((2 * scale).dp),
            ) {
                repeat(4) { i ->
                    Box(
                        Modifier
                            .size(width = (3 * scale).dp, height = ((6 + i * 3) * scale).dp)
                            .background(accent),
                    )
                }
            }
        }
    }
}
