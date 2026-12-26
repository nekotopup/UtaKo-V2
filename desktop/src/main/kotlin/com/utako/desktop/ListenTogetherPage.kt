package com.utako.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utako.app.data.source.isLocal
import com.utako.app.data.source.isRadio
import com.utako.app.listentogether.DEFAULT_LISTEN_SERVER
import com.utako.app.listentogether.ListenOptions
import com.utako.app.listentogether.ListenTogether
import com.utako.app.player.MusicPlayer
import kotlinx.coroutines.launch

/** UI styled like Auvalys' Listen Together; server address is fixed internally. */
@Composable
fun ListenTogetherPage(
    manager: ListenTogether,
    player: MusicPlayer,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = LocalBottomInset.current,
    search: suspend (String) -> List<com.utako.app.data.source.Song> = { emptyList() },
) {
    val options by manager.options.collectAsState()
    val state by manager.state.collectAsState()
    val playback by player.state.collectAsState()

    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    var username by remember { mutableStateOf(options.username) }
    var server by remember { mutableStateOf(options.serverUrl.ifBlank { DEFAULT_LISTEN_SERVER }) }
    var joining by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var blockName by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }
    var songQuery by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.utako.app.data.source.Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    val active = state.connected || state.connecting || state.waitingForApproval || state.roomCode.isNotEmpty()
    val busy = state.connecting
    val ready = state.connected && !state.waitingForApproval && !busy
    val current = playback.current?.takeUnless { it.isLocal || it.isRadio || it.streamUrl != null }

    fun act(action: () -> Unit) {
        localError = null
        runCatching(action).onFailure { localError = it.message ?: "Couldn't complete this action. Try again." }
    }

    fun save(): Boolean {
        val next = ListenOptions(
            serverUrl = server.trim().ifBlank { DEFAULT_LISTEN_SERVER },
            username = username.trim(),
            autoApproveJoins = options.autoApproveJoins,
            autoApproveSuggestions = options.autoApproveSuggestions,
            syncHostVolume = options.syncHostVolume,
            blockedNames = options.blockedNames,
            authToken = options.authToken,
        )
        manager.configure(next)
        return manager.options.value == next && manager.state.value.error == null
    }

    val scroll = rememberScrollState()
    ScrollPane(androidx.compose.foundation.rememberScrollbarAdapter(scroll), modifier) { scrollModifier ->
        Column(scrollModifier.verticalScroll(scroll).padding(bottom = bottomInset + 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            TextButton(onClick = onBack) { Icon(Icons.Back, null); Text("Back to Settings") }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PageHeader("Listen Together")
                Text("Satu ruangan. Musik yang sama.", color = Palette.ink2, style = MaterialTheme.typography.bodyMedium)
            }
            LTCard {
                Text(if (active) when {
                    busy -> "Menyambungkan…"
                    state.waitingForApproval -> "Menunggu host"
                    state.connected -> if (state.isHost) "Kamu host" else "Kamu di ruangan"
                    else -> "Ruangan terputus"
                } else "Bawa orangmu, pilih lagu", style = MaterialTheme.typography.titleLarge)
                Text("Satu ruangan. Musik yang sama.", color = Palette.ink2, style = MaterialTheme.typography.bodyMedium)
                if (active) {
                    if (busy || state.waitingForApproval) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (state.playbackLocked && !state.isHost) Text("Pemutaran diatur host. Player kamu mengikuti ruangan ini.", color = Palette.ink2)
                    if (state.retryRequired) {
                        Text(if (state.isHost) "Koneksi terputus. Keluar dari ruangan lalu buat ruangan baru untuk jadi host lagi." else "Koneksi ruangan perlu dicoba ulang.", color = Palette.danger)
                        if (!state.isHost) OutlinedButton(onClick = { act { manager.join(state.roomCode) } }, enabled = !busy && state.roomCode.isNotEmpty()) { Text("Coba sambung lagi") }
                    }
                    if (state.waitingForApproval) Text("Permintaanmu terkirim. Biarkan ruangan ini terbuka sampai host memutuskan.")
                    if (state.roomCode.isNotEmpty()) {
                        Text("Kode ruangan", style = MaterialTheme.typography.labelLarge)
                        LTCodeBoxes(state.roomCode)
                        OutlinedButton(onClick = { act { clipboard.setText(AnnotatedString(state.roomCode)) } }) { Text("Salin kode ruangan") }
                    }
                    Text("Kembali tidak memutus ruangan. Gunakan Keluar untuk memutus.", style = MaterialTheme.typography.bodySmall, color = Palette.ink2)
                    OutlinedButton(onClick = { act(manager::leave) }, colors = ButtonDefaults.outlinedButtonColors(contentColor = Palette.danger)) { Text("Keluar ruangan") }
                } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !joining, onClick = { joining = false }, label = { Text("Buat ruangan") })
                    FilterChip(selected = joining, onClick = { joining = true }, label = { Text("Gabung ruangan") })
                }
            }
            (localError ?: state.error)?.let { error ->
                Text(error, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.background(Palette.danger.copy(alpha = .14f), RoundedCornerShape(12.dp)).padding(16.dp), color = Palette.danger)
            }
            LTCard {
                Text("Koneksi kamu", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), enabled = !active, singleLine = true, label = { Text("Nama tampilan") })
                OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), enabled = !active, singleLine = true, label = { Text("Server WebSocket") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), supportingText = { Text("Contoh: ws://IP_LAPTOP:8787/v1/live") })
                if ((!joining && !active) || state.isHost) {
                    LTToggle("Setujui otomatis permintaan gabung", options.autoApproveJoins, !busy) { manager.configure(options.copy(autoApproveJoins = it)) }
                    LTToggle("Setujui otomatis usulan lagu", options.autoApproveSuggestions, !busy) { manager.configure(options.copy(autoApproveSuggestions = it)) }
                }
                LTToggle("Samakan volume dengan host", options.syncHostVolume, !busy) { manager.configure(options.copy(syncHostVolume = it)) }
                if (!active && joining) {
                    Text("Kode ruangan · 8 huruf atau angka", style = MaterialTheme.typography.labelLarge)
                    LTCodeInput(code, { code = it }, !busy)
                }
                if (!active) Button(onClick = { act { if (save()) { if (joining) manager.join(code) else manager.create() } } }, enabled = !busy && username.isNotBlank() && (!joining || code.length == 8), modifier = Modifier.fillMaxWidth()) { Text(if (joining) "Minta gabung" else "Buat ruangan") }
                else OutlinedButton(onClick = { act { save() } }, enabled = ready) { Text("Simpan pengaturan ruangan") }
            }
            if (active) {
                LTCard {
                    Text("Anggota", style = MaterialTheme.typography.titleMedium)
                    if (state.users.isEmpty()) Text("Belum ada anggota.", color = Palette.ink2)
                    state.users.forEach { user ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(user.name, fontWeight = FontWeight.SemiBold)
                                Text(if (user.connected) "Tersambung" else "Terputus", style = MaterialTheme.typography.bodySmall, color = Palette.ink2)
                            }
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
                    Text(current?.let { "${it.title} · ${it.artist}" } ?: "Putar lagu YouTube online di player, lalu usulkan di sini.", color = Palette.ink2)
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
                    Text("Usulan dikirim ke host untuk disetujui kecuali setujui otomatis aktif.", style = MaterialTheme.typography.bodySmall, color = Palette.ink2)
                    state.suggestions.forEach { suggestion ->
                        HorizontalDivider()
                        Text(suggestion.song.title, fontWeight = FontWeight.SemiBold)
                        Text("${suggestion.song.artist} · diusulkan oleh ${suggestion.userName}", style = MaterialTheme.typography.bodySmall, color = Palette.ink2)
                        if (state.isHost) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { act { manager.approveSuggestion(suggestion.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Setujui ${suggestion.song.title}" }) { Text("Setujui") }
                            OutlinedButton(onClick = { act { manager.rejectSuggestion(suggestion.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Tolak ${suggestion.song.title}" }) { Text("Tolak") }
                        }
                    }
                }
            }
            if (!active || state.isHost) LTCard {
                Text("Nama diblokir", style = MaterialTheme.typography.titleMedium)
                Text("Blokir memakai nama tampilan, bukan akun. Bukan ban permanen; seseorang bisa kembali dengan nama lain.", style = MaterialTheme.typography.bodySmall, color = Palette.ink2)
                OutlinedTextField(blockName, { blockName = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true, label = { Text("Nama yang diblokir") })
                OutlinedButton(onClick = { act { manager.block(blockName.trim()); blockName = "" } }, enabled = !busy && blockName.isNotBlank()) { Text("Blokir nama") }
                if (options.blockedNames.isEmpty()) Text("Belum ada nama diblokir.", color = Palette.ink2, style = MaterialTheme.typography.bodySmall)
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
    val shape = uiShape(20.dp)
    Column(Modifier.fillMaxWidth().then(if (Palette.neoStyle) Modifier else Modifier.clip(shape)).liquidSurface(Palette.surface, shape).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

@Composable
private fun LTToggle(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f))
        Switch(checked, onChange, enabled = enabled, modifier = Modifier.semantics { contentDescription = label })
    }
}

@Composable
private fun LTCodeBoxes(code: String, focused: Boolean = false) {
    Row(Modifier.fillMaxWidth().widthIn(max = 480.dp).semantics(mergeDescendants = true) { contentDescription = "Room code ${code.toCharArray().joinToString(" ")}" }, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(8) { index ->
            Box(Modifier.weight(1f).height(52.dp).border(if (focused) 2.dp else 1.dp, if (focused) Palette.accent else Palette.ink2, RoundedCornerShape(8.dp)).background(Palette.high, RoundedCornerShape(8.dp)), Alignment.Center) {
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
        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth().height(56.dp).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = "Room code, 8 letters or numbers" },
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
