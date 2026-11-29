package com.utako.app.data

import com.utako.app.data.source.ChoosingSource
import com.utako.app.data.source.MonochromeSource
import com.utako.app.data.source.MusicSource
import com.utako.app.data.source.ResolvedStream
import com.utako.app.data.source.Song
import com.utako.app.data.source.parseMonochromeResults
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private val creep = Song("yt", "Creep", "Radiohead", 238, null)
private fun track(id: String, title: String, ms: Long, playable: Boolean = true) =
    """{"trackId":"$id","title":"$title","artistNames":["Radiohead"],"duration":$ms,"playable":$playable}"""
private fun answer(vararg tracks: String) = """{"tracks":[${tracks.joinToString(",")}]}"""

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MonochromeTest {
    private fun file(body: String = "fLaC....", code: Int = 206, total: Long = 29_390_678) =
        MockResponse().setResponseCode(code).setHeader("Content-Range", "bytes 0-3/$total").setBody(Buffer().writeUtf8(body))

    private fun source(server: MockWebServer, now: () -> Long = { 1_000L }) = MonochromeSource(OkHttpClient(), server.url("/").toString().trimEnd('/'), now)

    private fun header(rate: Int, bits: Int) = ByteArray(42).apply {
        "fLaC".toByteArray().copyInto(this)
        this[4] = 0x80.toByte(); this[7] = 34
        this[18] = (rate ushr 12).toByte(); this[19] = (rate ushr 4).toByte()
        this[20] = ((rate and 15) shl 4 or (1 shl 1) or ((bits - 1) ushr 4)).toByte()
        this[21] = ((bits - 1) shl 4).toByte()
    }

    @Test fun sourcePrecisionIsReadWithoutFidelityCapsOrBitrateGuessing() = runBlocking {
        val server = MockWebServer().apply { start() }
        try {
            for ((rate, bits) in listOf(44_100 to 16, 44_100 to 24, 192_000 to 24, 384_000 to 32)) {
                server.enqueue(MockResponse().setBody(answer(track("9", "Creep", 238640))))
                server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 0-41/300000000")
                    .setBody(Buffer().write(header(rate, bits))))
                val found = source(server).find(creep)!!
                assertEquals(rate, found.sampleRateHz)
                assertEquals(bits, found.bitsPerSample)
                assertTrue(found.bitrateKbps > 512)
                server.takeRequest()
                assertEquals("bytes=0-41", server.takeRequest().getHeader("Range"))
            }
        } finally { server.shutdown() }
    }

    @Test fun missingOrMalformedPrecisionStaysUnknown() = runBlocking {
        val server = MockWebServer().apply { start() }
        try {
            for (bytes in listOf("fLaC".toByteArray(), header(0, 24), header(44_100, 16).apply { this[7] = 33 })) {
                server.enqueue(MockResponse().setBody(answer(track("9", "Creep", 238640))))
                server.enqueue(MockResponse().setResponseCode(206).setBody(Buffer().write(bytes)))
                val found = source(server).find(creep)!!
                assertNull(found.sampleRateHz)
                assertNull(found.bitsPerSample)
            }
        } finally { server.shutdown() }
    }

    @Test fun readsTheSearchAnswer() {
        val r = parseMonochromeResults(answer(track("1", "Creep", 238640), track("2", "Creep - Acoustic", 258640, playable = false))).first()
        assertEquals(listOf("1", "Creep", 238640L, true), listOf(r.id, r.title, r.durationMs, r.playable))
        assertEquals(emptyList<Any>(), parseMonochromeResults("{}"))
    }

    @Test fun findsTheFlacAndWorksOutItsBitrate() = runBlocking {
        val server = MockWebServer().apply { enqueue(MockResponse().setBody(answer(track("9", "Creep", 238640)))); enqueue(file()); start() }
        val found = source(server).find(creep)!!
        assertTrue(found.url, found.url.endsWith("/track/9"))
        assertEquals("audio/flac", found.mimeType)
        assertEquals(985, found.bitrateKbps) // 29,390,678 bytes over 238.64 s
        assertTrue(found.fromMonochrome)
        assertEquals("monochrome", found.origin)
        assertEquals("creep Radiohead", server.takeRequest().requestUrl!!.queryParameter("q"))
        server.shutdown()
    }

    @Test fun onlyASureMatchCounts() = runBlocking {
        // another version, a different length, and one that can't play: none is the song
        val server = MockWebServer().apply {
            enqueue(MockResponse().setBody(answer(track("1", "Creep - Acoustic", 238640), track("2", "Creep", 258000), track("3", "Creep", 238640, playable = false))))
            start()
        }
        assertNull(source(server).find(creep))
        assertEquals(1, server.requestCount)
        server.shutdown()
    }

    @Test fun aFileThatIsNotFlacIsNoMatch() = runBlocking {
        val server = MockWebServer().apply { enqueue(MockResponse().setBody(answer(track("9", "Creep", 238640)))); enqueue(file(body = "<htm")); start() }
        assertNull(source(server).find(creep))
        server.shutdown()
    }

    @Test fun aFileCheckTheServerTurnsDownIsAskedAgain() = runBlocking {
        val server = MockWebServer().apply {
            enqueue(MockResponse().setBody(answer(track("9", "Creep", 238640)))); enqueue(MockResponse().setResponseCode(502))
            enqueue(MockResponse().setBody(answer(track("9", "Creep", 238640)))); enqueue(file()); start()
        }
        val s = source(server)
        assertNull(s.find(creep))
        assertTrue("not kept as no match", s.find(creep) != null)
        server.shutdown()
    }

    @Test fun theSameSongIsLookedUpOnce() = runBlocking {
        val server = MockWebServer().apply { enqueue(MockResponse().setBody(answer(track("9", "Creep", 238640)))); enqueue(file()); start() }
        val s = source(server)
        val both = listOf(async { s.find(creep) }, async { s.find(creep) }).map { it.await() }
        assertTrue(both.all { it != null })
        assertTrue(s.find(creep) != null)
        assertEquals(2, server.requestCount) // one search and one look at the file, for all three callers
        server.shutdown()
    }

    @Test fun aRefusalForAskingTooOftenOnlyPausesForAMinute() = runBlocking {
        var now = 1_000L
        val server = MockWebServer().apply { enqueue(MockResponse().setResponseCode(429)); start() }
        val s = source(server) { now }
        assertNull(s.find(creep))
        now += 30_000L
        assertNull(s.find(creep)) // still pausing, not asked
        assertEquals(1, server.requestCount)
        now += 40_000L
        server.enqueue(MockResponse().setBody(answer(track("9", "Creep", 238640)))); server.enqueue(file())
        assertTrue(s.find(creep) != null) // a minute later it is asked again, not five
        server.shutdown()
    }

    @Test fun aSearchThatFailsOnceIsAskedAgainAtOnce() = runBlocking {
        val server = MockWebServer().apply {
            enqueue(MockResponse().setResponseCode(502)); enqueue(MockResponse().setBody(answer(track("9", "Creep", 238640)))); enqueue(file()); start()
        }
        assertTrue(source(server).find(creep) != null)
        server.shutdown()
    }

    @Test fun aDeadServerIsLeftAloneForAFewMinutes() = runBlocking {
        var now = 1_000L
        val server = MockWebServer().apply { repeat(2) { enqueue(MockResponse().setResponseCode(502)) }; start() }
        val s = source(server) { now }
        assertNull(s.find(creep))
        assertNull(s.find(creep))
        assertEquals("asked twice, then left alone", 2, server.requestCount)
        now += 6 * 60_000L
        server.enqueue(MockResponse().setBody(answer(track("9", "Creep", 238640)))); server.enqueue(file())
        assertTrue(s.find(creep) != null)
        server.shutdown()
    }
}

