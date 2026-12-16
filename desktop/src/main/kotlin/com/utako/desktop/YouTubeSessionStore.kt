package com.utako.desktop

import com.utako.app.data.supabase.SessionStore
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Base64

/** Windows DPAPI binds session cookies to this Windows user; never store them in FilePrefs/backup. */
internal class YouTubeSessionStore(private val file: File) : SessionStore {
    @Synchronized override fun read(): String? = if (file.isFile) crypt(file.readBytes(), false).toString(Charsets.UTF_8) else null
    @Synchronized override fun write(text: String?) {
        if (text == null) { Files.deleteIfExists(file.toPath()); return }
        val bytes = crypt(text.toByteArray(Charsets.UTF_8), true)
        file.parentFile.mkdirs()
        val temporary = Files.createTempFile(file.parentFile.toPath(), "youtube-session-", ".tmp")
        try {
            Files.write(temporary, bytes)
            try { Files.move(temporary, file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING) }
            catch (_: java.nio.file.AtomicMoveNotSupportedException) { Files.move(temporary, file.toPath(), StandardCopyOption.REPLACE_EXISTING) }
        } finally { Files.deleteIfExists(temporary) }
    }
    private fun crypt(bytes: ByteArray, encrypt: Boolean): ByteArray {
        check(Platform.isWindows) { "Windows session storage is unavailable" }
        require(bytes.size <= 65536)
        val method = if (encrypt) "Protect" else "Unprotect"
        val script = "Add-Type -AssemblyName System.Security; \$b=[Convert]::FromBase64String([Console]::ReadLine()); [Console]::Write([Convert]::ToBase64String([Security.Cryptography.ProtectedData]::$method(\$b,\$null,[Security.Cryptography.DataProtectionScope]::CurrentUser)))"
        val process = ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command", script).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            process.outputStream.bufferedWriter().use { it.write(Base64.getEncoder().encodeToString(bytes)); it.newLine() }
            val result = process.inputStream.bufferedReader().readText()
            check(process.waitFor() == 0) { "Could not protect the YouTube session on this Windows account" }
            return Base64.getDecoder().decode(result)
        } finally { process.destroy() }
    }
}
