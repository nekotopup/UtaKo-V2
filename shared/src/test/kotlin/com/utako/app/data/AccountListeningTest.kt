package com.utako.app.data

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.utako.app.data.db.*
import com.utako.app.data.supabase.*
import com.utako.app.player.ListenWrite
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AccountListeningTest {
    private lateinit var db: AppDatabase
    private lateinit var server: MockWebServer
    private lateinit var api: Supabase
    private lateinit var account: AccountListening
    private lateinit var scope: CoroutineScope
    private val remote = ConcurrentHashMap<String, JSONObject>()
    private val ledger = ConcurrentHashMap<String, JSONObject>()
    private var fail = false
    private var cutoff = 0L
    private val uploads = mutableListOf<String>()

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder<AppDatabase>(factory = { AppDatabase_Impl() })
            .setDriver(BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (fail) return MockResponse().setResponseCode(503).setBody("offline")
                val path = request.requestUrl!!.encodedPath
                val text = request.body.readUtf8()
                val body = text.takeIf { it.startsWith("{") }?.let(::JSONObject)
                return MockResponse().setBody(when (path) {
                    "/rest/v1/rpc/merge_account_listening_state" -> {
                        cutoff = maxOf(cutoff, body!!.getLong("cleared_before"))
                        remote.entries.removeIf { it.value.getLong("started_at") <= cutoff }
                        ledger.entries.removeIf { it.value.getLong("recovered_at") <= cutoff }
                        JSONObject().put("cleared_before", cutoff).toString()
                    }
                    "/rest/v1/songs" -> if (request.method == "GET") """[{"id":"song","title":"Song title","artist":"Artist","duration_sec":180,"thumbnail_url":"https://example.invalid/cover"}]""" else "[]"
                    "/rest/v1/rpc/merge_account_listens" -> {
                        val entries = body!!.getJSONArray("entries")
                        repeat(entries.length()) {
                            val row = entries.getJSONObject(it)
                            synchronized(uploads) { uploads += row.getString("device_id") }
                            val key = row.getString("device_id") + ":" + row.getLong("started_at")
                            if (row.getLong("started_at") > cutoff) {
                                val old = remote[key]
                                if (old == null || row.getInt("seconds_heard") >= old.getInt("seconds_heard"))
                                    remote[key] = row.put("user_id", "a")
                            }
                        }
                        "null"
                    }
                    "/rest/v1/rpc/merge_account_recoveries" -> {
                        val entries = body!!.getJSONArray("entries")
                        repeat(entries.length()) {
                            val row = entries.getJSONObject(it)
                            ledger.putIfAbsent(row.getString("date"), row.put("user_id", "a"))
                        }
                        "null"
                    }
                    "/rest/v1/listens" -> {
                        val query = request.requestUrl!!.queryParameter("or")
                        // Small pages deliberately exercise deterministic full-key pagination at equal timestamps.
                        val sorted = remote.values.sortedWith(compareBy({ it.getLong("started_at") }, { it.getString("device_id") }))
                        val after = query?.let {
                            val at = Regex("started_at.gt.([0-9]+)").find(it)!!.groupValues[1].toLong()
                            val device = it.substringAfter("device_id.gt.\"").substringBefore('"')
                            at to device
                        }
                        JSONArray(sorted.filter { after == null || it.getLong("started_at") > after.first ||
                            (it.getLong("started_at") == after.first && it.getString("device_id") > after.second) }.take(1)).toString()
                    }
                    "/rest/v1/listening_recoveries" -> {
                        val after = request.requestUrl!!.queryParameter("date")?.removePrefix("gt.")
                        JSONArray(ledger.values.sortedBy { it.getString("date") }.filter { after == null || it.getString("date") > after }).toString()
                    }
                    else -> "[]"
                })
            }
        }
        api = Supabase(OkHttpClient(), server.url("/").toString().removeSuffix("/"), "test", MemorySessionStore(session("a")))
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        account = AccountListening(api, db, "this-device", scope)
    }
    @After fun close() { scope.cancel(); db.close(); server.shutdown() }
    private fun session(owner: String) = """{"access_token":"$owner-token","refresh_token":"refresh","expires_at":4102444800000,"user":{"id":"$owner"}}"""
    private fun row(owner: String, device: String, at: Long, seconds: Int = 30, pending: Boolean = true, song: String = "song") =
        AccountListenEntity(owner, device, at, song, seconds, false, "Song title", "Artist", 180, null, pending)
    private fun remote(device: String, at: Long, seconds: Int = 30) = JSONObject()
        .put("user_id", "a").put("device_id", device).put("started_at", at).put("song_id", "song").put("seconds_heard", seconds).put("skipped", false)

    @Test fun accountRowsNeverClaimLegacyGuestAndExplicitImportIsIdempotent() = runBlocking {
        db.listens().insert(ListenEntity(10, "song", 40))
        db.accountListening().record(row("b", "other", 10))
        val loaded = withTimeout(5000) { account.snapshot.first { it.userId == "a" && it.ready } }
        assertTrue(loaded.rows.isEmpty())
        assertTrue(account.importGuest("a")); assertTrue(account.importGuest("a"))
        assertEquals(1, db.accountListening().rows("a").size)
        assertEquals(1, db.accountListening().rows("b").size)
        assertEquals(1, db.listens().since(0).size)
        db.listens().update(10, 75, false)
        assertTrue(account.importGuest("a"))
        assertEquals(75, db.accountListening().rows("a").single().secondsHeard)
        api.signOut()
        assertNull(account.snapshot.value.userId)
        assertTrue(account.snapshot.value.rows.isEmpty())
        withTimeout(5000) { account.snapshot.first { it.userId == null && it.ready && it.rows.size == 1 } }
        assertFalse(account.importGuest("a"))
    }

    @Test fun twoSignedInAccountsReadOnlyTheirOwnCachedHistory() = runBlocking {
        db.accountListening().record(row("a", "this-device", 10, 31))
        db.accountListening().record(row("b", "this-device", 10, 72))
        val otherApi = Supabase(OkHttpClient(), server.url("/").toString().removeSuffix("/"), "test", MemorySessionStore(session("b")))
        val other = AccountListening(otherApi, db, "this-device", scope)
        assertEquals(31, withTimeout(5000) { account.snapshot.first { it.ready && it.rows.isNotEmpty() } }.rows.single().secondsHeard)
        assertEquals(72, withTimeout(5000) { other.snapshot.first { it.ready && it.rows.isNotEmpty() } }.rows.single().secondsHeard)
        assertEquals(72, other.dao.since(0).single().secondsHeard)
        account.clear("a")
        assertEquals(72, other.dao.since(0).single().secondsHeard)
        assertTrue(db.accountListening().rows("a").isEmpty())
        assertFalse(other.importGuest("a"))
    }

    @Test fun sameTimestampTwoDevicesRepeatedSyncAndUpdatedSecondsDoNotDuplicate() = runBlocking {
        db.accountListening().record(row("a", "this-device", 10, 10))
        remote["other:10"] = remote("other", 10, 70)
        account.sync("a"); account.sync("a")
        assertEquals(2, db.accountListening().rows("a").size)
        assertEquals(2, remote.size)
        assertEquals("Song title", db.accountListening().rows("a").first().title)
        assertEquals(listOf("this-device"), uploads)
        db.accountListening().heard("a", "this-device", 10, 50, false)
        account.sync("a")
        assertEquals(50, remote["this-device:10"]!!.getInt("seconds_heard"))
        assertEquals(listOf("this-device", "this-device"), uploads)
        // Lower remote data cannot reduce cached heard seconds.
        db.accountListening().merge("a", 0, listOf(row("a", "this-device", 10, 1, false)), emptyList())
        assertEquals(50, db.accountListening().rows("a").first { it.deviceId == "this-device" }.secondsHeard)
    }

    @Test fun failureRetainsDurablePendingHistoryAndLocalPathsNeverUpload() = runBlocking {
        db.accountListening().record(row("a", "this-device", 10))
        db.accountListening().record(row("a", "this-device", 20, song = "local:/private/music.flac"))
        fail = true
        try { account.sync("a"); fail("Expected sync failure") } catch (_: AuthError) { }
        assertEquals(2, db.accountListening().rows("a").size)
        assertEquals(1, db.accountListening().pending("a", "this-device", 500).size)
        fail = false
        account.sync("a")
        assertEquals(1, remote.size)
        assertFalse(remote.values.any { it.getString("song_id").startsWith("local:") })
    }

    @Test fun recoverySyncIsScopedIdempotentAndClearCannotResurrect() = runBlocking {
        val today = LocalDate.of(2026, 12, 10)
        val zone = ZoneId.of("UTC")
        val at = today.minusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
        db.accountListening().record(row("a", "this-device", at))
        withTimeout(5000) { account.snapshot.first { it.ready && it.rows.size == 1 } }
        assertTrue(account.recover(today, zone, "a"))
        assertFalse(account.recover(today, zone, "b"))
        account.sync("a"); account.sync("a")
        assertEquals(1, ledger.size)
        assertEquals(setOf(today.minusDays(1)), withTimeout(5000) { account.snapshot.first { it.recoveryDates.isNotEmpty() } }.recoveryDates)
        db.listens().insert(ListenEntity(at, "guest", 31))
        account.clear("a")
        account.sync("a")
        // An offline device carrying an old row cannot restore history after clear.
        db.accountListening().merge("a", 0, listOf(row("a", "offline", at, 90, false)), emptyList())
        assertTrue(db.accountListening().rows("a").isEmpty())
        assertTrue(db.accountListening().recoveries("a").isEmpty())
        assertEquals(1, db.listens().since(0).size)
        assertTrue(remote.isEmpty())
        assertTrue(ledger.isEmpty())
    }

    @Test fun playbackOwnershipCapturedBeforeQueueSurvivesSignOutAndClearDoesNotReinsert() = runBlocking {
        account.writer.write(ListenWrite.New(ListenEntity(10, "song", 1)))
        api.signOut()
        account.writer.write(ListenWrite.Heard(10, 42, false))
        withTimeout(5000) { db.accountListening().observeRows("a").first { it.singleOrNull()?.secondsHeard == 42 } }
        assertTrue(db.listens().since(0).isEmpty())
        account.clear("a")
        account.writer.write(ListenWrite.Heard(10, 60, false))
        account.writer.write(ListenWrite.New(ListenEntity(System.currentTimeMillis() + 100, "guest", 1)))
        withTimeout(5000) { db.listens().observeAny().first { it } }
        assertTrue(db.accountListening().rows("a").isEmpty())
        assertFalse(account.recover(expectedUserId = "a"))
    }

    @Test fun expectedIdentityRejectsSwitchedSessionAndRefreshCannotSignBackIn() = runBlocking {
        api.signOut()
        try { api.get("listens", "a"); fail("Expected identity rejection") } catch (_: AuthError) { }
        assertEquals(0, server.requestCount)
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                entered.countDown(); check(release.await(5, TimeUnit.SECONDS))
                return MockResponse().setBody("""{"access_token":"renewed","refresh_token":"r","expires_in":3600,"user":{"id":"a"}}""")
            }
        }
        val expired = Supabase(OkHttpClient(), server.url("/").toString().removeSuffix("/"), "test",
            MemorySessionStore(session("a").replace("4102444800000", "0")))
        val refresh = async(Dispatchers.IO) { expired.accessToken() }
        assertTrue(entered.await(5, TimeUnit.SECONDS))
        expired.signOut(); release.countDown()
        assertNull(refresh.await())
        assertNull(expired.userIdFlow.value)
    }

    @Test fun versionTenMigrationKeepsGuestRowsUnowned() = runBlocking {
        val file = java.io.File.createTempFile("account-listening", ".db").also { it.deleteOnExit() }
        fun open() = Room.databaseBuilder<AppDatabase>(file.path, factory = { AppDatabase_Impl() })
            .setDriver(BundledSQLiteDriver()).addMigrations(*AppDatabase.driverMigrations()).setQueryCoroutineContext(Dispatchers.IO).build()
        open().apply { listens().insert(ListenEntity(10, "guest", 44)); close() }
        BundledSQLiteDriver().open(file.path).use { connection ->
            listOf("account_listens", "account_recoveries", "account_listening_state").forEach { table ->
                connection.prepare("DROP TABLE $table").use { it.step() }
            }
            connection.prepare("PRAGMA user_version = 10").use { it.step() }
        }
        open().apply {
            assertEquals(44, listens().since(0).single().secondsHeard)
            assertTrue(accountListening().rows("a").isEmpty())
            close()
        }
        Unit
    }
}
