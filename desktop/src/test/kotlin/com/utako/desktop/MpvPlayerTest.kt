package com.utako.desktop

import com.utako.app.data.StreamResolver
import com.utako.app.data.source.MusicSource
import com.utako.app.data.source.ResolvedStream
import com.utako.app.data.source.Song
import com.utako.app.player.RepeatMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Plays real (silent, 1 second) wav files through a real mpv with its sound output turned off. Skipped when mpv isn't installed. */
class MpvPlayerTest {
    private val dir = java.nio.file.Files.createTempDirectory("utako-test").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var player: MpvPlayer? = null

    private val songs = (0..2).map { Song("t$it", "T$it", "A$it", 1, null) }

    private val source = object : MusicSource {
        override suspend fun search(query: String) = emptyList<Song>()
        override suspend fun related(song: Song) = emptyList<Song>()
        override suspend fun resolve(song: Song, low: Boolean): ResolvedStream {
            if (song.id.startsWith("radio:")) throw AssertionError("a station is never looked up")
            if (song.id.startsWith("bad")) throw java.io.FileNotFoundException("no audio")
            if (song.id == "slow") kotlinx.coroutines.delay(1_500) // a link that takes a while, like YouTube's
            return ResolvedStream(File(dir, "${song.id}.wav").path, "audio/wav", 0, Long.MAX_VALUE)
        }
    }

    @Before fun setUp() {
        assumeTrue("mpv not installed", runCatching { ProcessBuilder("mpv", "--version").start().waitFor() == 0 }.getOrDefault(false))
        (songs + Song("bad", "Bad", "A", 1, null)).forEach { File(dir, "${it.id}.wav").writeBytes(silence(seconds = 1)) }
        player = MpvPlayer(StreamResolver(source, scope), scope, File(dir, "last.json"), listOf("--ao=null"))
    }

    @After fun tearDown() { player?.close(); dir.deleteRecursively() }

    @Test fun kernelStreamKeepsQuietAudioAtStartupAndMutesAtZero() {
        assumeTrue(Platform.isWindows)
        val output = DesktopAudio(WindowsEngine.KernelStreaming, "Test")
        // Write to a file instead of a device so this test never plays a tone on speakers.
        fun peak(vararg volume: String): Float {
            val file = File(dir, "pcm.wav")
            val args = output.args(listOf("mpv", "--no-config", "--no-video", "--no-terminal"), true, file.path)
            val tone = "av://lavfi:sine=frequency=440:sample_rate=48000:duration=0.2"
            assertEquals(0, ProcessBuilder(args + volume + tone).start().waitFor())
            val wave = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(3, wave.getInt(44)) // IEEE float
            return (68 until wave.limit() step 4).maxOf { kotlin.math.abs(wave.getFloat(it)) }
        }
        assertEquals(0f, peak("--volume=0"))
        val initial = peak()
        assertTrue(initial > 0 && initial < peak("--volume=100") * .05f)
    }

    /** Opt in with a virtual playback device. Never claim a physical DAC during ordinary test runs. */
    @Test fun windowsEnginesOpenAndDrainSilentAudio() {
        val ks = System.getenv("UTAKO_TEST_KS_DEVICE")
        val shared = System.getenv("UTAKO_TEST_SHARED_DEVICE")
        assumeTrue(Platform.isWindows && ks != null && shared != null)
        for (engine in WindowsEngine.entries.filter { it != WindowsEngine.Off }) {
            player?.close()
            val direct = engine == WindowsEngine.KernelStreaming
            val device = checkNotNull(if (direct) ks else shared)
            assertTrue(device in engine.devices())
            val p = MpvPlayer(StreamResolver(source, scope), scope, mpvArgs = listOf("--length=1"), audioOutput = DesktopAudio(engine, device))
            player = p
            if (direct) assertEquals(.05f, p.volumeLevel)
            p.setVolume(0)
            val tracks = (if (direct) listOf(48000, 44100) else listOf(48000)).map { rate ->
                Song("radio:$rate", "Silence", "Test", 0, null, streamUrl = "av://lavfi:anullsrc=r=$rate:cl=stereo")
            }
            p.playList(tracks, 0)
            wait(engine.label) { p.sound.first { if (direct) it.kernelRate == 48000 else it.ao == "openal" && it.sent?.rate == 48000 } }
            if (direct) wait("WDM-KS rate change") { p.sound.first { it.kernelRate == 44100 } }
            wait("${engine.label} end") { p.state.first { it.ended } }
            if (direct) wait("WDM-KS drain") { p.sound.first { it.kernelRate == null } }
            assertFalse(p.state.value.failed)
        }
    }

