package com.utako.app.data.spotify

import com.utako.app.data.supabase.SessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Everything UtaKo reads from Spotify, ported from Auvalys 5.0 (feature 19): the web-player token from the user's
 * own sp_dc session cookie, the library (playlists + Liked Songs), playlist songs page by page, and the profile.
 * Spotify audio is never played; songs are matched to YouTube through the existing import flow.
 *
 * The cookie lives in [store] (encrypted, outside backup on the phone). The token is fetched by [tokenFetcher], which
 * on Android is a hidden WebView with the session cookie; a token fetch is single-flight and failures are remembered
 * for 60 s per account. Nothing here logs, and [SpotifyToken.toString] hides the token.
 */
class SpotifyAccount(
    http: OkHttpClient,
    private val store: SessionStore,
    private val tokenFetcher: suspend (String) -> SpotifyToken,
    private val scope: CoroutineScope,
    private val queriesFile: File? = null,
) {
    private val client = SpotifyClient(http, SpotifyLimits.LIBRARY)

    // ---------------------------------------------------------------- session (sp_dc only)

    private val sessionLock = Mutex()
    private val _connected = MutableStateFlow(runCatching { store.read() }.getOrNull()?.isNotBlank() == true)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    @Volatile private var cookieCache: String? = null

    @Volatile var accountKey: String? = null
        private set

    /** The stored cookie, or null (not connected, or the Keystore is busy right now). Never logged. */
    suspend fun cookie(): String? =
        cookieCache?.let { return it } ?: sessionLock.withLock {
            cookieCache?.let { return@withLock it }
            val value = withContext(Dispatchers.IO) { runCatching { store.read() }.getOrNull() }
            if (value.isNullOrBlank()) {
                _connected.value = false
                null
            } else {
                cookieCache = value
                accountKey = spotifyAccountKey(value)
                _connected.value = true
                value
            }
        }

    /** Stores a fresh sp_dc cookie. Returns false when it is malformed or could not be written. */
    suspend fun connect(spDc: String): Boolean {
        if (!validCookie(spDc)) return false
        val saved = sessionLock.withLock {
            withContext(Dispatchers.IO) { runCatching { store.write(spDc) }.isSuccess }
        }
        if (!saved) return false
        cookieCache = spDc
        accountKey = spotifyAccountKey(spDc)
        _connected.value = true
        forgetTokens()
        dropAccountData()
        _changes.value++
        return true
    }

    /** Forgets the cookie (store and memory) and every account cache. */
    suspend fun disconnect() {
        sessionLock.withLock {
            cookieCache = null
            accountKey = null
            withContext(Dispatchers.IO) {
                runCatching { store.write(null) }
                runCatching { queriesFile?.delete() }
            }
            _connected.value = false
        }
        forgetTokens()
        dropAccountData()
        learned = emptyMap()
        _changes.value++
    }

    // ---------------------------------------------------------------- tokens

    private class Cached(val token: SpotifyToken, val account: String)

    @Volatile private var bearer: Cached? = null

    @Volatile private var clientToken: Triple<String, String, Long>? = null // clientId, token, expiresAt

    @Volatile private var clientTokenRefusedAt = 0L

    private val fetchLock = Mutex()

    @Volatile private var fetch: Deferred<SpotifyToken>? = null

    /** (account, time, exception) of the last failed token fetch; not retried for 60 s for the same account. */
    @Volatile private var lastFailure: Triple<String, Long, SpotifyException>? = null

    /** A usable cached token for the current account, without starting anything. */
    fun cachedToken(): SpotifyToken? {
        val c = bearer ?: return null
        if (c.account != accountKey) return null
        return c.token.takeIf { it.expiresAtMs - System.currentTimeMillis() > 30_000 }
    }

    /** "Try again" buttons forget the remembered failure. */
    fun clearFailure() {
        lastFailure = null
    }

    /** Forgets tokens (a 401, a sign-out) and stops a fetch in progress. */
    fun forgetTokens() {
        bearer = null
        clientToken = null
        fetch?.cancel()
        fetch = null
    }

    /**
     * A web-player token for the signed-in account. One fetch at a time; callers that stop waiting leave it running.
     * Throws [SpotifySignInException].
     */
    suspend fun token(): SpotifyToken {
        cachedToken()?.let { return it }
        val cookie = cookie() ?: throw SpotifySignInException(
            if (_connected.value) SpotifyException.Failed("keystore") else SpotifyException.SignInExpired(),
        )
        val account = accountKey ?: spotifyAccountKey(cookie)
        lastFailure?.let { (acc, at, e) ->
            if (acc == account && e !is SpotifyException.Offline && System.currentTimeMillis() - at < 60_000) {
                throw SpotifySignInException(e)
            }
        }
        // never hot-loop: a token endpoint that refuses the cookie is retried at most once per fetch call
        val job = fetchLock.withLock {
            fetch?.takeIf { it.isActive } ?: scope.async(Dispatchers.Default) {
                var outcome = runCatching { tokenFetcher(cookie) }
                if (outcome.isFailure) {
                    val first = outcome.exceptionOrNull()
                    if (first is CancellationException) throw first
                    if (first !is SpotifyException.SignInExpired && first !is SpotifyException.Offline) {
                        // one more try once the web storage has been wiped by the failed attempt
                        outcome = runCatching { tokenFetcher(cookie) }
                    }
                }
                outcome.fold(
                    onSuccess = { token ->
                        bearer = Cached(token, account)
                        lastFailure = null
                        token
                    },
                    onFailure = { error ->
                        if (error is CancellationException) throw error
                        val e = when (error) {
                            is SpotifyException -> error
                            else -> SpotifyException.Failed("could not sign in", error)
                        }
                        lastFailure = Triple(account, System.currentTimeMillis(), e)
                        throw e
                    },
                )
            }.also { fetch = it }
        }
        return try {
            job.await()
        } catch (e: SpotifyException) {
            throw SpotifySignInException(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SpotifySignInException(SpotifyException.Failed("token", e))
        }
    }

    /** A client token for [clientId], best effort within 5 s; refused = bearer alone, asked again after 5 minutes. */
    private suspend fun clientTokenFor(clientId: String): String? {
        clientToken?.let { (id, t, exp) -> if (id == clientId && exp - System.currentTimeMillis() > 30_000) return t }
        if (System.currentTimeMillis() - clientTokenRefusedAt < 5 * 60_000L) return null
        val version = front()?.clientVersion ?: return null
        val device = UUID.randomUUID().toString().replace("-", "")
        val got = withTimeoutOrNull(5_000) {
            runCatching { client.clientToken(version, clientId, device, "14") }.getOrNull()
        }
        if (got == null) {
            clientTokenRefusedAt = System.currentTimeMillis()
            return null
        }
        clientToken = Triple(clientId, got.first, System.currentTimeMillis() + got.second * 1000)
        return got.first
    }

    // ---------------------------------------------------------------- web player page and query ids

    private var frontCache: Pair<Long, SpotifyWebPlayer.FrontPage>? = null
    private val frontLock = Mutex()

    private suspend fun front(): SpotifyWebPlayer.FrontPage? =
        frontLock.withLock {
            frontCache?.let { (at, f) -> if (System.currentTimeMillis() - at < 30 * 60_000L) return@withLock f }
            val html = runCatching { client.getPublic(SpotifyWebPlayer.FRONT_URL, mapOf("Accept-Language" to "en-US,en;q=0.8"), 4L * 1024 * 1024) }.getOrNull()
                ?: return@withLock frontCache?.second
            SpotifyWebPlayer.parseFront(html).also { frontCache = System.currentTimeMillis() to it }
        }

    @Volatile private var learned: Map<String, String> = loadLearned()

    @Volatile private var lastLearnAt = 0L
    private val learnLock = Mutex()

    private fun loadLearned(): Map<String, String> =
        runCatching {
            val f = queriesFile?.takeIf { it.isFile } ?: return emptyMap()
            val o = SpotifyParsers.parse(f.readText())
            o.keys().asSequence().mapNotNull { k -> o.optString(k).takeIf { it.isNotBlank() }?.let { k to it } }.toMap()
        }.getOrDefault(emptyMap())

    private fun hashOf(op: String): String? = learned[op] ?: SpotifyWebPlayer.BUILT_IN_QUERIES[op]

    /**
     * Learns the current query identifiers from the web player's bundles: at most once per 10 minutes (up to 8
     * bundles, 12 MB, 40 s). Returns true when something changed.
     */
    private suspend fun relearn(): Boolean =
        learnLock.withLock {
            if (System.currentTimeMillis() - lastLearnAt < 10 * 60_000L) return@withLock false
            lastLearnAt = System.currentTimeMillis()
            val before = learned
            runCatching {
                frontLock.withLock { frontCache = null }
                val f = front() ?: return@runCatching
                val main = f.scripts.firstOrNull { it.contains("/web-player.") }
                val mainJs = main?.let { runCatching { client.getPublic(it, maxBytes = 12L * 1024 * 1024) }.getOrNull() }
                val found = HashMap<String, String>()
                mainJs?.let { found += SpotifyWebPlayer.queryIds(it) }
                var budget = 12L * 1024 * 1024 - (mainJs?.length ?: 0)
                for (url in SpotifyWebPlayer.bundlesToRead(f, mainJs).filter { it != main }) {
                    if (budget <= 0) break
                    val js = runCatching { client.getPublic(url, maxBytes = budget) }.getOrNull() ?: continue
                    budget -= js.length
                    found += SpotifyWebPlayer.queryIds(js)
                }
                val useful = found.filterKeys { it in SpotifyWebPlayer.BUILT_IN_QUERIES.keys }
                if (useful.isNotEmpty()) {
                    learned = before + useful
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val file = queriesFile ?: return@runCatching
                            file.parentFile?.mkdirs()
                            val tmp = File(file.parentFile, "queries.tmp")
                            tmp.writeText(JSONObject(learned.toMap()).toString())
                            tmp.renameTo(file)
                        }
                    }
                }
            }
            learned != before
        }

    // ---------------------------------------------------------------- Pathfinder

    private suspend fun <T> query(
        op: String,
        variables: JSONObject,
        relearnOnChange: Boolean = true,
        read: (JSONObject) -> T,
    ): T {
        var unauthorized = 0
        var relearned = false
        while (true) {
            val token = token()
            val ct = clientTokenFor(token.clientId)
            val hash = hashOf(op) ?: throw SpotifyException.Changed("no id for $op")
            try {
                val root = client.query(token, ct, frontCache?.second?.clientVersion, op, hash, variables)
                return read(root)
            } catch (e: SpotifyException.Unauthorized) {
                unauthorized++
                forgetTokens()
                if (unauthorized >= 2) {
                    throw if (ct == null) SpotifyException.Changed("refused without client token") else SpotifyException.SignInExpired()
                }
            } catch (e: SpotifyException.Changed) {
                if (!relearnOnChange || relearned) throw e
                relearned = true
                if (!relearn()) {
                    val old = learned[op]
                    if (old != null && old != SpotifyWebPlayer.BUILT_IN_QUERIES[op]) {
                        learned = learned - op
                    } else {
                        throw e
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------- library

    private class LibraryCache(val account: String, val at: Long, val items: List<SpotifyPlaylistInfo>)

    @Volatile private var libraryCache: LibraryCache? = null

    /**
     * The user's playlists, Liked Songs first (pages of 50, at most 20 pages, real playlists only, no duplicates),
     * cached 5 minutes. [likedName] is the localised name of Liked Songs.
     */
    suspend fun playlists(likedName: String = "Liked Songs", force: Boolean = false): List<SpotifyPlaylistInfo> {
        val account = accountKey ?: run { cookie(); accountKey } ?: throw SpotifySignInException(SpotifyException.SignInExpired())
        libraryCache?.let { if (!force && it.account == account && System.currentTimeMillis() - it.at < 5 * 60_000L) return it.items }
        val out = LinkedHashMap<String, SpotifyPlaylistInfo>()
        var offset = 0
        for (page in 0 until 20) {
            val vars = JSONObject()
                .put("filters", JSONArray(listOf("Playlists")))
                .put("order", JSONObject.NULL)
                .put("textFilter", JSONObject.NULL)
                .put("features", JSONArray(listOf("LIKED_SONGS", "YOUR_EPISODES_V2")))
                .put("limit", 50)
                .put("offset", offset)
                .put("flatten", true)
                .put("folderUri", JSONObject.NULL)
                .put("includeFoldersWhenFlattening", true)
            val p = query("libraryV3", vars) { SpotifyParsers.playlists(it) }
            for (it in p.items) out.putIfAbsent(it.uri, it)
            offset += p.received
            if (p.received == 0 || (p.total != null && offset >= p.total)) break
        }
        val liked = SpotifyPlaylistInfo(SpotifyPlaylistInfo.LIKED_SONGS_URI, likedName, null, SpotifyPlaylistInfo.LIKED_SONGS_IMAGE)
        val items = listOf(liked) + out.values.filter { !it.isLikedSongs }
        if (accountKey == account) libraryCache = LibraryCache(account, System.currentTimeMillis(), items)
        return items
    }

    /** A playlist's songs page by page (100 per page, at most 50 pages = 5,000 songs). */
    fun tracks(uri: String): Flow<SpotifyTrackPage> =
        flow {
            var offset = 0
            for (page in 0 until 50) {
                val p =
                    if (uri == SpotifyPlaylistInfo.LIKED_SONGS_URI) {
                        query("fetchLibraryTracks", JSONObject().put("offset", offset).put("limit", 100)) { SpotifyParsers.likedPage(it) }
                    } else {
                        query(
                            "fetchPlaylist",
                            JSONObject()
                                .put("uri", uri)
                                .put("offset", offset)
                                .put("limit", 100)
                                .put("enableWatchFeedEntrypoint", false)
                                .put("includeEpisodeContentRatingsV2", false),
                        ) { SpotifyParsers.playlistPage(it) }
                    }
                emit(p)
                offset += p.received
                if (p.received == 0 || (p.total != null && offset >= p.total)) break
            }
        }

    // ---------------------------------------------------------------- profile

    private val _profile = MutableStateFlow<SpotifyProfile?>(null)
    val profile: StateFlow<SpotifyProfile?> = _profile.asStateFlow()

    private var profileFor: String? = null
    private var profileFailed: Pair<String, Long>? = null
    private var profileJob: Job? = null

    /** Loads the profile once each time the account becomes connected; a failure waits 10 minutes per account. */
    fun loadProfile() {
        val account = accountKey
        if (account == null) {
            scope.launch {
                cookie()
                loadProfile()
            }
            return
        }
        if (profileFor == account && _profile.value != null) return
        profileFailed?.let { (acc, at) -> if (acc == account && System.currentTimeMillis() - at < 10 * 60_000L) return }
        if (profileJob?.isActive == true) return
        profileJob = scope.launch {
            val p = runCatching { query("profileAttributes", JSONObject(), relearnOnChange = false) { SpotifyParsers.profile(it) } }
            if (accountKey != account) return@launch
            p.onSuccess {
                profileFor = account
                _profile.value = it
            }.onFailure {
                if (it is CancellationException) throw it
                profileFailed = account to System.currentTimeMillis()
            }
        }
    }

    // ---------------------------------------------------------------- changes

    private val _changes = MutableStateFlow(0)
    val changes: StateFlow<Int> = _changes.asStateFlow()

    private fun dropAccountData() {
        libraryCache = null
        _profile.value = null
        profileFor = null
        profileFailed = null
        lastFailure = null
    }

    companion object {
        /** A Spotify session cookie is an opaque ASCII token; rejects control characters and cookie separators. */
        fun validCookie(value: String): Boolean {
            if (value.length !in 8..4096) return false
            return value.all { it.code in 0x21..0x7E && it != ';' && it != ',' && it != ' ' }
        }
    }
}
