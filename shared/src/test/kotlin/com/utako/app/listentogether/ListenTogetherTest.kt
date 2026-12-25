package com.utako.app.listentogether

import com.utako.app.data.MemoryPrefs
import com.utako.app.data.source.Song
import com.utako.app.player.MusicPlayer
import com.utako.app.player.PlayerUiState
import com.utako.app.player.Trim
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.*
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class ListenTogetherTest {
    private val song = Song("abcdefghijk", "Test song", "Artist", 120, null)

    @Test fun guestWaitsForBufferAndRepeatedPlayDoesNotPause() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val factory = SocketFactory()
        val player = TestPlayer()
        var volume = 1f
        val manager = ListenTogether(OkHttpClient(), MemoryPrefs(), player, scope, setVolume = { volume = it }, socketFactory = factory)
        try {
            manager.configure(ListenOptions(username = "Guest", syncHostVolume = true))
            manager.join("ab12cd34")
            val socket = factory.socket
            socket.open()
            socket.receive("server_capabilities", Wire.Writer().bool(1, true))
            await { manager.state.value.waitingForApproval }
            assertEquals("AB12CD34", manager.state.value.roomCode)
            socket.receive("join_approved", Wire.Writer().string(1, "AB12CD34").string(2, "guest").string(3, "session").message(4) {
                string(1, "AB12CD34"); string(2, "host")
                message(4) { track() }; bool(5, true); varintField(6, 5000); varintField(7, System.currentTimeMillis()); float(8, .5f)
            })
            await { socket.sent.any { Wire.envelope(it.toByteArray()).first == "buffer_ready" } }
            assertTrue(player.guest)
            assertFalse(player.state.value.wantsPlay)
            assertEquals(.5f, volume, 0f)
            socket.receive("sync_playback", Wire.Writer().string(1, "play").string(2, song.id).varintField(3, 5000).varintField(9, System.currentTimeMillis()))
            delay(30)
            assertFalse(player.state.value.wantsPlay)
            socket.receive("buffer_complete", Wire.Writer().string(1, song.id))
            await { player.state.value.wantsPlay }
            val toggles = player.toggles
            socket.receive("sync_playback", Wire.Writer().string(1, "play").string(2, song.id).varintField(3, 5000).varintField(9, System.currentTimeMillis()))
            socket.receive("sync_playback", Wire.Writer().string(1, "seek").string(2, song.id).varintField(3, 6000).varintField(9, System.currentTimeMillis()))
            delay(50)
            assertTrue(player.state.value.wantsPlay)
            assertEquals(toggles, player.toggles)
            manager.leave()
            assertFalse(player.guest)
            assertFalse(player.state.value.wantsPlay)
            socket.receive("sync_playback", Wire.Writer().string(1, "play").string(2, song.id))
            delay(30)
            assertFalse(player.state.value.wantsPlay)
        } finally { manager.close(); scope.cancel() }
    }

    @Test fun hostAutoApprovesSuggestionsAndBlocksExistingMembers() = runBlocking {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val factory = SocketFactory()
        val player = TestPlayer()
        val manager = ListenTogether(OkHttpClient(), MemoryPrefs(), player, scope, socketFactory = factory)
        try {
            manager.configure(ListenOptions(username = "Host", autoApproveJoins = true, autoApproveSuggestions = true))
            manager.create()
            val socket = factory.socket
            socket.open()
            socket.receive("server_capabilities", Wire.Writer().bool(1, true).bool(5, true))
            await { socket.hasSent("create_room") }
            socket.receive("room_created", Wire.Writer().string(1, "AB12CD34").string(2, "host").string(3, "session"))
            await { manager.state.value.isHost }
            socket.receive("join_request", Wire.Writer().string(1, "guest").string(2, "Guest"))
            await { socket.hasSent("approve_join") }
            socket.receive("suggestion_received", Wire.Writer().string(1, "suggestion").string(2, "guest").string(3, "Guest").message(4) { track() })
            await { socket.hasSent("approve_suggestion") }
            socket.receive("user_joined", Wire.Writer().string(1, "guest").string(2, "Guest"))
            await { manager.state.value.users.any { it.id == "guest" } }
            manager.block("gUeSt")
            assertTrue(socket.hasSent("kick_user"))
            socket.receive("join_request", Wire.Writer().string(1, "another").string(2, "GUEST"))
            await { socket.hasSent("reject_join") }
            assertTrue(manager.options.value.blockedNames.contains("gUeSt"))
        } finally { manager.close(); scope.cancel() }
    }

    @Test fun invalidConfigurationDoesNotConnectOrReplaceSavedServer() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val factory = SocketFactory()
        val manager = ListenTogether(OkHttpClient(), MemoryPrefs(), TestPlayer(), scope, socketFactory = factory)
        try {
            manager.configure(ListenOptions(serverUrl = "http://example.com/ws", username = "Name"))
            assertNotNull(manager.state.value.error)
            assertEquals(DEFAULT_LISTEN_SERVER, manager.options.value.serverUrl)
            manager.join("bad")
            assertEquals(0, factory.opens)
            assertNotNull(ListenTogether.validateServer("wss://user:pass@example.com/ws"))
            assertNotNull(ListenTogether.validateServer("wss://example.com:0/ws"))
            assertNull(ListenTogether.validateServer("ws://example.com/ws"))
            assertNull(ListenTogether.validateServer(DEFAULT_LISTEN_SERVER))
        } finally { manager.close(); scope.cancel() }
    }

    @Test fun pausedTimelineDoesNotAdvanceAndUnknownDurationDoesNotClampToZero() {
        assertEquals(2000L, timelinePosition(2000, 1000, 9000, false, 120000))
        assertEquals(4000L, timelinePosition(2000, 1000, 3000, true, 0))
        assertEquals(120000L, timelinePosition(119000, 1000, 5000, true, 120000))
        assertFalse(ListenTogether.validVideoId("../../local"))
    }

    private fun Wire.Writer.track() { string(1, song.id); string(2, song.title); string(3, song.artist); varintField(5, song.durationSec * 1000) }
    private suspend fun await(condition: () -> Boolean) { withTimeout(3000) { while (!condition()) delay(10) } }

    private class SocketFactory : WebSocket.Factory {
        lateinit var socket: Socket
        var opens = 0
        override fun newWebSocket(request: Request, listener: WebSocketListener): WebSocket {
            opens++
            return Socket(request, listener).also { socket = it }
        }
    }
    private class Socket(private val request: Request, private val listener: WebSocketListener) : WebSocket {
        val sent = CopyOnWriteArrayList<ByteString>()
        fun hasSent(type: String) = sent.any { Wire.envelope(it.toByteArray()).first == type }
        fun open() = listener.onOpen(this, Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(101).message("Switching Protocols").build())
        fun receive(type: String, payload: Wire.Writer) = listener.onMessage(this, Wire.encodeEnvelope(type, payload.result()).toByteString())
        override fun request() = request
        override fun queueSize() = 0L
        override fun send(text: String) = false
        override fun send(bytes: ByteString): Boolean { sent += bytes; return true }
        override fun close(code: Int, reason: String?) = true
        override fun cancel() {}
    }
    private class TestPlayer : MusicPlayer {
        override val state = MutableStateFlow(PlayerUiState())
        override val position = MutableStateFlow(0L)
        var guest = false
        var toggles = 0
        override fun setRoomGuest(active: Boolean) { guest = active }
        override fun prepareList(songs: List<Song>, startIndex: Int, from: String?) {
            state.value = PlayerUiState(current = songs[startIndex], queue = songs, currentIndex = startIndex, prepared = true)
        }
        override fun playList(songs: List<Song>, startIndex: Int, from: String?) { prepareList(songs, startIndex, from); toggle() }
        override fun toggle() { toggles++; state.value = state.value.copy(wantsPlay = !state.value.wantsPlay, isPlaying = !state.value.isPlaying) }
        override fun pause() { state.value = state.value.copy(wantsPlay = false, isPlaying = false) }
        override fun seekTo(ms: Long) { position.value = ms }
        override fun next() {}
        override fun previous() {}
        override fun cycleShuffle() {}
        override fun remove(index: Int, id: String) {}
        override fun insert(index: Int, song: Song, upcoming: List<Int>?) {}
        override fun move(from: Int, to: Int) {}
        override fun cycleRepeat() {}
        override fun skipTo(index: Int) {}
        override fun setTrim(id: String, trim: Trim?, skip: Boolean) {}
        override fun listen(atMs: Long, forMs: Long?) {}
    }
}
