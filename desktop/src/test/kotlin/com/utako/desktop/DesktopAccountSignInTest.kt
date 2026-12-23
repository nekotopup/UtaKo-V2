package com.utako.desktop

import com.sun.net.httpserver.HttpServer
import com.utako.app.data.supabase.MemorySessionStore
import com.utako.app.data.supabase.Supabase
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URI
import java.net.URLDecoder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopAccountSignInTest {
    @Test fun localhostCallbackCompletesGoogleSignIn() = runBlocking {
        val fake = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        fake.createContext("/auth/v1/token") { exchange ->
            exchange.requestBody.readBytes()
            val body = """{"access_token":"test-access","refresh_token":"test-refresh","expires_in":3600,"user":{"id":"u1","email":"listener@example.com"}}"""
                .toByteArray()
            exchange.responseHeaders.add("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        fake.start()
        val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
        val store = MemorySessionStore()
        val supabase = Supabase(OkHttpClient(), "http://127.0.0.1:${fake.address.port}", "test", store)
        val result = CompletableDeferred<Pair<Boolean, String?>>()
        var login: DesktopAccountSignIn? = null
        var openedUrl: String? = null
        try {
            login = DesktopAccountSignIn(supabase, scope, port = 0, openBrowser = { url ->
                openedUrl = url
                val redirectTo = URI(url).rawQuery.split('&').first { it.startsWith("redirect_to=") }
                    .substringAfter("redirect_to=").let { URLDecoder.decode(it, "UTF-8") }
                Thread {
                    val connection = URI("$redirectTo&code=test").toURL().openConnection() as HttpURLConnection
                    connection.connectTimeout = 5000
                    connection.readTimeout = 5000
                    runCatching { connection.responseCode; connection.inputStream.use { it.readBytes() } }
                    connection.disconnect()
                }.apply { isDaemon = true; start() }
            }) { ok, message -> result.complete(ok to message) }
            val (ok, message) = withTimeout(5000) { result.await() }
            assertTrue(openedUrl!!.startsWith("http://127.0.0.1:${fake.address.port}/auth/v1/authorize?"))
            assertTrue(ok)
            assertNull(message)
            assertEquals("listener@example.com", supabase.email)
            assertTrue(supabase.signedIn)
        } finally {
            login?.close()
            scope.cancel()
            fake.stop(0)
        }
    }
}
