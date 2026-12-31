@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.utako.app.ui.listentogether

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import com.utako.app.data.source.Song
import com.utako.app.data.source.isLocal
import com.utako.app.data.source.isRadio
import com.utako.app.data.supabase.Supabase
import com.utako.app.listentogether.ListenChatMsg
import com.utako.app.listentogether.ListenOptions
import com.utako.app.listentogether.ListenPublicChatState
import com.utako.app.listentogether.ListenSuggestion
import com.utako.app.listentogether.ListenState
import com.utako.app.listentogether.ListenTogether
import com.utako.app.player.MusicPlayer
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.abs

/**
 * "Dengar Bersama": Auvalys' look and screens (landing "Ruang" | "Obrolan umum", the room with now playing, members,
 * action row, queue sheet, suggestions sheet, chat and composer, invite sheet, create/join/settings/blocked/rules sheets)
 * on top of UtaKo's ListenTogether manager. All actions go through the manager; the protocol and server stay the same.
 */
@Composable
fun ListenTogetherScreen(
    manager: ListenTogether,
    player: MusicPlayer,
    onBack: () -> Unit,
    bottomInset: Dp,
    search: suspend (String) -> List<Song> = { emptyList() },
    supabase: Supabase? = null,
) {
    val options by manager.options.collectAsStateWithLifecycle()
    val state by manager.state.collectAsStateWithLifecycle()
    val playback by player.state.collectAsStateWithLifecycle()
    val publicChat by manager.publicChat.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val c = auPalette()

    var tab by rememberSaveable { mutableStateOf(0) }
    var username by rememberSaveable { mutableStateOf(options.username) }
    var autoJoins by rememberSaveable { mutableStateOf(options.autoApproveJoins) }
    var autoSuggestions by rememberSaveable { mutableStateOf(options.autoApproveSuggestions) }
    var volumeSync by rememberSaveable { mutableStateOf(options.syncHostVolume) }
    var code by rememberSaveable { mutableStateOf("") }
    var blockName by rememberSaveable { mutableStateOf("") }
    var creating by rememberSaveable { mutableStateOf(false) }
    var joinOpen by rememberSaveable { mutableStateOf(false) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var blockedOpen by rememberSaveable { mutableStateOf(false) }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    var rulesOpen by rememberSaveable { mutableStateOf(false) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmLeaveHost by rememberSaveable { mutableStateOf(false) }
    var confirmEnd by rememberSaveable { mutableStateOf(false) }
    var kickWho by rememberSaveable { mutableStateOf<String?>(null) }
    var renameOpen by rememberSaveable { mutableStateOf(false) }
    var newCodeOpen by rememberSaveable { mutableStateOf(false) }

    val active = state.connected || state.connecting || state.waitingForApproval || state.roomCode.isNotEmpty()
    val ready = state.connected && !state.waitingForApproval && !state.connecting
    val current = playback.current?.takeUnless { it.isLocal || it.isRadio || it.streamUrl != null }

    // Public / active rooms from Supabase, refreshed while the landing "Ruang" tab is visible.
    var publicRooms by remember { mutableStateOf<List<RoomInfo>>(emptyList()) }
    var roomsLoaded by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(supabase, active, tab) {
        val s = supabase
        if (active || tab != 0) return@LaunchedEffect
        if (s == null) { roomsLoaded = true; return@LaunchedEffect }
        while (true) {
            runCatching { s.socialRpc("utako_rooms_list") }.onSuccess { text -> publicRooms = parseRooms(text) }
            roomsLoaded = true
            delay(5_000)
        }
    }

    // Obrolan umum owns its socket only while that tab is shown and nobody is in a room.
    LaunchedEffect(tab, active) {
        if (tab == 1 && !active) manager.openPublicChat() else manager.closePublicChat()
    }
    DisposableEffect(Unit) { onDispose { manager.closePublicChat() } }

    LaunchedEffect(options) {
        if (!active) {
            username = options.username
            autoJoins = options.autoApproveJoins
            autoSuggestions = options.autoApproveSuggestions
            volumeSync = options.syncHostVolume
        }
    }

    fun act(action: () -> Unit) {
        localError = null
        runCatching(action).onFailure { localError = it.message ?: "Gagal menyelesaikan aksi. Coba lagi." }
    }

    fun save(): Boolean {
        val next = ListenOptions(
            serverUrl = com.utako.app.listentogether.DEFAULT_LISTEN_SERVER,
            username = username.trim(),
            autoApproveJoins = autoJoins,
            autoApproveSuggestions = autoSuggestions,
            syncHostVolume = volumeSync,
            blockedNames = options.blockedNames,
            authToken = options.authToken,
        )
        manager.configure(next)
        return manager.options.value == next && manager.state.value.error == null
    }

    fun goSettings() {
        username = options.username
        autoJoins = options.autoApproveJoins
        autoSuggestions = options.autoApproveSuggestions
        volumeSync = options.syncHostVolume
        localError = null
        settingsOpen = true
    }

    fun leave() {
        act { manager.leave() }
        onBack()
    }

    Box(Modifier.fillMaxSize().background(c.background)) {
        Column(Modifier.fillMaxSize()) {
            // Top bar: back, title, and the menu (rules, blocked names, settings, leave).
            Row(
                Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onBack, role = Role.Button),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Back, "Kembali", tint = c.text, modifier = Modifier.size(24.dp)) }
                Text(
                    if (active && state.roomTitle.isNotBlank()) state.roomTitle else stringResource(com.utako.app.R.string.live_title),
                    Modifier.weight(1f).padding(start = 8.dp),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box {
                    Box(
                        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = { menuOpen = true }, role = Role.Button, onClickLabel = "Opsi"),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.More, "Opsi", tint = c.text, modifier = Modifier.size(24.dp)) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        if (active && state.isHost) {
                            DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_host_menu_name)) }, onClick = { menuOpen = false; renameOpen = true })
                            DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_host_menu_public)) }, onClick = { menuOpen = false; act { manager.setListed(!state.listed) } })
                            DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_host_menu_control)) }, onClick = { menuOpen = false; act { manager.setControlAll(!state.controlAll) } })
                            DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_host_menu_suggest)) }, onClick = { menuOpen = false; act { manager.setAllowSuggest(!state.allowSuggest) } })
                            DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_host_menu_code)) }, onClick = { menuOpen = false; newCodeOpen = true })
                            DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_host_menu_end), color = c.error) }, onClick = { menuOpen = false; confirmEnd = true })
                        }
                        DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_menu_rules)) }, onClick = { menuOpen = false; rulesOpen = true })
                        DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_title) + " — Nama diblokir") }, onClick = { menuOpen = false; blockedOpen = true })
                        DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_title) + " — Pengaturan") }, onClick = { menuOpen = false; goSettings() })
                        DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_leave), color = c.error) }, onClick = {
                            menuOpen = false
                            if (active && state.isHost && state.users.size > 1) confirmLeaveHost = true else leave()
                        })
                    }
                }
            }
            (localError ?: state.error)?.let { error ->
                Text(
                    error,
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .background(c.errorContainer, RoundedCornerShape(14.dp)).padding(14.dp),
                    color = c.onErrorContainer, style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (!active) {
                // Segmented "Ruang" | "Obrolan umum" (Auvalys' AuSegmented, iOS control fill)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (c.dark) Color(0x5C787880) else Color(0x29787880))
                        .padding(2.dp),
                ) {
                    listOf(
                        stringResource(com.utako.app.R.string.live_tab_rooms),
                        stringResource(com.utako.app.R.string.live_tab_chat),
                    ).forEachIndexed { i, label ->
                        val chosen = tab == i
                        Box(
                            Modifier.weight(1f).heightIn(min = 32.dp).clip(RoundedCornerShape(7.dp))
                                .background(if (chosen) (if (c.dark) Color(0xFF636366) else Color.White) else Color.Transparent)
                                .clickable { tab = i; localError = null },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (chosen) (if (c.dark) Color.White else Color(0xFF0E1116)) else if (c.dark) Color.White.copy(alpha = 0.7f) else Color(0xFF0E1116).copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
            if (active) {
                RoomBody(
                    manager = manager, state = state, ready = ready, current = current, options = options,
                    positionMs = player.position.collectAsStateWithLifecycle().value,
                    c = c, scope = scope, act = ::act, search = search,
                    onSettings = { goSettings() },
                    onKick = { kickWho = it },
                    onLeave = { if (state.isHost && state.users.size > 1) confirmLeaveHost = true else leave() },
                    onEnd = { confirmEnd = true },
                )
            } else when (tab) {
                0 -> RoomsTab(
                    rooms = publicRooms, loaded = roomsLoaded, c = c,
                    onCreate = { localError = null; creating = true },
                    onJoin = { localError = null; joinOpen = true },
                    onOpen = { room ->
                        localError = null
                        code = room.code
                        if (save()) manager.join(room.code)
                    },
                )
                else -> PublicChatTab(publicChat, options, manager, c, scope, ::act)
            }
        }

        // Sheets
        if (creating) CreateRoomSheet(
            c = c,
            username = username, onUsername = { username = it },
            autoJoins = autoJoins, onAutoJoins = { autoJoins = it },
            autoSuggestions = autoSuggestions, onAutoSuggestions = { autoSuggestions = it },
            volumeSync = volumeSync, onVolumeSync = { volumeSync = it },
            error = localError,
            onCreate = { title -> if (save()) { creating = false; manager.create(title) } },
            onDismiss = { creating = false },
        )
        if (joinOpen) JoinSheet(
            c = c,
            username = username, onUsername = { username = it },
            code = code, onCode = { code = it },
            error = localError,
            onJoin = { if (save()) { joinOpen = false; manager.join(code) } },
            onDismiss = { joinOpen = false },
        )
        if (settingsOpen) SettingsSheet(
            c = c,
            username = username, onUsername = { username = it },
            autoJoins = autoJoins, onAutoJoins = { autoJoins = it },
            autoSuggestions = autoSuggestions, onAutoSuggestions = { autoSuggestions = it },
            volumeSync = volumeSync, onVolumeSync = { volumeSync = it },
            error = localError,
            onSave = { if (save()) settingsOpen = false },
            onDismiss = { settingsOpen = false },
        )
        if (blockedOpen) BlockedSheet(
            c = c, blocked = options.blockedNames,
            blockName = blockName, onBlockName = { blockName = it },
            manager = manager, onDismiss = { blockedOpen = false },
        )
        if (rulesOpen) RulesSheet(c = c, onDismiss = { rulesOpen = false })
        if (renameOpen) com.utako.app.ui.temu.TextInputDialog(
            title = stringResource(com.utako.app.R.string.live_host_menu_name),
            initial = state.roomTitle,
            hint = stringResource(com.utako.app.R.string.live_room_name),
            canSave = { it.isNotBlank() && it.trim().length <= 40 },
            onSave = { act { manager.renameRoom(it) } },
            onDismiss = { renameOpen = false },
        )
        if (newCodeOpen) ConfirmDialog(
            c = c,
            title = stringResource(com.utako.app.R.string.live_host_menu_code),
            message = "Kode lama tidak bisa dipakai lagi. Anggota tetap di ruangan.",
            confirm = stringResource(com.utako.app.R.string.live_host_menu_code),
            onConfirm = { act { manager.newRoomCode() }; newCodeOpen = false },
            onDismiss = { newCodeOpen = false },
        )
        kickWho?.let { who ->
            ConfirmDialog(
                c = c,
                title = "Keluarkan $who dari ruang?",
                message = "Dia tidak bisa bergabung lagi selama 10 menit.",
                confirm = stringResource(com.utako.app.R.string.live_kick),
                destructive = true,
                onConfirm = { act { manager.kick(who) }; kickWho = null },
                onDismiss = { kickWho = null },
            )
        }
        if (confirmEnd) ConfirmDialog(
            c = c,
            title = stringResource(com.utako.app.R.string.live_end_question),
            message = stringResource(com.utako.app.R.string.live_end_message),
            confirm = stringResource(com.utako.app.R.string.live_end),
            destructive = true,
            onConfirm = { act { manager.endRoom() }; confirmEnd = false; onBack() },
            onDismiss = { confirmEnd = false },
        )
        if (confirmLeaveHost) ConfirmDialog(
            c = c,
            title = stringResource(com.utako.app.R.string.live_leave_question),
            message = stringResource(com.utako.app.R.string.live_leave_host_message),
            confirm = stringResource(com.utako.app.R.string.live_leave),
            destructive = true,
            onConfirm = { act { manager.leave() }; confirmLeaveHost = false; onBack() },
            onDismiss = { confirmLeaveHost = false },
        )
    }
}

/** The room: now playing, members, action row, queue sheet, suggestions sheet, chat and composer. */
@Composable
private fun RoomBody(
    manager: ListenTogether,
    state: ListenState,
    ready: Boolean,
    current: Song?,
    options: ListenOptions,
    positionMs: Long,
    c: AuPalette,
    scope: kotlinx.coroutines.CoroutineScope,
    act: (() -> Unit) -> Unit,
    search: suspend (String) -> List<Song>,
    onSettings: () -> Unit,
    onKick: (String) -> Unit,
    onLeave: () -> Unit,
    onEnd: () -> Unit,
) {
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    var inviting by rememberSaveable { mutableStateOf(false) }
    var searchingNow by rememberSaveable { mutableStateOf(false) }
    var joinScanning by rememberSaveable { mutableStateOf(false) }
    var chatOpen by rememberSaveable { mutableStateOf(true) }
    var songQuery by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var chatText by rememberSaveable { mutableStateOf("") }
    var chatNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var replyTo by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var chatMenuFor by rememberSaveable { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) { onDispose { } }
    LaunchedEffect(searchingNow, songQuery) {
        if (!searchingNow || songQuery.isBlank()) return@LaunchedEffect
        searching = true
        results = emptyList()
        try {
            results = withContext(Dispatchers.IO) { search(songQuery.trim()) }
                .filter { it.id.matches(Regex("[A-Za-z0-9_-]{11}")) && it.streamUrl == null }
                .take(10)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            results = emptyList()
        } finally {
            searching = false
        }
    }
    LaunchedEffect(state.chatReadyAt) {
        chatNow = System.currentTimeMillis()
        while (chatNow < state.chatReadyAt) {
            delay(minOf(250L, state.chatReadyAt - chatNow))
            chatNow = System.currentTimeMillis()
        }
    }
    val chatWait = chatSecondsLeft(state.chatReadyAt, chatNow)
    val visibleChat = state.chat.filterNot { blockedName(options.blockedNames, it.userName) }
    val track = current
    val trackDurationMs = track?.durationSec?.times(1000) ?: 0L

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                // Now playing
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).background(c.surfaceHigh)) {
                        if (track != null) Cover(track.id, track.thumbnailUrl, track.localThumbPath, 72.dp, radius = 12.dp)
                        else Icon(Icons.Headphones, null, tint = c.muted, modifier = Modifier.align(Alignment.Center).size(28.dp))
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            track?.title ?: stringResource(com.utako.app.R.string.live_room_waiting),
                            style = MaterialTheme.typography.titleLarge, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        if (track != null && track.artist.isNotBlank()) {
                            Text(track.artist, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (track != null) {
                            Spacer(Modifier.height(8.dp))
                            val frac = if (trackDurationMs > 0) (positionMs.coerceIn(0L, trackDurationMs).toFloat() / trackDurationMs).coerceIn(0f, 1f) else 0f
                            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(c.line)) {
                                Box(Modifier.fillMaxWidth(frac).fillMaxHeight().background(c.text))
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(Modifier.fillMaxWidth()) {
                                Text(clockText((positionMs / 1000).toInt()), style = MaterialTheme.typography.labelSmall, color = c.muted, modifier = Modifier.weight(1f))
                                Text(clockText((trackDurationMs / 1000).toInt()), style = MaterialTheme.typography.labelSmall, color = c.muted)
                            }
                        }
                    }
                    if (ready && state.isHost) {
                        IconButton(onClick = { act { manager.playQueueSong(0) } }, modifier = Modifier.size(48.dp)) {
                            Icon(Icons.Next, stringResource(com.utako.app.R.string.look_skip), tint = c.text, modifier = Modifier.size(28.dp))
                        }
                    }
                }
                // Status
                val status = when {
                    state.waitingForApproval -> "Permintaanmu terkirim. Biarkan ruangan ini terbuka sampai host memutuskan."
                    state.playbackLocked && !state.isHost -> "Pemutaran diatur host. Player kamu mengikuti ruangan ini."
                    state.retryRequired -> if (state.isHost) "Koneksi terputus. Keluar lalu buat ruangan baru untuk jadi host lagi." else "Koneksi ruangan perlu dicoba ulang."
                    else -> null
                }
                if (status != null) {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(status, style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.weight(1f))
                        if (state.retryRequired && !state.isHost && state.roomCode.isNotEmpty()) {
                            TextButton(onClick = { act { manager.join(state.roomCode) } }, enabled = !state.connecting) { Text("Coba sambung lagi") }
                        }
                    }
                }
                // Members row
                if (state.users.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.users.take(4).forEach { u -> MemberAvatar(name = u.name, id = u.id, size = 32.dp) }
                        if (state.users.size > 4) Text("+${state.users.size - 4}", style = MaterialTheme.typography.labelLarge, color = c.muted)
                        Spacer(Modifier.weight(1f))
                        Text("${state.users.size} pendengar", style = MaterialTheme.typography.labelSmall, color = c.muted)
                    }
                }
                // Action row (round glass buttons, Auvalys style)
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    RoomAction(Icons.Queue, stringResource(com.utako.app.R.string.live_next), Modifier.weight(1f), c) { queueOpen = true }
                    if (state.isHost || state.suggestions.isNotEmpty()) {
                        RoomAction(
                            Icons.Plus,
                            if (state.isHost) stringResource(com.utako.app.R.string.live_add_song) else stringResource(com.utako.app.R.string.live_suggest),
                            Modifier.weight(1f), c, badge = state.suggestions.size + state.joins.size,
                        ) { songQuery = ""; results = emptyList(); searchingNow = true }
                    }
                    if (state.isHost) {
                        RoomAction(Icons.Star, stringResource(com.utako.app.R.string.live_usulan_title), Modifier.weight(1f), c, badge = state.suggestions.size + state.joins.size) {
                            queueOpen = true
                        }
                    }
                    RoomAction(Icons.Share, stringResource(com.utako.app.R.string.live_invite), Modifier.weight(1f), c) { inviting = true }
                }
                // Host's pending joins and suggestions live in the queue sheet; a small hint when there are any.
                if (state.isHost && (state.joins.isNotEmpty() || state.suggestions.isNotEmpty())) {
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${state.joins.size} permintaan · ${state.suggestions.size} usulan", style = MaterialTheme.typography.labelSmall, color = c.muted, modifier = Modifier.weight(1f))
                        TextButton(onClick = { queueOpen = true }) { Text("Lihat") }
                    }
                }
            }
            // "Obrolan ruang" fold header (Auvalys' ChatHeader)
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            Row(
                Modifier.fillMaxWidth().clickable { chatOpen = !chatOpen }.padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(com.utako.app.R.string.live_room_chat), style = MaterialTheme.typography.titleSmall, color = c.text, modifier = Modifier.weight(1f))
                Icon(if (chatOpen) Icons.Down else Icons.Chevron, null, tint = c.muted, modifier = Modifier.size(20.dp))
            }
            // Chat
            if (chatOpen) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    val list = rememberLazyListState()
                    LaunchedEffect(visibleChat.lastOrNull()?.id) {
                        val last = visibleChat.lastOrNull() ?: return@LaunchedEffect
                        if (list.firstVisibleItemIndex <= 1 || last.userId == state.selfId) list.scrollToItem(0)
                    }
                    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = 4.dp, bottom = 8.dp)) {
                        items(visibleChat, key = { it.id }) { msg ->
                            ChatBubble(
                                msg, state.selfId, c,
                                onDelete = { act { manager.deleteChat(msg.id) } },
                                onBlock = { act { manager.block(it) } },
                                onReply = { replyTo = msg.id; editId = null; chatText = "" },
                                onEdit = { editId = msg.id; replyTo = null; chatText = msg.text },
                                canEdit = msg.userId == state.selfId && msg.userId.isNotEmpty() && (state.chatEditMin ?: 0) > 0 && System.currentTimeMillis() + clockSkew(state) - msg.ts < (state.chatEditMin ?: 60) * 60_000L,
                                menuOpen = chatMenuFor == msg.id,
                                onMenu = { chatMenuFor = if (chatMenuFor == msg.id) null else msg.id },
                            )
                        }
                    }
                    if (visibleChat.isEmpty()) {
                        Text(
                            if (state.connected) stringResource(com.utako.app.R.string.live_chat_empty) else stringResource(com.utako.app.R.string.live_chat_connecting),
                            style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                        )
                    }
                }
                val replyMsg = visibleChat.firstOrNull { it.id == replyTo }
                val editMsg = visibleChat.firstOrNull { it.id == editId }
                if (replyMsg != null || editMsg != null) {
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(3.dp).height(32.dp).clip(RoundedCornerShape(2.dp)).background(c.accent))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (editMsg != null) stringResource(com.utako.app.R.string.live_chat_editing)
                                else stringResource(com.utako.app.R.string.live_chat_reply_to, replyMsg?.userName.orEmpty()),
                                style = MaterialTheme.typography.labelMedium, color = c.accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                chatPreview(editMsg?.text ?: replyMsg?.text.orEmpty()),
                                style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { replyTo = null; editId = null; if (editMsg != null) chatText = "" }, modifier = Modifier.size(40.dp)) {
                            Icon(Icons.Close, "Batal", tint = c.muted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
                Composer(
                    value = chatText, onValueChange = { chatText = it.take(300) },
                    enabled = ready, c = c, countdown = chatWait,
                    placeholder = stringResource(com.utako.app.R.string.live_chat_hint),
                    save = editId != null,
                    onSend = {
                        val editing = editId
                        if (editing != null) {
                            if (chatText.isNotBlank() && manager.editChat(editing, chatText)) { editId = null; chatText = "" }
                        } else {
                            if (manager.sendChat(chatText, replyTo)) { chatText = ""; replyTo = null }
                        }
                    },
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
        }

        // Queue / suggestions sheet
        if (queueOpen) QueueSheet(
            c = c, state = state, manager = manager,
            onDismiss = { queueOpen = false },
            onOpenSearch = { songQuery = ""; results = emptyList(); searchingNow = true },
        )
        // Invite sheet
        if (inviting) InviteSheet(c = c, state = state, scope = scope, onDismiss = { inviting = false })
        // Search sheet
        if (searchingNow) SearchSheet(
            c = c, query = songQuery, onQuery = { songQuery = it },
            results = results, searching = searching,
            onPick = { song ->
                act { if (state.isHost) manager.addNext(song) else manager.suggest(song) }
                searchingNow = false
            },
            onDismiss = { searchingNow = false },
        )
    }
}

