package com.utako.app.data.spotify

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

data class SpotifyTrack(
    val title: String,
    val artists: List<String>,
    val album: String? = null,
    val durationMs: Long? = null,
    val uri: String? = null,
    val albumUri: String? = null,
    val coverUrl: String? = null,
) { val artistLine: String get() = artists.joinToString(", ") }

data class SpotifyPlaylistInfo(
    val uri: String,
    val name: String,
    val owner: String? = null,
    val coverUrl: String? = null,
) {
    val id: String get() = uri.substringAfterLast(':')
    val isLikedSongs: Boolean get() = uri == LIKED_SONGS_URI
    companion object {
        const val LIKED_SONGS_URI = "spotify:collection:tracks"
        const val LIKED_SONGS_IMAGE = "https://misc.scdn.co/liked-songs/liked-songs-640.jpg"
    }
}

data class SpotifyPlaylistsPage(val items: List<SpotifyPlaylistInfo>, val total: Int?, val received: Int)
data class SpotifyTrackPage(
    val name: String? = null,
    val owner: String? = null,
    val coverUrl: String? = null,
    val total: Int? = null,
    val tracks: List<SpotifyTrack>,
    val skipped: Int = 0,
    val received: Int = tracks.size + skipped,
)
data class SpotifyProfile(val name: String?, val username: String?, val avatarUrl: String?)
data class SpotifyToken(val accessToken: String, val clientId: String, val expiresAtMs: Long) {
    override fun toString(): String = "SpotifyToken(clientId=$clientId, expiresAtMs=$expiresAtMs)"
}

sealed class SpotifyException(message: String, cause: Throwable? = null) : IOException(message, cause) {
    class Unauthorized : SpotifyException("unauthorized")
    class Busy : SpotifyException("busy")
    class Changed(message: String) : SpotifyException(message)
    class SignInExpired : SpotifyException("sign-in expired")
    class Offline(cause: Throwable? = null) : SpotifyException("offline", cause)
    class Failed(message: String, cause: Throwable? = null) : SpotifyException(message, cause)
}

class SpotifySignInException(val reason: SpotifyException) : IOException(reason.message, reason)

fun spotifyAccountKey(cookie: String): String =
    MessageDigest.getInstance("SHA-256").digest(cookie.toByteArray()).take(8).joinToString("") { "%02x".format(it) }
