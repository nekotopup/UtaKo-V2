package com.utako.app.listentogether

import com.utako.app.data.Prefs
import com.utako.app.data.source.Song
import com.utako.app.player.MusicPlayer
import com.utako.app.player.PlayerUiState
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.net.URI
import java.util.Locale

const val DEFAULT_LISTEN_SERVER = "wss://ws.utako.biz.id/v1/live"
private const val SERVER_KEY = "listen_server"
private const val MAX_ITEMS = 100
private const val MAX_CHAT = 200
private const val MAX_CHAT_LEN = 300
private const val ROOM_CHAT_GAP_MS = 1_000L
private const val PUBLIC_CHAT_GAP_MS = 4_000L
private const val MAX_FRAME = 256 * 1024
private const val DAY_MS = 86_400_000L
private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")
private val ROOM_CODE = Regex("^[A-Z0-9]{8}$")

data class ListenOptions(
    val serverUrl: String = DEFAULT_LISTEN_SERVER,
    val username: String = "",
    val autoApproveJoins: Boolean = false,
    val autoApproveSuggestions: Boolean = false,
    val syncHostVolume: Boolean = false,
    val blockedNames: Set<String> = emptySet(),
    val authToken: String = "",
)
data class ListenUser(val id: String, val name: String, val connected: Boolean = true)
data class ListenSuggestion(val id: String, val userName: String, val song: Song)
/** The message a chat line replies to: its id, author and first 80 characters. */
data class ListenReply(val id: String, val userName: String, val text: String)
/** One chat line of a room or of "Obrolan umum". [ts] is the server's timestamp in ms; [edited] is when it was last edited. */
data class ListenChatMsg(val id: String, val userId: String, val userName: String, val text: String, val ts: Long, val reply: ListenReply? = null, val edited: Long? = null)
/** "Obrolan umum": the public channel of the Listen Together server, usable without a room. */
data class ListenPublicChatState(
    val connected: Boolean = false, val connecting: Boolean = false, val loaded: Boolean = false,
    val messages: List<ListenChatMsg> = emptyList(), val online: Int = 0, val selfId: String = "",
    val readyAt: Long = 0L, val error: String? = null, val retryRequired: Boolean = false,
)
data class ListenState(
    val connected: Boolean = false, val connecting: Boolean = false, val roomCode: String = "",
    val isHost: Boolean = false, val waitingForApproval: Boolean = false,
    val users: List<ListenUser> = emptyList(), val joins: List<ListenUser> = emptyList(),
    val suggestions: List<ListenSuggestion> = emptyList(), val error: String? = null,
    val playbackLocked: Boolean = false, val retryRequired: Boolean = false,
    val selfId: String = "", val queue: List<Song> = emptyList(),
    val chat: List<ListenChatMsg> = emptyList(), val chatReadyAt: Long = 0L,
    val roomTitle: String = "", val listed: Boolean = false, val controlAll: Boolean = false, val allowSuggest: Boolean = true,
    val chatEditMin: Int? = 60,
)