/** The "Berikutnya" sheet: the room queue, requests for whoever decides, joins for the host. */
@Composable
private fun QueueSheet(
    c: AuPalette,
    state: ListenState,
    manager: ListenTogether,
    onDismiss: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    val list = rememberLazyListState()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface, contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(com.utako.app.R.string.live_next), style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
                if (state.queue.isNotEmpty()) Text("${state.queue.size} lagu", style = MaterialTheme.typography.bodySmall, color = c.muted)
            }
            if (state.suggestions.isNotEmpty()) {
                Text(stringResource(com.utako.app.R.string.live_usulan_title), style = MaterialTheme.typography.labelLarge, color = c.accent, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                state.suggestions.forEach { s ->
                    SuggestionRow(s, decide = state.isHost, c = c,
                        onAdd = { if (state.isHost) manager.approveSuggestion(s.id) },
                        onDecline = { if (state.isHost) manager.rejectSuggestion(s.id) })
                }
            }
            if (state.joins.isNotEmpty()) {
                Text("Permintaan gabung", style = MaterialTheme.typography.labelLarge, color = c.accent, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                state.joins.forEach { u ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        MemberAvatar(u.name, u.id, 32.dp)
                        Spacer(Modifier.width(10.dp))
                        Text(u.name, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
                        if (state.isHost) {
                            TextButton(onClick = { manager.approveJoin(u.id) }) { Text("Setujui") }
                            TextButton(onClick = { manager.rejectJoin(u.id) }) { Text("Tolak") }
                        }
                    }
                }
            }
            if (state.queue.isEmpty() && state.suggestions.isEmpty() && state.joins.isEmpty()) {
                Text(stringResource(com.utako.app.R.string.live_next_empty), style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(20.dp))
            } else if (state.queue.isNotEmpty()) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).height(1.dp).background(c.line))
                val reorder = rememberReorderableLazyListState(list) { from, to ->
                    val a = state.queue.indexOfFirst { it.id == from.key }
                    val b = state.queue.indexOfFirst { it.id == to.key }
                    if (state.isHost && a >= 0 && b >= 0 && a != b) manager.reorderQueue(a, b)
                }
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), state = list, contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp)) {
                    itemsIndexed(state.queue, key = { _, s -> s.id }) { index, song ->
                        ReorderableItem(reorder, key = song.id, enabled = state.isHost) { dragging ->
                            Row(
                                Modifier.fillMaxWidth().clickable(enabled = state.isHost, onClick = { manager.playQueueSong(index); onDismiss() })
                                    .padding(horizontal = 20.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text("${index + 1}", style = MaterialTheme.typography.labelSmall, color = c.muted, modifier = Modifier.width(24.dp))
                                Cover(song.id, song.thumbnailUrl, song.localThumbPath, 44.dp, radius = 10.dp)
                                Column(Modifier.weight(1f)) {
                                    Text(song.title, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(song.artist, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (state.isHost) {
                                    IconButton(onClick = { manager.moveQueueSong(index, index - 1) }, enabled = index > 0, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Down, "Naikkan", tint = c.muted, modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = 180f })
                                    }
                                    IconButton(onClick = { manager.moveQueueSong(index, index + 1) }, enabled = index < state.queue.lastIndex, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Down, "Turunkan", tint = c.muted, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(onClick = { manager.removeQueueSong(index) }, modifier = Modifier.size(36.dp)) {
                                        Icon(Icons.Close, stringResource(com.utako.app.R.string.live_queue_remove), tint = c.muted, modifier = Modifier.size(18.dp))
                                    }
                                    Box(
                                        Modifier.size(36.dp).draggableHandle(),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(Icons.DragHandle, "Geser ${song.title}", tint = c.muted, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Button(onClick = onOpenSearch, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(stringResource(com.utako.app.R.string.live_add_song))
            }
        }
    }
}

/** One suggestion row: cover, title, requester, and "Tambah"/"Tolak" for whoever decides. */
@Composable
private fun SuggestionRow(
    s: ListenSuggestion,
    decide: Boolean,
    c: AuPalette,
    onAdd: () -> Unit,
    onDecline: () -> Unit,
) {
    val song = s.song
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(c.surfaceHigh)) {
            Cover(song.id, song.thumbnailUrl, null, 48.dp, radius = 10.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(song.artist, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (s.userName.isNotBlank()) Text("Diminta oleh ${s.userName}", style = MaterialTheme.typography.labelSmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (decide) {
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(34.dp).clip(CircleShape).background(c.surfaceHigh).clickable(onClick = onDecline, role = Role.Button, onClickLabel = "Tolak"), contentAlignment = Alignment.Center) {
                Icon(Icons.Close, "Tolak", tint = c.text, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.height(34.dp).clip(RoundedCornerShape(17.dp)).background(c.accent).clickable(onClick = onAdd, role = Role.Button, onClickLabel = "Tambah"), contentAlignment = Alignment.Center) {
                Text("Tambah", style = MaterialTheme.typography.labelLarge, color = c.onAccent, modifier = Modifier.padding(horizontal = 14.dp))
            }
        } else {
            Text("Menunggu", style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(end = 6.dp))
        }
    }
}

/** The invite sheet: the code, a QR frame, share and copy. */
@Composable
private fun InviteSheet(
    c: AuPalette,
    state: ListenState,
    scope: kotlinx.coroutines.CoroutineScope,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val url = "https://utako.biz.id/r/${state.roomCode}"
    val clipboard = LocalClipboardManager.current
    val copied = stringResource(com.utako.app.R.string.temu_invite_copied)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface, contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(com.utako.app.R.string.live_invite_title), style = MaterialTheme.typography.titleLarge, color = c.text, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp))
            if (state.roomTitle.isNotBlank()) Text(state.roomTitle, style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp))
            Spacer(Modifier.height(12.dp))
            Text(state.roomCode, style = MaterialTheme.typography.headlineLarge.copy(fontSize = 34.sp, letterSpacing = 4.sp), color = c.text)
            Spacer(Modifier.height(12.dp))
            com.utako.app.ui.qr.QrImage(url, Modifier.size(208.dp))
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    scope.launch {
                        val send = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "Dengar bersama aku di UtaKo: $url")
                        }
                        runCatching { context.startActivity(Intent.createChooser(send, null)) }
                    }
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
            ) { Text(stringResource(com.utako.app.R.string.temu_invite_share)) }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    scope.launch { clipboard.setText(AnnotatedString(state.roomCode)) }
                    Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(52.dp),
                shape = RoundedCornerShape(26.dp),
                border = BorderStroke(1.dp, c.line),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = c.text),
            ) { Text(stringResource(com.utako.app.R.string.temu_invite_copy)) }
        }
    }
}