    @Test fun windowsMissingDeviceStopsAtTheSelectedTrack() {
        assumeTrue(Platform.isWindows)
        for (engine in WindowsEngine.entries.filter { it != WindowsEngine.Off }) {
            player?.close()
            val output = DesktopAudio(engine, "Missing Utako test device")
            val p = MpvPlayer(StreamResolver(source, scope), scope, audioOutput = output)
            player = p
            p.setVolume(0)
            p.playList(songs, 1)
            wait("${engine.label} device failure") { p.state.first { it.failed } }
            assertEquals(1, p.state.value.currentIndex)
            assertFalse(p.state.value.wantsPlay)
            assertTrue(p.notice.value.orEmpty().contains(output.device))
        }
    }

    @Test fun windowsKernelFormatFailureStopsAndAllowsAnotherTrack() {
        val device = System.getenv("UTAKO_TEST_KS_DEVICE")
        assumeTrue(Platform.isWindows && device != null)
        player?.close()
        val output = DesktopAudio(WindowsEngine.KernelStreaming, checkNotNull(device))
        val p = MpvPlayer(StreamResolver(source, scope), scope, audioOutput = output)
        player = p
        p.setVolume(0)
        // 4 kHz is below the helper's supported range, regardless of the virtual driver's limits.
        val tracks = listOf(4000, 48000).map { rate ->
            Song("radio:$rate", "Silence", "Test", 0, null, streamUrl = "av://lavfi:anullsrc=r=$rate:cl=stereo")
        }
        p.playList(tracks, 0)
        wait("WDM-KS format rejection") { p.state.first { it.failed } }
        assertEquals(0, p.state.value.currentIndex)
        assertFalse(p.state.value.wantsPlay)
        p.next()
        wait("WDM-KS recovery") { p.sound.first { it.kernelRate == 48000 } }
        assertFalse(p.state.value.failed)
    }

