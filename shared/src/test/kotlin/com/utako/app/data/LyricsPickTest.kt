package com.utako.app.data

import com.utako.app.data.source.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LyricsPickTest {
    private val song = Song("id", "Konco Mesra", "Nella Kharisma Official", 301, null)
    private val entry = JSONObject().put("duration", 301.0).put("syncedLyrics", "[00:01.00] first line").put("plainLyrics", JSONObject.NULL)

    /** Only LRCLIB has the song; every other site says no. Every request is counted. */
    private fun source(asked: MutableList<String> = mutableListOf(), off: Set<String> = emptySet()) = LyricsSource(OkHttpClient.Builder().addInterceptor { c ->
        synchronized(asked) { asked += c.request().url.host }
        val ok = c.request().url.host == "lrclib.net" && c.request().url.encodedPath.endsWith("/get")
        Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(if (ok) 200 else 404).message("x")
            .body((if (ok) entry.toString() else "").toResponseBody()).build()
    }.build(), off = { off })

    @Test fun eachSourceAnswersOnItsOwn() = runBlocking {
        val s = source()
        assertEquals("LRCLIB", (s.from(song, Lyrics.LRCLIB) as Lyrics.Timed).from)
        assertNull(s.from(song, Lyrics.DEEZER))
    }

    @Test fun aSourceIsAskedOnceAndRemembered() = runBlocking {
        val asked = mutableListOf<String>()
        val s = source(asked)
        s.from(song, Lyrics.LRCLIB); s.from(song, Lyrics.LRCLIB)
        assertEquals(1, asked.count { it == "lrclib.net" })
    }

    @Test fun aPickWithNothingFallsBackToTheBestMatch() = runBlocking {
        val s = source()
        assertEquals("LRCLIB", (s.get(song, pick = Lyrics.DEEZER) as Lyrics.Timed).from)
    }

    @Test fun aPickOfASourceTurnedOffIsIgnored() = runBlocking {
        val asked = mutableListOf<String>()
        val s = source(asked, off = setOf(Lyrics.LRCLIB))
        assertNull(s.get(song, pick = Lyrics.LRCLIB))
        assertEquals(0, asked.count { it == "lrclib.net" })
    }

    @Test fun onlyTheSourcesLeftOnAreListed() {
        assertEquals(Lyrics.SOURCES - setOf(Lyrics.NETEASE, Lyrics.UNISON), source(off = setOf(Lyrics.NETEASE, Lyrics.UNISON)).enabledSources())
    }

    private fun progressive(enabled: Set<String>, answer: (String) -> String?): LyricsSource = LyricsSource(
        OkHttpClient.Builder().addInterceptor { c ->
            val body = answer(c.request().url.encodedPath)
            Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(if (body == null) 404 else 200).message("x")
                .body((body ?: "").toResponseBody()).build()
        }.build(), off = { Lyrics.SOURCES.toSet() - enabled },
    )

    private fun apple(word: Boolean = true): String = JSONObject().put("ttml",
        """<tt><body><p begin="1.0">${if (word) """<span begin="1.0" end="2.0">preferred</span>""" else "preferred"}</p></body></tt>"""
    ).toString()

    private val unison = JSONObject().put("success", true).put("data", JSONObject()
        .put("lyrics", "[00:01.00]early").put("format", "lrc").put("syncType", "linesync")).toString()

    @Test fun publishesBeforeSlowProviderThenReturnsAndCachesPreferredWordTiming() = runBlocking {
        val release = CountDownLatch(1)
        val started = CountDownLatch(2)
        val early = CompletableDeferred<Lyrics.Timed>()
        val callbacks = mutableListOf<Lyrics.Timed>()
        val requests = AtomicInteger()
        val s = progressive(setOf(Lyrics.BETTER_LYRICS, Lyrics.UNISON)) { path ->
            requests.incrementAndGet()
            started.countDown()
            if (path == "/getLyrics") {
                check(release.await(10, TimeUnit.SECONDS))
                apple()
            } else {
                check(started.await(10, TimeUnit.SECONDS))
                unison
            }
        }
        val result = async { s.get(song, null) { callbacks += it; early.complete(it) } }
        try {
            assertEquals(Lyrics.UNISON, withTimeout(5_000) { early.await() }.from)
            assertEquals(0L, started.count)
            assertFalse(result.isCompleted)
        } finally { release.countDown() }
        val final = withTimeout(5_000) { result.await() } as Lyrics.Timed
        assertEquals(Lyrics.BETTER_LYRICS, final.from)
        assertEquals(LyricsKind.WORD, final.kind())
        assertEquals(listOf(Lyrics.UNISON, Lyrics.BETTER_LYRICS), callbacks.map { it.from })
        val cached = mutableListOf<Lyrics.Timed>()
        assertEquals(final, s.get(song, null, cached::add))
        assertEquals(listOf(final), cached)
        assertEquals(final, s.get(song))
        assertEquals(2, requests.get())
    }

    @Test fun wordQualityWinsBeforeSourcePriorityAndPriorityBreaksWordTimingTies() = runBlocking {
        for (preferredHasWords in listOf(false, true)) {
            val s = progressive(setOf(Lyrics.BETTER_LYRICS, Lyrics.PORTATO)) { path ->
                if (path == "/getLyrics") apple(word = preferredHasWords)
                else JSONObject().put("lyrics", "[1000,1000]word(1000,1000)").toString()
            }
            val result = s.get(song, null) {} as Lyrics.Timed
            assertEquals(if (preferredHasWords) Lyrics.BETTER_LYRICS else Lyrics.PORTATO, result.from)
            assertEquals(LyricsKind.WORD, result.kind())
            assertEquals(result, s.get(song))
        }
    }

    @Test fun enabledExplicitPickWinsWithoutAskingOtherProviders() = runBlocking {
        val paths = mutableListOf<String>()
        val s = progressive(setOf(Lyrics.BETTER_LYRICS, Lyrics.UNISON)) { path -> paths += path; unison }
        val callbacks = mutableListOf<Lyrics.Timed>()
        assertEquals(Lyrics.UNISON, (s.get(song, Lyrics.UNISON, callbacks::add) as Lyrics.Timed).from)
        assertEquals(listOf("/lyrics"), paths)
        assertEquals(listOf(Lyrics.UNISON), callbacks.map { it.from })
    }

    @Test fun pickedMissIsNotAskedAgainAndDisabledPickIsNotAsked() = runBlocking {
        val paths = Collections.synchronizedList(mutableListOf<String>())
        val s = progressive(setOf(Lyrics.BETTER_LYRICS, Lyrics.UNISON)) { path ->
            paths += path
            if (path == "/getLyrics") null else unison
        }
        assertEquals(Lyrics.UNISON, (s.get(song, Lyrics.BETTER_LYRICS) {} as Lyrics.Timed).from)
        assertEquals(1, paths.count { it == "/getLyrics" })
        val disabled = progressive(setOf(Lyrics.UNISON)) { path ->
            assertEquals("/lyrics", path)
            unison
        }
        assertEquals(Lyrics.UNISON, (disabled.get(song, Lyrics.BETTER_LYRICS) {} as Lyrics.Timed).from)
    }

    @Test fun plainAndMissingFinalAnswersAreCachedWithoutTimedCallbacks() = runBlocking {
        for (body in listOf(JSONObject().put("plainLyrics", "plain words").toString(), null)) {
            val requests = AtomicInteger()
            val s = progressive(setOf(Lyrics.LRCLIB)) { path ->
                requests.incrementAndGet()
                if (path == "/api/get") body else "[]"
            }
            val result = s.get(song, null) { fail("plain or missing lyrics must not publish timed lyrics") }
            if (body == null) assertNull(result) else assertEquals(Lyrics.Plain(listOf("plain words")), result)
            val asked = requests.get()
            assertEquals(result, s.get(song, null) { fail("cached plain or missing lyrics must not publish") })
            assertEquals(result, s.get(song))
            assertEquals(asked, requests.get())
        }
    }

    @Test fun cancellationPropagatesWithoutCachingAnIncompleteFinalAnswer() = runBlocking {
        val release = CountDownLatch(1)
        val started = CountDownLatch(1)
        val requests = AtomicInteger()
        val s = progressive(setOf(Lyrics.BETTER_LYRICS, Lyrics.UNISON)) { path ->
            requests.incrementAndGet()
            if (path == "/getLyrics") {
                started.countDown()
                check(release.await(10, TimeUnit.SECONDS))
                apple()
            } else {
                check(started.await(10, TimeUnit.SECONDS))
                unison
            }
        }
        val early = CompletableDeferred<Unit>()
        val result = async { s.get(song, null) { early.complete(Unit) } }
        try {
            withTimeout(5_000) { early.await() }
            assertEquals(0L, started.count)
            result.cancel(CancellationException("stop lyrics"))
            release.countDown()
            try {
                withTimeout(5_000) { result.await() }
                fail("cancellation must propagate")
            } catch (_: CancellationException) { assertTrue(result.isCancelled) }
        } finally { release.countDown() }
        val retried = s.get(song) as Lyrics.Timed
        assertEquals(Lyrics.BETTER_LYRICS, retried.from)
        assertTrue(requests.get() in 2..3)
    }

    @Test fun lyricsAreGroupedByHowTheyAreTimed() {
        val word = Lyrics.Timed(listOf(LyricLine(0, "a", listOf(LyricWord(0, 5, "a")))))
        assertEquals(LyricsKind.WORD, word.kind())
        assertEquals(LyricsKind.LINE, Lyrics.Timed(listOf(LyricLine(0, "a"))).kind())
        assertEquals(LyricsKind.PLAIN, Lyrics.Plain(listOf("a")).kind())
        assertNotNull(word)
    }
}
