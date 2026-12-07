package com.utako.app.data.supabase

import com.utako.app.data.Log
import com.utako.app.data.db.ListenDao
import com.utako.app.data.db.PlaylistDao
import com.utako.app.data.db.SongDao
import com.utako.app.data.db.SongEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/** What the account page shows about the sync. */
sealed interface SyncState {
    data object SignedOut : SyncState
    data class Busy(val what: String) : SyncState
    data class Done(val at: Long) : SyncState
    data class Failed(val message: String) : SyncState
}

/**
 * Keeps the phone's playlists, listening log and last position in the listener's account, so a second device and the
 * web app see them. Runs while the app is open; only what changed is sent.
 *
 * The rules are simple on purpose. A playlist here without an account id is uploaded with its songs; one with an id is
 * replaced there by this phone's song list. Playlists and songs that only exist in the account are brought here. So the
 * last device to sync a playlist wins, and nothing is ever deleted here by the sync. The listening log only grows:
 * a line is one song heard on one phone, and the phone's own id keeps [startedAt] unique across devices.
 */
class AccountSync(
    private val supabase: Supabase,
    private val playlists: PlaylistDao,
    private val songs: SongDao,
    private val listens: ListenDao,
    private val deviceId: String,
    private val lastQueue: () -> String?,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<SyncState>(if (supabase.signedIn) SyncState.Busy("Starting") else SyncState.SignedOut)
    val state: StateFlow<SyncState> = _state
    private val _signedIn = MutableStateFlow(supabase.signedIn)
    val signedIn: StateFlow<Boolean> = _signedIn
    private val _email = MutableStateFlow(supabase.email)
    val email: StateFlow<String?> = _email
    private val _profile = MutableStateFlow(supabase.profile)
    val profile: StateFlow<GoogleProfile?> = _profile

    private var started = false
    private val oneAtATime = Mutex()
    /** The playlist list as it was last sent, so an unchanged library costs no request at all. */
    private var pushedPlaylists: String? = null

    fun start() {
        if (started) return
        started = true
        scope.launch { while (isActive) { runSync(); delay(EVERY_MS) } }
    }

    fun refreshAccount() {
        _signedIn.value = supabase.signedIn
        _email.value = supabase.email
        _profile.value = supabase.profile
        if (!supabase.signedIn) { _state.value = SyncState.SignedOut; pushedPlaylists = null }
    }

    fun syncNow() = scope.launch { runSync() }

    private suspend fun runSync() = oneAtATime.withLock {
        if (!supabase.signedIn) { _state.value = SyncState.SignedOut; return@withLock }
        _state.value = SyncState.Busy("Syncing")
        try {
            pushPlaylistsIfChanged()
            pullPlaylists()
            pushListens()
            pushResume()
            _state.value = SyncState.Done(now())
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            Log.w("account", "sync: ${e.message}")
            _state.value = SyncState.Failed(e.message ?: "Couldn't reach the account")
        } finally {
            refreshAccount()
        }
    }

    // ---- playlists -------------------------------------------------------------------------------------------------

    private suspend fun pushPlaylistsIfChanged() {
        val local = playlists.all()
        val songsOf = local.associate { p -> p.id to playlists.rows(p.id).map { it.songId } }
        val signature = local.joinToString("\n") { p -> "${p.id}|${p.remoteId}|${p.name}|${songsOf[p.id]?.joinToString(",")}" }
        if (signature == pushedPlaylists) return
        for (p in local) {
            val ids = songsOf[p.id].orEmpty().filterNot { it.startsWith("local:") }
            ids.chunked(200).forEach { chunk -> songs.byIds(chunk).forEach { upsertSong(it) } }
            val remote = p.remoteId
                ?: idOf(supabase.insert("playlists", JSONObject().put("name", p.name).put("created_at", p.createdAt)))?.also { playlists.setRemoteId(p.id, it) }
                ?: continue
            supabase.patch("playlists?id=eq.$remote", JSONObject().put("name", p.name).put("updated_at", isoNow()))
            // no upsert on an order change: take the entries away and put them back the way this phone has them
            supabase.delete("playlist_songs?playlist_id=eq.$remote")
            if (ids.isNotEmpty()) supabase.insert("playlist_songs", JSONArray(ids.mapIndexed { i, id ->
                JSONObject().put("playlist_id", remote).put("user_id", supabase.userId).put("song_id", id).put("position", i)
            }))
        }
        pushedPlaylists = signature
    }

    private suspend fun pullPlaylists() {
        // the songs hang off playlist_songs, not off the playlist: the nested select goes through the entry
        val text = supabase.get(
            "playlists?select=id,name,created_at,playlist_songs(song_id,position,added_at,songs(id,title,artist,duration_sec,thumbnail_url))&order=created_at",
        )
        val list = runCatching { JSONArray(text) }.getOrNull() ?: return
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val remote = o.optString("id").takeIf { it.isNotBlank() } ?: continue
            val name = o.optString("name", "Playlist")
            val entries = o.optJSONArray("playlist_songs")?.asObjects()?.sortedBy { it.optInt("position") }.orEmpty()
            // the songs the account knows: their names and covers come with them
            entries.mapNotNull { it.optJSONObject("songs") }.forEach { s ->
                val id = s.optString("id").takeIf { it.isNotBlank() } ?: return@forEach
                songs.upsert(SongEntity(id, s.optString("title"), s.optString("artist"), s.optLong("duration_sec"),
                    s.optString("thumbnail_url").takeIf { v -> v.isNotBlank() }, null, null, null))
            }
            val ordered = entries.mapNotNull { r -> r.optString("song_id").takeIf { it.isNotBlank() }?.let { id -> id to r.optLong("added_at") } }
            val here = playlists.byRemote(remote)
            if (here == null) {
                if (ordered.isEmpty()) playlists.createFromAccount(remote, name, o.optLong("created_at"))
                else playlists.setSongs(playlists.createFromAccount(remote, name, o.optLong("created_at")), ordered)
            } else if (playlists.rows(here.id).map { it.songId } != ordered.map { it.first }) playlists.setSongs(here.id, ordered)
        }
    }

    private suspend fun upsertSong(s: SongEntity) = supabase.insert(
        "songs", JSONObject().put("id", s.id).put("title", s.title).put("artist", s.artist)
            .put("duration_sec", s.durationSec).put("thumbnail_url", s.thumbnailUrl).put("updated_at", isoNow()),
    )

    // ---- listening log ---------------------------------------------------------------------------------------------

    /** The newest line moved to the account; the next push starts after it. */
    private var pushedUpTo = 0L

    private suspend fun pushListens() {
        val rows = listens.since(pushedUpTo).filterNot { it.songId.startsWith("local:") }.take(MAX_LISTENS)
        if (rows.isEmpty()) return
        rows.map { it.songId }.distinct().chunked(200).forEach { ids -> songs.byIds(ids).forEach { upsertSong(it) } }
        supabase.insert("listens", JSONArray(rows.map {
            JSONObject().put("user_id", supabase.userId).put("device_id", deviceId).put("started_at", it.startedAt)
                .put("song_id", it.songId).put("seconds_heard", it.secondsHeard).put("skipped", it.skipped)
        }))
        // a line written while this ran waits for the next push
        pushedUpTo = rows.maxOf { it.startedAt } + 1
    }

    // ---- last position ---------------------------------------------------------------------------------------------

    private var pushedQueue: String? = null

    /** The queue as the player saved it, so the same account on another device can go on from there. */
    private suspend fun pushResume() {
        val queue = lastQueue() ?: return
        if (queue == pushedQueue) return
        supabase.insert("resume", JSONObject().put("user_id", supabase.userId).put("queue", JSONObject(queue)).put("updated_at", isoNow()))
        pushedQueue = queue
    }

    private fun idOf(text: String): String? =
        runCatching { JSONArray(text).optJSONObject(0)?.optString("id")?.takeIf { it.isNotBlank() } }.getOrNull()

    private fun isoNow(): String = java.time.Instant.now().toString()
    private fun JSONArray.asObjects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

    companion object {
        const val EVERY_MS = 30_000L
        /** A first sync of a long log is cut here; the next round carries the rest. */
        const val MAX_LISTENS = 500
    }
}
