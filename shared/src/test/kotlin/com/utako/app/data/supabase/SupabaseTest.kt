package com.utako.app.data.supabase

import com.utako.app.data.source.Song
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SupabaseTest {
    private val server = MockWebServer()
    private fun api(store: SessionStore = MemorySessionStore()) = Supabase(
        OkHttpClient(), server.url("/").toString().removeSuffix("/"), "sb_publishable_x", store, log = { println("log: $it") },
    )

    private val redirect = "com.utako.app://account/callback"
    private val tokenResponse = """{"access_token":"at","refresh_token":"rt","expires_in":3600,"user":{"id":"u9","email":"new@example.com"}}"""
    private val oldSession = """{"access_token":"old","refresh_token":"r1","expires_at":4102444800000,"user":{"id":"u1","email":"me@example.com"}}"""

    private fun callback(s: Supabase): String = s.oauthUrl("google", redirect).toHttpUrl().queryParameter("redirect_to")!!

    @Test fun googleEmailMustMatchEvenAfterRestartBeforeReplacingAnExistingAccount() = runBlocking {
        val store = MemorySessionStore(oldSession)
        val authorize = api(store).oauthUrl("google", redirect, loginHint = "  listener+music@example.com  ").toHttpUrl()
        assertEquals("listener+music@example.com", authorize.queryParameter("login_hint"))
        val callback = authorize.queryParameter("redirect_to")!!
        assertFalse(callback.contains("listener"))
        val restarted = api(store)
        server.enqueue(MockResponse().setBody(tokenResponse))
        assertFalse(restarted.finishOAuth("$callback&code=different"))
        assertTrue(restarted.authMessage.value!!.contains("different account"))
        assertEquals("me@example.com", api(store).email)
        assertFalse(restarted.finishOAuth("$callback&code=replay"))
        val next = restarted.oauthUrl("google", redirect, loginHint = "New@Example.com").toHttpUrl()
        server.enqueue(MockResponse().setBody(tokenResponse))
        assertTrue(restarted.finishOAuth(next.queryParameter("redirect_to")!! + "&code=matching"))
        assertEquals("new@example.com", api(store).email)
        assertNull(restarted.authMessage.value)
    }

    @Test fun googleUsesPkceAndSurvivesProcessRestartWithoutLosingTheOldSession() = runBlocking {
        val store = MemorySessionStore(oldSession)
        val s = api(store)
        val authorize = s.oauthUrl("google", redirect).toHttpUrl()
        val pending = org.json.JSONObject(store.read()!!).getJSONObject("pending_oauth")
        val verifier = pending.getString("verifier")
        val challenge = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
            java.security.MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        assertEquals("google", authorize.queryParameter("provider"))
        assertEquals("s256", authorize.queryParameter("code_challenge_method"))
        assertEquals(challenge, authorize.queryParameter("code_challenge"))
        assertTrue(verifier.matches(Regex("[A-Za-z0-9_-]{43}")))
        assertFalse(authorize.toString().contains(verifier))
        assertEquals("old", s.accessToken())
        assertEquals("old", api(store).accessToken())
        val answer = authorize.queryParameter("redirect_to")!! + "&code=auth-code"
        server.enqueue(MockResponse().setBody(tokenResponse))
        val restarted = api(store)
        assertTrue(restarted.finishOAuth(answer))
        val sent = server.takeRequest()
        assertEquals("/auth/v1/token?grant_type=pkce", sent.path)
        assertEquals("sb_publishable_x", sent.getHeader("apikey"))
        val body = org.json.JSONObject(sent.body.readUtf8())
        assertEquals("auth-code", body.getString("auth_code"))
        assertEquals(verifier, body.getString("code_verifier"))
        assertEquals("new@example.com", restarted.email)
        assertEquals("u9", restarted.userId)
        assertEquals("at", api(store).accessToken())
        assertFalse(org.json.JSONObject(store.read()!!).has("pending_oauth"))
        assertFalse(restarted.finishOAuth(answer))
        assertEquals(1, server.requestCount)
    }

    @Test fun oldSessionsStillRefreshBeforeTableCalls() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"access_token":"a2","refresh_token":"r2","expires_in":3600,"user":{"id":"u1","email":"me@example.com"}}"""))
        server.enqueue(MockResponse().setBody("[]"))
        val soon = api(MemorySessionStore(oldSession.replace("4102444800000", "0")))
        soon.get("playlists?select=id")
        val refresh = server.takeRequest()
        assertEquals("/auth/v1/token?grant_type=refresh_token", refresh.path)
        assertEquals("r1", org.json.JSONObject(refresh.body.readUtf8()).getString("refresh_token"))
        assertEquals("Bearer a2", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun googleProfileSurvivesRestartAndRefreshAndClearsOnSignOut() = runBlocking {
        val store = MemorySessionStore()
        val s = api(store)
        val answer = callback(s) + "&code=profile"
        val response = org.json.JSONObject(tokenResponse)
        response.getJSONObject("user").put("user_metadata", org.json.JSONObject()
            .put("full_name", "Listener").put("avatar_url", "https://images.example/avatar.jpg"))
        server.enqueue(MockResponse().setBody(response.toString()))
        assertTrue(s.finishOAuth(answer))
        assertEquals(GoogleProfile("new@example.com", "Listener", "https://images.example/avatar.jpg"), s.profile)
        val saved = org.json.JSONObject(store.read()!!).put("expires_at", 0)
        store.write(saved.toString())
        val restarted = api(store)
        assertEquals(s.profile, restarted.profile)
        server.enqueue(MockResponse().setBody(tokenResponse))
        assertEquals("at", restarted.accessToken())
        assertEquals(s.profile, api(store).profile)
        restarted.signOut()
        assertNull(restarted.profile)
        assertNull(api(store).profile)
    }

    @Test fun legacyProfileHasNoInventedNameOrAvatarAndUnsafeAvatarIsIgnored() = runBlocking {
        assertEquals(GoogleProfile("me@example.com", null, null), api(MemorySessionStore(oldSession)).profile)
        val s = api()
        val answer = callback(s) + "&code=profile"
        val response = org.json.JSONObject(tokenResponse)
        response.getJSONObject("user").put("user_metadata", org.json.JSONObject()
            .put("name", "Listener").put("picture", "file:///private/photo.jpg"))
        server.enqueue(MockResponse().setBody(response.toString()))
        assertTrue(s.finishOAuth(answer))
        assertEquals("Listener", s.profile?.name)
        assertNull(s.profile?.avatarUrl)
    }

    @Test fun aTableCallWithoutASignInFails() = runBlocking {
        try { api().get("playlists"); throw AssertionError("should fail") }
        catch (e: AuthError) { assertEquals("Sign in first", e.message) }
    }

    @Test fun untrustedCallbacksNeverConsumeTheAttemptOrReplaceASession() = runBlocking {
        val store = MemorySessionStore(oldSession)
        val s = api(store)
        val answer = callback(s)
        val saved = store.read()
        listOf(
            "$redirect?code=unsolicited",
            "$answer&code=c&state=duplicate",
            "$answer&code=%invalid",
            answer.replace("account/callback", "account/other") + "&code=c",
            answer.replace("com.utako.app", "attacker") + "&code=c",
            answer.replace("state=", "state=wrong") + "&code=c",
            "$answer#access_token=attacker&refresh_token=attacker",
            "$answer&code=c#access_token=attacker",
            "$answer&access_token=attacker",
        ).forEach {
            assertFalse(it, s.finishOAuth(it))
            assertEquals(saved, store.read())
            assertEquals("me@example.com", s.email)
        }
        assertEquals(0, server.requestCount)
        server.enqueue(MockResponse().setBody(tokenResponse))
        assertTrue(s.finishOAuth("$answer&code=real"))
    }

    @Test fun matchingProviderErrorsConsumeOnlyTheAttempt() = runBlocking {
        for (suffix in listOf("&error=access_denied", "#error=access_denied&error_description=No+thanks", "")) {
            val store = MemorySessionStore(oldSession)
            val s = api(store)
            val answer = callback(s)
            assertFalse(s.finishOAuth(answer + suffix))
            assertEquals("old", s.accessToken())
            assertEquals("me@example.com", api(store).email)
            assertFalse(org.json.JSONObject(store.read()!!).has("pending_oauth"))
            assertTrue(s.authMessage.value!!.isNotBlank())
            assertFalse(s.finishOAuth("$answer&code=replayed"))
        }
        assertEquals(0, server.requestCount)
    }

    @Test fun refusedOrMalformedExchangesCannotReplaceExistingSessionOrReplay() = runBlocking {
        for (response in listOf(
            MockResponse().setResponseCode(400).setBody("""{"error_description":"invalid code"}"""),
            MockResponse().setBody("""{"access_token":"at","user":{}}"""),
            MockResponse().setBody("not json"),
        )) {
            val store = MemorySessionStore(oldSession)
            val s = api(store)
            val answer = callback(s) + "&code=c"
            server.enqueue(response)
            assertFalse(s.finishOAuth(answer))
            assertEquals("old", s.accessToken())
            assertFalse(s.finishOAuth(answer))
        }
        assertEquals(3, server.requestCount)
    }

    @Test fun expiredAttemptsAndSignOutInvalidateCallbacks() = runBlocking {
        val store = MemorySessionStore(oldSession)
        val s = api(store)
        val answer = callback(s)
        val saved = org.json.JSONObject(store.read()!!)
        saved.getJSONObject("pending_oauth").put("created_at", System.currentTimeMillis() - 601_000)
        store.write(saved.toString())
        val restarted = api(store)
        assertFalse(restarted.finishOAuth("$answer&code=c"))
        assertEquals("old", restarted.accessToken())
        val newer = callback(restarted)
        restarted.signOut()
        assertNull(store.read())
        assertFalse(restarted.finishOAuth("$newer&code=c"))
        assertFalse(api(store).signedIn)
        assertEquals(0, server.requestCount)
    }

    @Test fun startingAgainInvalidatesOnlyThePreviousAttempt() = runBlocking {
        val store = MemorySessionStore(oldSession)
        val s = api(store)
        val first = callback(s)
        val second = callback(s)
        assertFalse(s.finishOAuth("$first&code=old"))
        server.enqueue(MockResponse().setBody(tokenResponse))
        assertTrue(s.finishOAuth("$second&code=new"))
        assertEquals(1, server.requestCount)
    }

    @Test fun refreshKeepsThePendingAttemptAlongsideLegacySessionFields() = runBlocking {
        val store = MemorySessionStore(oldSession.replace("4102444800000", "0"))
        val s = api(store)
        val answer = callback(s)
        // Refresh must retain its owner; changing accounts requires the explicit OAuth exchange below.
        server.enqueue(MockResponse().setBody(tokenResponse.replace("u9", "u1")))
        assertEquals("at", s.accessToken())
        assertEquals("/auth/v1/token?grant_type=refresh_token", server.takeRequest().path)
        assertTrue(org.json.JSONObject(store.read()!!).has("pending_oauth"))
        server.enqueue(MockResponse().setBody(tokenResponse))
        assertTrue(api(store).finishOAuth("$answer&code=c"))
    }

    @Test fun signOutWhileExchangingCannotRestoreTheSession() = runBlocking {
        val store = MemorySessionStore(oldSession)
        val s = api(store)
        val answer = callback(s) + "&code=c"
        server.enqueue(MockResponse().setBody(tokenResponse).setBodyDelay(100, java.util.concurrent.TimeUnit.MILLISECONDS))
        val finish = async(kotlinx.coroutines.Dispatchers.Default) { s.finishOAuth(answer) }
        assertEquals("/auth/v1/token?grant_type=pkce", server.takeRequest().path)
        s.signOut()
        assertFalse(finish.await())
        assertFalse(s.signedIn)
        assertNull(store.read())
    }

    @Test fun anUnpersistedAttemptCannotOpenSignIn() {
        val broken = object : SessionStore {
            override fun read() = oldSession
            override fun write(text: String?) {}
        }
        val s = api(broken)
        try { s.oauthUrl("google", redirect); throw AssertionError("should fail") }
        catch (e: IllegalStateException) { assertEquals("Couldn't save account sign-in on this device", e.message) }
        assertEquals("me@example.com", s.email)
    }

    @Test fun anUnsolicitedImplicitSessionIsRejected() = runBlocking {
        val s = api()
        assertFalse(s.finishOAuth("$redirect#access_token=attacker&refresh_token=attacker"))
        assertFalse(s.signedIn)
        assertEquals(0, server.requestCount)
    }

    @Test fun aLocalSongNeverGetsALinkButAYoutubeOneDoes() {
        val a = Song("dQ7xk2LmPa0", "Paper Lanterns", "Mira Vale", 200, null)
        assertEquals("https://c21.utako.biz.id/dQ7xk2LmPa0", com.utako.app.data.ShareText.link(a))
    }

    @Test fun aC21LinkReadsBackLikeAYoutubeOne() {
        val text = "Paper Lanterns – Mira Vale\nc21.utako.biz.id/dQ7xk2LmPa0"
        val got = com.utako.app.data.ShareText.read(text)!!
        assertEquals(listOf("dQ7xk2LmPa0"), got.songs.map { it.id })
        assertEquals("Paper Lanterns", got.songs.first().title)
    }

    @Test fun aBareC21LinkIsStillSkipped() {
        assertNull(com.utako.app.data.ShareText.read("https://c21.utako.biz.id/dQ7xk2LmPa0"))
    }

    @Test fun theOldYoutubeLinksStillRead() {
        val old = "Road trip · 1 song, shared from Utako\n\n1. Paper Lanterns – Mira Vale\nyoutu.be/dQ7xk2LmPa0"
        assertEquals(listOf("dQ7xk2LmPa0"), com.utako.app.data.ShareText.read(old)!!.songs.map { it.id })
    }
}
