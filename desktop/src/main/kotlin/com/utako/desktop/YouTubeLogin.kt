package com.utako.desktop

import com.utako.app.data.youtube.YouTubeWebAccount
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.WebSocket
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.json.JSONObject

/** A new browser profile owned by this login, never the user's existing Chrome/Edge profile. */
internal class YouTubeLogin : AutoCloseable {
    private val profile = Files.createTempDirectory(File(System.getenv("LOCALAPPDATA"), "Utako/WebLogin").apply { mkdirs() }.toPath(), "login-")
    private var process: Process
    private val browser: File
    init {
        check(Platform.isWindows) { "This login window is available on Windows" }
        browser = listOfNotNull(System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)"), System.getenv("LOCALAPPDATA"))
            .flatMap { base -> listOf(File(base, "Microsoft/Edge/Application/msedge.exe"), File(base, "Google/Chrome/Application/chrome.exe")) }
            .firstOrNull(File::isFile) ?: throw IllegalStateException("Install Chrome or enable Microsoft Edge to sign in.")
        process = ProcessBuilder(browser.path, "--user-data-dir=$profile", "--no-first-run", "--no-default-browser-check", "--new-window",
            "https://accounts.google.com/v3/signin/identifier?service=youtube&continue=https%3A%2F%2Fmusic.youtube.com%2F&flowName=GlifWebSignIn&flowEntry=ServiceLogin&prompt=login")
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
    }
    fun cookies(): String {
        check(!process.isAlive) { "Finish sign-in, then close the separate browser window before connecting." }
        Files.deleteIfExists(profile.resolve("DevToolsActivePort"))
        // Debugging starts only after the user finishes Google authentication and closes the browser.
        process = ProcessBuilder(browser.path, "--user-data-dir=$profile", "--remote-debugging-address=127.0.0.1", "--remote-debugging-port=0",
            "--headless=new", "--no-first-run", "--no-default-browser-check", "https://music.youtube.com/")
            .redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        return try { readCookies() } finally { stopBrowser() }
    }
    private fun readCookies(): String {
        val port = profile.resolve("DevToolsActivePort")
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!Files.isRegularFile(port) && process.isAlive && System.nanoTime() < deadline) Thread.sleep(100)
        check(Files.isRegularFile(port)) { "The login window is not ready. Finish Google sign-in, then try again." }
        val lines = Files.readAllLines(port)
        val number = lines.firstOrNull()?.toIntOrNull()
        check(number != null && number in 1024..65535 && lines.size >= 2 && Regex("/devtools/browser/[A-Za-z0-9-]+").matches(lines[1])) { "Invalid login window endpoint" }
        val answer = CompletableFuture<JSONObject>()
        val listener = object : WebSocket.Listener {
            private val text = StringBuilder()
            override fun onOpen(socket: WebSocket) { socket.request(1) }
            override fun onText(socket: WebSocket, data: CharSequence, last: Boolean): java.util.concurrent.CompletionStage<*>? {
                text.append(data)
                if (text.length > 1024 * 1024) { answer.completeExceptionally(IllegalStateException("Login response is too large")); socket.abort(); return null }
                if (last) {
                    runCatching { JSONObject(text.toString()) }.onSuccess { if (it.optInt("id") == 1) answer.complete(it) }
                    text.setLength(0)
                }
                socket.request(1); return null
            }
            override fun onError(socket: WebSocket, error: Throwable) { answer.completeExceptionally(IllegalStateException("Login window connection failed")) }
        }
        val socket = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build().newWebSocketBuilder()
            .connectTimeout(Duration.ofSeconds(3)).buildAsync(URI("ws://127.0.0.1:$number${lines[1]}"), listener).get(5, TimeUnit.SECONDS)
        try {
            socket.sendText("{\"id\":1,\"method\":\"Storage.getCookies\"}", true).get(5, TimeUnit.SECONDS)
            val json = answer.get(10, TimeUnit.SECONDS)
            check(!json.has("error")) { "Could not read this login session" }
            val cookies = json.getJSONObject("result").getJSONArray("cookies")
            val header = (0 until cookies.length()).map { cookies.getJSONObject(it) }.filter {
                it.optString("domain").removePrefix(".") in setOf("youtube.com", "music.youtube.com", "www.youtube.com")
            }.distinctBy { it.getString("name") }.joinToString("; ") { "${it.getString("name")}=${it.getString("value")}" }
            return YouTubeWebAccount.cookies(header)
        } finally { socket.abort() }
    }
    private fun stopBrowser() {
        // Only this login's processes and generated directory are touched.
        process.toHandle().descendants().use { children -> children.forEach { it.destroy() } }
        process.destroy()
        if (!process.waitFor(2, TimeUnit.SECONDS)) {
            process.toHandle().descendants().use { children -> children.forEach { it.destroyForcibly() } }
            process.destroyForcibly()
            check(process.waitFor(2, TimeUnit.SECONDS)) { "Couldn't close the separate login browser. Close it and try again." }
        }
    }
    override fun close() {
        stopBrowser()
        runCatching { Files.walk(profile).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } } }
    }
}
