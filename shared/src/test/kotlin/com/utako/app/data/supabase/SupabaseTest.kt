package com.utako.app.data.supabase

import com.utako.app.data.source.Song
import kotlinx.coroutines.runBlocking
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

    @Test fun signingInKeepsTheSessionAndRefreshesIt() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"access_token":"a1","refresh_token":"r1","expires_in":3600,"user":{"id":"u1","email":"me@example.com"}}"""))
        val store = MemorySessionStore()
        val s = api(store)
        assertEquals("me@example.com", s.signIn("me@example.com", "pw").email)
        assertEquals("u1", s.userId)
        assertTrue(s.signedIn)
        assertTrue(store.read()!!.contains("r1"))
        // the request carried the publishable key, and the body the credentials
        val sent = server.takeRequest()
        assertEquals("sb_publishable_x", sent.getHeader("apikey"))
        assertEquals("grant_type=password", sent.path!!.substringAfter('?'))

        // a token about to run out is swapped for a new one before a table call
        server.enqueue(MockResponse().setBody("""{"access_token":"a2","refresh_token":"r2","expires_in":3600,"user":{"id":"u1","email":"me@example.com"}}"""))
        server.enqueue(MockResponse().setBody("[]"))
        val soon = Supabase(OkHttpClient(), server.url("/").toString().removeSuffix("/"), "k",
            MemorySessionStore("""{"access_token":"old","refresh_token":"r1","expires_at":0,"user":{"id":"u1","email":"me@example.com"}}"""))
        soon.get("playlists?select=id")
        val refresh = server.takeRequest()
        assertEquals("refresh_token", refresh.path!!.substringAfter("grant_type="))
        assertTrue(refresh.body.readUtf8().contains("\"refresh_token\":\"r1\""))
        assertEquals("Bearer a2", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun aRefusedSignInSaysWhy() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(400).setBody("""{"msg":"Invalid login credentials"}"""))
        try { api().signIn("me@example.com", "no"); throw AssertionError("should fail") }
        catch (e: AuthError) { assertEquals("Invalid login credentials", e.message) }
    }

    @Test fun aTableCallWithoutASignInFails() = runBlocking {
        try { api().get("playlists"); throw AssertionError("should fail") }
        catch (e: AuthError) { assertEquals("Sign in first", e.message) }
    }

    @Test fun theProvidersAnswerIsReadFromAfterTheHash() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"id":"u9","email":"new@example.com"}"""))
        val store = MemorySessionStore()
        val s = api(store)
        val ok = s.finishOAuth("com.utako.app:/redirect#access_token=at&refresh_token=rt&expires_in=3600&token_type=bearer")
        assertTrue(ok); assertEquals("new@example.com", s.email); assertEquals("u9", s.userId)
        assertTrue(store.read()!!.contains("\"refresh_token\":\"rt\""))
        assertFalse(s.finishOAuth("com.utako.app:/redirect#error=access_denied"))
    }

    @Test fun aBadAnswerChangesNothing() = runBlocking {
        val s = api()
        assertFalse(s.finishOAuth("x#error=access_denied&error_description=nope"))
        assertNull(s.email)
        assertFalse(s.signedIn)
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
