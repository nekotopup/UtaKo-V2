package com.utako.app.data.youtube

import com.utako.app.data.source.Song
import com.utako.app.data.supabase.AuthError
import com.utako.app.data.supabase.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/** Read-only YouTube Music web session. Passwords and Data API v3 are never used. */
class YouTubeWebAccount(client: OkHttpClient, private val store: SessionStore) {
    data class Profile(val name: String, val email: String?, val photo: String?)
    private val http = client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    private val mutex = Mutex()
    private var saved = runCatching { store.read()?.let(::JSONObject) }.getOrNull()
    private val _profile = MutableStateFlow(saved?.optJSONObject("profile")?.let {
        Profile(it.getString("name"), it.optString("email").takeIf(String::isNotBlank), it.optString("photo").takeIf(String::isNotBlank))
    })
    val profile = _profile.asStateFlow()

    suspend fun connect(cookie: String) = mutex.withLock {
        val cookies = cookies(cookie)
        val html = request(Request.Builder().url(ORIGIN).header("Cookie", cookies))
        val version = Regex("\"INNERTUBE_CLIENT_VERSION\"\\s*:\\s*\"([0-9.]+)\"").find(html)?.groupValues?.get(1)
            ?: throw AuthError("YouTube Music changed its web client. Sign in again or update Utako.")
        val session = JSONObject().put("cookie", cookies).put("version", version)
        val menu = post(session, "account/account_menu", JSONObject())
        val header = objects(menu).mapNotNull { it.optJSONObject("activeAccountHeaderRenderer") }.firstOrNull()
            ?: throw AuthError("YouTube sign-in is not complete. Finish Google verification in the login window.")
        val name = text(header.optJSONObject("accountName")).takeIf(String::isNotBlank)
            ?: throw AuthError("YouTube did not return an account name.")
        val profile = Profile(name, text(header.optJSONObject("email")).takeIf(String::isNotBlank), thumbnail(header.optJSONObject("accountPhoto")))
        session.put("profile", JSONObject().put("name", profile.name).put("email", profile.email).put("photo", profile.photo))
        withContext(Dispatchers.IO) { store.write(session.toString()) }
        saved = session; _profile.value = profile
    }

    suspend fun disconnect() = mutex.withLock {
        withContext(Dispatchers.IO) { store.write(null) }
        saved = null; _profile.value = null
    }

    suspend fun playlists(): List<YouTubeAccount.Playlist> = mutex.withLock {
        val session = saved ?: throw AuthError("Connect your YouTube account first.")
        val rows = browse(session, "FEmusic_liked_playlists")
        val playlists = rows.mapNotNull { node ->
            val renderer = node.optJSONObject("musicTwoRowItemRenderer") ?: return@mapNotNull null
            val id = renderer.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")
                ?.takeIf { it.startsWith("VL") }?.removePrefix("VL") ?: return@mapNotNull null
            if (!PLAYLIST.matches(id)) return@mapNotNull null
            val title = text(renderer.optJSONObject("title"))
            if (title.isBlank()) return@mapNotNull null
            YouTubeAccount.Playlist(id, title, 0, thumbnail(renderer))
        }.distinctBy { it.id }
        listOf(YouTubeAccount.Playlist("LM", "Liked songs", 0, null)) + playlists.filter { it.id != "LM" }
    }

