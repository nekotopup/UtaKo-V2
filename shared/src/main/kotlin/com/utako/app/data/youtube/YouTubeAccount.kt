package com.utako.app.data.youtube

import com.utako.app.data.source.Song
import com.utako.app.data.supabase.SessionStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/**
 * The listener's own YouTube playlists, with their permission, through Google's OAuth and the YouTube Data API.
 * Nothing here reads private watch history: only the playlists the account itself made.
 *
 * [clientId] is an OAuth client for an installed app (Google Cloud → Credentials → OAuth client → Android, with this
 * app's package and signing certificate). Such a client has no secret to ship: the code is exchanged with the client
 * id and the PKCE verifier alone. [redirect] is the reverse of the client id followed by ":/oauth2redirect", which
 * Android sends back to the app (see the manifest's intent filter).
 */
class YouTubeAccount(
    private val client: OkHttpClient,
    private val clientId: String,
    private val redirect: String,
    private val store: SessionStore,
    private val log: (String) -> Unit = {},
) {
    val configured: Boolean get() = clientId.isNotBlank() && redirect.isNotBlank()

    private class Tokens(val access: String, val refresh: String?, val expiresAt: Long)

    private var tokens: Tokens? = runCatching {
        store.read()?.let { JSONObject(it) }?.let { o ->
            Tokens(o.getString("access"), o.optString("refresh").takeIf { it.isNotBlank() }, o.getLong("expires"))
        }
    }.getOrNull()
    /** Kept on disk too: the browser may outlive this app's process during the sign-in. */
    private var verifier: String? = runCatching { store.read()?.let { JSONObject(it).optString("verifier") }?.takeIf { it.isNotBlank() } }.getOrNull()

    val connected: Boolean get() = tokens != null

    /** The page to open; the answer comes back through the app's redirect. */
    fun signInUrl(): String {
        val v = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(48).also(SecureRandom()::nextBytes))
        verifier = v
        writeStore()
        return "https://accounts.google.com/o/oauth2/v2/auth?" + listOf(
            "client_id" to clientId, "redirect_uri" to redirect, "response_type" to "code",
            "scope" to "https://www.googleapis.com/auth/youtube.readonly", "access_type" to "offline", "prompt" to "consent",
            "code_challenge" to challenge(v), "code_challenge_method" to "S256",
        ).joinToString("&") { (k, v2) -> "$k=${java.net.URLEncoder.encode(v2, "UTF-8")}" }
    }

    /** The answer Google sent back to [redirect]; false when it was an error or not this sign-in. */
    suspend fun finish(answer: String): Boolean {
        val params = com.utako.app.data.supabase.UriQuery.of(answer)
        val code = params["code"] ?: run { log("youtube: ${params["error"] ?: "no code"}"); return false }
        val v = verifier ?: return false
        verifier = null
        return exchange(FormBody.Builder().add("grant_type", "authorization_code").add("code", code)
            .add("redirect_uri", redirect).add("client_id", clientId).add("code_verifier", v))
    }

    fun disconnect() {
        val refresh = tokens?.refresh
        tokens = null
        verifier = null
        store.write(null)
        if (refresh == null) return
        // asks Google to forget it, so the next connect shows the consent page again
        runCatching {
            client.newCall(Request.Builder().url("https://oauth2.googleapis.com/revoke")
                .post(FormBody.Builder().add("token", refresh).build()).build()).execute().close()
        }
    }

    private fun writeStore() {
        val t = tokens
        store.write(JSONObject().apply {
            if (t != null) put("access", t.access).put("refresh", t.refresh).put("expires", t.expiresAt)
            verifier?.let { put("verifier", it) }
        }.takeIf { it.length() > 0 }?.toString())
    }

    /** Called by whatever shows the account page, to make the app pick this connection up: the YouTube API needs its token. */
    var onToken: (String) -> Unit = {}

    private suspend fun exchange(form: FormBody.Builder): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            client.newCall(Request.Builder().url("https://oauth2.googleapis.com/token").post(form.build()).build()).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) { log("youtube token: $text"); return@use false }
                val o = JSONObject(text)
                tokens = Tokens(o.getString("access_token"), o.optString("refresh_token").takeIf { it.isNotBlank() },
                    System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000)
                writeStore()
                onToken(tokens!!.access)
                true
            }
        }.getOrElse { log("youtube token: ${it.message}"); false }
    }

    private suspend fun access(): String? = withContext(Dispatchers.IO) {
        val t = tokens ?: return@withContext null
        if (System.currentTimeMillis() < t.expiresAt - 60_000) return@withContext t.access
        val refresh = t.refresh ?: return@withContext null
        if (!exchange(FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", refresh).add("client_id", clientId))) return@withContext null
        tokens?.access
    }

    private suspend fun api(path: String): JSONObject? = withContext(Dispatchers.IO) {
        val token = access() ?: return@withContext null
        runCatching {
            client.newCall(Request.Builder().url("https://www.googleapis.com/youtube/v3/$path")
                .header("Authorization", "Bearer $token").build()).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (!r.isSuccessful) { log("youtube api: ${r.code} $text"); null } else JSONObject(text)
            }
        }.getOrNull()
    }

    data class Playlist(val id: String, val name: String, val songs: Int, val cover: String?)

    /** The account's own playlists, newest activity first as YouTube lists them. */
    suspend fun playlists(): List<Playlist> {
        val out = mutableListOf<Playlist>()
        var page: String? = null
        repeat(5) {
            val o = api("playlists?part=snippet,contentDetails&mine=true&maxResults=50" + (page?.let { "&pageToken=$it" } ?: "")) ?: return out
            o.optJSONArray("items")?.asObjects()?.forEach { p ->
                out += Playlist(
                    p.getString("id"), p.optJSONObject("snippet")?.optString("title").orEmpty(),
                    p.optJSONObject("contentDetails")?.optInt("itemCount") ?: 0,
                    p.optJSONObject("snippet")?.optJSONObject("thumbnails")?.optJSONObject("medium")?.optString("url"),
                )
            }
            page = o.optString("nextPageToken").takeIf { it.isNotBlank() } ?: return out
        }
        return out
    }

    /** One playlist's songs, in its order, as the app's own [Song]. Videos past 20 minutes and live ones are left out. */
    suspend fun songs(playlistId: String): List<Song> {
        val out = mutableListOf<Song>()
        var page: String? = null
        repeat(10) {
            val o = api("playlistItems?part=snippet,contentDetails&playlistId=$playlistId&maxResults=50" + (page?.let { "&pageToken=$it" } ?: "")) ?: return out
            o.optJSONArray("items")?.asObjects()?.forEach { item ->
                val sn = item.optJSONObject("snippet") ?: return@forEach
                val id = sn.optJSONObject("resourceId")?.optString("videoId").orEmpty()
                if (id.isBlank()) return@forEach
                out += Song(id, sn.optString("title"), sn.optString("videoOwnerChannelTitle").ifBlank { sn.optString("channelTitle") },
                    0L, sn.optJSONObject("thumbnails")?.optJSONObject("medium")?.optString("url"))
            }
            page = o.optString("nextPageToken").takeIf { it.isNotBlank() } ?: return out
        }
        return out
    }

    private fun challenge(v: String) =
        Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(v.toByteArray(Charsets.US_ASCII)))

    private fun org.json.JSONArray.asObjects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
}