/** The search sheet for adding a song (host) or suggesting one (member). */
@Composable
private fun SearchSheet(
    c: AuPalette,
    query: String, onQuery: (String) -> Unit,
    results: List<Song>, searching: Boolean,
    onPick: (Song) -> Unit,
    onDismiss: () -> Unit,
) {
    // Search runs on the host page via the `search` lambda in the caller; here we only show what it has.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface, contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
            OutlinedTextField(
                value = query, onValueChange = onQuery, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                label = { Text(stringResource(com.utako.app.R.string.live_search_hint)) },
                shape = RoundedCornerShape(20.dp),
            )
            if (searching) Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                items(results, key = { it.id }) { song ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(song) }.padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Cover(song.id, song.thumbnailUrl, song.localThumbPath, 44.dp, radius = 10.dp)
                        Column(Modifier.weight(1f)) {
                            Text(song.title, style = MaterialTheme.typography.bodyMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(song.artist, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

/** The create-room sheet: name and the three choices. */
@Composable
private fun CreateRoomSheet(
    c: AuPalette,
    username: String, onUsername: (String) -> Unit,
    autoJoins: Boolean, onAutoJoins: (Boolean) -> Unit,
    autoSuggestions: Boolean, onAutoSuggestions: (Boolean) -> Unit,
    volumeSync: Boolean, onVolumeSync: (Boolean) -> Unit,
    error: String?,
    onCreate: (String) -> Unit, onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(username) }
    var title by rememberSaveable { mutableStateOf("") }
    var listed by rememberSaveable { mutableStateOf(false) }
    var controlAll by rememberSaveable { mutableStateOf(false) }
    var suggest by rememberSaveable { mutableStateOf(true) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface, contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Text(stringResource(com.utako.app.R.string.live_create_title), style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = name, onValueChange = { if (it.length <= 40) name = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                label = { Text(stringResource(com.utako.app.R.string.live_room_name)) },
                shape = RoundedCornerShape(20.dp),
            )
            OutlinedTextField(
                value = title, onValueChange = { if (it.length <= 40) title = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                label = { Text(stringResource(com.utako.app.R.string.live_room_name)) },
                shape = RoundedCornerShape(20.dp),
            )
            if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            SwitchLine(stringResource(com.utako.app.R.string.live_room_public), listed) { listed = it }
            SwitchLine(stringResource(com.utako.app.R.string.live_room_control_all), controlAll) { controlAll = it }
            SwitchLine(stringResource(com.utako.app.R.string.live_room_suggest), suggest) { suggest = it }
            Button(
                onClick = { onCreate(title.trim()) },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
            ) { Text(stringResource(com.utako.app.R.string.live_create_button)) }
        }
    }
}

/** The join-by-code sheet. */
@Composable
private fun JoinSheet(
    c: AuPalette,
    username: String, onUsername: (String) -> Unit,
    code: String, onCode: (String) -> Unit,
    error: String?,
    onJoin: () -> Unit, onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(username) }
    var roomCode by rememberSaveable { mutableStateOf(code) }
    val context = LocalContext.current
    var scanning by remember { mutableStateOf(false) }
    var scanError by remember { mutableStateOf<String?>(null) }
    val denied = stringResource(com.utako.app.R.string.temu_camera_denied)
    val failed = stringResource(com.utako.app.R.string.temu_camera_failed)
    val askCamera = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { scanError = null; scanning = true } else scanError = denied
    }
    if (scanning) {
        com.utako.app.ui.qr.QrScanDialog(
            onCode = { raw ->
                val m = Regex("(?:/r/|room[/=]|utako://room/)?([A-Za-z0-9]{8})").find(raw.trim())
                val found = m?.groupValues?.get(1)?.uppercase()
                if (found == null || found.length != 8) false else { roomCode = found; onCode(found); scanning = false; true }
            },
            onCameraError = { scanning = false; scanError = failed },
            onCancel = { scanning = false },
            prompt = stringResource(com.utako.app.R.string.live_scan_prompt),
        )
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface, contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
            Text(stringResource(com.utako.app.R.string.live_join_code), style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name, onValueChange = { if (it.length <= 40) name = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                label = { Text("Nama tampilan") },
                shape = RoundedCornerShape(20.dp),
            )
            Text("Kode ruang · 8 huruf atau angka", style = MaterialTheme.typography.labelLarge, color = c.muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            OutlinedTextField(
                value = roomCode,
                onValueChange = { text ->
                    onCode(text.filter { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }.map { it.uppercaseChar() }.joinToString("").take(8))
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                label = { Text(stringResource(com.utako.app.R.string.live_code_hint)) },
                shape = RoundedCornerShape(20.dp),
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp).clickable(role = Role.Button) {
                    if (androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED) { scanError = null; scanning = true } else askCamera.launch(android.Manifest.permission.CAMERA)
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Star, null, tint = c.accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(com.utako.app.R.string.temu_code_scan), style = MaterialTheme.typography.labelLarge, color = c.accent)
            }
            val line = scanError ?: error
            if (line != null) Text(line, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            Button(
                onClick = onJoin,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                enabled = name.isNotBlank() && roomCode.length == 8,
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
            ) { Text(stringResource(com.utako.app.R.string.live_join)) }
        }
    }
}

/** The settings sheet: display name, auto-approve and volume sync. */
@Composable
private fun SettingsSheet(
    c: AuPalette,
    username: String, onUsername: (String) -> Unit,
    autoJoins: Boolean, onAutoJoins: (Boolean) -> Unit,
    autoSuggestions: Boolean, onAutoSuggestions: (Boolean) -> Unit,
    volumeSync: Boolean, onVolumeSync: (Boolean) -> Unit,
    error: String?,
    onSave: () -> Unit, onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(username) }
    var joins by rememberSaveable { mutableStateOf(autoJoins) }
    var suggest by rememberSaveable { mutableStateOf(autoSuggestions) }
    var volume by rememberSaveable { mutableStateOf(volumeSync) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface, contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Text("Pengaturan", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name, onValueChange = { if (it.length <= 40) name = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                label = { Text("Nama tampilan") },
                shape = RoundedCornerShape(20.dp),
            )
            if (error != null) Text(error, style = MaterialTheme.typography.bodySmall, color = c.error, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
            SwitchLine("Setujui otomatis permintaan gabung", joins) { joins = it }
            SwitchLine("Setujui otomatis usulan lagu", suggest) { suggest = it }
            SwitchLine("Samakan volume dengan host", volume) { volume = it }
            Button(
                onClick = {
                    onUsername(name.trim())
                    onAutoJoins(joins); onAutoSuggestions(suggest); onVolumeSync(volume)
                    onSave()
                },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                enabled = name.isNotBlank(),
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
            ) { Text("Simpan") }
        }
    }
}

/** The blocked-names sheet: add and remove blocked display names. */
@Composable
private fun BlockedSheet(
    c: AuPalette,
    blocked: Set<String>,
    blockName: String, onBlockName: (String) -> Unit,
    manager: ListenTogether,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface, contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Text("Nama diblokir", style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.padding(horizontal = 20.dp))
            Text("Blokir memakai nama tampilan, bukan akun. Bukan ban permanen; seseorang bisa kembali dengan nama lain.", style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(horizontal = 20.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = blockName, onValueChange = onBlockName, singleLine = true,
                    modifier = Modifier.weight(1f),
                    label = { Text("Nama yang diblokir") },
                    shape = RoundedCornerShape(20.dp),
                )
                Button(
                    onClick = { val n = blockName.trim(); if (n.isNotBlank()) { manager.block(n); onBlockName("") } },
                    enabled = blockName.isNotBlank(),
                    shape = RoundedCornerShape(26.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                ) { Text("Blokir") }
            }
            if (blocked.isEmpty()) Text("Belum ada nama diblokir.", style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(horizontal = 20.dp))
            blocked.sorted().forEach { name ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
                    TextButton(onClick = { manager.unblock(name) }) { Text("Buka blokir") }
                }
            }
        }
    }
}

/** The chat rules sheet. */
@Composable
private fun RulesSheet(c: AuPalette, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = c.surface, contentColor = c.text,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Text(stringResource(com.utako.app.R.string.live_rules_title), style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.padding(horizontal = 20.dp))
            Spacer(Modifier.height(12.dp))
            listOf(
                com.utako.app.R.string.live_rules_1, com.utako.app.R.string.live_rules_2, com.utako.app.R.string.live_rules_3,
                com.utako.app.R.string.live_rules_4, com.utako.app.R.string.live_rules_5,
            ).forEach { r ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.Top) {
                    Text("•", style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.width(18.dp))
                    Text(stringResource(r), style = MaterialTheme.typography.bodyMedium, color = c.text, modifier = Modifier.weight(1f))
                }
            }
            Text(stringResource(com.utako.app.R.string.live_rules_note), style = MaterialTheme.typography.bodySmall, color = c.muted, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            Button(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                shape = RoundedCornerShape(26.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
            ) { Text(stringResource(com.utako.app.R.string.look_ok)) }
        }
    }
}

/** A confirmation dialog with Au's danger styling. */
@Composable
private fun ConfirmDialog(
    c: AuPalette,
    title: String,
    message: String?,
    confirm: String,
    destructive: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            if (destructive) {
                Box(Modifier.size(40.dp).clip(CircleShape).background(c.errorContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Close, null, tint = c.error, modifier = Modifier.size(20.dp))
                }
            }
        },
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = c.text) },
        text = { message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = c.muted) } },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (destructive) c.error else c.accent,
                    contentColor = if (destructive) c.onAccent else c.onAccent,
                ),
                shape = RoundedCornerShape(26.dp),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(com.utako.app.R.string.look_cancel)) } },
        containerColor = c.surface,
        shape = RoundedCornerShape(28.dp),
    )
}