/** Call actions on the player's dispatcher (Main). Only explicit Create/Join opens a socket. */
class ListenTogether(
    client: OkHttpClient, private val prefs: Prefs, private val player: MusicPlayer, scope: CoroutineScope,
    private val getVolume: () -> Float = { 1f }, private val setVolume: (Float) -> Unit = {},
    private val socketFactory: WebSocket.Factory = client,
) : AutoCloseable {
    private val job = SupervisorJob(scope.coroutineContext[Job])
    private val ownScope = CoroutineScope(scope.coroutineContext + job)
    private val _options = MutableStateFlow(readOptions())
    val options: StateFlow<ListenOptions> = _options.asStateFlow()
    private val token: String get() = options.value.authToken
    private val _state = MutableStateFlow(ListenState())
    val state: StateFlow<ListenState> = _state.asStateFlow()
    private val _publicChat = MutableStateFlow(ListenPublicChatState())
    val publicChat: StateFlow<ListenPublicChatState> = _publicChat.asStateFlow()
    private var chatSocket: WebSocket? = null
    private var chatGeneration = 0L
    private var chatIncoming: Channel<ByteArray>? = null
    private var chatReaderJob: Job? = null
    private var chatPingJob: Job? = null
    private var chatTimeoutJob: Job? = null
    private var chatNegotiated = false
    private var chatPingTime = 0L
    private var chatPingSequence = 0L
    private var chatLastPongAt = 0L
    private var socket: WebSocket? = null
    private var closed = false
    private var generation = 0L
    private var messages: Channel<ByteArray>? = null
    private var readerJob: Job? = null
    private var monitorJob: Job? = null
    private var preparation: Job? = null
    private var timeoutJob: Job? = null
    private var bufferTimeout: Job? = null
    private var pingJob: Job? = null
    private var preparationId = 0L
    private var userId = ""
    private var roomHostId = ""
    private var requestedCode = ""
    private var creating = false
    private var requestedTitle = ""
    private var negotiated = false
    private var roomTrack: Song? = null
    private var roomQueue = emptyList<Song>()
    private var roomPosition = 0L
    private var roomPlaying = false
    private var roomTime = 0L
    private var roomVolume = 1f
    private var roomRevision = 0L
    private var trackRevision = 0L
    private var waitingBuffer = false
    private var readySent = false
    private var sequence = 0L
    private var pingSequence = 0L
    private var lastPingTime = 0L
    private var lastPingSequence = 0L
    private var lastPongAt = 0L
    private var clockOffset = 0L
    private var lastPublishedTrack: Pair<String, Int>? = null
    private var lastPublishedQueue = emptyList<String>()
    private var lastPublishedPlaying: Boolean? = null
    private var lastPublishedVolume: Float? = null
    private var lastPublishAt = 0L
    private val pendingJoins = linkedMapOf<String, ListenUser>()
    private val pendingSuggestions = linkedMapOf<String, ListenSuggestion>()

    fun configure(options: ListenOptions) {
        if (closed) return
        val next = options.copy(serverUrl = options.serverUrl.trim(), username = options.username.trim())
        val invalid = validateServer(next.serverUrl) ?: when {
            next.username.length > 40 || next.username.any(Char::isISOControl) -> "Display name must be at most 40 characters, without control characters."
            next.blockedNames.size > MAX_ITEMS || next.blockedNames.any { it.isBlank() || it.length > 40 || it.any(Char::isISOControl) } -> "Use up to 100 blocked names, at most 40 characters each."
            else -> null
        }
        if (invalid != null) { reportError(invalid); return }
        val old = _options.value
        if (next.serverUrl != old.serverUrl || next.username != old.username) leave()
        _options.value = next.copy(blockedNames = next.blockedNames.toSet())
        prefs.edit().putString(SERVER_KEY, next.serverUrl).putString("listen_username", next.username)
            .putBoolean("listen_auto_join", next.autoApproveJoins).putBoolean("listen_auto_suggest", next.autoApproveSuggestions)
            .putBoolean("listen_sync_volume", next.syncHostVolume).putStringSet("listen_blocked", next.blockedNames)
            .putString("listen_token", next.authToken).apply()
        reportError(null)
        if (isHost()) {
            enforceBlocks()
            if (next.autoApproveJoins) pendingJoins.keys.toList().forEach(::approveJoin)
            if (next.autoApproveSuggestions) pendingSuggestions.keys.toList().forEach(::approveSuggestion)
        } else if (state.value.connected && next.syncHostVolume && !old.syncHostVolume) applyVolume(roomVolume)
    }

    fun create(title: String? = null) { requestedTitle = cleanText(title.orEmpty(), 40); connect(true, "") }
    fun join(code: String) = connect(false, code.trim().uppercase(Locale.ROOT))

    private fun connect(create: Boolean, code: String) {
        if (closed) return
        val opts = options.value
        val invalid = validateServer(opts.serverUrl) ?: when {
            opts.username.isBlank() || opts.username.length > 40 || opts.username.any(Char::isISOControl) -> "Enter a display name (1–40 characters)."
            !create && !ROOM_CODE.matches(code) -> "Room code must be eight letters or numbers."
            else -> null
        }
        if (invalid != null) { reportError(invalid); return }
        if (state.value.connected || state.value.connecting) { reportError("Leave the current room before creating or joining another."); return }
        leaveInternal()
        val gen = generation
        creating = create; requestedCode = code
        roomTrack = null; roomQueue = emptyList(); roomRevision = 0; trackRevision = 0
        waitingBuffer = false; readySent = false; resetPublication()
        negotiated = false
        _state.value = ListenState(connecting = true)
        val incoming = Channel<ByteArray>(64)
        messages = incoming
        // One reader preserves arrival order through background decoding and player updates.
        readerJob = ownScope.launch {
            for (bytes in incoming) {
                try {
                    val decoded = withContext(Dispatchers.Default) { Wire.envelope(bytes) }
                    if (valid(gen)) receive(decoded.first, Wire.parse(decoded.second))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { if (valid(gen)) fail("Invalid message from Listen Together server.") }
            }
        }
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                ownScope.launch {
                    if (!valid(gen)) { webSocket.cancel(); return@launch }
                    send("client_capabilities", Wire.Writer().bool(1, true).string(3, "Utako").result())
                }
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (bytes.size > MAX_FRAME || !incoming.trySend(bytes.toByteArray()).isSuccess) {
                    webSocket.cancel()
                    ownScope.launch { if (valid(gen)) fail("Room connection exceeded its message limit.") }
                }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                ownScope.launch { if (valid(gen)) fail("This server did not use the supported Protobuf protocol.") }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ownScope.launch { if (valid(gen)) fail("Connection lost. Retry manually, or leave the room.") }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
                ownScope.launch { if (valid(gen)) fail("Room connection closed. Retry manually.") }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                ownScope.launch { if (valid(gen)) fail("Room connection closed. Retry manually.") }
            }
        }
        try {
            val req = Request.Builder().url(opts.serverUrl).build()
            val authed = if (token.isNotBlank()) req.newBuilder().header("Authorization", "Bearer $token").build() else req
            socket = socketFactory.newWebSocket(authed, listener)
            timeoutJob = ownScope.launch {
                delay(15_000)
                if (valid(gen) && state.value.connecting) fail("Room connection timed out.")
            }
        } catch (_: Exception) { fail("Could not open a secure room connection.") }
    }

    private fun receive(type: String, f: List<Wire.Field>) {
        when (type) {
            "server_capabilities" -> {
                if (negotiated) return
                if (!Wire.bool(f, 1)) { fail("This server does not support Protobuf."); return }
                if (creating && f.any { it.number == 5 } && !Wire.bool(f, 5)) {
                    fail("This server does not permit this client to host rooms."); return
                }
                negotiated = true
                if (creating) send("create_room", Wire.Writer().string(1, options.value.username).string(2, requestedTitle).result())
                else {
                    send("join_room", Wire.Writer().string(1, requestedCode).string(2, options.value.username).result())
                    timeoutJob?.cancel()
                    _state.value = state.value.copy(connecting = false, connected = false, waitingForApproval = true, roomCode = requestedCode)
                }
            }
            "room_created" -> {
                require(negotiated && creating && !state.value.connected)
                val code = Wire.str(f, 1); val id = identifier(Wire.str(f, 2))
                require(ROOM_CODE.matches(code) && id.isNotBlank() && Wire.str(f, 3).length in 1..1024)
                userId = id; roomHostId = id
                authenticated(code, true)
                _state.value = state.value.copy(
                    users = listOf(ListenUser(id, options.value.username)),
                    roomTitle = cleanText(Wire.str(f, 4), 40).ifBlank { requestedTitle.ifBlank { options.value.username } },
                )
            }
            "join_approved" -> {
                require(negotiated && !creating && !state.value.connected)
                val code = Wire.str(f, 1); val id = identifier(Wire.str(f, 2)); val room = requireNotNull(Wire.nested(f, 4)) { "Missing room" }
                require(code == requestedCode && ROOM_CODE.matches(code) && id.isNotBlank() && Wire.str(f, 3).length in 1..1024)
                require(Wire.str(room, 1) == code)
                roomHostId = identifier(Wire.str(room, 2)); require(roomHostId.isNotEmpty())
                userId = id
                authenticated(code, false)
                _state.value = state.value.copy(
                    users = Wire.repeated(room, 3).map { u ->
                        ListenUser(identifier(Wire.str(u, 1)), cleanText(Wire.str(u, 2), 40), !u.any { it.number == 4 } || Wire.bool(u, 4))
                    },
                    roomTitle = cleanText(Wire.str(room, 11), 40),
                    listed = Wire.bool(room, 12),
                    controlAll = Wire.bool(room, 13),
                    allowSuggest = !room.any { it.number == 14 } || Wire.bool(room, 14),
                )
                snapshot(Wire.bytes(room, 4), Wire.bool(room, 5), position(Wire.num(room, 6)), Wire.num(room, 7),
                    Wire.repeated(room, 9), Wire.float(room, 8), Wire.num(room, 10))
            }
            "join_rejected", "kicked" -> {
                val reason = cleanText(Wire.str(f, 1), 160)
                leaveInternal(); reportError(reason.ifBlank { "The host declined this room request." })
            }
            "error" -> {
                val message = cleanText(Wire.str(f, 2), 160).ifBlank { "The server could not complete this request." }
                if (!state.value.connected) { leaveInternal(); reportError(message) } else reportError(message)
            }
            else -> {
                if (!state.value.connected) return
                when (type) {
                    "pong" -> pong(f)
                    "join_request" -> joinRequest(f)
                    "user_joined", "user_reconnected" -> {
                        val user = ListenUser(identifier(Wire.str(f, 1)), cleanText(Wire.str(f, 2), 40))
                        pendingJoins.remove(user.id)
                        _state.value = state.value.copy(users = (state.value.users.filterNot { it.id == user.id } + user).take(MAX_ITEMS), joins = pendingJoins.values.toList())
                        if (isHost() && blocked(user.name)) send("kick_user", Wire.Writer().string(1, user.id).string(2, "blocked_by_host").result())
                    }
                    "user_left", "user_disconnected" -> {
                        val id = identifier(Wire.str(f, 1)); pendingJoins.remove(id)
                        _state.value = state.value.copy(users = state.value.users.filterNot { it.id == id }, joins = pendingJoins.values.toList())
                    }
                    "host_changed" -> {
                        roomHostId = identifier(Wire.str(f, 1))
                        val host = roomHostId == userId
                        preparation?.cancel(); bufferTimeout?.cancel(); preparationId++; waitingBuffer = false; readySent = false
                        player.setRoomGuest(!host)
                        pendingJoins.clear(); pendingSuggestions.clear()
                        _state.value = state.value.copy(isHost = host, playbackLocked = !host, joins = emptyList(), suggestions = emptyList())
                        if (host) {
                            // The new host carries the room's upcoming songs into its own player so the queue survives.
                            val s = player.state.value
                            if (s.current?.id == roomTrack?.id) {
                                var added = 0
                                roomQueue.forEach { song -> if (song.id != s.current?.id) { player.insert(s.currentIndex + 1 + added, song); added++ } }
                            }
                            setStateQueue(upcoming(player.state.value))
                        } else setStateQueue(roomQueue)
                        resetPublication()
                        if (!host) { player.pause(); send("request_sync") }
                    }
                    "sync_playback" -> playbackAction(f)
                    "sync_state" -> if (!isHost()) snapshot(Wire.bytes(f, 1), Wire.bool(f, 2), position(Wire.num(f, 3)), Wire.num(f, 4), Wire.repeated(f, 5), Wire.float(f, 6, roomVolume), Wire.num(f, 7))
                    "buffer_complete" -> if (!isHost() && Wire.str(f, 1) == roomTrack?.id && waitingBuffer && readySent) {
                        bufferTimeout?.cancel(); bufferTimeout = null
                        waitingBuffer = false
                        applyTimeline(forceSeek = true)
                    }
                    "suggestion_received" -> receiveSuggestion(f)
                    "suggestion_approved", "suggestion_rejected" -> {
                        pendingSuggestions.remove(Wire.str(f, 1)); publishPending()
                    }
                    "server_restarting" -> fail("Server restarting. Retry manually when it is available.")
                    "chat_history" -> {
                        val msgs = Wire.repeated(f, 2).mapNotNull(::parseChatMsgOrNull)
                        _state.value = state.value.copy(chat = mergeChatMsgs(msgs))
                    }
                    "chat_message" -> parseChatMsgOrNull(f)?.let { msg ->
                        _state.value = state.value.copy(chat = appendChatMsg(state.value.chat, msg))
                    }
                    "chat_deleted" -> {
                        val id = Wire.str(f, 1)
                        _state.value = state.value.copy(chat = state.value.chat.filterNot { it.id == id })
                    }
                    "chat_edited" -> applyChatEdited(Wire.str(f, 1), cleanChatText(Wire.str(f, 2)) ?: return, Wire.num(f, 3), local = false)
                    "room_updated" -> {
                        val title = cleanText(Wire.str(f, 1), 40)
                        _state.value = state.value.copy(
                            roomTitle = title.ifBlank { state.value.roomTitle },
                            listed = Wire.bool(f, 2), controlAll = Wire.bool(f, 3),
                            allowSuggest = !f.any { it.number == 4 } || Wire.bool(f, 4),
                        )
                    }
                    "room_code_changed" -> {
                        val code = Wire.str(f, 1)
                        if (ROOM_CODE.matches(code)) _state.value = state.value.copy(roomCode = code)
                    }
                    "room_ended" -> {
                        val reason = cleanText(Wire.str(f, 1), 40)
                        leaveInternal(); reportError(if (reason == "host") "Ruang berakhir" else reason)
                    }
                }
            }
        }
    }

    private fun authenticated(code: String, host: Boolean) {
        timeoutJob?.cancel()
        player.setRoomGuest(!host)
        _state.value = ListenState(connected = true, roomCode = code, isHost = host, playbackLocked = !host, selfId = userId)
        lastPongAt = System.currentTimeMillis()
        val gen = generation
        monitorJob = ownScope.launch {
            while (valid(gen) && state.value.connected) {
                try {
                    if (isHost()) publishHost() else if (waitingBuffer) {
                        if (player.state.value.wantsPlay) player.pause()
                    } else {
                        if (roomTrack == null) player.pause()
                        else if (player.state.value.current?.id != roomTrack?.id) prepareGuest()
                        else applyTimeline(forceSeek = false)
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { if (valid(gen)) fail("Room playback could not be synchronized."); return@launch }
                delay(500)
            }
        }
        pingJob = ownScope.launch {
            while (valid(gen) && state.value.connected) {
                if (System.currentTimeMillis() - lastPongAt > 35_000) { fail("Room heartbeat timed out. Retry manually."); return@launch }
                lastPingTime = System.currentTimeMillis(); lastPingSequence = ++pingSequence
                send("ping", Wire.Writer().varintField(1, lastPingTime).varintField(2, lastPingSequence).result())
                delay(10_000)
            }
        }
    }

    private fun pong(f: List<Wire.Field>) {
        val now = System.currentTimeMillis()
        if (Wire.num(f, 1) != lastPingTime || Wire.num(f, 4) != lastPingSequence) return
        val roundTrip = now - lastPingTime
        val received = Wire.num(f, 2); val sent = Wire.num(f, 3)
        if (roundTrip !in 0..10_000 || sent < received || received <= 0 || sent - received > roundTrip) return
        clockOffset = (received - lastPingTime + sent - now) / 2
        lastPongAt = now
    }

    private fun publishHost() {
        val s = player.state.value
        val track = s.current?.takeIf(::validSong)
        val now = System.currentTimeMillis()
        if (track == null) {
            if (lastPublishedTrack != null) {
                action("pause", lastPublishedTrack!!.first, 0)
                action("queue_clear", lastPublishedTrack!!.first, 0)
                resetPublication()
            }
            setStateQueue(emptyList())
            return
        }
        val key = track.id to s.currentIndex
        val queue = upcoming(s)
        setStateQueue(queue)
        val ids = queue.map { it.id }
        val changed = key != lastPublishedTrack
        if (changed) {
            val w = actionWriter("change_track", track.id, fullPosition())
                .message(4) { encodeTrack(this, track) }.bool(12, true)
            queue.forEach { song -> w.message(6) { encodeTrack(this, song) } }
            if (!send("playback_action", w.result())) return
            lastPublishedTrack = key; lastPublishedQueue = ids; lastPublishedPlaying = null
        } else if (ids != lastPublishedQueue) {
            val w = actionWriter("sync_queue", track.id, fullPosition())
            queue.forEach { song -> w.message(6) { encodeTrack(this, song) } }
            if (send("playback_action", w.result())) lastPublishedQueue = ids
        }
        val playing = s.wantsPlay && !s.ended && !s.failed
        if (playing != lastPublishedPlaying) {
            if (!action(if (playing) "play" else "pause", track.id, fullPosition())) return
            lastPublishedPlaying = playing; lastPublishAt = now
        } else if (now - lastPublishAt >= 2_000) {
            if (!action("seek", track.id, fullPosition())) return
            lastPublishAt = now
        }
        val volume = getVolume().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
        if (volume != lastPublishedVolume) {
            if (send("playback_action", actionWriter("set_volume", track.id, fullPosition()).float(8, volume).result())) lastPublishedVolume = volume
        }
    }

    private fun actionWriter(action: String, trackId: String, at: Long) = Wire.Writer().string(1, action).string(2, trackId)
        .varintField(3, at).varintField(11, System.currentTimeMillis() + clockOffset).varintField(14, ++sequence)
    private fun action(action: String, trackId: String, at: Long) = send("playback_action", actionWriter(action, trackId, at).result())

    private fun playbackAction(f: List<Wire.Field>) {
        val action = Wire.str(f, 1)
        val revision = Wire.num(f, 10)
        if (revision > 0 && revision < roomRevision) return
        roomRevision = maxOf(roomRevision, revision)
        if (isHost()) {
            // Approved guest suggestions are inserted by the server, not by local speculative approval.
            if (action == "queue_add") {
                val song = Wire.bytes(f, 4)?.let(::parseTrack) ?: return
                val s = player.state.value
                if (validSong(song)) player.insert(if (Wire.bool(f, 5)) (s.currentIndex + 1).coerceAtMost(s.queue.size) else s.queue.size, song)
                val up = upcoming(player.state.value)
                lastPublishedQueue = up.map { it.id }
                setStateQueue(up)
            }
            return // Echoes must never rewind the host's own player.
        }
        if (action in setOf("sync_queue", "queue_add", "queue_remove", "queue_clear")) {
            roomQueue = if (action == "queue_clear") emptyList() else Wire.repeated(f, 6).map(::trackFromFields)
            setStateQueue(roomQueue)
            return
        }
        if (action == "set_volume") { roomVolume = finiteVolume(Wire.float(f, 8)); applyVolume(roomVolume); return }
        val id = Wire.str(f, 2)
        if (action == "change_track") {
            val track = requireNotNull(Wire.bytes(f, 4)?.let(::parseTrack)) { "Missing track" }
            require(id.isEmpty() || id == track.id)
            roomTrack = track; roomQueue = Wire.repeated(f, 6).map(::trackFromFields)
            roomPosition = position(Wire.num(f, 3)); roomTime = serverTime(Wire.num(f, 9)); roomPlaying = false
            trackRevision = revision
            setStateQueue(roomQueue)
            prepareGuest()
        } else if (id.isEmpty() || id == roomTrack?.id) {
            when (action) {
                "play", "pause", "seek" -> {
                    roomPosition = position(Wire.num(f, 3)); roomTime = serverTime(Wire.num(f, 9))
                    if (action != "seek") roomPlaying = action == "play"
                    if (action == "pause") player.pause()
                    if (!waitingBuffer) applyTimeline(forceSeek = true)
                }
            }
        }
    }

    private fun snapshot(trackBytes: ByteArray?, playing: Boolean, at: Long, updated: Long, queue: List<List<Wire.Field>>, volume: Float, revision: Long) {
        if (revision > 0 && revision < roomRevision) return
        roomRevision = maxOf(roomRevision, revision)
        val track = trackBytes?.let(::parseTrack)
        val changed = track?.id != roomTrack?.id
        roomTrack = track; roomQueue = queue.map(::trackFromFields)
        roomPosition = at; roomPlaying = playing; roomTime = serverTime(updated)
        roomVolume = finiteVolume(volume); applyVolume(roomVolume)
        setStateQueue(roomQueue)
        if (track == null) {
            bufferTimeout?.cancel()
            preparation?.cancel(); preparationId++; waitingBuffer = false; readySent = false; player.pause()
        } else if (changed || player.state.value.current?.id != track.id) {
            trackRevision = 0 // A complete snapshot revision is not necessarily the track-change revision.
            prepareGuest()
        } else if (!waitingBuffer) applyTimeline(forceSeek = true)
    }

    private fun prepareGuest() {
        if (isHost() || !state.value.connected) return
        val track = roomTrack ?: return
        val gen = generation
        val attempt = ++preparationId
        preparation?.cancel()
        bufferTimeout?.cancel()
        waitingBuffer = true
        readySent = false
        preparation = ownScope.launch {
            try {
                player.prepareList(listOf(track), 0, "Listen Together")
                val started = System.nanoTime()
                while (valid(gen) && attempt == preparationId) {
                    val playerState = player.state.value
                    if (playerState.failed) { fail("Could not load this room's song."); return@launch }
                    if (playerState.current?.id == track.id && playerState.prepared && !playerState.buffering) {
                        player.pause()
                        readySent = send("buffer_ready", Wire.Writer().string(1, track.id).varintField(2, trackRevision).result())
                        if (!readySent) { fail("Could not report room buffering readiness."); return@launch }
                        bufferTimeout = ownScope.launch {
                            delay(30_000)
                            if (valid(gen) && attempt == preparationId && waitingBuffer) fail("Room buffer synchronization timed out.")
                        }
                        return@launch
                    }
                    if ((System.nanoTime() - started) / 1_000_000 > 30_000) { fail("Room song preparation timed out."); return@launch }
                    delay(100)
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { if (valid(gen) && attempt == preparationId) fail("Could not prepare room playback safely.") }
        }
    }

    private fun applyTimeline(forceSeek: Boolean) {
        if (isHost() || !state.value.connected || waitingBuffer) return
        val track = roomTrack ?: return
        val s = player.state.value
        if (s.current?.id != track.id || !s.prepared) return
        val target = timelinePosition(roomPosition, roomTime, System.currentTimeMillis() + clockOffset, roomPlaying, track.durationSec * 1000)
        val localTarget = (target - (s.trim?.startMs ?: 0)).coerceAtLeast(0)
        if (forceSeek || kotlin.math.abs(player.position.value - localTarget) > 1_000) player.seekTo(localTarget)
        if (!roomPlaying) player.pause() else if (!s.wantsPlay && !s.failed) player.toggle()
    }

    private fun applyVolume(value: Float) {
        if (!isHost() && state.value.connected && options.value.syncHostVolume) setVolume(value)
    }

    private fun joinRequest(f: List<Wire.Field>) {
        if (!isHost()) return
        val user = ListenUser(identifier(Wire.str(f, 1)), cleanText(Wire.str(f, 2), 40))
        if (blocked(user.name)) { send("reject_join", Wire.Writer().string(1, user.id).string(2, "blocked_by_host").result()); return }
        if (pendingJoins.size >= MAX_ITEMS && user.id !in pendingJoins) return
        pendingJoins[user.id] = user; publishPending()
        if (options.value.autoApproveJoins) approveJoin(user.id)
    }
    private fun receiveSuggestion(f: List<Wire.Field>) {
        if (!isHost()) return
        val id = identifier(Wire.str(f, 1)); val name = cleanText(Wire.str(f, 3), 40)
        val song = Wire.bytes(f, 4)?.let(::parseTrack) ?: return
        if (pendingSuggestions.size >= MAX_ITEMS && id !in pendingSuggestions) return
        pendingSuggestions[id] = ListenSuggestion(id, name, song); publishPending()
        if (blocked(name)) rejectSuggestion(id) else if (options.value.autoApproveSuggestions) approveSuggestion(id)
    }
    fun approveJoin(id: String) {
        if (!isHost()) return
        val user = pendingJoins[id] ?: return
        if (blocked(user.name)) { rejectJoin(id); return }
        // Keep the request until user_joined confirms it. Errors leave a retryable row.
        send("approve_join", Wire.Writer().string(1, id).result())
    }
    fun rejectJoin(id: String) {
        if (isHost() && id in pendingJoins && send("reject_join", Wire.Writer().string(1, id).string(2, "rejected").result())) {
            pendingJoins.remove(id); publishPending()
        }
    }
    fun approveSuggestion(id: String) {
        if (isHost() && id in pendingSuggestions && send("approve_suggestion", Wire.Writer().string(1, id).result())) {
            pendingSuggestions.remove(id); publishPending()
        }
    }
    fun rejectSuggestion(id: String) {
        if (isHost() && id in pendingSuggestions && send("reject_suggestion", Wire.Writer().string(1, id).string(2, "rejected").result())) {
            pendingSuggestions.remove(id); publishPending()
        }
    }
    fun suggest(song: Song) {
        if (!state.value.connected || isHost()) { reportError("Only room guests send suggestions to the host."); return }
        if (!validSong(song)) { reportError("Choose an online YouTube song to suggest."); return }
        send("suggest_track", Wire.Writer().message(1) { encodeTrack(this, song) }.result())
    }
    fun block(name: String) {
        val cleaned = cleanText(name.trim(), 40)
        if (cleaned.isBlank()) { reportError("Enter a name to block."); return }
        configure(options.value.copy(blockedNames = options.value.blockedNames.filterNot { it.equals(cleaned, true) }.toSet() + cleaned))
    }
    fun unblock(name: String) = configure(options.value.copy(blockedNames = options.value.blockedNames.filterNot { it.equals(name.trim(), true) }.toSet()))

    // ---------------------------------------------------------------- obrolan ruang
    /** Sends [raw] to the room's chat as a reply to [replyTo]; false when nothing was sent (slow mode, offline, bad text). */
    fun sendChat(raw: String, replyTo: String? = null): Boolean {
        val cur = state.value
        if (!cur.connected || cur.waitingForApproval) { reportError("Belum tersambung ke ruangan."); return false }
        val now = System.currentTimeMillis()
        if (cur.chatReadyAt > now) return false
        val text = cleanChatText(raw) ?: run { reportError("Pesan harus 1–300 karakter."); return false }
        val w = Wire.Writer().string(1, text).string(3, "room")
        replyTo?.takeIf { it.isNotBlank() }?.let { w.string(4, it.take(128)) }
        val ok = send("chat_send", w.result())
        if (ok) _state.value = state.value.copy(chatReadyAt = now + ROOM_CHAT_GAP_MS, error = null)
        return ok
    }
    /** Deletes chat message [id] in the room; the server checks authorship and host rights. */
    fun deleteChat(id: String) {
        if (!state.value.connected || id.isBlank()) return
        if (send("chat_delete", Wire.Writer().string(1, id).string(2, "room").result()))
            _state.value = state.value.copy(chat = state.value.chat.filterNot { it.id == id })
    }
    /** Edits the user's own room message [id] to [raw] (one hour on the server's clock); false when the text is not valid. */
    fun editChat(id: String, raw: String): Boolean {
        if (!state.value.connected || id.isBlank()) return false
        val text = cleanChatText(raw) ?: run { reportError("Pesan harus 1–300 karakter."); return false }
        val ok = send("chat_edit", Wire.Writer().string(1, id).string(2, text).string(3, "room").result())
        if (ok) applyChatEdited(id, text, System.currentTimeMillis() + clockOffset, local = true)
        return ok
    }

    /** The room's own "Berikutnya" list for the current queue (host: its player's upcoming songs). */
    fun currentQueue(): List<Song> = state.value.queue

    /** The host puts [song] next in the room's queue (after the playing song). */
    fun addNext(song: Song) {
        if (!isHost()) { reportError("Hanya host yang bisa menambah lagu."); return }
        if (!validSong(song)) { reportError("Pilih lagu YouTube online yang valid."); return }
        val s = player.state.value
        if (s.current == null) player.playList(listOf(song), 0, "Listen Together")
        else player.insert((s.currentIndex + 1).coerceAtMost(s.queue.size), song)
    }

    /** The host moves the queue song at [from] to [to] and re-sends the queue at once (the monitor also syncs it). */
    fun reorderQueue(from: Int, to: Int) {
        if (!isHost()) return
        moveQueueSong(from, to)
        val up = upcoming(player.state.value)
        lastPublishedQueue = up.map { it.id }
        setStateQueue(up)
        val track = player.state.value.current ?: return
        if (validSong(track)) {
            val w = actionWriter("sync_queue", track.id, fullPosition())
            up.forEach { song -> w.message(6) { encodeTrack(this, song) } }
            send("playback_action", w.result())
        }
    }
    /** The host renames the room; false when not host or the name is blank. */
    fun renameRoom(title: String): Boolean {
        if (!isHost()) return false
        val name = cleanText(title, 40)
        if (name.isBlank()) { reportError("Nama ruang tidak boleh kosong."); return false }
        return send("room_settings", Wire.Writer().string(1, name).result())
    }
    /** The host turns the public listing of "Ruang aktif" on or off. */
    fun setListed(on: Boolean): Boolean {
        if (!isHost()) return false
        return send("room_settings", Wire.Writer().bool(2, on).result())
    }
    /** The host lets everyone control playback, or only the host. */
    fun setControlAll(on: Boolean): Boolean {
        if (!isHost()) return false
        return send("room_settings", Wire.Writer().bool(3, on).result())
    }
    /** The host allows or stops song requests from members. */
    fun setAllowSuggest(on: Boolean): Boolean {
        if (!isHost()) return false
        return send("room_settings", Wire.Writer().bool(4, on).result())
    }
    /** The host ends the room for everyone. */
    fun endRoom(): Boolean {
        if (!isHost()) return false
        val ok = send("room_end")
        if (ok) leaveInternal()
        return ok
    }
    /** The host gets a fresh room code; members stay in the room. */
    fun newRoomCode(): Boolean {
        if (!isHost()) return false
        return send("room_new_code")
    }

    // ---------------------------------------------------------------- host controls
    /** The host kicks [id] from the room at once. */
    fun kick(id: String) {
        if (isHost() && id.isNotBlank() && id != userId) send("kick_user", Wire.Writer().string(1, id).string(2, "kicked_by_host").result())
    }
    /** The host puts [song] into the room's queue after the playing song. */
    fun addToQueue(song: Song) {
        if (!isHost()) { reportError("Hanya host yang bisa menambah lagu."); return }
        if (!validSong(song)) { reportError("Pilih lagu YouTube online yang valid."); return }
        val s = player.state.value
        if (s.current == null) player.playList(listOf(song), 0, "Listen Together")
        else player.insert(s.queue.size, song)
    }
    /** The host plays the queue song at [index] (0 = next) now. */
    fun playQueueSong(index: Int) {
        if (!isHost()) return
        val s = player.state.value
        val at = upcomingIndices(s).getOrNull(index) ?: return
        player.skipTo(at)
        if (!player.state.value.wantsPlay) player.toggle()
    }
    /** The host removes the queue song at [index] from the room's queue. */
    fun removeQueueSong(index: Int) {
        if (!isHost()) return
        val s = player.state.value
        val at = upcomingIndices(s).getOrNull(index) ?: return
        val song = s.queue.getOrNull(at) ?: return
        player.remove(at, song.id)
    }
    /** The host moves the queue song at [from] to [to] (both 0-based, 0 = next song). */
    fun moveQueueSong(from: Int, to: Int) {
        if (!isHost()) return
        val n = upcomingIndices(player.state.value).size
        if (from !in 0 until n || to !in 0 until n || from == to) return
        player.move(from + 1, to + 1)
    }
    private fun upcomingIndices(s: PlayerUiState) =
        s.upNextIndices().drop(1).filter { i -> s.queue.getOrNull(i)?.let(::validSong) == true }.take(MAX_ITEMS)
    private fun setStateQueue(queue: List<Song>) {
        val cur = _state.value
        if (cur.queue.size != queue.size || cur.queue.asSequence().zip(queue.asSequence()).any { it.first.id != it.second.id })
            _state.value = cur.copy(queue = queue)
    }
    // ---------------------------------------------------------------- Obrolan umum
    fun openPublicChat() {
        if (closed) return
        if (chatSocket != null) return
        val invalid = validateServer(options.value.serverUrl)
        if (invalid != null) { _publicChat.value = _publicChat.value.copy(error = invalid); return }
        val gen = chatGeneration
        chatNegotiated = false
        _publicChat.value = _publicChat.value.copy(connecting = true, connected = false, loaded = false, error = null, retryRequired = false)
        val incoming = Channel<ByteArray>(64)
        chatIncoming = incoming
        chatReaderJob = ownScope.launch {
            for (bytes in incoming) {
                try {
                    val decoded = withContext(Dispatchers.Default) { Wire.envelope(bytes) }
                    if (validChat(gen)) onPublicChatFrame(decoded.first, Wire.parse(decoded.second))
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { if (validChat(gen)) failPublicChat("Pesan server obrolan umum tidak valid.") }
            }
        }
        val listener = object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                ownScope.launch {
                    if (!validChat(gen)) { webSocket.cancel(); return@launch }
                    sendPublic("client_capabilities", Wire.Writer().bool(1, true).string(3, "Utako").result())
                }
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (bytes.size > MAX_FRAME || !incoming.trySend(bytes.toByteArray()).isSuccess) {
                    webSocket.cancel()
                    ownScope.launch { if (validChat(gen)) failPublicChat("Koneksi obrolan umum melebihi batas pesan.") }
                }
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                ownScope.launch { if (validChat(gen)) failPublicChat("Server tidak memakai protokol Protobuf.") }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                ownScope.launch { if (validChat(gen)) failPublicChat("Koneksi obrolan umum terputus.") }
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, null)
                ownScope.launch { if (validChat(gen)) failPublicChat("Koneksi obrolan umum ditutup.") }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                ownScope.launch { if (validChat(gen)) failPublicChat("Koneksi obrolan umum ditutup.") }
            }
        }
        try {
            val req = Request.Builder().url(options.value.serverUrl).build()
            val authed = if (token.isNotBlank()) req.newBuilder().header("Authorization", "Bearer $token").build() else req
            chatSocket = socketFactory.newWebSocket(authed, listener)
            chatTimeoutJob = ownScope.launch {
                delay(15_000)
                if (validChat(gen) && _publicChat.value.connecting) failPublicChat("Koneksi obrolan umum habis waktu.")
            }
        } catch (_: Exception) { failPublicChat("Tidak bisa membuka koneksi obrolan umum.") }
    }

    fun closePublicChat() {
        chatGeneration++
        chatNegotiated = false
        chatTimeoutJob?.cancel(); chatTimeoutJob = null
        chatPingJob?.cancel(); chatPingJob = null
        chatReaderJob?.cancel(); chatReaderJob = null
        chatIncoming?.close(); chatIncoming = null
        chatSocket?.let { old ->
            chatSocket = null
            runCatching { old.send(Wire.encodeEnvelope("chat_leave", Wire.Writer().string(1, "global").result()).toByteString()); if (!old.close(1000, "bye")) old.cancel() }
                .onFailure { old.cancel() }
        }
        _publicChat.value = ListenPublicChatState()
    }

    /** Sends [raw] to Obrolan umum as a reply to [replyTo]; false when nothing was sent. */
    fun sendPublicChat(raw: String, replyTo: String? = null): Boolean {
        val now = System.currentTimeMillis()
        val cur = _publicChat.value
        if (!cur.connected) { _publicChat.value = cur.copy(error = "Obrolan umum belum tersambung."); return false }
        if (cur.readyAt > now) return false
        val text = cleanChatText(raw) ?: run { _publicChat.value = cur.copy(error = "Pesan harus 1–300 karakter."); return false }
        val w = Wire.Writer().string(1, text).string(3, "global")
        replyTo?.takeIf { it.isNotBlank() }?.let { w.string(4, it.take(128)) }
        val ok = sendPublic("chat_send", w.result())
        if (ok) _publicChat.value = _publicChat.value.copy(readyAt = now + PUBLIC_CHAT_GAP_MS, error = null)
        return ok
    }
    /** Deletes [id] from Obrolan umum (only the author may). */
    fun deletePublicChat(id: String) {
        if (id.isBlank() || !_publicChat.value.connected) return
        if (sendPublic("chat_delete", Wire.Writer().string(1, id).string(2, "global").result()))
            _publicChat.value = _publicChat.value.copy(messages = _publicChat.value.messages.filterNot { it.id == id })
    }
    /** Edits the user's own message [id] in Obrolan umum to [raw]; false when the text is not valid. */
    fun editPublicChat(id: String, raw: String): Boolean {
        if (id.isBlank() || !_publicChat.value.connected) return false
        val text = cleanChatText(raw) ?: run { _publicChat.value = _publicChat.value.copy(error = "Pesan harus 1–300 karakter."); return false }
        val ok = sendPublic("chat_edit", Wire.Writer().string(1, id).string(2, text).string(3, "global").result())
        if (ok) applyChatEdited(id, text, System.currentTimeMillis() + clockOffset, local = true)
        return ok
    }

    override fun close() { if (!closed) { closePublicChat(); leaveInternal(); closed = true; job.cancel() } }

    private fun onPublicChatFrame(type: String, f: List<Wire.Field>) {
        when (type) {
            "server_capabilities" -> {
                if (chatNegotiated) return
                if (!Wire.bool(f, 1)) { failPublicChat("Server tidak mendukung Protobuf."); return }
                chatNegotiated = true
                sendPublic("chat_join", Wire.Writer().string(1, "global").result())
            }
            "chat_history" -> {
                val msgs = Wire.repeated(f, 2).mapNotNull(::parseChatMsgOrNull)
                chatTimeoutJob?.cancel(); chatTimeoutJob = null
                chatLastPongAt = System.currentTimeMillis()
                startChatPing(chatGeneration)
                _publicChat.value = _publicChat.value.copy(connecting = false, connected = true, loaded = true,
                    messages = mergeChatMsgs(msgs), selfId = Wire.str(f, 3), error = null, retryRequired = false)
            }
            "chat_message" -> parseChatMsgOrNull(f)?.let { msg ->
                _publicChat.value = _publicChat.value.copy(messages = appendChatMsg(_publicChat.value.messages, msg))
            }
            "chat_deleted" -> {
                val id = Wire.str(f, 1)
                _publicChat.value = _publicChat.value.copy(messages = _publicChat.value.messages.filterNot { it.id == id })
            }
            "chat_edited" -> applyChatEdited(Wire.str(f, 1), Wire.str(f, 2), Wire.num(f, 3), local = false)
            "presence" -> _publicChat.value = _publicChat.value.copy(online = Wire.num(f, 1).coerceIn(0, 100_000).toInt())
            "pong" -> if (Wire.num(f, 1) == chatPingTime) chatLastPongAt = System.currentTimeMillis()
            "error" -> {
                val message = cleanText(Wire.str(f, 2), 160).ifBlank { "Server tidak bisa memproses permintaan." }
                if (!_publicChat.value.connected) failPublicChat(message) else _publicChat.value = _publicChat.value.copy(error = message)
            }
        }
    }

    private fun startChatPing(gen: Long) {
        chatPingJob?.cancel()
        chatPingJob = ownScope.launch {
            while (validChat(gen) && _publicChat.value.connected) {
                if (System.currentTimeMillis() - chatLastPongAt > 35_000) { failPublicChat("Koneksi obrolan umum habis waktu."); return@launch }
                chatPingTime = System.currentTimeMillis(); chatPingSequence++
                sendPublic("ping", Wire.Writer().varintField(1, chatPingTime).varintField(2, chatPingSequence).result())
                delay(10_000)
            }
        }
    }

    private fun failPublicChat(message: String) {
        chatGeneration++
        chatNegotiated = false
        chatTimeoutJob?.cancel(); chatTimeoutJob = null
        chatPingJob?.cancel(); chatPingJob = null
        chatReaderJob?.cancel(); chatReaderJob = null
        chatIncoming?.close(); chatIncoming = null
        val old = chatSocket; chatSocket = null
        if (old != null) runCatching { old.cancel() }
        _publicChat.value = ListenPublicChatState(error = message, retryRequired = true)
    }

    private fun sendPublic(type: String, payload: ByteArray = byteArrayOf()): Boolean {
        val target = chatSocket ?: return false
        if (closed) return false
        val sent = target.send(Wire.encodeEnvelope(type, payload).toByteString())
        if (!sent) failPublicChat("Koneksi obrolan umum tidak bisa mengirim pesan.")
        return sent
    }

    private fun validChat(gen: Long) = !closed && gen == chatGeneration

    private fun parseChatMsgOrNull(f: List<Wire.Field>): ListenChatMsg? {
        val id = runCatching { identifier(Wire.str(f, 1)) }.getOrNull() ?: return null
        val text = cleanText(Wire.str(f, 4), MAX_CHAT_LEN)
        if (text.isBlank()) return null
        val replyId = cleanText(Wire.str(f, 6), 128)
        val reply = replyId.takeIf { it.isNotBlank() }?.let {
            ListenReply(it, cleanText(Wire.str(f, 7), 40), cleanText(Wire.str(f, 8), 80))
        }
        val edited = Wire.num(f, 9).takeIf { it > 0 }
        return ListenChatMsg(
            id = id,
            userId = cleanText(Wire.str(f, 2), 128),
            userName = cleanText(Wire.str(f, 3), 40),
            text = text,
            ts = Wire.num(f, 5).coerceIn(0, 253_402_300_799_999L),
            reply = reply,
            edited = edited,
        )
    }

    /** Applies an edit (the server's chat_edited or this phone's own accepted edit). */
    private fun applyChatEdited(id: String, text: String, edited: Long, local: Boolean) {
        val clean = cleanChatText(text) ?: return
        val quote = cleanChatText(clean)?.let { if (it.length <= 80) it else it.take(79).trimEnd() + "…" } ?: return
        fun apply(msgs: List<ListenChatMsg>) = msgs.map { m ->
            when {
                m.id == id -> if (m.text == clean && (local || m.edited == edited)) m else m.copy(text = clean, edited = edited)
                m.reply?.id == id && m.reply.text != quote -> m.copy(reply = m.reply.copy(text = quote))
                else -> m
            }
        }
        if (state.value.chat.any { it.id == id }) _state.value = state.value.copy(chat = apply(state.value.chat))
        if (_publicChat.value.messages.any { it.id == id }) _publicChat.value = _publicChat.value.copy(messages = apply(_publicChat.value.messages))
    }

    private fun blocked(name: String) = options.value.blockedNames.any { it.equals(name.trim(), true) }
    private fun publishPending() { _state.value = state.value.copy(joins = pendingJoins.values.toList(), suggestions = pendingSuggestions.values.toList()) }
    private fun send(type: String, payload: ByteArray = byteArrayOf()): Boolean {
        val target = socket ?: return false
        if (closed) return false
        val sent = target.send(Wire.encodeEnvelope(type, payload).toByteString())
        if (!sent) fail("Room connection could not send a message.")
        return sent
    }
    private fun fail(message: String) {
        val previous = state.value
        val wasHost = previous.isHost || creating
        val retryCode = previous.roomCode.ifEmpty { requestedCode }
        leaveInternal()
        _state.value = ListenState(roomCode = if (wasHost) "" else retryCode, isHost = wasHost, error = message, retryRequired = true)
    }
    fun leave() { if (!closed) leaveInternal() }
    private fun leaveInternal() {
        val wasGuest = state.value.connected && !state.value.isHost
        generation++; preparationId++
        timeoutJob?.cancel(); bufferTimeout?.cancel(); monitorJob?.cancel(); pingJob?.cancel(); preparation?.cancel(); readerJob?.cancel()
        messages?.close(); messages = null
        socket?.let { old ->
            // A graceful close drains Leave first; cancel would discard the queued room exit.
            runCatching { old.send(Wire.encodeEnvelope("leave_room").toByteString()); if (!old.close(1000, "leave")) old.cancel() }
                .onFailure { old.cancel() }
        }
        socket = null; negotiated = false; waitingBuffer = false; readySent = false
        userId = ""; roomHostId = ""; roomTrack = null; roomQueue = emptyList(); roomRevision = 0; trackRevision = 0
        roomPlaying = false; roomPosition = 0; roomTime = 0; clockOffset = 0
        pendingJoins.clear(); pendingSuggestions.clear(); resetPublication()
        _state.value = ListenState()
        if (wasGuest) {
            runCatching { player.pause() }
            runCatching { player.setRoomGuest(false) }
        }
    }
    private fun isHost() = state.value.connected && state.value.isHost
    private fun enforceBlocks() {
        state.value.users.filter { it.id != userId && blocked(it.name) }.forEach {
            send("kick_user", Wire.Writer().string(1, it.id).string(2, "blocked_by_host").result())
        }
        pendingJoins.values.toList().filter { blocked(it.name) }.forEach { rejectJoin(it.id) }
        pendingSuggestions.values.toList().filter { blocked(it.userName) }.forEach { rejectSuggestion(it.id) }
    }
    private fun valid(gen: Long) = !closed && gen == generation
    private fun reportError(message: String?) { _state.value = state.value.copy(error = message) }
    private fun resetPublication() { lastPublishedTrack = null; lastPublishedQueue = emptyList(); lastPublishedPlaying = null; lastPublishedVolume = null; lastPublishAt = 0 }
    private fun fullPosition() = position(player.position.value + (player.state.value.trim?.startMs ?: 0))
    private fun upcoming(s: PlayerUiState) = s.upNextIndices().drop(1).mapNotNull { s.queue.getOrNull(it) }.filter(::validSong).take(MAX_ITEMS)
    private fun validSong(s: Song) = validVideoId(s.id) && s.streamUrl == null && s.durationSec in 0..86_400 && s.title.isNotBlank() && s.title.length <= 200 && s.artist.length <= 200
    private fun encodeTrack(w: Wire.Writer, s: Song) {
        w.string(1, s.id).string(2, cleanText(s.title, 200)).string(3, cleanText(s.artist, 200))
            .varintField(5, s.durationSec * 1000).string(6, "https://i.ytimg.com/vi/${s.id}/mqdefault.jpg")
    }
    private fun parseTrack(bytes: ByteArray) = trackFromFields(Wire.parse(bytes))
    private fun trackFromFields(f: List<Wire.Field>): Song {
        val id = Wire.str(f, 1); require(validVideoId(id))
        val title = cleanText(Wire.str(f, 2), 200); require(title.isNotBlank())
        val duration = Wire.num(f, 5); require(duration in 0..DAY_MS)
        // Never fetch URLs or local paths supplied by a room participant.
        return Song(id, title, cleanText(Wire.str(f, 3), 200), duration / 1000, "https://i.ytimg.com/vi/$id/mqdefault.jpg")
    }
    private fun identifier(s: String): String { require(s.isNotBlank() && s.length <= 128 && s.none(Char::isISOControl)); return s }
    private fun cleanText(s: String, max: Int) = s.filterNot(Char::isISOControl).trim().take(max)
    private fun position(n: Long) = n.coerceIn(0, DAY_MS)
    private fun finiteVolume(n: Float): Float { require(n.isFinite() && n in 0f..1f); return n }
    private fun serverTime(n: Long): Long { require(n in 0..253_402_300_799_999L); return if (n == 0L) System.currentTimeMillis() + clockOffset else n }
    private fun readOptions() = ListenOptions(
        DEFAULT_LISTEN_SERVER,
        prefs.getString("listen_username", "") ?: "", prefs.getBoolean("listen_auto_join", false),
        prefs.getBoolean("listen_auto_suggest", false), prefs.getBoolean("listen_sync_volume", false),
        prefs.getStringSet("listen_blocked", emptySet()).orEmpty().take(MAX_ITEMS).toSet(),
        prefs.getString("listen_token", "") ?: "",
    )
    companion object {
        internal fun validVideoId(id: String) = VIDEO_ID.matches(id)
        internal fun validateServer(url: String): String? = try {
            val u = URI(url)
            if (url.length > 2048 || u.scheme !in setOf("ws", "wss") || u.host.isNullOrBlank() || u.userInfo != null || u.fragment != null || u.rawQuery != null || (u.port != -1 && u.port !in 1..65535))
                "Use a ws:// or wss:// server URL without credentials, query, or fragment." else null
        } catch (_: Exception) { "Invalid WebSocket server URL." }
    }
}

/** The canonical timeline advances only while playing. Untrusted times cannot overflow or force an unbounded seek. */
internal fun timelinePosition(position: Long, updated: Long, now: Long, playing: Boolean, duration: Long): Long {
    val elapsed = if (playing) (now - updated).coerceIn(0, 10_000) else 0L
    return (position.coerceIn(0, DAY_MS) + elapsed).coerceAtMost(if (duration > 0) duration.coerceAtMost(DAY_MS) else DAY_MS)
}

/** Chat text as the server accepts it: one line, no control characters, trimmed, 1..300 code points. */
internal fun cleanChatText(raw: String): String? {
    val out = StringBuilder()
    var lastSpace = false
    for (ch in raw) {
        val c = when {
            ch == '\n' || ch == '\r' || ch == '\t' -> ' '
            ch.isISOControl() -> continue
            else -> ch
        }
        if (c == ' ' && (lastSpace || out.isEmpty())) continue
        out.append(c)
        lastSpace = c == ' '
    }
    val text = out.toString().trim()
    if (text.isEmpty() || text.codePointCount(0, text.length) > MAX_CHAT_LEN) return null
    return text
}

internal fun appendChatMsg(msgs: List<ListenChatMsg>, msg: ListenChatMsg, max: Int = MAX_CHAT): List<ListenChatMsg> {
    if (msgs.any { it.id == msg.id }) return msgs
    val next = if (msgs.isEmpty() || msgs.last().ts <= msg.ts) msgs + msg else (msgs + msg).sortedBy { it.ts }
    return if (next.size > max) next.takeLast(max) else next
}

internal fun mergeChatMsgs(msgs: List<ListenChatMsg>, max: Int = MAX_CHAT): List<ListenChatMsg> {
    val seen = HashSet<String>()
    val out = ArrayList<ListenChatMsg>(msgs.size)
    for (m in msgs.sortedBy { it.ts }) if (seen.add(m.id)) out += m
    return if (out.size > max) out.takeLast(max) else out
}
