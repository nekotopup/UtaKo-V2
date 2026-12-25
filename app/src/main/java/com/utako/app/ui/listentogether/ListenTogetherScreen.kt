package com.utako.app.ui.listentogether

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.source.isLocal
import com.utako.app.data.source.isRadio
import com.utako.app.listentogether.DEFAULT_LISTEN_SERVER
import com.utako.app.listentogether.ListenOptions
import com.utako.app.listentogether.ListenTogether
import com.utako.app.player.MusicPlayer
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.theme.Button
import com.utako.app.ui.theme.LocalLiquidGlass
import com.utako.app.ui.theme.GlassSurface
import com.utako.app.ui.theme.OutlinedButton
import kotlinx.coroutines.launch

/** Navigation never disconnects a room; only Leave asks the manager to leave. */
@Composable
fun ListenTogetherScreen(manager: ListenTogether, player: MusicPlayer, onBack: () -> Unit, bottomInset: Dp, search: suspend (String) -> List<com.utako.app.data.source.Song> = { emptyList() }, supabase: com.utako.app.data.supabase.Supabase? = null) {
    val options by manager.options.collectAsStateWithLifecycle()
    val state by manager.state.collectAsStateWithLifecycle()
    val playback by player.state.collectAsStateWithLifecycle()
    var username by rememberSaveable { mutableStateOf(options.username) }
    var server by rememberSaveable { mutableStateOf(options.serverUrl.ifBlank { DEFAULT_LISTEN_SERVER }) }
    var autoJoins by rememberSaveable { mutableStateOf(options.autoApproveJoins) }
    var autoSuggestions by rememberSaveable { mutableStateOf(options.autoApproveSuggestions) }
    var volume by rememberSaveable { mutableStateOf(options.syncHostVolume) }
    var joining by rememberSaveable { mutableStateOf(false) }
    var code by rememberSaveable { mutableStateOf("") }
    var blockName by rememberSaveable { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    var publicRooms by remember { mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
    var snapshot by remember { mutableStateOf<org.json.JSONObject?>(null) }
    LaunchedEffect(supabase) {
        val s = supabase ?: return@LaunchedEffect
        runCatching { s.socialRpc("utako_rooms_list") }.onSuccess { text ->
            val arr = runCatching { org.json.JSONArray(text) }.getOrNull()
            publicRooms = buildList { if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.let(::add) }
        }
    }
    var songQuery by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.utako.app.data.source.Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { searchJob?.cancel() } }
    val clipboard = LocalClipboardManager.current
    val scheme = MaterialTheme.colorScheme
    val active = state.connected || state.connecting || state.waitingForApproval || state.roomCode.isNotEmpty()
    LaunchedEffect(supabase, active, state.roomCode) {
        val s = supabase ?: return@LaunchedEffect
        if (!active || state.roomCode.isBlank()) { snapshot = null; return@LaunchedEffect }
        while (true) {
            runCatching { s.socialRpc("utako_rooms_get", org.json.JSONObject().put("p_code", state.roomCode)) }
                .onSuccess { snapshot = runCatching { org.json.JSONObject(it) }.getOrNull() }
            kotlinx.coroutines.delay(3_000)
        }
    }
    val busy = state.connecting
    val ready = state.connected && !state.waitingForApproval && !busy
    val current = playback.current?.takeUnless { it.isLocal || it.isRadio || it.streamUrl != null }
    fun act(action: () -> Unit) {
        localError = null
        runCatching(action).onFailure { localError = it.message ?: "Gagal menyelesaikan aksi. Coba lagi." }
    }
    fun save(): Boolean {
        val next = ListenOptions(server.trim(), username.trim(), autoJoins, autoSuggestions, volume, options.blockedNames, options.authToken)
        manager.configure(next)
        return manager.options.value == next && manager.state.value.error == null
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottomInset + 24.dp)) {
        ScreenHeader("Dengar Bersama", onBack = onBack)
        Text("Satu ruangan. Musik yang sama.", Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LTCard {
                Text(if (active) when {
                    busy -> "Menyambungkan…"
                    state.waitingForApproval -> "Menunggu host"
                    state.connected -> if (state.isHost) "Kamu host" else "Kamu di ruangan"
                    else -> "Ruangan terputus"
                } else "Ajak temanmu, pilih lagu", style = MaterialTheme.typography.titleLarge)
                Text("Hanya lagu YouTube online yang bisa dibagikan. Server melihat nama tampilan dan ID lagumu. Gunakan server yang kamu percaya.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                if (active) {
                    if (busy || state.waitingForApproval) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (state.playbackLocked && !state.isHost) Text("Pemutaran diatur host. Player kamu mengikuti ruangan ini.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    if (state.retryRequired) {
                        Text(if (state.isHost) "Koneksi terputus. Keluar dari ruangan lalu buat ruangan baru untuk jadi host lagi." else "Koneksi ruangan perlu dicoba ulang.", style = MaterialTheme.typography.bodyMedium, color = scheme.error)
                        if (!state.isHost) OutlinedButton(onClick = { act { manager.join(state.roomCode) } }, enabled = !busy && state.roomCode.isNotEmpty()) { Text("Coba sambung lagi") }
                    }
                    if (state.waitingForApproval) Text("Permintaanmu terkirim. Biarkan ruangan ini terbuka sampai host memutuskan.", style = MaterialTheme.typography.bodyMedium)
                    if (state.roomCode.isNotEmpty()) {
                        Text("Kode ruangan", style = MaterialTheme.typography.labelLarge)
                        LTCodeBoxes(state.roomCode)
                        OutlinedButton(onClick = { act { clipboard.setText(AnnotatedString(state.roomCode)) } }) { Text("Salin kode ruangan") }
                    }
                    Text("Tombol kembali tidak memutus ruangan. Gunakan Keluar untuk memutus.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    OutlinedButton(onClick = { act(manager::leave) }, colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error)) { Text("Keluar ruangan") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !joining, onClick = { joining = false }, label = { Text("Buat ruangan") }, modifier = Modifier.weight(1f))
                        FilterChip(selected = joining, onClick = { joining = true }, label = { Text("Gabung ruangan") }, modifier = Modifier.weight(1f))
                    }
                }
            }
            (localError ?: state.error)?.let { error ->
                Text(error, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.background(scheme.errorContainer, RoundedCornerShape(12.dp)).padding(16.dp), color = scheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
            }
            LTCard {
                Text(if (active) "Pengaturan ruangan" else "Koneksi kamu", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), enabled = !active, singleLine = true, label = { Text("Nama tampilan") })
                OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), enabled = !active, singleLine = true, label = { Text("Server WebSocket") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), supportingText = { Text("Default: $DEFAULT_LISTEN_SERVER") })
                if ((!joining && !active) || state.isHost) {
                    LTToggle("Setujui otomatis permintaan gabung", autoJoins, !busy) { autoJoins = it }
                    LTToggle("Setujui otomatis usulan lagu", autoSuggestions, !busy) { autoSuggestions = it }
                }
                LTToggle("Samakan volume dengan host", volume, !busy) { volume = it }
                if (!active && joining) {
                    Text("Kode ruangan · 8 huruf atau angka", style = MaterialTheme.typography.labelLarge)
                    LTCodeInput(code, { code = it }, !busy)
                }
                if (!active) Button(onClick = { act { if (save()) { if (joining) manager.join(code) else manager.create() } } }, enabled = !busy && username.isNotBlank() && server.isNotBlank() && (!joining || code.length == 8), modifier = Modifier.fillMaxWidth()) { Text(if (joining) "Minta gabung" else "Buat ruangan") }
                else OutlinedButton(onClick = { act { save() } }, enabled = ready) { Text("Simpan pengaturan ruangan") }
            }
            if (publicRooms.isNotEmpty()) LTCard {
                Text("Ruangan publik", style = MaterialTheme.typography.titleMedium)
                publicRooms.forEach { r ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(r.optString("title").ifBlank { "Ruangan ${r.optString("host").take(6)}" }, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text("${r.optInt("members", 1)} anggota · kode ${r.optString("code")}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                        if (!active) OutlinedButton(onClick = { joining = true; code = r.optString("code") }) { Text("Isi kode") }
                    }
                }
            }
            snapshot?.let { snap ->
                val members = snap.optJSONArray("members")
                val sug = snap.optJSONArray("suggestions")
                LTCard {
                    Text("Sinkron ruangan", style = MaterialTheme.typography.titleMedium)
                    Text("${members?.length() ?: 0} anggota di server · ${sug?.length() ?: 0} usulan", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    for (i in 0 until (members?.length() ?: 0)) {
                        val m = members!!.optJSONObject(i) ?: continue
                        Text(m.optString("name").ifBlank { m.optString("username") }, style = MaterialTheme.typography.bodyMedium)
                    }
                    for (i in 0 until (sug?.length() ?: 0)) {
                        val g = sug!!.optJSONObject(i) ?: continue
                        val song = g.optJSONObject("song")
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("${song?.optString("title").orEmpty()} · ${g.optString("status")}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1)
                            if (state.isHost && g.optString("status") == "pending") {
                                TextButton(onClick = { scope.launch { runCatching { supabase?.socialRpc("utako_rooms_decide", org.json.JSONObject().put("p_suggestion", g.optString("id")).put("p_approve", true)) } } }) { Text("Setujui") }
                            }
                        }
                    }
                }
            }
            if (active) {
                LTCard {
                    Text("Anggota", style = MaterialTheme.typography.titleMedium)
                    if (state.users.isEmpty()) Text("Belum ada anggota.", color = scheme.onSurfaceVariant)
                    state.users.forEach { user ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(user.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(if (user.connected) "Tersambung" else "Terputus", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            if (state.isHost && user.name != options.username) TextButton(onClick = { act { manager.block(user.name) } }, enabled = ready) { Text("Blokir ${user.name}") }
                        }
                    }
                }
                if (state.isHost && state.joins.isNotEmpty()) LTCard {
                    Text("Permintaan gabung", style = MaterialTheme.typography.titleMedium)
                    state.joins.forEach { user ->
                        Text(user.name, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { act { manager.approveJoin(user.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Setujui ${user.name}" }) { Text("Setujui") }
                            OutlinedButton(onClick = { act { manager.rejectJoin(user.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Tolak ${user.name}" }) { Text("Tolak") }
                        }
                    }
                }
                LTCard {
                    Text("Usulkan lagu", style = MaterialTheme.typography.titleMedium)
                    Text(current?.let { "${it.title} · ${it.artist}" } ?: "Putar lagu YouTube online di player, lalu usulkan di sini.", color = scheme.onSurfaceVariant)
                    Button(onClick = { current?.let { song -> act { manager.suggest(song) } } }, enabled = ready && !state.isHost && current != null) { Text("Usulkan lagu yang diputar") }
                    if (!state.isHost) {
                        OutlinedTextField(songQuery, { songQuery = it.take(200) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Cari lagu") })
                        OutlinedButton(onClick = {
                            searchJob?.cancel()
                            searchJob = scope.launch {
                                searching = true; localError = null; results = emptyList()
                                try {
                                    results = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { search(songQuery.trim()) }
                                        .filter { it.id.matches(Regex("[A-Za-z0-9_-]{11}")) && it.streamUrl == null }.take(10)
                                    if (results.isEmpty()) localError = "Lagu tidak ditemukan."
                                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                                catch (_: Exception) { localError = "Pencarian lagu gagal. Coba lagi." }
                                finally { searching = false }
                            }
                        }, enabled = ready && !searching && songQuery.isNotBlank()) { Text(if (searching) "Mencari…" else "Cari") }
                        results.forEach { song ->
                            TextButton(onClick = { act { manager.suggest(song) } }, enabled = ready) { Text("Suggest ${song.title} · ${song.artist}") }
                        }
                    }
                    Text("Usulan dikirim ke host untuk disetujui kecuali setujui otomatis aktif.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    state.suggestions.forEach { suggestion ->
                        HorizontalDivider()
                        Text(suggestion.song.title, fontWeight = FontWeight.SemiBold)
                        Text("${suggestion.song.artist} · diusulkan oleh ${suggestion.userName}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        if (state.isHost) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { act { manager.approveSuggestion(suggestion.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Setujui ${suggestion.song.title}" }) { Text("Setujui") }
                            OutlinedButton(onClick = { act { manager.rejectSuggestion(suggestion.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Tolak ${suggestion.song.title}" }) { Text("Tolak") }
                        }
                    }
                }
            }
            if (!active || state.isHost) LTCard {
                Text("Nama diblokir", style = MaterialTheme.typography.titleMedium)
                Text("Blokir memakai nama tampilan, bukan akun. Bukan ban permanen; seseorang bisa kembali dengan nama lain.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                OutlinedTextField(blockName, { blockName = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true, label = { Text("Nama yang diblokir") })
                OutlinedButton(onClick = { act { manager.block(blockName.trim()); blockName = "" } }, enabled = !busy && blockName.isNotBlank()) { Text("Blokir nama") }
                if (options.blockedNames.isEmpty()) Text("Belum ada nama diblokir.", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                options.blockedNames.sorted().forEach { name ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f))
                        TextButton(onClick = { act { manager.unblock(name) } }, enabled = !busy, modifier = Modifier.semantics { contentDescription = "Buka blokir $name" }) { Text("Buka blokir") }
                    }
                }
            }
        }
    }
}

@Composable
private fun LTCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    GlassSurface(shape, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable
private fun LTToggle(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked, onChange, enabled = enabled, modifier = Modifier.semantics { contentDescription = label })
    }
}

@Composable
private fun LTCodeBoxes(code: String, focused: Boolean = false) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = "Room code ${code.toCharArray().joinToString(" ")}" }, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(8) { index ->
            Box(Modifier.weight(1f).height(48.dp).border(if (focused) 2.dp else 1.dp, if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(8.dp)), Alignment.Center) {
                Text(code.getOrNull(index)?.toString().orEmpty(), Modifier.clearAndSetSemantics { }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun LTCodeInput(code: String, onChange: (String) -> Unit, enabled: Boolean) {
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = code,
        onValueChange = { text -> onChange(text.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }.map { it.uppercaseChar() }.joinToString("").take(8)) },
        modifier = Modifier.fillMaxWidth().height(56.dp).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "Room code, 8 letters or numbers" },
        enabled = enabled, singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii),
        textStyle = TextStyle(color = Color.Transparent), cursorBrush = SolidColor(Color.Transparent),
        decorationBox = { inner ->
            Box(contentAlignment = Alignment.CenterStart) {
                Box(Modifier.clearAndSetSemantics { }) { LTCodeBoxes(code, focused) }
                Box(Modifier.matchParentSize().padding(vertical = 12.dp)) { inner() }
            }
        },
    )
}