/** The public chat tab: "Obrolan umum". */
@Composable
private fun PublicChatTab(
    chat: ListenPublicChatState,
    options: ListenOptions,
    manager: ListenTogether,
    c: AuPalette,
    scope: kotlinx.coroutines.CoroutineScope,
    act: (() -> Unit) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var replyTo by rememberSaveable { mutableStateOf<String?>(null) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var menuFor by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(chat.readyAt) {
        now = System.currentTimeMillis()
        while (now < chat.readyAt) { delay(minOf(250L, chat.readyAt - now)); now = System.currentTimeMillis() }
    }
    val wait = chatSecondsLeft(chat.readyAt, now)
    val visible = chat.messages.filterNot { blockedName(options.blockedNames, it.userName) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(com.utako.app.R.string.live_tab_chat), style = MaterialTheme.typography.titleLarge, color = c.text, modifier = Modifier.weight(1f))
            if (chat.connected && chat.online > 0) {
                Text("${chat.online} orang online", style = MaterialTheme.typography.bodySmall, color = c.muted)
            } else if (!chat.loaded && !chat.connecting && !chat.connected && chat.error == null) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = c.muted)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (chat.error != null) {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(chat.error!!, style = MaterialTheme.typography.bodyMedium, color = c.error, textAlign = TextAlign.Center)
                    if (chat.retryRequired) TextButton(onClick = { act { manager.openPublicChat() } }) { Text("Coba sambung lagi") }
                }
            } else if (visible.isEmpty()) {
                Text(
                    if (chat.loaded) stringResource(com.utako.app.R.string.live_chat_empty) else stringResource(com.utako.app.R.string.live_chat_connecting),
                    style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            } else {
                val list = rememberLazyListState()
                LaunchedEffect(visible.lastOrNull()?.id) {
                    val last = visible.lastOrNull() ?: return@LaunchedEffect
                    if (list.firstVisibleItemIndex <= 1 || last.userId == chat.selfId) list.scrollToItem(0)
                }
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = 8.dp, bottom = 10.dp)) {
                    items(visible, key = { it.id }) { msg ->
                        ChatBubble(
                            msg, chat.selfId, c,
                            onDelete = { act { manager.deletePublicChat(msg.id) } },
                            onBlock = { act { manager.block(it) } },
                            onReply = { replyTo = msg.id; editId = null; text = "" },
                            onEdit = { editId = msg.id; replyTo = null; text = msg.text },
                            canEdit = msg.userId == chat.selfId && msg.userId.isNotEmpty(),
                            menuOpen = menuFor == msg.id,
                            onMenu = { menuFor = if (menuFor == msg.id) null else msg.id },
                        )
                    }
                }
            }
        }
        val replyMsg = visible.firstOrNull { it.id == replyTo }
        val editMsg = visible.firstOrNull { it.id == editId }
        if (replyMsg != null || editMsg != null) {
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(3.dp).height(32.dp).clip(RoundedCornerShape(2.dp)).background(c.accent))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (editMsg != null) stringResource(com.utako.app.R.string.live_chat_editing)
                        else stringResource(com.utako.app.R.string.live_chat_reply_to, replyMsg?.userName.orEmpty()),
                        style = MaterialTheme.typography.labelMedium, color = c.accent, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        chatPreview(editMsg?.text ?: replyMsg?.text.orEmpty()),
                        style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = { replyTo = null; editId = null; if (editMsg != null) text = "" }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Close, "Batal", tint = c.muted, modifier = Modifier.size(18.dp))
                }
            }
        }
        Composer(
            value = text, onValueChange = { text = it.take(300) },
            enabled = chat.connected, c = c, countdown = wait,
            placeholder = stringResource(com.utako.app.R.string.live_chat_hint),
            save = editId != null,
            onSend = {
                val editing = editId
                if (editing != null) {
                    if (text.isNotBlank() && manager.editPublicChat(editing, text)) { editId = null; text = "" }
                } else {
                    if (manager.sendPublicChat(text, replyTo)) { text = ""; replyTo = null }
                }
            },
        )
        Text(
            "Satu pesan setiap 4 detik di Obrolan umum. Blokir menyembunyikan pesan dari nama itu di perangkatmu.",
            style = MaterialTheme.typography.bodySmall, color = c.muted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
    }
}

