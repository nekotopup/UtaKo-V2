package com.utako.app.ui.spotify

import com.utako.app.data.spotify.SpotifyException

/** What went wrong reading Spotify, in words the screens show. */
data class SpotifyProblem(val title: String, val message: String? = null, val expired: Boolean = false) {
    companion object {
        val EXPIRED = SpotifyProblem("Spotify sign-in expired", expired = true)
        val OFFLINE = SpotifyProblem("No connection", "Check your connection, then try again.")
        val BUSY = SpotifyProblem("Spotify is busy", "Wait a moment, then try again.")
        val CHANGED = SpotifyProblem("Spotify changed its service", "Try again later; Utako relearns it on its own.")

        fun of(e: Exception): SpotifyProblem = when (e) {
            is SpotifyException.SignInExpired -> EXPIRED
            is SpotifyException.Offline -> OFFLINE
            is SpotifyException.Busy -> BUSY
            is SpotifyException.Changed -> CHANGED
            else -> SpotifyProblem("Couldn't load", "Check your connection, then try again.")
        }
    }
}
