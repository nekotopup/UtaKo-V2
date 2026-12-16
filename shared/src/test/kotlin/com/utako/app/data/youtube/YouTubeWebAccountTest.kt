package com.utako.app.data.youtube

import com.utako.app.data.supabase.AuthError
import com.utako.app.data.supabase.MemorySessionStore
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class YouTubeWebAccountTest {
    private val profile = """{"header":{"activeAccountHeaderRenderer":{"accountName":{"simpleText":"Music listener"},"email":{"simpleText":"listener@example.com"},"accountPhoto":{"thumbnails":[{"url":"https://example.com/avatar.jpg"}]}}}}"""
    @Test fun webLoginReadsPrivateLibraryWithoutDataApiOrSupabase() = runBlocking {
        val paths = mutableListOf<String>()
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request(); paths += request.url.encodedPath
            assertEquals("music.youtube.com", request.url.host)
            assertEquals("SAPISID=test-session", request.header("Cookie"))
            val body = if (request.method == "GET") """{"INNERTUBE_CLIENT_VERSION":"1.20261214.01.00"}"""
            else {
                assertTrue(request.header("Authorization")!!.matches(Regex("SAPISIDHASH [0-9]+_[a-f0-9]{40}")))
                val buffer = okio.Buffer(); request.body!!.writeTo(buffer)
                val input = JSONObject(buffer.readUtf8())
                assertEquals("WEB_REMIX", input.getJSONObject("context").getJSONObject("client").getString("clientName"))
                if (request.url.encodedPath.endsWith("account_menu")) profile
                else if (input.getString("browseId") == "FEmusic_liked_playlists")
                    """{"contents":[{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"Private mix"}]},"navigationEndpoint":{"browseEndpoint":{"browseId":"VLPL_private"}}}}]}"""
                else """{"contents":[{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"x8VYWazR5mE"},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"夜に駆ける"}]}}},{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"YOASOBI"}]}}}],"fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"simpleText":"4:35"}}}]}}]}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body.toResponseBody()).build()
        }.build()
        val store = MemorySessionStore()
        val account = YouTubeWebAccount(client, store)
        account.connect("SAPISID=test-session")
        assertEquals("Music listener", account.profile.value!!.name)
        assertEquals(listOf("LM", "PL_private"), account.playlists().map { it.id })
        val song = account.songs("LM").single()
        assertEquals("夜に駆ける", song.title); assertEquals("YOASOBI", song.artist); assertEquals(275L, song.durationSec)
        assertEquals("Music listener", YouTubeWebAccount(client, store).profile.value!!.name)
        account.disconnect()
        assertNull(store.read()); assertNull(account.profile.value)
        val before = paths.size
        try { account.songs("LM"); fail("Signed-out session must not read YouTube") } catch (_: AuthError) { }
        assertEquals(before, paths.size)
    }
    @Test fun rejectsCookieInjectionAndUnsafePlaylistIdsBeforeNetwork() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { throw AssertionError("No network expected") }.build()
        val account = YouTubeWebAccount(client, MemorySessionStore())
        for (cookie in listOf("", "other=value", "SAPISID=one\r\nX-Injected: yes", "SAPISID=")) {
            try { account.connect(cookie); fail(cookie) } catch (_: IllegalArgumentException) { }
        }
        try { account.songs("../private?cookie=1"); fail("Invalid ID") } catch (_: IllegalArgumentException) { }
    }
    @Test fun refusedReconnectPreservesPreviousSessionAndNeverFollowsRedirect() = runBlocking {
        val original = """{"cookie":"SAPISID=old-session","version":"1.0","profile":{"name":"Old account"}}"""
        val store = MemorySessionStore(original)
        var calls = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            calls++
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(302).message("Redirect")
                .header("Location", "https://example.com/steal-session").body("".toResponseBody()).build()
        }.build()
        val account = YouTubeWebAccount(client, store)
        try { account.connect("SAPISID=new-session"); fail("Redirect refused") } catch (_: AuthError) { }
        assertEquals(1, calls); assertEquals(original, store.read()); assertEquals("Old account", account.profile.value!!.name)
    }
}
