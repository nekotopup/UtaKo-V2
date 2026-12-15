package com.utako.app.data.youtube

import com.utako.app.data.supabase.AuthError
import com.utako.app.data.supabase.MemorySessionStore
import com.utako.app.data.supabase.Supabase
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class YouTubeAccountTest {
    @Test fun profileUsesChannelThumbnailAndRejectsUnsafeImageUrls() = runBlocking {
        for (url in listOf("https://images.example/channel.jpg", "http://images.example/channel.jpg", "file:///private/photo", "https://user:pass@images.example/photo")) {
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                assertEquals("/youtube/v3/channels", chain.request().url.encodedPath)
                assertEquals("true", chain.request().url.queryParameter("mine"))
                assertEquals("Bearer google-token", chain.request().header("Authorization"))
                val body = org.json.JSONObject().put("items", org.json.JSONArray().put(org.json.JSONObject()
                    .put("id", "UC-channel").put("snippet", org.json.JSONObject().put("title", "Channel name").put("customUrl", "@listener")
                        .put("thumbnails", org.json.JSONObject().put("high", org.json.JSONObject().put("url", url))))))
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body(body.toString().toResponseBody()).build()
            }.build()
            val profile = YouTubeAccount(client) { "google-token" }.profile()!!
            assertEquals("UC-channel", profile.id)
            assertEquals("Channel name", profile.name)
            assertEquals("@listener", profile.handle)
            assertEquals(if (url == "https://images.example/channel.jpg") url else null, profile.avatarUrl)
        }
    }

    @Test fun accountWithoutChannelHasNoInventedProfile() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"items":[]}""".toResponseBody()).build()
        }.build()
        assertNull(YouTubeAccount(client) { "google-token" }.profile())
    }

    @Test fun singleSignInUsesGoogleTokenAcrossRestartAndSupabaseRefreshButNotSignOut() = runBlocking {
        var youtubeRequests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val text = if (request.url.host == "www.googleapis.com") {
                youtubeRequests++
                assertEquals("Bearer google-token", request.header("Authorization"))
                """{"items":[{"id":"PL1","snippet":{"title":"My playlist"},"contentDetails":{"itemCount":2}}]}"""
            } else if (request.url.queryParameter("grant_type") == "refresh_token") {
                """{"access_token":"renewed-supabase-token","refresh_token":"supabase-refresh","expires_in":3600,"user":{"id":"u1","email":"listener@example.com"}}"""
            } else {
                """{"access_token":"supabase-token","provider_token":"google-token","refresh_token":"supabase-refresh","expires_in":3600,"user":{"id":"u1","email":"listener@example.com"}}"""
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(text.toResponseBody()).build()
        }.build()
        val store = MemorySessionStore()
        val supabase = Supabase(client, "https://example.supabase.co", "public-test-key", store)
        val authorize = supabase.oauthUrl("google", "com.utako.app://account/callback").toHttpUrl()
        assertTrue(authorize.queryParameter("scopes")!!.split(' ').contains(YouTubeAccount.SCOPE))
        assertEquals("consent", authorize.queryParameter("prompt"))
        assertTrue(supabase.finishOAuth(authorize.queryParameter("redirect_to")!! + "&code=test"))
        var account = supabase
        val youtube = YouTubeAccount(client) { account.providerToken }
        assertEquals("My playlist", youtube.playlists().single().name)
        store.write(org.json.JSONObject(store.read()!!).put("expires_at", 0).toString())
        account = Supabase(client, "https://example.supabase.co", "public-test-key", store)
        assertEquals("renewed-supabase-token", account.accessToken())
        assertEquals("google-token", account.providerToken)
        assertEquals("PL1", youtube.playlists().single().id)
        account.signOut()
        try { youtube.playlists(); fail("Signed-out sessions must not call YouTube") }
        catch (e: AuthError) { assertTrue(e.message!!.contains("Sign in with Google")) }
        assertEquals(2, youtubeRequests)
    }

    @Test fun expiredOrDeniedGoogleTokensAreNotReportedAsEmptyPlaylists() = runBlocking {
        for (status in listOf(401, 403)) {
            val client = OkHttpClient.Builder().addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(status).message("Denied")
                    .body("{}".toResponseBody()).build()
            }.build()
            try { YouTubeAccount(client) { "expired" }.playlists(); fail("Expected visible auth error") }
            catch (e: AuthError) { assertTrue(e.message!!.contains(if (status == 401) "expired" else "denied")) }
        }
    }
}
