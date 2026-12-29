package com.utako.app.ui.account

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utako.app.data.db.SongEntity
import com.utako.app.data.source.Song
import com.utako.app.data.supabase.Supabase
import com.utako.app.temu.TasteBuilder
import com.utako.app.temu.TastePlay
import com.utako.app.temu.TasteSnapshot
import com.utako.app.temu.TemuMatch
import com.utako.app.temu.TemuMix
import com.utako.app.temu.TemuRepo
import com.utako.app.temu.TemuResult
import com.utako.app.temu.TemuRoom
import com.utako.app.temu.UploadRules
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.share.sendText
import com.utako.app.ui.theme.Button
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Titik Temu: invite a friend, see the match % and the shared daily mix.
 * ponytail: the taste snapshot uploads in the background so a slow Supabase never blocks opening a room; the room list
 * fetches each room's members once to compute the match % on the cards. Add caching when a user has many rooms.
 */
@Composable
fun TitikTemuScreen(
    liked: List<SongEntity>,
    onBack: () -> Unit,
    bottomInset: Dp,
    onInvite: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit = { _, _ -> },
    supabase: Supabase? = null,
    loadTaste: suspend () -> TasteSnapshot? = { null },
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val songs = remember(liked) { liked.map { it.toSong() } }
    val prefs = remember { context.getSharedPreferences("app", Context.MODE_PRIVATE) }
    val repo = remember(supabase) { supabase?.let(::TemuRepo) }

    var rooms by remember { mutableStateOf<List<TemuRoom>>(emptyList()) }
    var selected by remember { mutableStateOf<TemuRoom?>(null) }
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var leaveId by remember { mutableStateOf<String?>(null) }
    var myTaste by remember { mutableStateOf<TasteSnapshot?>(null) }

    suspend fun uploadMyTaste(force: Boolean) {
        val now = System.currentTimeMillis()
        val lastAt = prefs.getLong("temu_last_at", 0L).takeIf { it > 0 }
        if (!force && !UploadRules.due(UploadRules.Reason.PAGE, now, lastAt, rooms.size)) return
        val snap = loadTaste() ?: buildLocalTaste(songs, now)
        myTaste = snap
        repo?.setTaste(snap)
        prefs.edit().putLong("temu_last_at", now).apply()
    }

    suspend fun loadRooms() {
        val r = repo ?: return
        val base = r.list()
        rooms = base.map { room -> runCatching { r.get(room.id) }.getOrDefault(room) }
    }

    LaunchedEffect(supabase) {
        if (supabase != null && supabase.signedIn) {
            busy = true
            runCatching { uploadMyTaste(false); loadRooms() }.onFailure { error = it.message }
            busy = false
        }
    }

    fun reload() {
        scope.launch {
            busy = true
            runCatching { uploadMyTaste(false); loadRooms() }.onFailure { error = it.message }
            busy = false
        }
    }

    fun openRoom(id: String) {
        val r = repo ?: return
        scope.launch {
            busy = true
            runCatching { r.get(id) }.onSuccess { selected = it; error = null }.onFailure { error = it.message }
            busy = false
        }
    }

    fun createRoom() {
        val r = repo ?: return
        scope.launch {
            busy = true
            try {
                val created = r.create("Titik Temu")
                runCatching { uploadMyTaste(true) }
                selected = runCatching { r.get(created.id) }.getOrElse { created }
                scope.launch { runCatching { loadRooms() } }
                error = null
            } catch (e: Exception) { error = e.message } finally { busy = false }
        }
    }

    fun joinRoom() {
        val r = repo ?: return
        scope.launch {
            busy = true
            try {
                val joined = r.join(code.take(8).uppercase())
                code = ""
                runCatching { uploadMyTaste(true) }
                selected = runCatching { r.get(joined.id) }.getOrElse { joined }
                scope.launch { runCatching { loadRooms() } }
                error = null
            } catch (e: Exception) { error = e.message } finally { busy = false }
        }
    }

    fun leaveRoom(id: String) {
        val r = repo ?: return
        scope.launch {
            r.leave(id)
            if (selected?.id == id) selected = null
            runCatching { loadRooms() }
        }
    }

    val current = selected
    if (current != null) {
        RoomDetail(
            room = current, myTaste = myTaste, myId = supabase?.userId, busy = busy,
            onBack = { selected = null }, onRefresh = {
                scope.launch {
                    busy = true
                    runCatching {
                        uploadMyTaste(true)
                        val updated = repo?.get(current.id)
                        if (updated != null) {
                            selected = updated
                            rooms = rooms.map { if (it.id == updated.id) updated else it }
                        }
                    }.onFailure { error = it.message }
                    busy = false
                }
            },
            onShare = { shareRoom(context, current) },
            onLeave = { leaveId = current.id },
            onPlay = onPlay, bottomInset = bottomInset, error = error,
        )
        leaveId?.let { id ->
            AlertDialog(
                onDismissRequest = { leaveId = null },
                title = { Text("Keluar dari Titik Temu ini?") },
                text = { Text(if (current.members.size <= 1) "Kamu anggota terakhir, jadi Titik Temu ini akan dihapus." else "Kamu bisa bergabung lagi dengan kode undangan.") },
                confirmButton = { TextButton(onClick = { leaveId = null; leaveRoom(id) }) { Text("Keluar") } },
                dismissButton = { TextButton(onClick = { leaveId = null }) { Text("Batal") } },
            )
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item {
            ScreenHeader("Titik Temu", onBack = onBack, trailing = {
                IconButton(onClick = { reload() }, enabled = supabase != null && !busy) { Icon(Icons.Repeat, "Refresh") }
            })
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Buat ruangan, undang teman dengan kode, lalu lihat lagu yang sama-sama kalian sukai — lengkap dengan persentase cocok dan campuran lagu harian.",
                    style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                )
                if (supabase == null || !supabase.signedIn) {
                    Text("Masuk ke akun Utako dulu untuk ruangan bersama.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { createRoom() }, enabled = repo != null && supabase?.signedIn == true && !busy, modifier = Modifier.weight(1f)) { Text("Buat ruangan") }
                    OutlinedTextField(code, { code = it.take(8).uppercase() }, Modifier.weight(1f), singleLine = true, label = { Text("Kode undangan") })
                    Button(onClick = { joinRoom() }, enabled = repo != null && supabase?.signedIn == true && code.length == 8 && !busy) { Text("Gabung") }
                }
                Button(onClick = onInvite, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Share, null, Modifier.size(18.dp))
                    Text("Bagikan undangan", Modifier.padding(start = 8.dp))
                }
                (error ?: if (busy) "Sedang memuat…" else null)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = if (error != null) scheme.error else scheme.onSurfaceVariant)
                }
                if (rooms.isNotEmpty()) Text("Ruangan kamu", style = MaterialTheme.typography.titleMedium)
                rooms.forEach { r ->
                    val m = r.groupMatch()
                    Row(
                        Modifier.fillMaxWidth().clickable { openRoom(r.id) }.padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(r.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                "${r.members.size} anggota" + (m?.let { " · $it% cocok" } ?: "") + " · ${r.code}",
                                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { shareRoom(context, r) }) { Icon(Icons.Share, "Bagikan", tint = scheme.onSurfaceVariant) }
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

@Composable
private fun RoomDetail(
    room: TemuRoom,
    myTaste: TasteSnapshot?,
    myId: String?,
    busy: Boolean,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onShare: () -> Unit,
    onLeave: () -> Unit,
    onPlay: (List<Song>, Int) -> Unit,
    bottomInset: Dp,
    error: String?,
) {
    val scheme = MaterialTheme.colorScheme
    val now = System.currentTimeMillis()
    val day = TemuMix.day(now)
    val mix by produceState<TemuResult?>(initialValue = null, room, day) {
        value = withContext(Dispatchers.Default) {
            runCatching { TemuMix.build(room.engineMembers(), TemuMix.seed(room.id, day)) }.getOrNull()
        }
    }
    val match = remember(room) { room.groupMatch() }
    val mixSongs = remember(mix) {
        mix?.songs?.map { s ->
            Song(s.song.id, s.song.t, s.song.a.joinToString(", "), (s.song.d ?: 0) * 1000L, s.song.th)
        }.orEmpty()
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item {
            ScreenHeader(room.name, onBack = onBack, subtitle = "Kode undangan ${room.code} · ${room.members.size} anggota", trailing = {
                Row {
                    IconButton(onClick = onRefresh, enabled = !busy) { Icon(Icons.Repeat, "Refresh") }
                    IconButton(onClick = onShare) { Icon(Icons.Share, "Undang teman") }
                }
            })
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(match?.let { "$it%" } ?: "—", style = MaterialTheme.typography.displaySmall)
                    if (match != null) Text("cocok", style = MaterialTheme.typography.titleMedium)
                    else Text("Belum cukup data selera", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                mix?.bridge?.let { bridge ->
                    Text("Lagu penghubung: ${bridge.t} — ${bridge.a.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
                Button(onClick = onShare, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Share, null, Modifier.size(18.dp))
                    Text("Undang teman", Modifier.padding(start = 8.dp))
                }
                error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.error) }
            }
        }
        item { Text("Anggota", Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp), style = MaterialTheme.typography.titleMedium) }
        itemsIndexed(room.ordered, key = { _, m -> m.id }) { _, m ->
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(Modifier.size(34.dp), shape = CircleShape, color = scheme.surfaceContainerHighest) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(initialOf(m.name), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = scheme.onSurface)
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text((m.name.trim().ifBlank { "Teman" }) + (if (m.id == myId) " (kamu)" else ""), style = MaterialTheme.typography.bodyMedium)
                    val pair = if (myTaste != null && room.tasteOf(m.id) != null) "${TemuMatch.score(myTaste, room.tasteOf(m.id)!!)}% cocok dengan kamu" else null
                    val status = when {
                        m.tasteAt == null -> "Belum upload selera"
                        m.id == myId -> "Selera kamu"
                        pair != null -> pair
                        else -> "Tidak ada data"
                    }
                    Text(status, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Campuran harian", style = MaterialTheme.typography.titleMedium)
                if (mix == null || mixSongs.isEmpty()) {
                    Text("Putar lebih banyak lagu agar campurannya muncul di sini.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                } else {
                    Button(onClick = { onPlay(mixSongs, 0) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Play, null, Modifier.size(18.dp))
                        Text("Putar campuran (${mixSongs.size} lagu)", Modifier.padding(start = 8.dp))
                    }
                    if (mix?.enough == false) {
                        Text("Putar lebih banyak lagu agar campurannya lebih lengkap.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
            }
        }
        if (mixSongs.isNotEmpty()) itemsIndexed(mixSongs, key = { _, s -> s.id }) { i, s ->
            Row(
                Modifier.fillMaxWidth().clickable { onPlay(mixSongs, i) }.padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Cover(s.id, s.thumbnailUrl, null, 48.dp, shape = RoundedCornerShape(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.artist, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        item {
            Button(onClick = onLeave, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text("Keluar dari Titik Temu")
            }
        }
    }
}

private fun shareRoom(context: Context, room: TemuRoom) {
    val text = "Gabung ke Titik Temu \"${room.name}\" di Utako dengan kode undangan ${room.code}. " +
        "Kita lihat lagu apa yang sama-sama kita sukai dan campuran hariannya."
    sendText(context, text)
}

private fun initialOf(name: String): String {
    val t = name.trim()
    var i = 0
    while (i < t.length) {
        val cp = t.codePointAt(i)
        if (Character.isLetterOrDigit(cp)) return String(Character.toChars(cp)).uppercase(java.util.Locale.ROOT)
        i += Character.charCount(cp)
    }
    return "?"
}

/** Offline fallback when the caller did not provide a listening snapshot: saved songs count as liked. */
private fun buildLocalTaste(songs: List<Song>, now: Long): TasteSnapshot {
    val plays = songs.map { s ->
        TastePlay(s.id, s.title, listOf(s.artist), s.durationSec?.toInt(), s.thumbnailUrl, 60_000L, 0L, true, null)
    }
    return TasteBuilder.build(plays, null, now)
}
