package com.utako.desktop

import com.sun.net.httpserver.HttpServer
import com.utako.app.data.supabase.Supabase
import java.awt.Desktop
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One Google sign-in attempt through Supabase OAuth, with a localhost callback on this computer. */
internal class DesktopAccountSignIn(
    private val supabase: Supabase,
    private val scope: CoroutineScope,
    port: Int = 43817,
    private val openBrowser: (String) -> Unit = ::openSystemBrowser,
    private val onResult: (Boolean, String?) -> Unit,
) : AutoCloseable {
    private val server = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0)
    private val boundPort = server.address.port
    private val executor = Executors.newSingleThreadExecutor { Thread(it, "utako-login-$boundPort").apply { isDaemon = true } }
    private val claimed = AtomicBoolean(false)
    private val stopped = AtomicBoolean(false)
    private val delivered = AtomicBoolean(false)
    private var timeoutJob: Job? = null

    init {
        try {
            server.executor = executor
            server.createContext("/callback") { exchange ->
                val path = exchange.requestURI.path
                val url = "http://127.0.0.1:$boundPort${exchange.requestURI}"
                val html = """
                <html><body style="font-family:sans-serif;padding:2rem">
                <h1>Masuk dengan Google</h1>
                <p>Google sign-in is being processed. You can close this tab.</p>
                </body></html>
                """.trimIndent().toByteArray(Charsets.UTF_8)
                if (path != "/callback") {
                    exchange.sendResponseHeaders(404, -1); exchange.close(); return@createContext
                }
                if (!claimed.compareAndSet(false, true)) {
                    exchange.sendResponseHeaders(409, -1); exchange.close(); return@createContext
                }
                exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
                exchange.sendResponseHeaders(200, html.size.toLong())
                exchange.responseBody.use { it.write(html) }
                exchange.close()
                stopServer()
                scope.launch {
                    val ok = runCatching { supabase.finishOAuth(url) }.getOrDefault(false)
                    deliver(ok, if (ok) null else supabase.authMessage.value ?: "Google sign-in wasn't accepted. Please try again.")
                }
            }
            server.start()
            val redirect = "http://127.0.0.1:$boundPort/callback"
            openBrowser(supabase.oauthUrl("google", redirect, scopes = "openid email profile"))
            timeoutJob = scope.launch { delay(10L * 60 * 1000); deliver(false, "Google sign-in expired. Please try again.") }
        } catch (e: Exception) {
            close()
            deliver(false, e.message ?: "Couldn't start Google sign-in.")
        }
    }

    private fun deliver(ok: Boolean, message: String?) {
        timeoutJob?.cancel()
        stopServer()
        if (delivered.compareAndSet(false, true)) onResult(ok, message)
    }

    private fun stopServer() {
        if (stopped.compareAndSet(false, true)) { runCatching { server.stop(0) } }
    }

    override fun close() {
        timeoutJob?.cancel()
        stopServer()
    }
}

private fun openSystemBrowser(url: String) {
    if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
        Desktop.getDesktop().browse(URI(url))
        return
    }
    val os = System.getProperty("os.name").lowercase()
    val cmd = when {
        os.contains("win") -> listOf("rundll32", "url.dll,FileProtocolHandler", url)
        os.contains("mac") -> listOf("open", url)
        else -> listOf("xdg-open", url)
    }
    ProcessBuilder(*cmd.toTypedArray()).redirectError(ProcessBuilder.Redirect.DISCARD).start()
}
