package com.utako.app.data

import com.utako.app.data.db.*
import com.utako.app.data.supabase.AuthError
import com.utako.app.data.supabase.Supabase
import com.utako.app.player.ListenWrite
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

private data class OwnedListenWrite(val owner: String?, val event: ListenWrite)

data class AccountListeningSnapshot(
    val userId: String?, val rows: List<ListenRow> = emptyList(),
    val recoveryDates: Set<LocalDate> = emptySet(), val loading: Boolean = true,
) {
    val ready: Boolean get() = !loading
}

/** Durable account cache. Guest history remains separate, never silently claimed by sign-in. */
@OptIn(ExperimentalCoroutinesApi::class)
class AccountListening(
    private val supabase: Supabase,
    private val db: AppDatabase,
    private val deviceId: String,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val store = db.accountListening()
    private val mutation = Mutex()
    private val syncMutex = Mutex()
    private val snapshots = supabase.userIdFlow.flatMapLatest { owner ->
        flow {
            emit(AccountListeningSnapshot(owner))
            if (owner == null) db.listens().observeAll().collect { emit(AccountListeningSnapshot(null, it, loading = false)) }
            else combine(store.observeRows(owner), store.observeRecoveries(owner)) { _, _ -> Unit }.collect {
                val (rows, recoveries) = store.snapshot(owner)
                emit(AccountListeningSnapshot(owner, rows.map { it.row() }, recoveries.mapNotNull {
                    runCatching { LocalDate.parse(it.date) }.getOrNull()
                }.toSet(), loading = false))
            }
        }
    }.buffer(0).stateIn(scope, SharingStarted.Eagerly, AccountListeningSnapshot(supabase.userId))
    // Reads during auth dispatch cannot return the previous account's snapshot.
    val snapshot: StateFlow<AccountListeningSnapshot> = object : StateFlow<AccountListeningSnapshot> by snapshots {
        override val value: AccountListeningSnapshot get() = snapshots.value.takeIf { it.userId == supabase.userId }
            ?: AccountListeningSnapshot(supabase.userId)
    }
    val recoveryDates: Flow<Set<LocalDate>> = snapshot.map { it.recoveryDates }.distinctUntilChanged()

    /** Android can keep existing ListenDao read APIs; writes must use writer to capture ownership before queueing. */
    val dao: ListenDao = object : ListenDao() {
        override suspend fun insert(e: ListenEntity) { writeNew(supabase.userId, e) }
        override suspend fun update(startedAt: Long, seconds: Int, skipped: Boolean) {
            error("Use AccountListening.writer for playback updates")
        }
        override suspend fun clear() = this@AccountListening.clear(supabase.userId)
        override suspend fun playCounts() = currentRows().filter { it.secondsHeard >= 30 }.groupingBy { it.songId }.eachCount().map { PlayCountRow(it.key, it.value) }
        override fun observeAll(): Flow<List<ListenRow>> = snapshot.map { if (it.userId == supabase.userId) it.rows else emptyList() }
        override fun observeSince(since: Long): Flow<List<ListenEntity>> = observeAll().map { rows -> rows.filter { it.startedAt >= since }.map { ListenEntity(it.startedAt, it.songId, it.secondsHeard, it.skipped) } }
        override fun observeAny(): Flow<Boolean> = observeAll().map { it.isNotEmpty() }
        override suspend fun since(since: Long) = currentRows().filter { it.startedAt >= since }
        override fun observeCount(): Flow<Int> = observeAll().map { it.size }
    }

    private suspend fun currentRows(): List<ListenRow> {
        val owner = supabase.userId
        val rows = if (owner == null) db.listens().since(0) else store.rows(owner).map { it.row() }
        return rows.takeIf { supabase.userId == owner }.orEmpty()
    }

    inner class Writer internal constructor() : ListenSink {
        private val events = Channel<OwnedListenWrite>(Channel.UNLIMITED)
        // ListenTracker has one active listen. Unknown updates after process restart are discarded, never re-owned.
        private var activeAt: Long? = null
        private var activeOwner: String? = null
        init {
            scope.launch {
                for ((owner, event) in events) try {
                    mutation.withLock {
                        when (event) {
                            is ListenWrite.New -> writeNew(owner, event.listen)
                            is ListenWrite.Heard -> if (owner == null) db.listens().update(event.startedAt, event.seconds, event.skipped)
                                else store.heard(owner, deviceId, event.startedAt, event.seconds.coerceAtLeast(0), event.skipped)
                        }
                    }
                } catch (e: CancellationException) { throw e } catch (e: Exception) { Log.w("AccountListening", "write failed: ${e.message}") }
            }
        }
        @Synchronized override fun write(event: ListenWrite?) {
            if (event == null) return
            when (event) {
                is ListenWrite.New -> { activeAt = event.listen.startedAt; activeOwner = supabase.userId }
                is ListenWrite.Heard -> if (event.startedAt != activeAt) return
            }
            events.trySend(OwnedListenWrite(activeOwner, event))
        }
        override fun write(events: List<ListenWrite>) = events.forEach(::write)
    }
    val writer = Writer()

    private suspend fun writeNew(owner: String?, e: ListenEntity) {
        if (owner == null) { db.listens().insert(e); return }
        val song = db.songs().get(e.songId)
        store.record(AccountListenEntity(owner, deviceId, e.startedAt, e.songId, e.secondsHeard.coerceAtLeast(0), e.skipped,
            song?.title.orEmpty(), song?.artist.orEmpty(), song?.durationSec ?: 0, song?.thumbnailUrl, pending = true))
    }

    /** Capture expectedUserId before launching UI work. Account clear never deletes guest rows or preferences. */
    suspend fun clear(expectedUserId: String?) = mutation.withLock {
        if (expectedUserId == null) db.listens().clear()
        else store.clear(expectedUserId, System.currentTimeMillis())
    }

    // ponytail: recovery is checked against this cache; concurrent-device spending needs server-authoritative validation.
    suspend fun recover(
        today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault(),
        expectedUserId: String? = supabase.userId,
    ): Boolean = mutation.withLock {
        val owner = expectedUserId ?: return@withLock false
        if (supabase.userId != owner || snapshot.value.loading || snapshot.value.userId != owner) return@withLock false
        try {
            val (rows, ledger) = store.snapshot(owner)
            val days = rows.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
                .filterValues { day -> day.sumOf { it.secondsHeard.toLong() } >= 30 }.keys
            val recovered = ledger.map { LocalDate.parse(it.date) }.toSet()
            val next = listeningStreak(days, recovered, today).recoverableDates.firstOrNull() ?: return@withLock false
            if (supabase.userId != owner) return@withLock false
            store.insertRecovery(AccountRecoveryEntity(owner, next.toString(), System.currentTimeMillis(), true))
            true
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            Log.w("AccountListening", "recovery failed: ${e.message}"); false
        }
    }

    /** Only call after explicit confirmation. Guest records remain intact; original keys make retries idempotent. */
    suspend fun importGuest(expectedUserId: String, recoveredDates: Set<LocalDate> = emptySet()): Boolean = mutation.withLock {
        if (supabase.userId != expectedUserId) return@withLock false
        try {
            val guest = db.listens().since(0)
            val ownerRows = guest.map { row ->
                val song = row.song
                AccountListenEntity(expectedUserId, deviceId, row.startedAt, row.songId, row.secondsHeard.coerceAtLeast(0), row.skipped,
                    song?.title.orEmpty(), song?.artist.orEmpty(), song?.durationSec ?: 0, song?.thumbnailUrl, true)
            }
            val today = LocalDate.now()
            val days = guest.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(ZoneId.systemDefault()).toLocalDate() }
                .filterValues { rows -> rows.sumOf { it.secondsHeard.toLong() } >= 30 }.keys
            val valid = listeningStreak(days, recoveredDates, today).recoveredDates
            requireOwner(expectedUserId)
            store.importGuest(expectedUserId, ownerRows, valid.map {
                AccountRecoveryEntity(expectedUserId, it.toString(), System.currentTimeMillis(), true)
            })
            true
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            Log.w("AccountListening", "import failed: ${e.message}"); false
        }
    }

    /** Pull starts from the full key each round, so updates to older listens are seen too. */
    suspend fun sync(expectedUserId: String) = syncMutex.withLock {
        val owner = expectedUserId
        requireOwner(owner)
        syncState(owner)
        for (batch in generateSequence { Unit }) {
            val rows = store.pending(owner, deviceId, PAGE_SIZE)
            if (rows.isEmpty()) break
            val metadata = rows.distinctBy { it.songId }.map { row ->
                JSONObject().put("id", row.songId).put("title", row.title).put("artist", row.artist)
                    .put("duration_sec", row.durationSec).put("thumbnail_url", safeThumbnail(row.thumbnailUrl))
            }
            supabase.insert("songs", JSONArray(metadata), owner)
            supabase.insert("rpc/merge_account_listens", JSONObject().put("entries", JSONArray(rows.map { row ->
                JSONObject().put("device_id", row.deviceId).put("started_at", row.startedAt).put("song_id", row.songId)
                    .put("seconds_heard", row.secondsHeard).put("skipped", row.skipped)
            })), owner)
            rows.forEach { store.acknowledge(owner, it.deviceId, it.startedAt, it.secondsHeard, it.skipped) }
        }
        store.recoveries(owner).filter { it.pending }.chunked(PAGE_SIZE).forEach { rows ->
            supabase.insert("rpc/merge_account_recoveries", JSONObject().put("entries", JSONArray(rows.map {
                JSONObject().put("date", it.date).put("recovered_at", it.recoveredAt)
            })), owner)
            rows.forEach { store.acknowledgeRecovery(owner, it.date, it.recoveredAt) }
        }
        var last: Pair<Long, String>? = null
        while (true) {
            val after = last?.let { (at, device) -> "&or=" + encode("(started_at.gt.$at,and(started_at.eq.$at,device_id.gt.\"${device.replace("\\", "\\\\").replace("\"", "\\\"")}\"))") }.orEmpty()
            val page = JSONArray(supabase.get("listens?select=user_id,device_id,started_at,song_id,seconds_heard,skipped&user_id=eq.${encode(owner)}&order=started_at.asc,device_id.asc&limit=$PAGE_SIZE$after", owner))
            if (page.length() == 0) break
            val remote = (0 until page.length()).map { page.getJSONObject(it) }
            val ids = remote.map { it.getString("song_id") }.filterNot { it.startsWith("local:") }.distinct()
            val meta = mutableMapOf<String, JSONObject>()
            ids.chunked(100).forEach { chunk ->
                val values = chunk.joinToString(",") { "\"${it.replace("\\", "\\\\").replace("\"", "\\\"")}\"" }
                val songs = JSONArray(supabase.get("songs?select=id,title,artist,duration_sec,thumbnail_url&id=in.${encode("($values)")}", owner))
                repeat(songs.length()) { val song = songs.getJSONObject(it); meta[song.getString("id")] = song }
            }
            val rows = remote.filterNot { it.getString("song_id").startsWith("local:") }.map { row ->
                require(row.getString("user_id") == owner)
                val id = row.getString("song_id")
                val song = meta[id]
                AccountListenEntity(owner, row.getString("device_id"), row.getLong("started_at"), id,
                    row.getInt("seconds_heard").coerceAtLeast(0), row.getBoolean("skipped"), song?.optString("title").orEmpty(),
                    song?.optString("artist").orEmpty(), song?.optLong("duration_sec") ?: 0, safeThumbnail(song?.optString("thumbnail_url")), false)
            }
            mutation.withLock { requireOwner(owner); store.merge(owner, 0, rows, emptyList()) }
            val end = remote.last()
            val cursor = end.getLong("started_at") to end.getString("device_id")
            check(cursor != last) { "Listening pagination did not advance" }
            last = cursor
        }
        var date: String? = null
        while (true) {
            val after = date?.let { "&date=gt.${encode(it)}" }.orEmpty()
            val page = JSONArray(supabase.get("listening_recoveries?select=user_id,date,recovered_at&user_id=eq.${encode(owner)}&order=date.asc&limit=$PAGE_SIZE$after", owner))
            if (page.length() == 0) break
            val recoveries = (0 until page.length()).map {
                val row = page.getJSONObject(it)
                require(row.getString("user_id") == owner)
                AccountRecoveryEntity(owner, LocalDate.parse(row.getString("date")).toString(), row.getLong("recovered_at"), false)
            }
            mutation.withLock { requireOwner(owner); store.merge(owner, 0, emptyList(), recoveries) }
            val next = recoveries.last().date
            check(next != date) { "Recovery pagination did not advance" }
            date = next
        }
        // A different device may have cleared while pages were fetched; apply its tombstone last too.
        syncState(owner)
    }

    private suspend fun syncState(owner: String) {
        val text = supabase.insert("rpc/merge_account_listening_state", JSONObject().put("cleared_before", store.clearedBefore(owner)), owner)
        val cutoff = JSONObject(text).getLong("cleared_before")
        mutation.withLock { requireOwner(owner); store.clear(owner, cutoff) }
    }
    private fun requireOwner(owner: String) { if (supabase.userId != owner) throw AuthError("Account changed") }
    private fun safeThumbnail(value: String?): String? = value?.takeIf { runCatching {
        java.net.URI(it).let { uri -> uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null }
    }.getOrDefault(false) }
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
    companion object { const val PAGE_SIZE = 500 }
}
