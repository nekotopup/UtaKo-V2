package com.utako.app.data.discord

import com.utako.app.data.source.largeArt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DiscordActivityTest {
    @Test fun coverUsesLargeArtwork() {
        val url = "https://i.ytimg.com/vi/abcdefghijk/mqdefault.jpg"
        assertEquals("https://i.ytimg.com/vi/abcdefghijk/hq720.jpg", largeArt(url))
        val activity = DiscordActivity.of("abcdefghijk", "Song", "Artist", url, 1_000, 3_000, 10_000)
        assertEquals("https://i.ytimg.com/vi/abcdefghijk/hq720.jpg", activity.cover)
    }

    @Test fun coverOnlySentWhenPublic() {
        val activity = DiscordActivity.of("local:1", "Song", "Artist", "file:///tmp/cover.jpg", 0, 3_000, 10_000)
        assertNull(activity.cover)
    }
}
