package com.utako.desktop

import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class YouTubeSessionStoreTest {
    @Test fun windowsSessionIsEncryptedAndDisconnectRemovesIt() {
        assumeTrue(Platform.isWindows)
        val dir = Files.createTempDirectory("utako-session-test")
        val file = dir.resolve("youtube.session").toFile()
        try {
            val store = YouTubeSessionStore(file)
            val text = "{\"cookie\":\"SAPISID=test-cookie\"}"
            store.write(text)
            assertFalse(file.readBytes().toString(Charsets.UTF_8).contains("test-cookie"))
            assertEquals(text, YouTubeSessionStore(file).read())
            store.write(null); assertFalse(file.exists()); assertNull(store.read())
        } finally { Files.deleteIfExists(file.toPath()); Files.deleteIfExists(dir) }
    }
}
