package com.utako.app.data

import com.utako.app.data.db.HistoryDao
import com.utako.app.data.db.PlaylistDao
import com.utako.app.data.db.SongDao
import com.utako.app.data.source.PageLink
import com.utako.app.data.source.SearchType
import kotlinx.coroutines.flow.first

/** An artist picked on the first-launch screen. [url] is blank when it was picked offline and not looked up yet. */
data class PickedArtist(val name: String, val url: String, val thumbnailUrl: String?) {
    val link get() = PageLink(SearchType.ARTISTS, url, name, "", thumbnailUrl)
    /** Same artist, whether picked from the starter list (name only) or from a search (with its page). */
    val key get() = name.trim().lowercase()
}

const val MIN_ARTISTS = 3

/** The list that comes with the app. Not based on the listener; mixes pop, rock, Indonesian and Japanese music. */
val STARTER_ARTISTS = listOf(
    "Taylor Swift", "Tulus", "Coldplay", "YOASOBI", "Billie Eilish", "Raisa", "Radiohead", "Bad Bunny", "Hindia",
    "Dua Lipa", "The Weeknd", "Nadin Amizah", "Ed Sheeran", "Bruno Mars", "Queen",
)

/**
 * Fresh when nothing has been played, saved or made yet. The seen flag in Settings already keeps updates from showing
 * the first-launch pages, while a fresh install or cleared data starts with an empty database and no flag.
 */
suspend fun isFreshInstall(history: HistoryDao, songs: SongDao, playlists: PlaylistDao): Boolean =
    history.observeRecent().first().isEmpty() && songs.savedCount() == 0 && playlists.observePlaylists().first().isEmpty()
