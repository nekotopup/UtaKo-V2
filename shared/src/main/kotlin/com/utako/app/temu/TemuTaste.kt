package com.utako.app.temu

import com.utako.app.data.db.ListenRow
import com.utako.app.data.db.SongEntity

/** Builds the Titik Temu taste snapshot from UtaKo's listening tables (the last 180 days). */
object TemuTaste {
    const val DAY = 24L * 60 * 60 * 1000
    const val MIN_MS = TasteBuilder.MIN_MS

    class Windows(val recentFrom: Long, val olderFrom: Long, val to: Long)

    fun windows(now: Long): Windows = Windows(now - 30 * DAY, now - 180 * DAY, now)

    /** One phone song turned into [TastePlay]; [liked] = the song is saved/liked on this phone. */
    data class PlayRow(
        val id: String,
        val title: String,
        val artists: List<String>,
        val durationSec: Int?,
        val thumbnail: String?,
        val recentMs: Long,
        val olderMs: Long,
        val liked: Boolean,
        val energy: Float?,
    )

    /** The two listening windows merged per song. Songs without at least [MIN_MS] of listening are left out. */
    fun assemble(listens: List<ListenRow>, saved: List<SongEntity>, now: Long): List<PlayRow> {
        val w = windows(now)
        val savedIds = saved.associateBy { it.id }.keys.toSet()
        val bySong = LinkedHashMap<String, SongEntity>()
        for (s in saved) bySong[s.id] = s

        class Acc(val stat: ListenRow) {
            var recentMs = 0L
            var olderMs = 0L
        }
        val byId = LinkedHashMap<String, Acc>()
        for (l in listens) {
            val song = l.song ?: continue
            if (!TasteJson.validId(song.id)) continue
            val acc = byId.getOrPut(song.id) { Acc(l) }
            val ms = l.secondsHeard.coerceAtLeast(0).toLong() * 1000L
            if (l.startedAt >= w.recentFrom && l.startedAt <= w.to) acc.recentMs += ms
            else if (l.startedAt >= w.olderFrom && l.startedAt < w.recentFrom) acc.olderMs += ms
        }
        val out = mutableListOf<PlayRow>()
        for ((id, acc) in byId) {
            val song = acc.stat.song ?: continue
            val totalMs = acc.recentMs.coerceAtLeast(0L) + acc.olderMs.coerceAtLeast(0L)
            if (totalMs < MIN_MS) continue
            out += PlayRow(
                id = id,
                title = song.title.trim().takeIf { it.isNotBlank() } ?: id,
                artists = artistsOf(song.artist),
                durationSec = song.durationSec?.takeIf { it > 0 }?.toInt(),
                thumbnail = song.thumbnailUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
                recentMs = acc.recentMs,
                olderMs = acc.olderMs,
                liked = savedIds.contains(id),
                energy = null,
            )
        }
        // saved songs that were never listened to still deserve a place (a like is worth one more play)
        for (s in saved) {
            if (!TasteJson.validId(s.id)) continue
            if (byId.containsKey(s.id)) continue
            out += PlayRow(
                id = s.id,
                title = s.title.trim().takeIf { it.isNotBlank() } ?: s.id,
                artists = artistsOf(s.artist),
                durationSec = s.durationSec?.takeIf { it > 0 }?.toInt(),
                thumbnail = s.thumbnailUrl?.takeIf { it.startsWith("http://") || it.startsWith("https://") },
                recentMs = MIN_MS,
                olderMs = 0L,
                liked = true,
                energy = null,
            )
        }
        return out
    }

    fun plays(listens: List<ListenRow>, saved: List<SongEntity>, now: Long): List<TastePlay> =
        assemble(listens, saved, now).map { p ->
            TastePlay(p.id, p.title, p.artists, p.durationSec, p.thumbnail, p.recentMs, p.olderMs, p.liked, p.energy)
        }

    /** The app stores artist names joined with ", ". */
    fun artistsOf(joined: String): List<String> =
        joined.split(", ").map { it.trim().removeSuffix(" - Topic") }.filter { it.isNotEmpty() }

    /** The snapshot of the last 180 days, from the phone's listening and saved songs. */
    fun build(listens: List<ListenRow>, saved: List<SongEntity>, now: Long, graph: ArtistGraph? = null): TasteSnapshot =
        TasteBuilder.build(plays(listens, saved, now), graph, now)
}
