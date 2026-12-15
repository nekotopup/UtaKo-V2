package com.utako.app.data.youtube

import com.utako.app.data.source.Song
import com.utako.app.data.supabase.AuthError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

/** Reads the channel and playlists with Google's provider token from the shared Supabase sign-in. */
class YouTubeAccount(
    private val client: OkHttpClient,
    private val accessToken: () -> String?,
) {
    // ponytail: Google token expiry requires sign-in again; add server-side refresh for unattended long-term access.
    private suspend fun api(path: String): JSONObject = withContext(Dispatchers.IO) {
        val token = accessToken() ?: throw AuthError("Sign in with Google again to renew YouTube access.")
        client.newCall(Request.Builder().url("https://www.googleapis.com/youtube/v3/$path")
            .header("Authorization", "Bearer $token").build()).execute().use { r ->
            if (!r.isSuccessful) throw AuthError(when (r.code) {
                401 -> "YouTube access expired. Sign in with Google again."
                403 -> "YouTube access denied. Allow read-only YouTube access when signing in; check that YouTube Data API v3 is enabled."
                else -> "Couldn't load YouTube data (HTTP ${r.code}). Try again."
            })
            JSONObject(r.body?.string().orEmpty())
        }
    }

    data class Profile(val id: String, val name: String, val avatarUrl: String?, val handle: String? = null)

    /** Channel identity returned for this OAuth account, not Google's profile picture. */
    suspend fun profile(): Profile? {
        val channel = api("channels?part=snippet&mine=true&maxResults=1")
            .optJSONArray("items")?.optJSONObject(0) ?: return null
        val snippet = channel.optJSONObject("snippet") ?: return null
        val thumbnails = snippet.optJSONObject("thumbnails")
        val avatar = listOf("high", "medium", "default").firstNotNullOfOrNull { size ->
            thumbnails?.optJSONObject(size)?.optString("url")?.takeIf { value ->
                runCatching { java.net.URI(value).let { it.scheme == "https" && !it.host.isNullOrBlank() && it.userInfo == null } }.getOrDefault(false)
            }
        }
        val handle = snippet.optString("customUrl").trim().takeIf { it.startsWith('@') && it.length > 1 }
        return Profile(channel.getString("id"), snippet.optString("title"), avatar, handle)
    }

    data class Playlist(val id: String, val name: String, val songs: Int, val cover: String?)

    /** The account's own playlists, in the order YouTube returns them. */
    suspend fun playlists(): List<Playlist> {
        val out = mutableListOf<Playlist>()
        var page: String? = null
        repeat(5) {
            val o = api("playlists?part=snippet,contentDetails&mine=true&maxResults=50" + (page?.let { "&pageToken=$it" } ?: ""))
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

    /** One playlist's available songs, in its order. */
    suspend fun songs(playlistId: String): List<Song> {
        val out = mutableListOf<Song>()
        var page: String? = null
        repeat(10) {
            val o = api("playlistItems?part=snippet,contentDetails&playlistId=${java.net.URLEncoder.encode(playlistId, "UTF-8")}&maxResults=50" + (page?.let { "&pageToken=$it" } ?: ""))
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

    private fun org.json.JSONArray.asObjects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }

    companion object {
        const val SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
    }
}