/** The landing "Ruang" tab: create/join and active rooms. */
@Composable
private fun RoomsTab(
    rooms: List<RoomInfo>,
    loaded: Boolean,
    c: AuPalette,
    onCreate: () -> Unit,
    onJoin: () -> Unit,
    onOpen: (RoomInfo) -> Unit,
) {
    val list = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onCreate,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(26.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                ) { Text(stringResource(com.utako.app.R.string.live_create), style = MaterialTheme.typography.labelLarge) }
                OutlinedButton(
                    onClick = onJoin,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(26.dp),
                    border = BorderStroke(1.dp, c.line),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = c.text),
                ) { Text(stringResource(com.utako.app.R.string.live_join_code), style = MaterialTheme.typography.labelLarge) }
            }
        }
        item {
            Text(
                stringResource(com.utako.app.R.string.live_active),
                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
            )
        }
        when {
            !loaded -> item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
            }
            rooms.isEmpty() -> item {
                Text(
                    stringResource(com.utako.app.R.string.live_active_empty),
                    style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                )
            }
            else -> items(rooms, key = { it.code }) { room -> RoomRow(room, c) { onOpen(room) } }
        }
    }
}

/** One active room row. */
@Composable
private fun RoomRow(room: RoomInfo, c: AuPalette, onClick: () -> Unit) {
    val title = room.title.ifBlank { "Ruang ${room.code.take(4)}" }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(62.dp).clip(RoundedCornerShape(14.dp)).background(c.surfaceHigh)) {
            Cover(room.code.ifBlank { title }, null, null, 62.dp, radius = 14.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${room.members} pendengar", style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A chat bubble, grouped by sender. */
@Composable
private fun ChatBubble(
    msg: ListenChatMsg,
    meId: String,
    c: AuPalette,
    onDelete: () -> Unit,
    onBlock: (String) -> Unit,
    onReply: () -> Unit = {},
    onEdit: () -> Unit = {},
    canEdit: Boolean = false,
    menuOpen: Boolean = false,
    onMenu: () -> Unit = {},
) {
    val mine = msg.userId.isNotEmpty() && msg.userId == meId
    val shape = if (mine) RoundedCornerShape(topStart = 18.dp, topEnd = 5.dp, bottomEnd = 18.dp, bottomStart = 5.dp)
    else RoundedCornerShape(topStart = 5.dp, topEnd = 18.dp, bottomEnd = 5.dp, bottomStart = 18.dp)
    val fill = if (mine) c.accent else c.surfaceHigh
    val textColor = if (mine) c.onAccent else c.text
    Column(Modifier.fillMaxWidth().padding(top = if (mine) 2.dp else 10.dp, start = 12.dp, end = 12.dp)) {
        if (!mine) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                MemberAvatar(msg.userName.ifBlank { "Tamu" }, msg.userId, 24.dp)
                Text(msg.userName.ifBlank { "Tamu" }, style = MaterialTheme.typography.labelLarge, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
            if (!mine) Spacer(Modifier.width(36.dp))
            Box(Modifier.weight(1f, fill = false).widthIn(max = 520.dp).clip(shape).background(fill).padding(horizontal = 12.dp, vertical = 7.dp)) {
                Column {
                    msg.reply?.let { r ->
                        Column(Modifier.fillMaxWidth().padding(bottom = 5.dp).clip(RoundedCornerShape(9.dp)).background(if (mine) c.onAccent.copy(alpha = 0.12f) else c.text.copy(alpha = 0.06f)).padding(horizontal = 9.dp, vertical = 5.dp)) {
                            Text(r.userName.ifBlank { "Tamu" }, style = MaterialTheme.typography.labelSmall, color = if (mine) c.onAccent else c.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(r.text, style = MaterialTheme.typography.bodySmall, color = if (mine) c.onAccent.copy(alpha = 0.8f) else c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Text(msg.text, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 16.sp, lineHeight = 21.sp), color = textColor)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
            if (!mine) Spacer(Modifier.width(36.dp))
            Spacer(Modifier.weight(1f, fill = !mine))
            if (msg.edited != null) Text(stringResource(com.utako.app.R.string.live_chat_edited) + " · ", style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = c.muted)
            Text(chatClock(msg.ts), style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = c.muted)
            Spacer(Modifier.weight(1f, fill = !mine))
            Box {
                TextButton(onClick = onMenu, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)) {
                    Text("···", style = MaterialTheme.typography.labelSmall, color = c.muted)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = onMenu) {
                    DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_msg_reply)) }, onClick = { onMenu(); onReply() })
                    if (canEdit) DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_chat_edit)) }, onClick = { onMenu(); onEdit() })
                    if (msg.userId == meId) DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_queue_remove)) }, onClick = { onMenu(); onDelete() })
                    if (msg.userName.isNotBlank()) DropdownMenuItem(text = { Text(stringResource(com.utako.app.R.string.live_block)) }, onClick = { onMenu(); onBlock(msg.userName) })
                }
            }
        }
    }
}

