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
import com.utako.app.ui.theme.LocalLiquidGlass
import com.utako.app.ui.theme.liquidSurface
import kotlinx.coroutines.launch

/** Navigation never disconnects a room; only Leave asks the manager to leave. */
@Composable
fun ListenTogetherScreen(manager: ListenTogether, player: MusicPlayer, onBack: () -> Unit, bottomInset: Dp, search: suspend (String) -> List<com.utako.app.data.source.Song> = { emptyList() }) {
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
    var songQuery by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<com.utako.app.data.source.Song>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var searchJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val scope = rememberCoroutineScope()
    DisposableEffect(Unit) { onDispose { searchJob?.cancel() } }
    val clipboard = LocalClipboardManager.current
    val scheme = MaterialTheme.colorScheme
    val active = state.connected || state.connecting || state.waitingForApproval || state.roomCode.isNotEmpty()
    val busy = state.connecting
    val ready = state.connected && !state.waitingForApproval && !busy
    val current = playback.current?.takeUnless { it.isLocal || it.isRadio || it.streamUrl != null }
    fun act(action: () -> Unit) {
        localError = null
        runCatching(action).onFailure { localError = it.message ?: "Couldn't complete this action. Try again." }
    }
    fun save(): Boolean {
        val next = ListenOptions(server.trim(), username.trim(), autoJoins, autoSuggestions, volume, options.blockedNames)
        manager.configure(next)
        return manager.options.value == next && manager.state.value.error == null
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = bottomInset + 24.dp)) {
        ScreenHeader("Listen Together", onBack = onBack)
        Text("One room. The same music.", Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            LTCard {
                Text(if (active) when {
                    busy -> "Connecting…"
                    state.waitingForApproval -> "Waiting for the host"
                    state.connected -> if (state.isHost) "You're hosting" else "You're in the room"
                    else -> "Room disconnected"
                } else "Bring your people, pick a song", style = MaterialTheme.typography.titleLarge)
                Text("Only online YouTube songs can be shared. The server sees your display name and track IDs. Use a server you trust.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                if (active) {
                    if (busy || state.waitingForApproval) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (state.playbackLocked && !state.isHost) Text("Playback is controlled by the host. Your player follows this room.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    if (state.retryRequired) {
                        Text(if (state.isHost) "Connection lost. Leave this room, then create a new one to host again." else "Room connection needs a retry.", style = MaterialTheme.typography.bodyMedium, color = scheme.error)
                        if (!state.isHost) OutlinedButton(onClick = { act { manager.join(state.roomCode) } }, enabled = !busy && state.roomCode.isNotEmpty()) { Text("Retry connection") }
                    }
                    if (state.waitingForApproval) Text("Your request was sent. Keep this room open while the host decides.", style = MaterialTheme.typography.bodyMedium)
                    if (state.roomCode.isNotEmpty()) {
                        Text("Room code", style = MaterialTheme.typography.labelLarge)
                        LTCodeBoxes(state.roomCode)
                        OutlinedButton(onClick = { act { clipboard.setText(AnnotatedString(state.roomCode)) } }) { Text("Copy room code") }
                    }
                    Text("Back keeps your room running. Use Leave to disconnect.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    OutlinedButton(onClick = { act(manager::leave) }, colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error)) { Text("Leave room") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !joining, onClick = { joining = false }, label = { Text("Create a room") }, modifier = Modifier.weight(1f))
                        FilterChip(selected = joining, onClick = { joining = true }, label = { Text("Join a room") }, modifier = Modifier.weight(1f))
                    }
                }
            }
            (localError ?: state.error)?.let { error ->
                Text(error, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }.background(scheme.errorContainer, RoundedCornerShape(12.dp)).padding(16.dp), color = scheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
            }
            LTCard {
                Text(if (active) "Room settings" else "Your connection", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), enabled = !active, singleLine = true, label = { Text("Display name") })
                OutlinedTextField(server, { server = it }, Modifier.fillMaxWidth(), enabled = !active, singleLine = true, label = { Text("WebSocket server") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), supportingText = { Text("Default: $DEFAULT_LISTEN_SERVER") })
                if ((!joining && !active) || state.isHost) {
                    LTToggle("Auto-approve join requests", autoJoins, !busy) { autoJoins = it }
                    LTToggle("Auto-approve song suggestions", autoSuggestions, !busy) { autoSuggestions = it }
                }
                LTToggle("Sync my volume with the host", volume, !busy) { volume = it }
                if (!active && joining) {
                    Text("Room code · 8 letters or numbers", style = MaterialTheme.typography.labelLarge)
                    LTCodeInput(code, { code = it }, !busy)
                }
                if (!active) Button(onClick = { act { if (save()) { if (joining) manager.join(code) else manager.create() } } }, enabled = !busy && username.isNotBlank() && server.isNotBlank() && (!joining || code.length == 8), modifier = Modifier.fillMaxWidth()) { Text(if (joining) "Request to join" else "Create room") }
                else OutlinedButton(onClick = { act { save() } }, enabled = ready) { Text("Save room settings") }
            }
            if (active) {
                LTCard {
                    Text("People", style = MaterialTheme.typography.titleMedium)
                    if (state.users.isEmpty()) Text("No members to show yet.", color = scheme.onSurfaceVariant)
                    state.users.forEach { user ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(user.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(if (user.connected) "Connected" else "Disconnected", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            if (state.isHost && user.name != options.username) TextButton(onClick = { act { manager.block(user.name) } }, enabled = ready) { Text("Block ${user.name}") }
                        }
                    }
                }
                if (state.isHost && state.joins.isNotEmpty()) LTCard {
                    Text("Join requests", style = MaterialTheme.typography.titleMedium)
                    state.joins.forEach { user ->
                        Text(user.name, fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { act { manager.approveJoin(user.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Approve ${user.name}" }) { Text("Approve") }
                            OutlinedButton(onClick = { act { manager.rejectJoin(user.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Reject ${user.name}" }) { Text("Reject") }
                        }
                    }
                }
                LTCard {
                    Text("Suggest a song", style = MaterialTheme.typography.titleMedium)
                    Text(current?.let { "${it.title} · ${it.artist}" } ?: "Play an online YouTube song in the player, then suggest it here.", color = scheme.onSurfaceVariant)
                    Button(onClick = { current?.let { song -> act { manager.suggest(song) } } }, enabled = ready && !state.isHost && current != null) { Text("Suggest current song") }
                    if (!state.isHost) {
                        OutlinedTextField(songQuery, { songQuery = it.take(200) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Search for a song") })
                        OutlinedButton(onClick = {
                            searchJob?.cancel()
                            searchJob = scope.launch {
                                searching = true; localError = null; results = emptyList()
                                try {
                                    results = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { search(songQuery.trim()) }
                                        .filter { it.id.matches(Regex("[A-Za-z0-9_-]{11}")) && it.streamUrl == null }.take(10)
                                    if (results.isEmpty()) localError = "No songs found."
                                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                                catch (_: Exception) { localError = "Song search failed. Try again." }
                                finally { searching = false }
                            }
                        }, enabled = ready && !searching && songQuery.isNotBlank()) { Text(if (searching) "Searching…" else "Search") }
                        results.forEach { song ->
                            TextButton(onClick = { act { manager.suggest(song) } }, enabled = ready) { Text("Suggest ${song.title} · ${song.artist}") }
                        }
                    }
                    Text("Suggestions go to the host for approval unless auto-approve is on.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    state.suggestions.forEach { suggestion ->
                        HorizontalDivider()
                        Text(suggestion.song.title, fontWeight = FontWeight.SemiBold)
                        Text("${suggestion.song.artist} · suggested by ${suggestion.userName}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        if (state.isHost) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { act { manager.approveSuggestion(suggestion.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Approve ${suggestion.song.title}" }) { Text("Approve") }
                            OutlinedButton(onClick = { act { manager.rejectSuggestion(suggestion.id) } }, enabled = ready, modifier = Modifier.semantics { contentDescription = "Reject ${suggestion.song.title}" }) { Text("Reject") }
                        }
                    }
                }
            }
            if (!active || state.isHost) LTCard {
                Text("Blocked names", style = MaterialTheme.typography.titleMedium)
                Text("Blocking uses display names, not accounts. It isn't a permanent ban; someone can return with a different name.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                OutlinedTextField(blockName, { blockName = it }, Modifier.fillMaxWidth(), enabled = !busy, singleLine = true, label = { Text("Name to block") })
                OutlinedButton(onClick = { act { manager.block(blockName.trim()); blockName = "" } }, enabled = !busy && blockName.isNotBlank()) { Text("Block name") }
                if (options.blockedNames.isEmpty()) Text("No blocked names.", color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                options.blockedNames.sorted().forEach { name ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f))
                        TextButton(onClick = { act { manager.unblock(name) } }, enabled = !busy, modifier = Modifier.semantics { contentDescription = "Unblock $name" }) { Text("Unblock") }
                    }
                }
            }
        }
    }
}

@Composable
private fun LTCard(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Surface(shape = shape, color = if (LocalLiquidGlass.current) Color.Transparent else MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth().liquidSurface(shape)) {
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
