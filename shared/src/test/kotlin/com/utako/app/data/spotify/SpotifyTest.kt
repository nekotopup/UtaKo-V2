package com.utako.app.data.spotify

import com.utako.app.data.supabase.MemorySessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Parser shapes and the account token/session plumbing, no network needed. Fixtures mirror Auvalys 5.0's. */
class SpotifyTest {
    @Test fun parsesLibraryPagesAndSongs() {
        val lib = SpotifyParsers.playlists(SpotifyParsers.parse(
            """{"data":{"me":{"libraryV3":{"__typename":"LibraryPage","totalCount":2,"items":[{"item":{"__typename":"PlaylistResponseWrapper","_uri":"spotify:playlist:1111111111111111111111","data":{"__typename":"Playlist","uri":"spotify:playlist:1111111111111111111111","name":"Jalan","ownerV2":{"data":{"name":"Dapz"}},"images":{"items":[{"sources":[{"url":"https://i.scdn.co/image/a","width":640},{"url":"https://i.scdn.co/image/b","width":300},{"url":"https://i.scdn.co/image/c","width":60}]}]}}}},{"item":{"__typename":"FolderResponseWrapper","_uri":"spotify:user:x:folder:1","data":{"__typename":"Folder"}}}]}}}}""",
        ))
        assertEquals(1, lib.items.size)
        val p = lib.items.single()
        assertEquals("Jalan", p.name)
        assertEquals("Dapz", p.owner)
        assertEquals("https://i.scdn.co/image/b", p.coverUrl)
        assertEquals(2, lib.received)
        assertEquals(2, lib.total)
        assertEquals("1111111111111111111111", p.id)
        assertFalse(p.isLikedSongs)
    }

    @Test fun parsesPlaylistAndLikedSongPages() {
        val page = SpotifyParsers.playlistPage(SpotifyParsers.parse(
            """{"data":{"playlistV2":{"__typename":"Playlist","name":"Jalan","content":{"totalCount":3,"items":[{"itemV2":{"__typename":"TrackResponseWrapper","data":{"__typename":"Track","uri":"spotify:track:a","name":"Hati-Hati di Jalan","trackDuration":{"totalMilliseconds":242000},"artists":{"items":[{"profile":{"name":"Tulus"}}]},"albumOfTrack":{"name":"Manusia","uri":"spotify:album:m","coverArt":{"sources":[{"url":"https://i.scdn.co/image/x","width":300}]}}}}},{"itemV2":{"__typename":"EpisodeOrChapterResponseWrapper","data":{"__typename":"Episode"}}},{"itemV2":{"__typename":"TrackResponseWrapper","data":{"__typename":"RestrictedContent"}}}]}}}}""",
        ))
        assertEquals(1, page.tracks.size)
        assertEquals(2, page.skipped)
        assertEquals(3, page.received)
        assertEquals(242000L, page.tracks.single().durationMs)
        assertEquals("Manusia", page.tracks.single().album)
        assertEquals("Tulus", page.tracks.single().artists.single())
        assertEquals("spotify:track:a", page.tracks.single().uri)
        assertEquals(3, page.total)

        val liked = SpotifyParsers.likedPage(SpotifyParsers.parse(
            """{"data":{"me":{"library":{"tracks":{"__typename":"UserLibraryTrackPage","totalCount":1,"items":[{"addedAt":{"isoString":"2026-01-01T00:00:00Z"},"track":{"_uri":"spotify:track:b","data":{"__typename":"Track","name":"Monokrom","duration":{"totalMilliseconds":213000},"artists":{"items":[{"profile":{"name":"Tulus"}}]}}}}]}}}}}""",
        ))
        assertEquals("spotify:track:b", liked.tracks.single().uri)
        assertEquals(213000L, liked.tracks.single().durationMs)
        assertEquals("Monokrom", liked.tracks.single().title)
        assertEquals(1, liked.total)
        assertEquals(1, liked.received)
    }

