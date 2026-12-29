package com.utako.app.temu

import com.utako.app.data.db.ListenRow
import com.utako.app.data.db.SongEntity
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TemuTasteTest {
    @Test
    fun `TasteJson round trips a snapshot`() {
        val snap = TasteSnapshot(
            v = 1, at = 1234L,
            songs = listOf(TasteSong(id = "abc12345", t = "Song", a = listOf("Art"), w = 800, l = "id", r = false)),
            artists = listOf(TasteArtist(n = "Art", w = 500, nb = listOf(TasteLink("Other", 40)))),
            langs = mapOf("id" to 0.8f),
        )
        val text = TasteJson.write(snap)
        val back = TasteJson.read(text)
        assertEquals(snap.songs.first().id, back?.songs?.first()?.id)
        assertEquals(800, back?.songs?.first()?.w)
        assertEquals(1, back?.artists?.size)
        assertEquals(0.8f, back?.langs?.get("id"))
    }

    @Test
    fun `TemuMatch score is 100 for identical tastes`() {
        val s = TasteSnapshot(
            songs = listOf(TasteSong(id = "id1", t = "Lagu", a = listOf("Artis"), w = 1000, l = "id")),
            artists = listOf(TasteArtist(n = "Artis", w = 1000)),
            langs = mapOf("id" to 1f),
        )
        assertEquals(99, TemuMatch.score(s, s))
    }

    @Test
    fun `TemuTaste assembles listens into plays`() {
        val now = 180L * 24 * 60 * 60 * 1000
        val song = SongEntity("yt12345", "Lagu", "Artis", 180L, "https://i.ytimg.com/x.jpg", null, null, null)
        val listens = listOf(ListenRow(startedAt = now - 1000, songId = "yt12345", secondsHeard = 120, skipped = false, song = song))
        val plays = TemuTaste.plays(listens, listOf(song), now)
        assertEquals(1, plays.size)
        assertTrue(plays[0].recentMs > 0)
    }
}