/** The first 80 characters of a message for the reply preview. */
private fun chatPreview(text: String): String {
    val one = text.replace('\n', ' ').trim()
    return if (one.length <= 80) one else one.take(79).trimEnd() + "…"
}

/** Wall-clock skew between the phone and the room server, from the room timeline. */
private fun clockSkew(state: ListenState): Long = 0L

/** The composer with the slow-mode countdown on its round send button. */
@Composable
private fun Composer(
    value: String, onValueChange: (String) -> Unit,
    enabled: Boolean, c: AuPalette,
    placeholder: String, countdown: Int, onSend: () -> Unit,
    save: Boolean = false,
) {
    val canSend = enabled && value.isNotBlank() && (countdown == 0 || save)
    Row(
        Modifier.fillMaxWidth().background(c.background).padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(
            Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(20.dp))
                .background(if (c.dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.04f))
                .border(1.dp, c.text.copy(alpha = if (c.dark) 0.16f else 0.2f), RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.CenterStart,
        ) {
            OutlinedTextField(
                value = value, onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                enabled = enabled,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = c.text),
                placeholder = { Text(placeholder, style = MaterialTheme.typography.bodyLarge.copy(color = c.muted.copy(alpha = 0.7f))) },
                singleLine = false, maxLines = 4,
                shape = RoundedCornerShape(20.dp),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
            )
        }
        Spacer(Modifier.width(4.dp))
        Box(
            Modifier.size(32.dp).clip(CircleShape)
                .background(if (canSend) c.accent else c.text.copy(alpha = if (c.dark) 0.14f else 0.10f))
                .clickable(enabled = canSend, onClick = onSend, role = Role.Button),
            contentAlignment = Alignment.Center,
        ) {
            if (countdown > 0 && !save) Text(countdown.toString(), style = MaterialTheme.typography.labelLarge, color = c.muted)
            else Icon(if (save) Icons.Check else Icons.Send, "Kirim", tint = if (canSend) c.onAccent else c.faint, modifier = Modifier.size(18.dp))
        }
    }
}

