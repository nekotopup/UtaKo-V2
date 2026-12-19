package com.utako.app.ui.account

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utako.app.data.db.SongEntity
import com.utako.app.data.source.Song
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.theme.Button

/**
 * Titik Temu: invite a friend and see the songs you both like.
 * ponytail: local liked songs only; the friend's half arrives when account sync carries a blend.
 */
@Composable
fun TitikTemuScreen(
    liked: List<SongEntity>,
    onBack: () -> Unit,
    bottomInset: Dp,
    onInvite: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit = { _, _ -> },
) {
    val songs = remember(liked) { liked.map { it.toSong() } }
    val scheme = MaterialTheme.colorScheme
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Titik Temu", onBack = onBack) }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Undang teman", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Bagikan undangan ke teman. Lagu yang sama-sama kalian sukai akan muncul di sini.",
                    style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                )
                Button(onClick = onInvite, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Share, null, Modifier.size(18.dp))
                    Text("Undang teman", Modifier.padding(start = 8.dp))
                }
            }
        }
        item {
            Text(
                "Lagu yang sama-sama disukai",
                Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        if (songs.isEmpty()) item {
            Text(
                "Belum ada lagu yang disukai. Simpan lagu dari Search atau player dulu.",
                Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
            )
        } else itemsIndexed(songs, key = { _, s -> s.id }) { i, song ->
            Row(
                Modifier.fillMaxWidth().clickable { onPlay(songs, i) }.padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(song.id, song.thumbnailUrl, song.localThumbPath, 48.dp, shape = RoundedCornerShape(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
