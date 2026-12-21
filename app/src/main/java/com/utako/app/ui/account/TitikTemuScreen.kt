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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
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
    supabase: com.utako.app.data.supabase.Supabase? = null,
) {
    val songs = remember(liked) { liked.map { it.toSong() } }
    val scheme = MaterialTheme.colorScheme
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var rooms by remember { mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
    var code by remember { mutableStateOf("") }
    var joined by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    suspend fun reload() {
        val s = supabase ?: return
        runCatching { s.socialRpc("utako_temu_list") }.onSuccess { text ->
            val arr = runCatching { org.json.JSONArray(text) }.getOrNull()
            rooms = buildList { if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.let(::add) }
            error = null
        }.onFailure { error = it.message }
    }
    androidx.compose.runtime.LaunchedEffect(supabase) { reload() }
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
        if (supabase != null) item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Ruangan Titik Temu", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.OutlinedTextField(code, { code = it.take(8).uppercase() }, Modifier.weight(1f), singleLine = true, label = { Text("Kode undangan") })
                    Button(onClick = {
                        scope.launch {
                            runCatching { supabase.socialRpc("utako_temu_join", org.json.JSONObject().put("p_code", code)) }
                                .onSuccess { joined = it; error = null; code = ""; reload() }
                                .onFailure { error = it.message }
                        }
                    }, enabled = code.length == 8) { Text("Gabung") }
                }
                Button(onClick = {
                    scope.launch {
                        runCatching { supabase.socialRpc("utako_temu_create", org.json.JSONObject().put("p_name", "Titik Temu")) }
                            .onSuccess { joined = it; error = null; reload() }
                            .onFailure { error = it.message }
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text("Buat ruangan baru") }
                (error ?: joined?.let { runCatching { org.json.JSONObject(it).optString("inviteCode") }.getOrNull()?.let { c -> "Kode undangan: $c" } })?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = if (error != null) scheme.error else scheme.primary)
                }
                rooms.forEach { r ->
                    Row(Modifier.fillMaxWidth().clickable {
                        scope.launch {
                            runCatching { supabase.socialRpc("utako_temu_get", org.json.JSONObject().put("p_id", r.optString("id"))) }
                                .onSuccess { joined = it; error = null }.onFailure { error = it.message }
                        }
                    }.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.optString("name", "Titik Temu"), style = MaterialTheme.typography.titleSmall)
                            Text("${r.optInt("members", 1)} anggota · ${r.optString("inviteCode")}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                        Icon(Icons.Chevron, null, tint = scheme.onSurfaceVariant)
                    }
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