/** The round action button with its label underneath. */
@Composable
private fun RoomAction(
    icon: ImageVector,
    label: String,
    modifier: Modifier,
    c: AuPalette,
    badge: Int = 0,
    onClick: () -> Unit,
) {
    Column(modifier.clickable(onClick = onClick, role = Role.Button).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box {
            Box(
                Modifier.size(52.dp).clip(CircleShape).background(c.surfaceHigh).border(1.dp, c.line, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = c.text, modifier = Modifier.size(24.dp)) }
            if (badge > 0) {
                Box(
                    Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-2).dp)
                        .heightIn(min = 20.dp).widthIn(min = 20.dp).clip(RoundedCornerShape(10.dp))
                        .background(c.accent).padding(horizontal = 5.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(if (badge > 99) "99+" else badge.toString(), style = MaterialTheme.typography.labelSmall, color = c.onAccent)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 12.sp, textAlign = TextAlign.Center),
            color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
    }
}

/** A member's avatar: initials in a stable colour, matching Auvalys' MemberDisc. */
@Composable
private fun MemberAvatar(name: String, id: String, size: Dp) {
    val initials = name.trim().take(2).uppercase(Locale.ROOT).ifBlank { "?" }
    Box(Modifier.size(size).clip(CircleShape).background(accentFor(name.ifBlank { id })), contentAlignment = Alignment.Center) {
        Text(initials, style = MaterialTheme.typography.labelSmall.copy(fontSize = (size.value * 0.36f).sp), color = Color.White, maxLines = 1)
    }
}

/** The QR frame: UtaKo has no zxing dependency, so the invite link is shown inside a white rounded card. */
@Composable
private fun QrFrame(data: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(Color.White), contentAlignment = Alignment.Center) {
        Text(
            data, style = MaterialTheme.typography.labelSmall, color = Color.Black,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.padding(14.dp),
        )
    }
}

