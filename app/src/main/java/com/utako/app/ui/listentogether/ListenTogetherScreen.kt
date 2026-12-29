package com.utako.app.ui.listentogether

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.source.isLocal
import com.utako.app.data.source.isRadio
import com.utako.app.listentogether.DEFAULT_LISTEN_SERVER
import com.utako.app.listentogether.ListenOptions
import com.utako.app.listentogether.ListenTogether
import com.utako.app.player.MusicPlayer
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import com.utako.app.ui.theme.Button
import com.utako.app.ui.theme.GlassSurface
import com.utako.app.ui.theme.LocalLiquidGlass
import com.utako.app.ui.theme.OutlinedButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** UI styled like Auvalys' Dengar Bersama; server address is fixed internally. */
@Composable
fun ListenTogetherScreen(
    manager: ListenTogether,
    player: MusicPlayer,
    onBack: () -> Unit,
    bottomInset: Dp,
    search: suspend (String) -> List<com.utako.app.data.source.Song> = { emptyList() },
    supabase: com.utako.app.data.supabase.Supabase? = null,
) {
    val options by manager.options.collectAsStateWithLifecycle()
    val state by manager.state.collectAsStateWithLifecycle()
    val playback by player.state.collectAsStateWithLifecycle()

    val clipboard = LocalClipboardManager.current
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    var tab by rememberSaveable { mutableStateOf(0) }
    var username by rememberSaveable { mutableStateOf(options.username) }
    var autoJoins by rememberSaveable { mutableStateOf(options.autoApproveJoins) }
    var autoSuggestions by rememberSaveable { mutableStateOf(options.autoApproveSuggestions) }
    var volume by rememberSaveable { mutableStateOf(options.syncHostVolume) }
    var joiningCode by rememberSaveable { mutableStateOf("") }
    var blockName by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showBlocked by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }

    var songQuery by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.utako.app.data.source.Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    DisposableEffect(Unit) { onDispose { searchJob?.cancel() } }

    val active = state.connected || state.connecting || state.waitingForApproval || state.roomCode.isNotEmpty()
    val busy = state.connecting
    val ready = state.connected && !state.waitingForApproval && !busy
    val current = playback.current?.takeUnless { it.isLocal || it.isRadio || it.streamUrl != null }

    // Keep the local fields in step with saved values when no dialog is editing them.
    LaunchedEffect(options, active, showCreate, showJoin, showSettings) {
        if (!active && !showCreate && !showJoin && !showSettings) {
            username = options.username
            autoJoins = options.autoApproveJoins
            autoSuggestions = options.autoApproveSuggestions
            volume = options.syncHostVolume
        }
    }

    fun act(action: () -> Unit) {
        localError = null
        runCatching(action).onFailure { localError = it.message ?: "Gagal menyelesaikan aksi. Coba lagi." }
    }

    fun save(): Boolean {
        val next = ListenOptions(
            serverUrl = DEFAULT_LISTEN_SERVER,
            username = username.trim(),
            autoApproveJoins = autoJoins,
            autoApproveSuggestions = autoSuggestions,
            syncHostVolume = volume,
            blockedNames = options.blockedNames,
            authToken = options.authToken,
        )
        manager.configure(next)
        return manager.options.value == next && manager.state.value.error == null
    }

    fun openCreate() {
        localError = null
        username = options.username
        autoJoins = options.autoApproveJoins
        autoSuggestions = options.autoApproveSuggestions
        volume = options.syncHostVolume
        showCreate = true
    }

    fun openJoin(code: String = "") {
        localError = null
        username = options.username
        volume = options.syncHostVolume
        joiningCode = code
        showJoin = true
    }

    fun openSettings() {
        localError = null
        username = options.username
        autoJoins = options.autoApproveJoins
        autoSuggestions = options.autoApproveSuggestions
        volume = options.syncHostVolume
        showSettings = true
    }

    // Public / active rooms from Supabase, refreshed while the landing screen is visible.
    var publicRooms by remember { mutableStateOf<List<JSONObject>>(emptyList()) }
    var roomsLoaded by remember { mutableStateOf(false) }
    var roomRefresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(supabase, active, roomRefresh, tab) {
        val s = supabase
        if (active || tab != 0) return@LaunchedEffect
        if (s == null) { roomsLoaded = true; return@LaunchedEffect }
        while (true) {
            runCatching { s.socialRpc("utako_rooms_list") }.onSuccess { text ->
                val arr = runCatching { JSONArray(text) }.getOrNull()
                publicRooms = buildList { if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.let(::add) }
            }
            roomsLoaded = true
            delay(5_000)
        }
    }

    // Room snapshot for lightweight polling (members, suggestions) while inside a room.
    var snapshot by remember { mutableStateOf<JSONObject?>(null) }
    LaunchedEffect(supabase, active, state.roomCode) {
        val s = supabase ?: return@LaunchedEffect
        if (!active || state.roomCode.isBlank()) { snapshot = null; return@LaunchedEffect }
        while (true) {
            runCatching { s.socialRpc("utako_rooms_get", JSONObject().put("p_code", state.roomCode)) }
                .onSuccess { snapshot = runCatching { JSONObject(it) }.getOrNull() }
            delay(3_000)
        }
    }

    // Obrolan umum owns its socket only while that tab shows on the landing screen.
    LaunchedEffect(tab, active) {
        if (tab == 1 && !active) manager.openPublicChat() else manager.closePublicChat()
    }
    DisposableEffect(Unit) { onDispose { manager.closePublicChat() } }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottomInset + 24.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) { Icon(Icons.Back, "Back") }
            Text("Dengar Bersama", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(48.dp)) { Icon(Icons.More, "More options") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Pengaturan") }, onClick = { menuOpen = false; openSettings() })
                    DropdownMenuItem(text = { Text("Nama diblokir") }, onClick = { menuOpen = false; showBlocked = true })
                    if (!active) DropdownMenuItem(text = { Text("Muat ulang ruang") }, onClick = { menuOpen = false; roomRefresh++ })
                }
            }
        }

        (localError ?: state.error)?.let { error ->
            Text(
                error,
                Modifier.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }
                    .background(scheme.errorContainer, RoundedCornerShape(14.dp)).padding(14.dp),
                color = scheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium,
            )
        }

        if (active) {
            RoomBody(
                manager, state, ready, busy, options, current, clipboard,
                songQuery, { songQuery = it }, results, searching,
                onSearch = {
                    searchJob?.cancel()
                    searchJob = scope.launch {
                        searching = true; localError = null; results = emptyList()
                        try {
                            results = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { search(songQuery.trim()) }
                                .filter { song -> song.id.matches(Regex("[A-Za-z0-9_-]{11}")) && song.streamUrl == null }.take(10)
                            if (results.isEmpty()) localError = "Lagu tidak ditemukan."
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (_: Exception) { localError = "Pencarian lagu gagal. Coba lagi." }
                        finally { searching = false }
                    }
                },
                act = ::act,
                autoJoins = autoJoins, autoSuggestions = autoSuggestions, volume = volume,
                onAutoJoins = { autoJoins = it }, onAutoSuggestions = { autoSuggestions = it }, onVolume = { volume = it },
                onSaveSettings = { act { save() } },
                blockName = blockName, onBlockName = { blockName = it },
                snapshot = snapshot,
            )
        } else {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SegmentsRow(listOf("Ruang", "Obrolan umum"), tab) { tab = it }
                if (tab == 0) {
                    Button(
                        onClick = { openCreate() },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = CircleShape,
                    ) {
                        Icon(Icons.Plus, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Buka ruang", style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = { openJoin() },
                        modifier = Modifier.fillMaxWidth().height(56.dp),
                        shape = CircleShape,
                    ) {
                        Icon(Icons.Link, null, Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Gabung dengan kode", style = MaterialTheme.typography.labelLarge)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Ruang aktif", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        if (!roomsLoaded) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                    if (publicRooms.isEmpty()) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(scheme.surfaceContainerHigh.copy(alpha = .55f)).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(Icons.Headphones, null, Modifier.size(34.dp), tint = scheme.onSurfaceVariant)
                            Text(if (roomsLoaded) "Belum ada ruang aktif" else "Memuat ruang…", style = MaterialTheme.typography.titleSmall)
                            Text("Buka ruang dan ajak temanmu mendengarkan bersama.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        }
                    } else {
                        publicRooms.forEach { room ->
                            RoomRow(room) {
                                val code = room.optString("code").uppercase()
                                if (code.length == 8) openJoin(code)
                            }
                        }
                    }
                } else {
                    PublicChatPanel(manager, options, ::act)
                }
            }
        }
    }

    if (showCreate) LTAccountDialog(
        title = "Buka ruang",
        username = username, onUsername = { username = it },
        confirm = if (username.trim().isEmpty()) "Isi nama dulu" else "Buat ruangan",
        confirmEnabled = username.isNotBlank(),
        onDismiss = { showCreate = false },
        onConfirm = {
            act {
                if (save()) {
                    showCreate = false
                    manager.create()
                }
            }
        },
    ) {
        LTToggle("Setujui otomatis permintaan gabung", autoJoins, true) { autoJoins = it }
        LTToggle("Setujui otomatis usulan lagu", autoSuggestions, true) { autoSuggestions = it }
        LTToggle("Samakan volume dengan host", volume, true) { volume = it }
    }

    if (showJoin) LTJoinDialog(
        username = username, onUsername = { username = it },
        code = joiningCode, onCode = { joiningCode = it },
        enabled = username.isNotBlank() && joiningCode.length == 8,
        onDismiss = { showJoin = false },
        onConfirm = {
            act {
                if (save()) {
                    showJoin = false
                    manager.join(joiningCode)
                }
            }
        },
    )

    if (showSettings) LTAccountDialog(
        title = "Pengaturan",
        username = username, onUsername = { username = it },
        confirm = "Simpan",
        confirmEnabled = username.isNotBlank(),
        onDismiss = { showSettings = false },
        onConfirm = { act { if (save()) showSettings = false } },
    ) {
        LTToggle("Setujui otomatis permintaan gabung", autoJoins, true) { autoJoins = it }
        LTToggle("Setujui otomatis usulan lagu", autoSuggestions, true) { autoSuggestions = it }
        LTToggle("Samakan volume dengan host", volume, true) { volume = it }
        Text("Server: $DEFAULT_LISTEN_SERVER", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }

    if (showBlocked) AlertDialog(
        onDismissRequest = { showBlocked = false },
        title = { Text("Nama diblokir") },
        text = {
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Blokir memakai nama tampilan, bukan akun. Bukan ban permanen; seseorang bisa kembali dengan nama lain.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                OutlinedTextField(blockName, { blockName = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nama yang diblokir") })
                OutlinedButton(onClick = { act { manager.block(blockName.trim()); blockName = "" } }, enabled = blockName.isNotBlank()) { Text("Blokir nama") }
                if (options.blockedNames.isEmpty()) Text("Belum ada nama diblokir.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                options.blockedNames.sorted().forEach { name ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f))
                        TextButton(onClick = { act { manager.unblock(name) } }, modifier = Modifier.semantics { contentDescription = "Buka blokir $name" }) { Text("Buka blokir") }
                    }
                }
            }
        },
        confirmButton = { TextButton({ showBlocked = false }) { Text("Tutup") } },
    )
}

@Composable
private fun SegmentsRow(options: List<String>, selected: Int, onPick: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clip(CircleShape).background(scheme.surfaceContainerHigh).padding(4.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).clip(CircleShape).background(if (on) scheme.primary else Color.Transparent)
                    .clickable(role = Role.Tab, onClickLabel = label) { onPick(i) }.padding(vertical = 10.dp),
                Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) scheme.onPrimary else scheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun RoomRow(room: JSONObject, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val code = room.optString("code").uppercase()
    val title = room.optString("title").ifBlank { room.optString("name") }.ifBlank { "Ruangan ${code.take(4)}" }
    val host = listOf("hostUsername", "username", "hostName", "host")
        .map { room.optString(it).trim() }.firstOrNull { it.isNotEmpty() }.orEmpty().removePrefix("@").ifBlank { "host" }
    val members = room.optInt("members", 0).coerceAtLeast(1)
    val cover = room.optString("cover").ifBlank { room.optString("thumbnailUrl") }.ifBlank { room.optString("avatar") }.takeIf { it.startsWith("http") }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(seed = code.ifBlank { title }, thumbnailUrl = cover, localPath = null, size = 62.dp, radius = 14.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("@$host · $members pendengar", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RoomBody(
    manager: ListenTogether, state: com.utako.app.listentogether.ListenState, ready: Boolean, busy: Boolean,
    options: ListenOptions, current: com.utako.app.data.source.Song?,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
    songQuery: String, onSongQuery: (String) -> Unit,
    results: List<com.utako.app.data.source.Song>, searching: Boolean, onSearch: () -> Unit,
    act: (() -> Unit) -> Unit,
    autoJoins: Boolean, autoSuggestions: Boolean, volume: Boolean,
    onAutoJoins: (Boolean) -> Unit, onAutoSuggestions: (Boolean) -> Unit, onVolume: (Boolean) -> Unit,
    onSaveSettings: () -> Unit,
    blockName: String, onBlockName: (String) -> Unit,
    snapshot: JSONObject?,
) {
    val scheme = MaterialTheme.colorScheme
    var chatText by rememberSaveable { mutableStateOf("") }
    var chatNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.chatReadyAt) {
        chatNow = System.currentTimeMillis()
        while (chatNow < state.chatReadyAt) { delay(minOf(250L, state.chatReadyAt - chatNow)); chatNow = System.currentTimeMillis() }
    }
    val chatWait = chatSecondsLeft(state.chatReadyAt, chatNow)
    val visibleChat = state.chat.filterNot { blockedName(options.blockedNames, it.userName) }
    val visibleQueue = state.queue
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        LTCard {
            Text(if (state.isHost) "Kamu host" else "Kamu di ruangan", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (busy || state.waitingForApproval) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.playbackLocked && !state.isHost) Text("Pemutaran diatur host. Player kamu mengikuti ruangan ini.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            if (state.retryRequired) {
                Text(if (state.isHost) "Koneksi terputus. Keluar dari ruangan lalu buat ruangan baru untuk jadi host lagi." else "Koneksi ruangan perlu dicoba ulang.", style = MaterialTheme.typography.bodyMedium, color = scheme.error)
                if (!state.isHost) OutlinedButton(onClick = { act { manager.join(state.roomCode) } }, enabled = busy.not() && state.roomCode.isNotEmpty()) { Text("Coba sambung lagi") }
            }
            if (state.waitingForApproval) Text("Permintaanmu terkirim. Biarkan ruangan ini terbuka sampai host memutuskan.", style = MaterialTheme.typography.bodyMedium)
            if (state.roomCode.isNotEmpty()) {
                Text("Kode ruangan", style = MaterialTheme.typography.labelLarge)
                LTCodeBoxes(state.roomCode)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { act { clipboard.setText(AnnotatedString(state.roomCode)) } }, contentPadding = PaddingValues(horizontal = 12.dp)) { Text("Salin kode") }
                    OutlinedButton(
                        onClick = { act { clipboard.setText(AnnotatedString("Ayo dengar bareng di UtaKo! Kode ruangan: ${state.roomCode}")) } },
                        contentPadding = PaddingValues(horizontal = 12.dp),
                    ) { Text("Salin undangan") }
                }
            }
            Text("Kembali tidak memutus ruangan. Gunakan Keluar untuk memutus.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            OutlinedButton(onClick = { act(manager::leave) }, colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error)) { Text("Keluar ruangan") }
        }

        LTCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Antrean berikutnya", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("${visibleQueue.size} lagu", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            if (visibleQueue.isEmpty()) {
                Text(
                    if (state.isHost) "Belum ada lagu berikutnya. Tambah lagu lewat pencarian di bawah." else "Belum ada lagu berikutnya di ruangan.",
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                )
            }
            visibleQueue.forEachIndexed { index, song ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${index + 1}", Modifier.width(22.dp), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        Column(Modifier.weight(1f)) {
                            Text(song.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(song.artist, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (state.isHost) Row(Modifier.fillMaxWidth().padding(start = 22.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(onClick = { act { manager.playQueueSong(index) } }, enabled = ready, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.semantics { contentDescription = "Putar ${song.title}" }) { Text("Putar") }
                        TextButton(onClick = { act { manager.moveQueueSong(index, index - 1) } }, enabled = ready && index > 0, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.semantics { contentDescription = "Naikkan ${song.title}" }) { Text("Naik") }
                        TextButton(onClick = { act { manager.moveQueueSong(index, index + 1) } }, enabled = ready && index < visibleQueue.lastIndex, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.semantics { contentDescription = "Turunkan ${song.title}" }) { Text("Turun") }
                        TextButton(onClick = { act { manager.removeQueueSong(index) } }, enabled = ready, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.semantics { contentDescription = "Hapus ${song.title}" }) { Text("Hapus") }
                    }
                }
                if (index < visibleQueue.lastIndex) HorizontalDivider()
            }
            if (state.isHost && visibleQueue.isNotEmpty()) Text("Hanya host yang bisa mengubah antrean. Perubahan langsung terkirim ke semua anggota.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }

        LTCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Obrolan ruang", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (visibleChat.isNotEmpty()) Text("${visibleChat.size} pesan", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
            if (visibleChat.isEmpty()) {
                Text(
                    if (state.connected) "Belum ada pesan di ruangan ini." else "Obrolan tersedia setelah kamu masuk ruangan.",
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                )
            }
            visibleChat.forEach { msg ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(msg.userName.ifBlank { "Tamu" }, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        if (msg.userId.isNotEmpty() && msg.userId == state.selfId) Text("kamu", style = MaterialTheme.typography.labelSmall, color = scheme.primary)
                        Spacer(Modifier.weight(1f))
                        if (msg.ts > 0) Text(chatClock(msg.ts), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    }
                    Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (state.connected && (state.isHost || (msg.userId.isNotEmpty() && msg.userId == state.selfId))) {
                            TextButton(onClick = { act { manager.deleteChat(msg.id) } }, enabled = ready, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.semantics { contentDescription = "Hapus pesan dari ${msg.userName}" }) { Text("Hapus") }
                        }
                        if (msg.userName.isNotBlank() && msg.userId != state.selfId) {
                            TextButton(onClick = { act { manager.block(msg.userName) } }, enabled = ready, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.semantics { contentDescription = "Blokir ${msg.userName}" }) { Text("Blokir") }
                        }
                    }
                }
                HorizontalDivider()
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(chatText, { chatText = it.take(300) }, Modifier.weight(1f), enabled = ready, label = { Text("Tulis pesan") }, maxLines = 3)
                Button(onClick = { act { if (manager.sendChat(chatText)) chatText = "" } }, enabled = ready && chatText.isNotBlank() && chatWait == 0) {
                    Text(if (chatWait > 0) "$chatWait dtk" else "Kirim")
                }
            }
            Text("Satu pesan setiap 1 detik di obrolan ruang. Blokir menyembunyikan pesan dari nama itu di perangkatmu.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }

        LTCard {
            Text("Koneksi kamu", style = MaterialTheme.typography.titleMedium)
            LTToggle("Samakan volume dengan host", volume, !busy) { onVolume(it); onSaveSettings() }
            if (state.isHost) {
                LTToggle("Setujui otomatis permintaan gabung", autoJoins, !busy) { onAutoJoins(it); onSaveSettings() }
                LTToggle("Setujui otomatis usulan lagu", autoSuggestions, !busy) { onAutoSuggestions(it); onSaveSettings() }
            }
        }

        snapshot?.let { snap ->
            val members = snap.optJSONArray("members")
            val sug = snap.optJSONArray("suggestions")
            if ((members?.length() ?: 0) > 0 || (sug?.length() ?: 0) > 0) LTCard {
                Text("Sinkron ruangan", style = MaterialTheme.typography.titleMedium)
                Text("${members?.length() ?: 0} anggota di server · ${sug?.length() ?: 0} usulan", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                for (i in 0 until (members?.length() ?: 0)) {
                    val m = members!!.optJSONObject(i) ?: continue
                    Text(m.optString("name").ifBlank { m.optString("username") }, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        LTCard {
            Text("Anggota", style = MaterialTheme.typography.titleMedium)
            if (state.users.isEmpty()) Text("Belum ada anggota.", color = scheme.onSurfaceVariant)
            state.users.forEach { user ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(user.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text(if (user.connected) "Tersambung" else "Terputus", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                    if (state.isHost && user.id != state.selfId) Row {
                        TextButton(onClick = { act { manager.kick(user.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Keluarkan ${user.name}" }) { Text("Keluarkan") }
                        TextButton(onClick = { act { manager.block(user.name) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Blokir ${user.name}" }) { Text("Blokir") }
                    }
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
            Text(if (state.isHost) "Tambah / usulkan lagu" else "Usulkan lagu", style = MaterialTheme.typography.titleMedium)
            if (!state.isHost) {
                Text(current?.let { "${it.title} · ${it.artist}" } ?: "Putar lagu YouTube online di player, lalu usulkan di sini.", color = scheme.onSurfaceVariant)
                Button(onClick = { current?.let { song -> act { manager.suggest(song) } } }, enabled = ready && current != null) { Text("Usulkan lagu yang diputar") }
            }
            OutlinedTextField(songQuery, { onSongQuery(it.take(200)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(if (state.isHost) "Cari lagu untuk antrean" else "Cari lagu") })
            OutlinedButton(onClick = onSearch, enabled = ready && !searching && songQuery.isNotBlank()) { Text(if (searching) "Mencari…" else "Cari") }
            results.forEach { song ->
                TextButton(onClick = { act { if (state.isHost) manager.addToQueue(song) else manager.suggest(song) } }, enabled = ready) {
                    Text((if (state.isHost) "Tambah " else "Usulkan ") + song.title + " · " + song.artist)
                }
            }
            Text(
                if (state.isHost) "Lagu yang ditambah masuk ke antrean ruangan setelah lagu yang diputar. Usulan anggota menunggu persetujuanmu."
                else "Usulan dikirim ke host untuk disetujui kecuali setujui otomatis aktif.",
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
            )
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

        if (state.isHost) LTCard {
            Text("Nama diblokir", style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(blockName, onBlockName, Modifier.weight(1f), enabled = !busy, singleLine = true, label = { Text("Nama yang diblokir") })
                OutlinedButton(onClick = { act { manager.block(blockName.trim()); onBlockName("") } }, enabled = !busy && blockName.isNotBlank()) { Text("Blokir") }
            }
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

@Composable
private fun LTAccountDialog(
    title: String, username: String, onUsername: (String) -> Unit,
    confirm: String, confirmEnabled: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit,
    extra: @Composable ColumnScope.() -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(username, { onUsername(it.take(40)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nama tampilan") })
                extra()
                if (confirm == "Buat ruangan") Text("Hanya lagu YouTube online yang bisa dibagikan. Server melihat nama tampilan dan ID lagumu. Gunakan server yang kamu percaya.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = onConfirm, enabled = confirmEnabled) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
private fun LTJoinDialog(
    username: String, onUsername: (String) -> Unit,
    code: String, onCode: (String) -> Unit,
    enabled: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Gabung dengan kode", fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(username, { onUsername(it.take(40)) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Nama tampilan") })
                Text("Kode ruangan · 8 huruf atau angka", style = MaterialTheme.typography.labelLarge)
                LTCodeInput(code, onCode, true)
            }
        },
        confirmButton = { Button(onClick = onConfirm, enabled = enabled) { Text("Minta gabung") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } },
    )
}

@Composable
private fun PublicChatPanel(manager: ListenTogether, options: ListenOptions, act: (() -> Unit) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val chat by manager.publicChat.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(chat.readyAt) {
        now = System.currentTimeMillis()
        while (now < chat.readyAt) { delay(minOf(250L, chat.readyAt - now)); now = System.currentTimeMillis() }
    }
    val wait = chatSecondsLeft(chat.readyAt, now)
    val visible = chat.messages.filterNot { blockedName(options.blockedNames, it.userName) }
    LTCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Obrolan umum", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (chat.connected && chat.online > 0) Text("${chat.online} online", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            else if (!chat.loaded && !chat.connecting && !chat.connected && chat.error == null) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        }
        chat.error?.let { error ->
            Text(error, style = MaterialTheme.typography.bodySmall, color = scheme.error)
            if (chat.retryRequired) OutlinedButton(onClick = { act { manager.openPublicChat() } }) { Text("Coba sambung lagi") }
        }
        if (visible.isEmpty() && chat.error == null) {
            Text(
                if (chat.loaded) "Belum ada pesan. Mulai obrolan!" else "Memuat obrolan umum…",
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
            )
        }
        visible.forEach { msg ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(msg.userName.ifBlank { "Tamu" }, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    if (msg.userId.isNotEmpty() && msg.userId == chat.selfId) Text("kamu", style = MaterialTheme.typography.labelSmall, color = scheme.primary)
                    Spacer(Modifier.weight(1f))
                    if (msg.ts > 0) Text(chatClock(msg.ts), style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                }
                Text(msg.text, style = MaterialTheme.typography.bodyMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (chat.connected && msg.userId.isNotEmpty() && msg.userId == chat.selfId) {
                        TextButton(onClick = { act { manager.deletePublicChat(msg.id) } }, enabled = true, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.semantics { contentDescription = "Hapus pesan ${msg.text}" }) { Text("Hapus") }
                    } else if (msg.userName.isNotBlank()) {
                        TextButton(onClick = { act { manager.block(msg.userName) } }, enabled = true, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.semantics { contentDescription = "Blokir ${msg.userName}" }) { Text("Blokir") }
                    }
                }
            }
            HorizontalDivider()
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(text, { text = it.take(300) }, Modifier.weight(1f), enabled = chat.connected, label = { Text("Tulis pesan") }, maxLines = 3)
            Button(onClick = { act { if (manager.sendPublicChat(text)) text = "" } }, enabled = chat.connected && text.isNotBlank() && wait == 0) {
                Text(if (wait > 0) "$wait dtk" else "Kirim")
            }
        }
        Text("Satu pesan setiap 4 detik di Obrolan umum. Blokir menyembunyikan pesan dari nama itu di perangkatmu.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}

private fun chatSecondsLeft(readyAt: Long, now: Long): Int = if (readyAt <= now) 0 else ((readyAt - now + 999) / 1000).toInt()
private fun chatClock(ts: Long): String = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ts))
private fun blockedName(names: Set<String>, name: String) = names.any { it.equals(name.trim(), true) }

@Composable
private fun LTCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    GlassSurface(shape, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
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
            Box(
                Modifier.weight(1f).height(48.dp).border(if (focused) 2.dp else 1.dp, if (focused) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(8.dp)),
                Alignment.Center,
            ) {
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