    suspend fun songs(id: String): List<Song> = mutex.withLock {
        require(PLAYLIST.matches(id)) { "Invalid YouTube playlist ID" }
        val session = saved ?: throw AuthError("Connect your YouTube account first.")
        browse(session, if (id == "LM") "FEmusic_liked_videos" else "VL$id").mapNotNull { node ->
            val row = node.optJSONObject("musicResponsiveListItemRenderer") ?: return@mapNotNull null
            val video = row.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf(String::isNotBlank)
                ?: row.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId") ?: return@mapNotNull null
            if (!VIDEO.matches(video)) return@mapNotNull null
            val columns = row.optJSONArray("flexColumns") ?: return@mapNotNull null
            fun column(index: Int) = text(columns.optJSONObject(index)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text"))
            val title = column(0).takeIf(String::isNotBlank) ?: return@mapNotNull null
            val duration = text(row.optJSONArray("fixedColumns")?.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.optJSONObject("text"))
                .takeIf { Regex("\\d{1,3}:\\d{2}(:\\d{2})?").matches(it) }?.split(':')?.fold(0) { total, part -> total * 60 + part.toInt() } ?: 0
            Song(video, title, column(1), duration.toLong(), thumbnail(row))
        }.distinctBy { it.id }
    }

    private suspend fun browse(session: JSONObject, id: String): List<JSONObject> {
        val rows = mutableListOf<JSONObject>()
        var continuation: String? = null
        // ponytail: 20 web pages per read; raise only with UI progress and cancellation for very large libraries.
        repeat(20) {
            val body = if (continuation == null) JSONObject().put("browseId", id) else JSONObject().put("continuation", continuation)
            val response = post(session, "browse", body)
            rows += objects(response).toList()
            continuation = objects(response).mapNotNull { node ->
                node.optJSONObject("nextContinuationData")?.optString("continuation")?.takeIf(String::isNotBlank)
                    ?: node.optJSONObject("continuationCommand")?.optString("token")?.takeIf(String::isNotBlank)
            }.firstOrNull()
            if (continuation == null) return rows
        }
        throw AuthError("This library exceeds 20 pages. Nothing was imported; import a smaller playlist.")
    }

    private suspend fun post(session: JSONObject, endpoint: String, body: JSONObject): JSONObject {
        val version = session.getString("version")
        val cookie = cookies(session.getString("cookie"))
        val values = cookie.split(';').associate { it.trim().split('=', limit = 2).let { pair -> pair[0] to pair[1] } }
        val sapisid = values["SAPISID"] ?: values.getValue("__Secure-3PAPISID")
        val timestamp = System.currentTimeMillis() / 1000
        val hash = MessageDigest.getInstance("SHA-1").digest("$timestamp $sapisid $ORIGIN".toByteArray()).joinToString("") { "%02x".format(it) }
        body.put("context", JSONObject().put("client", JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", version).put("hl", "en")))
        return JSONObject(request(Request.Builder().url("$ORIGIN/youtubei/v1/$endpoint?prettyPrint=false")
            .header("Cookie", cookie).header("Authorization", "SAPISIDHASH ${timestamp}_$hash")
            .header("Origin", ORIGIN).header("Referer", "$ORIGIN/").header("X-Goog-AuthUser", "0").header("X-Youtube-Client-Name", "67").header("X-Youtube-Client-Version", version)
            .post(body.toString().toRequestBody("application/json".toMediaType())))).also { response ->
                if (response.has("error") || objects(response).any { it.optString("key") == "logged_in" && it.optString("value") == "0" })
                    throw AuthError("YouTube web session expired or was refused. Reconnect your account.")
            }
    }

    private suspend fun request(builder: Request.Builder): String = withContext(Dispatchers.IO) {
        http.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw AuthError(when (response.code) {
                401, 403 -> "YouTube web session expired or was refused. Reconnect your account."
                else -> "YouTube Music request failed (HTTP ${response.code}). Try again."
            })
            val body = response.body ?: throw AuthError("YouTube Music returned no data.")
            val source = body.source()
            if (source.request(8L * 1024 * 1024 + 1)) throw AuthError("YouTube Music response is too large.")
            source.readUtf8()
        }
    }

    companion object {
        const val ORIGIN = "https://music.youtube.com"
        private val VIDEO = Regex("[A-Za-z0-9_-]{11}")
        private val PLAYLIST = Regex("[A-Za-z0-9_-]{2,160}")
        fun cookies(value: String): String {
            require(value.length in 1..16384 && value.none { it.isISOControl() }) { "Invalid YouTube session cookie" }
            val pairs = value.split(';').map { it.trim().split('=', limit = 2) }
            require(pairs.all { it.size == 2 && Regex("[A-Za-z0-9_-]+").matches(it[0]) && it[1].isNotEmpty() }) { "Invalid YouTube session cookie" }
            require(pairs.any { it[0] == "SAPISID" || it[0] == "__Secure-3PAPISID" }) { "YouTube sign-in is not complete" }
            return pairs.joinToString("; ") { "${it[0]}=${it[1]}" }
        }
        private fun objects(root: Any): Sequence<JSONObject> = sequence {
            val pending = java.util.ArrayDeque<Any>(); pending.add(root)
            var count = 0
            while (pending.isNotEmpty()) {
                check(++count <= 100000) { "YouTube response is too complex" }
                when (val node = pending.removeFirst()) {
                    is JSONObject -> { yield(node); node.keys().forEach { key -> node.opt(key)?.takeIf { it is JSONObject || it is JSONArray }?.let(pending::add) } }
                    is JSONArray -> for (i in 0 until node.length()) node.opt(i)?.takeIf { it is JSONObject || it is JSONArray }?.let(pending::add)
                }
            }
        }
        private fun text(node: JSONObject?): String = node?.optString("simpleText")?.takeIf(String::isNotBlank)
            ?: node?.optJSONArray("runs")?.let { runs -> (0 until runs.length()).joinToString("") { runs.optJSONObject(it)?.optString("text").orEmpty() } }.orEmpty()
        private fun thumbnail(node: JSONObject?): String? = node?.let { objects(it).mapNotNull { image -> image.optJSONArray("thumbnails") }
            .flatMap { images -> (0 until images.length()).asSequence().mapNotNull { i -> images.optJSONObject(i)?.optString("url") } }
            .filter { url -> runCatching { java.net.URI(url).let { uri -> uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.userInfo == null } }.getOrDefault(false) }.lastOrNull() }
    }
}