    @Test fun parsesProfile() {
        val profile = SpotifyParsers.profile(SpotifyParsers.parse(
            """{"data":{"me":{"profile":{"name":"Listener","username":"listener","avatar":{"sources":[{"url":"https://i.scdn.co/image/a","width":160},{"url":"https://i.scdn.co/image/b","width":640}]}}}}}""",
        ))
        assertEquals("Listener", profile.name)
        assertEquals("listener", profile.username)
        assertEquals("https://i.scdn.co/image/a", profile.avatarUrl)
    }

    @Test fun parsesTokenAnswer() {
        val answer = SpotifyParsers.tokenAnswer(
            """{"clientId":"abc","accessToken":"BQX","accessTokenExpirationTimestampMs":4102444800000,"isAnonymous":false}""",
            1_000L,
        )
        assertTrue(answer != null && !answer.anonymous)
        val token = answer!!.token!!
        assertEquals("BQX", token.accessToken)
        assertEquals("abc", token.clientId)
        assertEquals(4102444800000L, token.expiresAtMs)

        val anonymous = SpotifyParsers.tokenAnswer("""{"clientId":"abc","accessToken":"BQX","isAnonymous":true}""", 1_000L)
        assertTrue(anonymous != null && anonymous.anonymous)
        assertEquals("BQX", anonymous!!.token!!.accessToken)

        val short = SpotifyParsers.tokenAnswer("""{"clientId":"abc","accessToken":"BQX","accessTokenExpirationTimestampMs":500,"isAnonymous":false}""", 1_000L)
        assertTrue(short != null && short.token != null)
        assertEquals(1_000L + 3_600_000L, short!!.token!!.expiresAtMs)

        assertNull(SpotifyParsers.tokenAnswer("""{"clientId":"abc","accessToken":"","isAnonymous":false}"""))
        assertTrue(isRetiredQuery("""{"errors":[{"message":"PersistedQueryNotFound"}]}"""))
    }

    @Test fun parsesFrontPageAndQueryIds() {
        val config = java.util.Base64.getEncoder().encodeToString("{\"clientVersion\":\"1.3.12\"}".toByteArray())
        val front = SpotifyWebPlayer.parseFront(
            """<html><script id="appServerConfig" type="text/plain">$config</script>
                <script src="https://open.spotifycdn.com/cdn/build/web-player/web-player.abc.js"></script></html>""",
        )
        assertEquals("1.3.12", front.clientVersion)
        assertEquals(listOf("https://open.spotifycdn.com/cdn/build/web-player/web-player.abc.js"), front.scripts)

        val ids = SpotifyWebPlayer.queryIds("""["libraryV3","query","1111111111111111111111111111111111111111111111111111111111111111"]""")
        assertEquals("1111111111111111111111111111111111111111111111111111111111111111", ids["libraryV3"])
        assertEquals(6, SpotifyWebPlayer.BUILT_IN_QUERIES.size)
    }

    @Test fun keepsOneTokenPerSession() = runBlocking {
        val store = MemorySessionStore()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val token = SpotifyToken("t1", "client1", System.currentTimeMillis() + 3_600_000L)
        var fetches = 0
        val account = SpotifyAccount(
            okhttp3.OkHttpClient(),
            store,
            { fetches++; token },
            scope,
        )
        assertFalse(account.connected.value)
        assertFalse(account.connect("bad cookie; injected"))
        assertFalse(account.connect("short"))
        assertTrue(account.connect("sp_dc-abc"))
        assertSame(token, account.token())
        assertSame(token, account.token())
        assertEquals(1, fetches)

        account.disconnect()
        assertFalse(account.connected.value)
        assertNull(account.cookie())
        try {
            account.token()
            throw AssertionError("token after disconnect")
        } catch (e: SpotifySignInException) {
            assertTrue(e.reason is SpotifyException.SignInExpired)
        }
        assertEquals(1, fetches)
    }

    @Test fun refusesCookieHeaders() {
        assertTrue(SpotifyAccount.validCookie("a-b_c.d=e+f/g"))
        assertFalse(SpotifyAccount.validCookie(""))
        assertFalse(SpotifyAccount.validCookie("a b"))
        assertFalse(SpotifyAccount.validCookie("a;b"))
        assertFalse(SpotifyAccount.validCookie("a\nb"))
    }
}