/** A switch row inside a sheet. */
@Composable
private fun SwitchLine(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
        Switch(checked, onChange)
    }
}

private fun chatSecondsLeft(readyAt: Long, now: Long): Int = if (readyAt <= now) 0 else ((readyAt - now + 999) / 1000).toInt()

private fun chatClock(ts: Long): String =
    if (ts <= 0) "" else java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date(ts))

private fun clockText(sec: Int): String = if (sec <= 0) "0:00" else "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"

private fun blockedName(names: Set<String>, name: String) = names.any { it.equals(name.trim(), true) }

private fun accentFor(name: String): Color {
    val h = (name.hashCode() and 0x7fffffff) % 360
    return hsvColor(h.toFloat(), 0.45f, 0.62f)
}

private fun hsvColor(h: Float, s: Float, v: Float): Color {
    val c = v * s
    val hp = (h / 60f) % 6f
    val x = c * (1f - abs(hp % 2f - 1f))
    val (r, g, b) = when (hp.toInt()) {
        0 -> Triple(c, x, 0f)
        1 -> Triple(x, c, 0f)
        2 -> Triple(0f, c, x)
        3 -> Triple(0f, x, c)
        4 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    val m = v - c
    return Color((r + m).coerceIn(0f, 1f), (g + m).coerceIn(0f, 1f), (b + m).coerceIn(0f, 1f))
}

/** A room listing from Supabase's `utako_rooms_list`. */
data class RoomInfo(val code: String, val title: String, val members: Int)

/** Parses the server rooms list into [RoomInfo]. */
fun parseRooms(text: String): List<RoomInfo> {
    val out = ArrayList<RoomInfo>()
    try {
        val arr = org.json.JSONArray(text)
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val code = o.optString("code").uppercase(Locale.ROOT)
            val title = o.optString("title").ifBlank { o.optString("name") }.ifBlank { "Ruang ${code.take(4)}" }
            val members = o.optInt("members", 0).coerceAtLeast(1)
            out += RoomInfo(code, title, members)
        }
    } catch (_: Exception) { }
    return out
}

/** The Auvalys neutral palette tokens (dark and light), used by the live screens. */
data class AuPalette(
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val line: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val accent: Color,
    val onAccent: Color,
    val error: Color,
    val errorContainer: Color,
    val onErrorContainer: Color,
    val dark: Boolean,
)

/** The live palette, following the app's dark/light setting. */
@Composable
internal fun auPalette(): AuPalette {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    return if (dark) {
        AuPalette(
            background = Color(0xFF0B0C0F), surface = Color(0xFF15171C), surfaceHigh = Color(0xFF1E2128),
            line = Color(0x1AFFFFFF), text = Color(0xFFF2F4F7), muted = Color(0xFFB4BAC6), faint = Color(0xFF8B92A0),
            accent = Color(0xFFF2F4F7), onAccent = Color(0xFF0B0C0F), error = Color(0xFFFF8A80),
            errorContainer = Color(0xFF281B1D), onErrorContainer = Color(0xFFF2F3F5), dark = true,
        )
    } else {
        val ink = Color(0xFF0E1116)
        AuPalette(
            background = Color(0xFFF5F6F8), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFECEEF2),
            line = ink.copy(alpha = 0.08f), text = ink, muted = Color(0xFF4A5160), faint = Color(0xFF656C7A),
            accent = ink, onAccent = Color(0xFFF5F6F8), error = Color(0xFFC62828),
            errorContainer = Color(0xFFEFDDDF), onErrorContainer = Color(0xFF5D1710), dark = false,
        )
    }
}