class ChoosingLosslessTest {
    private val song = Song("a", "A", "B", 100, null)
    private val flac = ResolvedStream("https://x/flac", "audio/flac", 900, Long.MAX_VALUE, fromMonochrome = true)
    private val aac = ResolvedStream("https://x/aac", "audio/mp4", 320, Long.MAX_VALUE, fromSaavn = true)
    private val yt = FakeMusicSource()

    @Test fun losslessComesFirst() = runBlocking {
        assertEquals(flac, ChoosingSource(yt, { aac }, { true }, { flac }, { true }).resolve(song, false, true, null))
    }
    @Test fun sourcePrecisionSurvivesSelection() = runBlocking {
        val original = flac.copy(bitrateKbps = 9_000, sampleRateHz = 384_000, bitsPerSample = 32)
        val chosen = ChoosingSource(yt, { aac }, { true }, { original }, { true }).resolve(song, false, true, null)
        assertEquals(original, chosen)
        assertEquals(384_000, chosen.sampleRateHz)
        assertEquals(32, chosen.bitsPerSample)
    }
    @Test fun aMissFallsToSaavnThenYoutube() = runBlocking {
        assertEquals(aac, ChoosingSource(yt, { aac }, { true }, { null }, { true }).resolve(song, false, true, null))
        assertEquals("youtube", ChoosingSource(yt, { null }, { true }, { error("down") }, { true }).resolve(song, false, true, null).origin)
    }
    @Test fun switchedOffLowAndPhoneFilesNeverAsk() = runBlocking {
        val asked = mutableListOf<String>()
        val lossless: suspend (Song) -> ResolvedStream? = { asked += it.id; flac }
        ChoosingSource(yt, { null }, { false }, lossless, { false }).resolve(song)
        ChoosingSource(yt, { null }, { false }, lossless, { true }).resolve(song, low = true)
        ChoosingSource(yt, { null }, { false }, lossless, { true }).resolve(song.copy(id = "local:5"))
        assertEquals(emptyList<String>(), asked)
        assertFalse(flac.fromSaavn)
    }