    private fun silence(seconds: Int): ByteArray {
        val rate = 8000; val data = ByteArray(rate * seconds * 2)
        return ByteBuffer.allocate(44 + data.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + data.size); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(rate); putInt(rate * 2); putShort(2); putShort(16); put("data".toByteArray()); putInt(data.size); put(data)
        }.array()
    }

    private fun <T> wait(what: String, ms: Long = 15_000, block: suspend () -> T): T = runBlocking {
        try { withTimeout(ms) { block() } } catch (e: kotlinx.coroutines.TimeoutCancellationException) { throw AssertionError("timed out waiting for $what: ${player!!.state.value}") }
    }

    @Test fun playsTheWholeQueueAndEnds() {
        val p = player!!
        val seen = mutableListOf<Int>()
        p.playList(songs, 0, "Test")
        wait("the queue to end") { p.state.first {
            if (seen.lastOrNull() != it.currentIndex) seen += it.currentIndex
            it.ended
        } }
        assertEquals(listOf(0, 1, 2), seen)
        assertFalse(p.state.value.isPlaying)
        assertEquals("Test", p.state.value.from)
    }

    @Test fun exportsSongTitleAndArtistInsteadOfReplayFilename() {
        player?.close()
        val result = File(dir, "metadata.json")
        val script = File(dir, "metadata.lua").apply { writeText("""
            local utils = require 'mp.utils'
            mp.add_periodic_timer(0.05, function()
                if not mp.get_property('metadata/by-key/Artist') then return end
                local file = assert(io.open(${org.json.JSONObject.quote(result.path.replace('\\', '/'))}, 'w'))
                file:write(utils.format_json({title = mp.get_property('media-title'), artist = mp.get_property('metadata/by-key/Artist')}))
                file:close()
            end)
        """.trimIndent()) }
        val p = MpvPlayer(StreamResolver(source, scope), scope, mpvArgs = listOf("--ao=null", "--script=${script.path}"))
        player = p
        val song = songs.first().copy(title = "夜に駆ける, \"Live\"", artist = "YOASOBI")
        p.prepareList(listOf(song), 0)
        fun matches(song: Song) = runCatching {
            val json = org.json.JSONObject(result.readText())
            json.optString("title") == song.title && json.optString("artist") == song.artist
        }.getOrDefault(false)
        wait("exported metadata") { while (!matches(song)) kotlinx.coroutines.delay(20) }
        val metadata = org.json.JSONObject(result.readText())
        assertEquals(song.title, metadata.getString("title"))
        assertEquals(song.artist, metadata.getString("artist"))
        result.delete()
        p.prepareList(listOf(songs[1]), 0)
        wait("next track metadata") { while (!matches(songs[1])) kotlinx.coroutines.delay(20) }
        val next = org.json.JSONObject(result.readText())
        assertEquals(songs[1].title, next.getString("title"))
        assertEquals(songs[1].artist, next.getString("artist"))
    }

    @Test fun aStationPlaysFromItsOwnStreamWithNoLength() {
        val p = player!!
        File(dir, "live.wav").writeBytes(silence(seconds = 5))
        p.playList(listOf(Song("radio:abc", "Some FM", "Indonesia · pop", 0, null, streamUrl = File(dir, "live.wav").path)), 0, "Radio")
        wait("the station to play") { p.state.first { it.isPlaying } }
        p.seekTo(3_000)
        assertEquals(0L, p.state.value.durationMs)
        assertTrue(p.state.value.current!!.id == "radio:abc")
    }

    @Test fun stationInitialsAreTheFirstLettersOfTwoWords() {
        assertEquals("RP", stationInitials("Radio Prambors FM"))
        assertEquals("1", stationInitials("1"))
        assertEquals("", stationInitials("..."))
    }

    @Test fun pauseHoldsThePlaceAndPlayGoesOn() {
        val p = player!!
        p.playList(songs, 0)
        wait("sound to start") { p.state.first { it.isPlaying } }
        p.pause()
        assertFalse(p.state.value.wantsPlay)
        p.toggle()
        assertTrue(p.state.value.wantsPlay)
        wait("playing again") { p.state.first { it.isPlaying } }
    }

    @Test fun nextAndPreviousMoveThroughTheList() {
        val p = player!!
        p.playList(songs, 0)
        wait("the first song") { p.state.first { it.isPlaying } }
        p.next()
        wait("the second song") { p.state.first { it.currentIndex == 1 && it.isPlaying } }
        p.next()
        wait("the third song") { p.state.first { it.currentIndex == 2 && it.isPlaying } }
        p.next() // at the end with repeat off: stays
        assertEquals(2, p.state.value.currentIndex)
        Thread.sleep(500) // position under 3 s: previous goes to the earlier song
        p.previous()
        wait("back to the second song") { p.state.first { it.currentIndex == 1 } }
    }

    @Test fun previousGoesToEarlierSongAfterThreeSecondsAndInShuffle() {
        val p = player!!
        val long = (0..1).map { Song("long$it", "Long$it", "A$it", 4, null) }
        long.forEach { File(dir, "${it.id}.wav").writeBytes(silence(seconds = 4)) }
        p.playList(long, 1)
        wait("the second long song") { p.state.first { it.currentIndex == 1 && it.isPlaying } }
        p.seekTo(3_400)
        wait("past three seconds") { p.position.first { it > 3_000 } }
        p.previous()
        wait("back to the earlier song") { p.state.first { it.currentIndex == 0 } }

        p.playList(long, 1)
        wait("the second song again") { p.state.first { it.currentIndex == 1 && it.isPlaying } }
        p.cycleShuffle()
        val order = p.state.value.order!!
        p.next()
        wait("the next shuffled song") { p.state.first { it.currentIndex == order[1] && it.isPlaying } }
        p.previous()
        wait("the earlier shuffled song") { p.state.first { it.currentIndex == order[0] } }
    }

    @Test fun repeatAllStartsOverAndRepeatOneStays() {
        val p = player!!
        p.cycleRepeat(); assertEquals(RepeatMode.ALL, p.state.value.repeatMode)
        p.playList(songs.take(2), 1)
        wait("wrap around to the first song") { p.state.first { it.currentIndex == 0 } }
        p.cycleRepeat(); assertEquals(RepeatMode.ONE, p.state.value.repeatMode)
        Thread.sleep(2500)
        assertEquals(0, p.state.value.currentIndex)
        assertTrue(p.state.value.wantsPlay)
    }

    @Test fun shuffleKeepsThePlayingSongFirstAndPlaysEveryOne() {
        val p = player!!
        p.playList(songs, 1)
        p.cycleShuffle()
        val order = p.state.value.order!!
        assertEquals(1, order.first()); assertEquals(setOf(0, 1, 2), order.toSet())
        p.cycleShuffle(); assertTrue(p.state.value.smart) // the second press: Smart shuffle
        p.cycleShuffle(); assertEquals(null, p.state.value.order)
    }

    @Test fun aNewListWithShuffleOnGetsItsOwnOrder() {
        val p = player!!
        p.playList(songs, 2)
        p.cycleShuffle()
        // one song picked from the search box while a longer list plays shuffled: the old order pointed past its end
        p.playList(songs.take(1), 0)
        assertEquals(listOf(0), p.state.value.order)
        assertEquals(1, p.state.value.queue.size)
    }

    @Test fun aSongWithNoAudioIsSkipped() {
        val p = player!!
        val list = listOf(songs[0], Song("bad", "Bad", "A", 1, null), songs[2])
        p.playList(list.take(1) + list.drop(1), 1)
        wait("to move past the broken song") { p.state.first { it.currentIndex == 2 } }
    }

    @Test fun aTrimPlaysOnlyItsPartAndCanChangeWhilePlaying() {
        File(dir, "long.wav").writeBytes(silence(seconds = 4))
        val trims = com.utako.app.player.Trims(FilePrefs(File(dir, "trims.json")))
        trims["long"] = com.utako.app.player.Trim(1_000, 2_500) // as a phone backup brings it
        player!!.close()
        val p = MpvPlayer(StreamResolver(source, scope), scope, null, listOf("--ao=null"), trims = trims).also { player = it }
        val long = Song("long", "Long", "A", 4, null)
        p.playList(listOf(long, songs[0]), 0)
        wait("the trimmed song to play") { p.state.first { it.isPlaying && it.wholeMs > 3_500 } }
        assertEquals(1_500L, p.state.value.durationMs)
        assertTrue(p.position.value in 0..1_500)
        val started = System.currentTimeMillis()
        wait("the next song") { p.state.first { it.currentIndex == 1 } }
        assertTrue("ended at its trim, not at 4 s", System.currentTimeMillis() - started < 2_500)

        // the menu's "Start this song here" keeps the song going; "End this song here" moves on
        trims["long"] = null
        p.playList(listOf(long, songs[0]), 0)
        wait("the whole song") { p.state.first { it.isPlaying && it.durationMs > 3_500 } }
        p.setTrim("long", com.utako.app.player.Trim(500))
        assertEquals(500L, p.state.value.trim?.startMs)
        assertEquals(p.state.value.wholeMs - 500, p.state.value.durationMs)
        assertEquals(0, p.state.value.currentIndex)
        p.setTrim("long", com.utako.app.player.Trim(500, 1_000), skip = true)
        wait("the next song after End here") { p.state.first { it.currentIndex == 1 } }
        assertEquals(com.utako.app.player.Trim(500, 1_000), trims["long"])
    }

    @Test fun aSmartTrimPlaysWhileOnAndPlayTheWholeSongKeepsItAway() {
        File(dir, "long.wav").writeBytes(silence(seconds = 4))
        val prefs = FilePrefs(File(dir, "smart.json"))
        com.utako.app.player.Trims(prefs)["long"] = com.utako.app.player.Trim(1_000) // as if SponsorBlock had answered
        val smart = com.utako.app.player.SmartTrims(prefs, okhttp3.OkHttpClient())
        var on = false
        player!!.close()
        val p = MpvPlayer(StreamResolver(source, scope), scope, null, listOf("--ao=null"), smartTrims = smart, smartTrimOn = { on }).also { player = it }
        val long = Song("long", "Long", "A", 4, null)
        p.playList(listOf(long), 0)
        wait("the whole song with smart trim off") { p.state.first { it.isPlaying && it.wholeMs > 3_500 } }
        assertEquals(null, p.state.value.trim)
        on = true
        p.playList(listOf(long), 0)
        wait("the smart trim") { p.state.first { it.isPlaying && it.trim != null } }
        assertEquals(1_000L, p.state.value.trim!!.startMs)
        p.setTrim("long", null)
        assertEquals(null, p.state.value.trim)
        assertEquals(null, smart["long"])
    }

    @Test fun soundFiltersGoOnAndOffWhilePlaying() {
        val p = player!!
        p.playList(songs, 0)
        wait("sound to start") { p.state.first { it.isPlaying } }
        p.setFilter("loud", Sound.LOUDNESS); p.setFilter("quiet", Sound.skipQuiet()); p.setFilter("mono", Sound.MONO); p.setFilter("space", Sound.spatial(com.utako.app.player.SpatialSetting.STRONG))
        p.setFilter("loud", null)
        wait("the queue to end with filters on") { p.state.first { it.ended } }
    }

    @Test fun aSongThatCantLoadSaysSoAndTheNextOnePlays() {
        val p = player!!
        p.playList(listOf(Song("bad", "Bad", "A", 1, null), songs[0]), 0)
        wait("the next song") { p.state.first { it.currentIndex == 1 && it.isPlaying } }
        assertEquals(null, p.notice.value) // playing again clears the line
    }

    @Test fun whenEverySongFailsItStopsAndSaysSo() {
        val p = player!!
        p.playList((1..3).map { Song("bad$it", "Bad$it", "A", 1, null) }, 0)
        wait("the stop") { p.notice.first { it?.startsWith("Nothing will play") == true } }
        assertFalse(p.state.value.wantsPlay)
        assertEquals("Nothing will play. Check your connection.", p.notice.value)
    }

    @Test fun aJumpWhileTheSongIsStillStartingIsKept() {
        File(dir, "slow.wav").writeBytes(silence(seconds = 6))
        val p = player!!
        p.playList(listOf(Song("slow", "Slow", "A", 6, null)), 0)
        Thread.sleep(300) // still asking for the link
        p.seekTo(4_000)
        wait("the song to play") { p.state.first { it.isPlaying } }
        Thread.sleep(500)
        assertTrue("plays from the jump, not from the start: ${p.position.value}", p.position.value >= 3_900)
    }

    @Test fun smartShuffleAddsOneSuggestionAfterEveryThreeAndShuffleOffTakesThemOut() {
        val mine = (0 until 9).map { Song("m$it", "M$it", "Artist $it", 60, null) }
        val similar = (0 until 10).map { Song("s$it", "S$it", "Other", 60, null) }
        mine.forEach { File(dir, "${it.id}.wav").writeBytes(silence(seconds = 1)) }
        player!!.close()
        val p = MpvPlayer(StreamResolver(source, scope), scope, null, listOf("--ao=null"), related = { similar }, notSuggested = { setOf("s0") }).also { player = it }
        p.playList(mine, 0); p.pause()
        p.cycleShuffle(); assertTrue(p.state.value.shuffle); assertFalse(p.state.value.smart)
        p.cycleShuffle(); assertTrue(p.state.value.smart)
        wait("the suggestions") { p.state.first { s -> s.queue.any { it.suggested } } }
        val s = p.state.value
        val next = s.order!!.drop(1).map { s.queue[it] }
        // every fourth song is a suggestion: three of yours, then one
        next.forEachIndexed { i, song -> assertEquals("place $i", i % 4 == 3, song.suggested) }
        assertFalse("never a song marked Not this song", s.queue.any { it.id == "s0" })
        p.cycleShuffle()
        assertFalse(p.state.value.shuffle)
        assertEquals(mine, p.state.value.queue)
    }

    @Test fun theQueueGrowsWithSimilarSongsNearItsEndButNotOnRepeatOne() {
        val similar = (0 until 25).map { Song("s$it", "S$it", "Other", 60, null) } + songs[0]
        var asked = 0
        player!!.close()
        val p = MpvPlayer(StreamResolver(source, scope), scope, null, listOf("--ao=null"), related = { asked++; similar }).also { player = it }
        p.cycleRepeat(); p.cycleRepeat(); assertEquals(RepeatMode.ONE, p.state.value.repeatMode)
        p.playList(songs.take(2), 0); p.pause()
        Thread.sleep(300)
        assertEquals(0, asked)
        p.cycleRepeat() // off: the last songs are playing, so similar ones come now
        wait("similar songs") { p.state.first { it.queue.size > 2 } }
        val q = p.state.value.queue
        assertEquals(22, q.size)
        assertEquals(q.size, q.distinctBy { it.id }.size)
        p.skipTo(1); Thread.sleep(300)
        assertEquals("asked once for the same end of the queue", 1, asked)
    }

    @Test fun crossfadeBringsTheNextSongInUnderTheEndOfThisOne() {
        val two = (0..1).map { Song("j$it", "J$it", "A", 8, null) }
        two.forEach { File(dir, "${it.id}.wav").writeBytes(silence(seconds = 8)) }
        player!!.close()
        val p = MpvPlayer(StreamResolver(source, scope), scope, null, listOf("--ao=null"), fadeSeconds = { 2 }, beatsAllowed = { false }).also { player = it }
        p.playList(two, 0)
        wait("sound to start") { p.state.first { it.isPlaying } }
        val began = System.currentTimeMillis()
        wait("the next song") { p.state.first { it.currentIndex == 1 } }
        val at = System.currentTimeMillis() - began
        assertTrue("the next song came in at $at ms, under the last 2 s of 8", at in 5_000..7_300)
        assertTrue(p.state.value.isPlaying)
        wait("the end") { p.state.first { it.ended } }
    }

    /** Bass swap, Filter sweep and Auto run the same join as Silk blend, with their filter moving on both songs, and leave the new song's chain clean. */
    @Test fun everyTransitionStyleJoinsAndEnds() {
        for (style in 1..3) {
            val two = (0..1).map { Song("s$style$it", "S$it", "A", 8, null) }
            two.forEach { File(dir, "${it.id}.wav").writeBytes(silence(seconds = 8)) }
            player!!.close()
            val p = MpvPlayer(StreamResolver(source, scope), scope, null, listOf("--ao=null"), fadeSeconds = { 2 }, beatsAllowed = { false }, transition = { style }).also { player = it }
            p.playList(two, 0)
            wait("sound to start") { p.state.first { it.isPlaying } }
            val began = System.currentTimeMillis()
            wait("the next song, style $style") { p.state.first { it.currentIndex == 1 } }
            assertTrue("style $style came in at ${System.currentTimeMillis() - began} ms", System.currentTimeMillis() - began in 5_000..7_300)
            wait("the end, style $style") { p.state.first { it.ended } }
        }
    }

    @Test fun twoSongsWithTheSameBeatJoinOverWholeBars() {
        val two = (0..1).map { Song("b$it", "B$it", "A", 20, null) }
        two.forEachIndexed { i, s -> File(dir, "${s.id}.wav").writeBytes(clicks(seconds = 20, bpm = 120, offsetMs = 130 * i)) }
        player!!.close()
        val p = MpvPlayer(StreamResolver(source, scope), scope, null, listOf("--ao=null"), fadeSeconds = { 2 }).also { player = it }
        p.playList(two, 0)
        wait("sound to start") { p.state.first { it.isPlaying } }
        val began = System.currentTimeMillis()
        wait("the next song", ms = 30_000) { p.state.first { it.currentIndex == 1 } }
        val at = System.currentTimeMillis() - began
        // three bars at 120 BPM: 6 s of overlap, not the 2 s of a plain one
        assertTrue("the overlap began at $at ms", at in 12_500..14_600)
        assertTrue(p.state.value.isPlaying)
    }

    /** A click every beat, the first [offsetMs] in, at full level over silence. */
    private fun clicks(seconds: Int, bpm: Int, offsetMs: Int): ByteArray {
        val rate = 8000; val n = rate * seconds
        val pcm = ShortArray(n)
        var at = offsetMs * rate / 1000
        val r = java.util.Random(1)
        while (at < n) { for (i in 0 until 160) if (at + i < n) pcm[at + i] = ((r.nextGaussian() * 9000) * Math.exp(-i / 30.0)).toInt().toShort(); at += rate * 60 / bpm }
        return ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + n * 2); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(rate); putInt(rate * 2); putShort(2); putShort(16); put("data".toByteArray()); putInt(n * 2); pcm.forEach { putShort(it) }
        }.array()
    }

    @Test fun theBeatReaderFindsTheTempoAndTheClicks() {
        val f = File(dir, "clicks.wav").apply { writeBytes(clicks(seconds = 20, bpm = 120, offsetMs = 130)) }
        val g = readBeats(f.path, 2_000, 18_000)!!
        assertEquals(120.0, g.bpm, 1.0)
        assertTrue("sure: ${g.confidence}", g.isSure && g.whole)
        val miss = ((g.firstBeatMs - 130) % 500 + 500) % 500
        assertTrue("beats on the clicks, off by $miss ms", miss < 30 || miss > 470)
    }

    @Test fun theQueueComesBackAfterARestart() {
        val p = player!!
        p.playList(songs, 1, "Saved")
        wait("sound to start") { p.state.first { it.isPlaying } }
        p.close()
        val again = MpvPlayer(StreamResolver(source, scope), scope, File(dir, "last.json"), listOf("--ao=null"))
        try {
            val s = again.state.value
            assertEquals(1, s.currentIndex); assertEquals(3, s.queue.size); assertEquals("Saved", s.from)
            assertFalse(s.wantsPlay) // comes back paused
        } finally { again.close() }
    }

    @Test fun thePlayRecordsHistoryAndTheListen() {
        val db = androidx.room.Room.inMemoryDatabaseBuilder<com.utako.app.data.db.AppDatabase>(factory = { com.utako.app.data.db.AppDatabase_Impl() })
            .setDriver(androidx.sqlite.driver.bundled.BundledSQLiteDriver()).setQueryCoroutineContext(Dispatchers.IO).build()
        val recorder = PlayRecorder(com.utako.app.data.HistoryRecorder(db.history(), db.songs()), com.utako.app.data.ListenLog(db.listens(), scope)) { db.plays().count(it, 1L) }
        player?.close()
        val p = MpvPlayer(StreamResolver(source, scope), scope, null, listOf("--ao=null"), recorder = recorder)
        try {
            File(dir, "long.wav").writeBytes(silence(seconds = 4))
            p.playList(listOf(Song("long", "Long", "A", 4, null)), 0)
            wait("the song to end") { p.state.first { it.ended } }
            wait("the song in history") { db.history().observeRecent().first { list -> list.isNotEmpty() } }
            assertEquals("long", runBlocking { db.history().observeRecent().first().first().id })
            // the listen is written once sound has run for a second, and updated as it goes
            wait("a listen with seconds heard") { db.listens().observeAll().first { rows -> rows.isNotEmpty() } }
        } finally { p.close(); db.close() }
    }
}
