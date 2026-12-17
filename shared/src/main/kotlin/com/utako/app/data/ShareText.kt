package com.utako.app.data

import com.utako.app.data.source.Song
import com.utako.app.data.source.isLocal

/** The words used when a song or playlist is sent as text, and reading them back in Utako. */
object ShareText {
    private const val NO_LINK = "(a file on my phone, no link)"
    private val header = Regex("^(.+) · \\d+ songs?, shared from Utako$")
    private val idIn = Regex("(?:youtu\\.be/|[?&]v=|/shorts/)([A-Za-z0-9_-]{11})")
    /** Our own song page: c21.utako.biz.id/<id>. Old messages still hold YouTube links, so both are read. */
    private val ourLink = Regex("c21\\.utako\\.biz\\.id/([A-Za-z0-9_-]{11})")

    /** The song's page on the web, which opens it here when Utako is installed. */
    fun link(song: Song) = "https://c21.utako.biz.id/${song.id}"

    /**
     * A playlist's page on the web: its name and the YouTube ids in order. The page can play it in a browser
     * and the Discord bot reads the same link, so no account or database row is needed to share it.
     */
    fun playlistLink(name: String, songs: List<Song>): String? {
        val ids = songs.filterNot { it.isLocal }.map { it.id }.distinct().take(100)
        if (ids.isEmpty()) return null
        return "https://c21.utako.biz.id/playlist/?name=${java.net.URLEncoder.encode(name, "UTF-8").replace("+", "%20")}&s=${ids.joinToString(",")}"
    }

    fun song(song: Song) = "${line(song)}\n${link(song)}"

    fun playlist(name: String, songs: List<Song>) = buildString {
        append("$name · ${songs.size} ${if (songs.size == 1) "song" else "songs"}, shared from Utako\n")
        playlistLink(name, songs)?.let { append("\n$it\n") }
        // numbered, so a message WhatsApp cuts short shows how far it got; no "https://" to fit more (c21.utako.biz.id/… stays tappable)
        songs.forEachIndexed { i, s -> append("\n${i + 1}. ${line(s)}\n${if (s.isLocal) NO_LINK else link(s).removePrefix("https://")}") }
    }

    private fun line(s: Song) = if (s.artist.isBlank()) s.title else "${s.title} – ${s.artist}"

    /** What a shared message holds: the playlist name if it had one, the songs, and how many were files on their phone. */
    data class Shared(val name: String?, val songs: List<Song>, val phoneFiles: Int) {
        /** The name the import starts with: the playlist's, else the song's when it is one song. */
        val title get() = name ?: songs.singleOrNull()?.title ?: "Shared songs"
    }

    /**
     * Reads a message made by [song] or [playlist]: each link with the song name on the line above it.
     * Links with no name above them (a bare link) are skipped; null when nothing was found.
     */
    fun read(text: String): Shared? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val name = lines.firstOrNull()?.let { header.find(it)?.groupValues?.get(1) }
        val songs = mutableListOf<Song>()
        var files = 0
        lines.forEachIndexed { i, l ->
            val above = lines.getOrNull(i - 1)?.takeIf { i > 0 && idIn.find(it) == null && ourLink.find(it) == null && it != NO_LINK && header.find(it) == null }
            if (l == NO_LINK) { if (above != null) files++; return@forEachIndexed }
            val id = (ourLink.find(l) ?: idIn.find(l))?.groupValues?.get(1) ?: return@forEachIndexed
            if (above == null || songs.any { it.id == id }) return@forEachIndexed
            val named = above.replace(Regex("^\\d+\\.\\s*"), "")
            val cut = named.lastIndexOf(" – ")
            songs += Song(
                id, if (cut > 0) named.substring(0, cut) else named, if (cut > 0) named.substring(cut + 3) else "", 0,
                "https://i.ytimg.com/vi/$id/mqdefault.jpg",
            )
        }
        return if (songs.isEmpty()) null else Shared(name, songs, files)
    }

    /** [name], or "name (2)", "name (3)"… if a playlist already has it. */
    fun freeName(name: String, taken: Collection<String>): String {
        if (name !in taken) return name
        var n = 2
        while ("$name ($n)" in taken) n++
        return "$name ($n)"
    }
}