    @Test fun aSongPlayedNowStartsFromTheFastestAndHearsOfTheBetterOne() = runBlocking {
        val slowFlac: suspend (Song) -> ResolvedStream? = { delay(300); flac }
        val better = CompletableDeferred<ResolvedStream>()
        val src = ChoosingSource(yt, { null }, { true }, slowFlac, { true }).also { it.onBetter = { _, s -> better.complete(s) } }
        assertEquals("youtube", src.resolve(song).origin)
        assertEquals(flac, withTimeout(2_000) { better.await() })
    }
    @Test fun aSongTappedWhileLookedUpAheadDoesNotWaitForTheBestAnswer() = runBlocking {
        val slowFlac: suspend (Song) -> ResolvedStream? = { delay(800); flac }
        val src = ChoosingSource(yt, { null }, { true }, slowFlac, { true })
        val ahead = async { src.resolve(song, false, true, null) }
        delay(100)
        val started = System.currentTimeMillis()
        assertEquals("youtube", src.resolve(song).origin)
        assertTrue(System.currentTimeMillis() - started < 500)
        assertEquals(flac, ahead.await())
    }
    @Test fun aSongLookedUpAheadThatSettledForYoutubeStillHearsOfALateLosslessAnswer() = runBlocking {
        // past the 5 s a lookup ahead waits: it settles for YouTube, and that link is what plays
        val lateFlac: suspend (Song) -> ResolvedStream? = { delay(6_000); flac }
        val better = CompletableDeferred<ResolvedStream>()
        val src = ChoosingSource(yt, { null }, { true }, lateFlac, { true }).also { it.onBetter = { _, s -> better.complete(s) } }
        assertEquals("youtube", src.resolve(song, false, true, null).origin)
        assertEquals(flac, withTimeout(3_000) { better.await() })
    }
    @Test fun aSongLookedUpAheadWaitsForTheBestAnswer() = runBlocking {
        val slowFlac: suspend (Song) -> ResolvedStream? = { delay(300); flac }
        assertEquals(flac, ChoosingSource(yt, { aac }, { true }, slowFlac, { true }).resolve(song, false, true, null))
    }
    @Test fun keptBytesOfOneSourceAreCarriedOnFromThatSource() = runBlocking {
        val asked = mutableListOf<String>()
        val src = ChoosingSource(yt, { asked += "saavn"; aac }, { true }, { asked += "lossless"; flac }, { true })
        assertEquals("youtube", src.resolve(song, false, false, "youtube").origin)
        assertEquals(emptyList<String>(), asked)
        assertEquals(aac, src.resolve(song, false, false, "saavn"))
        assertEquals(listOf("saavn"), asked)
    }
    @Test fun whenYoutubeFailsTheOtherSourceStillPlaysTheSong() = runBlocking {
        yt.failResolve = true
        assertEquals(aac, ChoosingSource(yt, { aac }, { true }).resolve(song))
    }
    @Test fun whenEveryoneFailsTheSongFails() {
        yt.failResolve = true
        assertTrue(runCatching { runBlocking { ChoosingSource(yt, { null }, { true }, { null }, { true }).resolve(song) } }.isFailure)
    }
    @Test fun anUpgradeIsLookedForOnlyWhenTheStoredCopyIsNotTheBestAllowed() {
        assertTrue(com.utako.app.player.shouldLook("youtube", 3, null, null, 0))
        assertFalse(com.utako.app.player.shouldLook("monochrome", 3, null, null, 0))
        assertFalse(com.utako.app.player.shouldLook("youtube", 1, null, null, 0))
        assertFalse(com.utako.app.player.shouldLook("youtube", 3, "monochrome", null, 0))
        assertFalse(com.utako.app.player.shouldLook("youtube", 3, null, 0L, 60_000L))
        assertTrue(com.utako.app.player.shouldLook("youtube", 3, null, 0L, 31 * 60_000L))
        assertTrue(com.utako.app.player.shouldLook("saavn", 3, "saavn", null, 0))
    }
}
