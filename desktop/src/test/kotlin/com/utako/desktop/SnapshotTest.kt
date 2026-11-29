package com.utako.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import com.utako.app.data.source.MusicSource
import com.utako.app.data.source.ResolvedStream
import com.utako.app.data.source.Song
import com.utako.app.player.MusicPlayer
import com.utako.app.player.PlayerUiState
import com.utako.app.player.RepeatMode
import com.utako.app.player.Trim
import com.utako.app.data.db.toEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Test
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File

/** Draws the window to a picture without a screen: PNGs land in build/snapshots for a look. */
class SnapshotTest {
    private val songs = listOf(
        Song("a", "Atap Rumah", "Rumah Timur", 190, null), Song("b", "Lampu Kota", "Nara Senja", 197, null), Song("c", "Paper Boats", "The Paper Kites Club", 204, null),
        Song("d", "Jalan Pulang", "Kala Biru", 211, null), Song("e", "Sore Ini", "Dewi Lintang", 218, null), Song("f", "Halte Terakhir", "Rumah Timur", 225, null),
    )
    private val fakeSource = object : MusicSource {
        override suspend fun search(query: String) = songs
        override suspend fun resolve(song: Song, low: Boolean) = ResolvedStream("", "", 0, 0)
        override suspend fun related(song: Song) = emptyList<Song>()
        override suspend fun searchPages(query: String, type: com.utako.app.data.source.SearchType) = listOf("Lagu Rindu", "Senja di Kota", "Hujan Bulan Juni", "Pulang", "Rumah Kaca").mapIndexed { i, n ->
            com.utako.app.data.source.PageLink(type, "https://example.org/$i", n, if (type == com.utako.app.data.source.SearchType.ARTISTS) "" else "Kala Biru", null)
        }
        override suspend fun page(link: com.utako.app.data.source.PageLink) = com.utako.app.data.source.PageContent(link.name, "Kala Biru", "Album", null, songs)
        override suspend fun playableSongs(link: com.utako.app.data.source.PageLink) = 6
    }
    private val fakePlayer = object : MusicPlayer {
        override val state = MutableStateFlow(PlayerUiState(current = songs[3], isPlaying = true, wantsPlay = true, durationMs = 211_000, queue = songs, currentIndex = 3, repeatMode = RepeatMode.ALL))
        override val position = MutableStateFlow(84_000L)
        override fun playList(songs: List<Song>, startIndex: Int, from: String?) = Unit
        override fun toggle() = Unit; override fun pause() = Unit; override fun next() = Unit; override fun previous() = Unit
        override fun seekTo(ms: Long) = Unit; override fun cycleShuffle() = Unit; override fun remove(index: Int, id: String) = Unit
        override fun insert(index: Int, song: Song, upcoming: List<Int>?) = Unit; override fun move(from: Int, to: Int) = Unit
        override fun cycleRepeat() = Unit; override fun skipTo(index: Int) = Unit
        override fun setTrim(id: String, trim: Trim?, skip: Boolean) = Unit; override fun listen(atMs: Long, forMs: Long?) = Unit
    }

    private var githubDown = false
    private val RELEASES_JSON = """[
        {"tag_name":"desktop-v0.8.0","published_at":"2026-11-14T09:12:00Z","body":"## What's new\n- **Update** installs the new version inside the app\n- Copy to Music folder follows the folder chosen in Settings"},
        {"tag_name":"v0.16.1","published_at":"2026-11-13T09:12:00Z","body":"phone only"},
        {"tag_name":"desktop-v0.7.0","published_at":"2026-11-11T09:12:00Z","body":"- Desktop and phone share one code base\n- New headline on the website"},
        {"tag_name":"desktop-v0.6.0","published_at":"2026-11-03T09:12:00Z","body":"Fixes for lyrics that ran out of step"}]"""

    private fun library(seed: Boolean = true): Library {
        val db = androidx.room.Room.inMemoryDatabaseBuilder<com.utako.app.data.db.AppDatabase>(factory = { com.utako.app.data.db.AppDatabase_Impl() })
            .setDriver(androidx.sqlite.driver.bundled.BundledSQLiteDriver()).setQueryCoroutineContext(kotlinx.coroutines.Dispatchers.IO).build()
        val client = okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            if (githubDown) throw java.io.IOException("offline")
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1).code(200).message("OK").body(RELEASES_JSON.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val dir = java.nio.file.Files.createTempDirectory("utako-snap").toFile()
        if (githubDown) dir.resolve("change_log.json").writeText("""[{"v":"0.7.0","d":"2026-11-11T09:12:00Z","n":"• Desktop and phone share one code base"},{"v":"0.6.0","d":"2026-11-03T09:12:00Z","n":"Fixes for lyrics that ran out of step"}]""")
        listOf("songs/a.m4a" to 1_700_000, "songs/c.m4a" to 900_000, "songs/a.jpg" to 120_000, "replay/x.m4a" to 650_000, "music.db" to 90_000).forEach { (n, b) ->
            dir.resolve(n).also { it.parentFile.mkdirs() }.writeBytes(ByteArray(b))
        }
        val lib = Library(db, com.utako.app.data.MemoryPrefs(), com.utako.app.data.MemoryPrefs(), com.utako.app.data.MemoryPrefs(), dir, client,
            com.utako.app.data.StreamResolver(fakeSource))
        if (seed) kotlinx.coroutines.runBlocking {
            songs.forEach { db.songs().upsert(it.toEntity()) }
            db.songs().markSaved("a", "/x/a", null, 1); db.songs().markSaved("c", "/x/c", null, 2); db.songs().markSaved("e", "/x/e", null, 3)
            songs.forEachIndexed { i, s -> db.history().record(s.id, 100L + i) }
            val road = db.playlists().create("Road trip 2019"); songs.forEach { db.playlists().addSong(road, it.id) }
            val rain = db.playlists().create("Hujan"); songs.take(3).forEach { db.playlists().addSong(rain, it.id) }
            db.playlists().create("Fokus").also { songs.takeLast(2).forEach { s -> db.playlists().addSong(it, s.id) } }
            // three weeks of evenings and a few mornings, so Your rotation has something to draw
            val now = System.currentTimeMillis(); val day = 86_400_000L
            for (d in 0 until 21) for (k in 0 until (d * 7 % 5)) {
                val at = now - d * day - (k * 37 % 11) * 3_600_000L
                db.listens().insert(com.utako.app.data.db.ListenEntity(at, songs[(d + k) % songs.size].id, 120 + (d * 13 + k * 29) % 180))
            }
        }
        return lib
    }

    private fun shoot(name: String, route: Route, library: Library = library(), height: Int = 800, width: Int = 1280,
        lyrics: com.utako.app.data.Lyrics? = null, query: String? = null, setup: (Services) -> Unit = {}) {
        val services = Services(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO), fakeSource, library, fakePlayer, setVolume = {}, lyrics = { lyrics })
        setup(services)
        val scene = ImageComposeScene(width, height, Density(1f)) { UtakoTheme { App(services, startOn = route, initialQuery = query ?: if (route == Route.Search) "kala biru" else "") } }
        var t = 0L
        repeat(40) { scene.render(t); t += 50_000_000; Thread.sleep(25) }
        val png = scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes
        File("build/snapshots").apply { mkdirs() }.resolve("$name.png").writeBytes(png)
        scene.close()
    }

    @Test fun homeAndRotation() {
        shoot("home", Route.Home)
        shoot("rotation", Route.Rotation)
    }

    @Test fun artistsAndLyrics() {
        val lib = library()
        shoot("home-no-artists", Route.Home, lib, height = 1500)
        lib.settings.setArtists(listOf("Kala Biru", "Rumah Timur", "Nara Senja", "Dewi Lintang").map { com.utako.app.data.PickedArtist(it, "https://example.org/$it", null) })
        shoot("home-artists", Route.Home, lib, height = 1500)
        shoot("artists-page", Route.Artists, lib, height = 1300)
        lib.settings.setLyricsSource(com.utako.app.data.Lyrics.PORTATO, false)
        lib.recentSearches.add("kala biru")
        lib.prefs.edit().putString("desktop_settings_group", "Lyrics").apply()
        shoot("settings-lyrics", Route.Settings, lib, height = 2300)
    }

    @Test fun qualityLabel() {
        val before = fakePlayer.state.value
        for ((n, q) in listOf("hires" to "Hi-Res Lossless", "opus" to "Opus 160 kbps")) {
            fakePlayer.state.value = before.copy(quality = q)
            shoot("quality-$n", Route.Home, height = 800)
            val services = Services(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO), fakeSource, library(), fakePlayer, setVolume = {})
            val scene = ImageComposeScene(1280, 800, Density(1f)) { UtakoTheme { App(services, startNowPlaying = true) } }
            var t = 0L
            repeat(40) { scene.render(t); t += 50_000_000; Thread.sleep(25) }
            File("build/snapshots").resolve("quality-np-$n.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            scene.close()
        }
        fakePlayer.state.value = before
    }

    @Test fun smallFour() {
        val lib = library()
        kotlinx.coroutines.runBlocking { songs.forEachIndexed { i, s -> repeat(6 - i) { lib.db.plays().count(s.id, 1000L + it) } } }
        lib.settings.setAccent("CUSTOM", 0xFF8A5CF5.toInt())
        val before = fakePlayer.state.value
        fakePlayer.state.value = before.copy(trim = com.utako.app.player.Trim(10_000, 200_000))
        shoot("small-home", Route.Home, lib, height = 1900)
        shoot("small-settings", Route.Settings, lib, height = 2500)
        fakePlayer.state.value = before
    }

    @Test fun spotifried() {
        val lib = library()
        shoot("rotation-tall", Route.Rotation, lib, height = 1300)
        shoot("spotifried", Route.Spotifried, lib)
        shoot("rotation-wide", Route.Rotation, lib, height = 1040, width = 1920)
        shoot("home-wide", Route.Home, lib, height = 1040, width = 1920)
        kotlinx.coroutines.runBlocking {
            val state = spotifriedState(lib.db.listens().observeAll().first(), emptyList(), null, "Ali")
            savePictures(state, File("build/snapshots"))
        }
    }

    @Test fun musicFolder() {
        val lib = library()
        val dir = MusicFolderTest.makeSongs()
        kotlinx.coroutines.runBlocking { lib.musicFolder.choose(dir); lib.musicFolder.refresh() }
        savedFilter = com.utako.app.ui.saved.SavedFilter.Phone
        shoot("search-folder", Route.Search, lib)
        shoot("saved-folder", Route.Saved, lib)
        savedFilter = com.utako.app.ui.saved.SavedFilter.All
        shoot("saved-all", Route.Saved, lib)
        kotlinx.coroutines.runBlocking { lib.musicFolder.choose(File(dir, "a very long folder name that goes on/and another one inside it/nothing")); lib.musicFolder.refresh() }
        savedFilter = com.utako.app.ui.saved.SavedFilter.Phone
        shoot("saved-folder-empty", Route.Saved, lib)
        lib.prefs.edit().putString("desktop_settings_group", "Music").apply()
        shoot("settings-folder", Route.Settings, lib, height = 1400)
        savedFilter = com.utako.app.ui.saved.SavedFilter.All
    }

    @Test fun share() {
        val lib = library()
        val song = ShareTarget.of(songs[3])
        val words = com.utako.app.data.Lyrics.Plain(listOf("Hujan turun di atas atap", "Kita diam, tak ada yang bicara, hanya suara hujan di jendela", "Kopi dingin di meja depan"))
        shoot("share-dialog", Route.Home, lib) { it.sharing = song }
        shoot("share-picture", Route.Picture(song, Route.Home), lib, lyrics = words)
        val list = ShareTarget.of("Road trip 2019", songs)
        shoot("share-playlist", Route.Playlists, lib) { it.sharing = list }
        val ink = cardInk(CardBackground.COVER, null, Palette.accentChoice.dark)
        kotlinx.coroutines.runBlocking {
            File("build/snapshots/share-story.png").writeBytes(picturePng(song, words.lines[1], true, ink))
            File("build/snapshots/share-square.png").writeBytes(picturePng(song, words.lines[0], false, cardInk(CardBackground.ACCENT, null, Palette.accentChoice.dark)))
            File("build/snapshots/share-list.png").writeBytes(picturePng(list, null, false, cardInk(CardBackground.BLACK, null, Palette.accentChoice.dark)))
        }
    }

    /** Every Settings group, then the narrow list, a group opened in a narrow window, the light theme, and the change log with GitHub unreachable. */
    @Test fun settingsGroups() {
        val lib = library()
        lib.settings.setSpatialOn(true); lib.settings.setSkipSilence(true)
        listOf("Sound", "Look", "Music", "Lyrics", "Storage", "History", "About", "Changes").forEach { g ->
            lib.prefs.edit().putString("desktop_settings_group", g).apply()
            shoot("settings-g-${g.lowercase()}", Route.Settings, lib, height = if (g == "Sound") 2000 else 900)
        }
        lib.prefs.edit().putString("desktop_settings_group", "Look").apply()
        shoot("settings-narrow", Route.Settings, lib, width = 640, height = 800)
        lib.prefs.edit().putString("desktop_settings_group", "Storage").apply()
        lib.settings.setTheme(com.utako.app.data.ThemeMode.LIGHT)
        shoot("settings-g-storage-light", Route.Settings, lib, height = 1000)
        lib.settings.setTheme(com.utako.app.data.ThemeMode.DARK)
        githubDown = true
        val offline = library()
        offline.prefs.edit().putString("desktop_settings_group", "Changes").apply()
        shoot("settings-g-changes-offline", Route.Settings, offline, height = 900)
        githubDown = false
    }

    @Test fun settingsLightAndDark() {
        val lib = library()
        shoot("settings", Route.Settings, lib)
        lib.settings.setTheme(com.utako.app.data.ThemeMode.LIGHT); lib.settings.setAccent("BLUE", 0)
        shoot("settings-light", Route.Settings, lib)
        shoot("home-light", Route.Home, lib)
        Palette.dark = true; Palette.accentChoice = AccentChoice.EMBER
    }

    @Test fun nowPlaying() {
        val lines = listOf(
            com.utako.app.data.LyricLine(0, "Hujan turun di atas atap"), com.utako.app.data.LyricLine(20_000, "Kita diam, tak ada yang bicara"),
            com.utako.app.data.LyricLine(40_000, "Kopi dingin di meja depan", listOf(
                com.utako.app.data.LyricWord(40_000, 41_000, "Kopi "), com.utako.app.data.LyricWord(41_000, 42_000, "dingin "),
                com.utako.app.data.LyricWord(88_000, 89_000, "di "), com.utako.app.data.LyricWord(89_000, 90_000, "meja "), com.utako.app.data.LyricWord(90_000, 91_000, "depan"))),
            com.utako.app.data.LyricLine(100_000, "Pagi ini terasa lain"), com.utako.app.data.LyricLine(120_000, "Lampu jalan belum padam"),
        )
        val services = Services(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO), fakeSource, library(), fakePlayer, setVolume = {}, lyrics = { com.utako.app.data.Lyrics.Timed(lines) })
        // a cover from disk, so the record and the blurred picture behind show
        val before = fakePlayer.state.value
        val art = File("src/main/resources/banner/evening.jpg").absolutePath
        fakePlayer.state.value = before.copy(current = before.current!!.copy(thumbnailUrl = "file://$art"), from = "Road trip 2019")
        for ((name, w, h) in listOf(Triple("nowplaying", 1280, 800), Triple("nowplaying-wide", 1920, 1040), Triple("fulllyrics", 1280, 800))) {
            startFullLyrics = name == "fulllyrics"
            val scene = ImageComposeScene(w, h, Density(1f)) { UtakoTheme { App(services, startNowPlaying = true) } }
            var t = 0L
            repeat(60) { scene.render(t); t += 50_000_000; Thread.sleep(25) }
            File("build/snapshots").apply { mkdirs() }.resolve("$name.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            scene.close()
        }
        startFullLyrics = false
        fakePlayer.state.value = before
    }

    @Test fun firstLaunchAndImport() {
        val fresh = Services(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO), fakeSource, library(seed = false), fakePlayer, setVolume = {})
        fun draw(name: String, services: Services, route: Route = Route.Home, before: () -> Unit = {}) {
            val scene = ImageComposeScene(1280, 800, Density(1f)) { UtakoTheme { App(services, startOn = route) } }
            before()
            var t = 0L
            repeat(40) { scene.render(t); t += 50_000_000; Thread.sleep(25) }
            File("build/snapshots").apply { mkdirs() }.resolve("$name.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            scene.close()
        }
        draw("firstlaunch", fresh)
        val full = Services(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO), fakeSource, library(), fakePlayer, setVolume = {})
        draw("import", full, Route.Playlists) { full.importer.open() }
    }

    /** Draws the logo as a 512 pixel picture for the AppImage; it lands in packaging/ when this test runs. */
    @Test fun logoPicture() {
        val scene = ImageComposeScene(512, 512, Density(1f)) {
            androidx.compose.foundation.Image(androidx.compose.ui.graphics.vector.rememberVectorPainter(Logo.image), null, androidx.compose.ui.Modifier.fillMaxSize())
        }
        val png = scene.render(0).encodeToData(EncodedImageFormat.PNG)!!.bytes
        File("packaging").apply { mkdirs() }.resolve("utako.png").writeBytes(png)
        scene.close()
    }

    @Test fun pages() {
        val lib = library()
        kotlinx.coroutines.runBlocking {
            val evening = java.time.LocalDate.now().atTime(20, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            for (k in 0 until 10) {
                val s = Song("m$k", "Evening song $k", "Rumah Timur", 200, null)
                lib.db.songs().upsert(s.toEntity())
                repeat(2) { d -> lib.db.listens().insert(com.utako.app.data.db.ListenEntity(evening - d * 86_400_000L - k * 60_000L, s.id, 150)) }
            }
        }
        shoot("search", Route.Search, lib)
        shoot("home", Route.Home, lib)
        shoot("saved", Route.Saved, lib)
        shoot("playlists", Route.Playlists, lib)
        shoot("playlist", Route.Playlist(1), lib)
        // 0.4: what Search finds besides songs, the empty Search with recent searches and moods, a page, a mood
        lib.recentSearches.add("kala biru"); lib.recentSearches.add("hindia")
        shoot("search-empty", Route.Search, lib, query = "")
        searchType = com.utako.app.data.source.SearchType.ALBUMS
        shoot("search-albums", Route.Search, lib)
        searchType = com.utako.app.data.source.SearchType.SONGS
        val link = com.utako.app.data.source.PageLink(com.utako.app.data.source.SearchType.ALBUMS, "https://example.org/a", "Lagu Rindu", "Kala Biru", null)
        shoot("page-album", Route.Found(link, Route.Search), lib)
        shoot("mood", Route.MoodList(MOODS[0]), lib)
        shoot("home-tall", Route.Home, lib, height = 1500)
        shoot("playlist-order", Route.Playlist(1), lib)
        lib.updates.available.value = DesktopRelease("0.3.0", "https://example.org")
        lib.prefs.edit().putString("desktop_settings_group", "About").apply()
        shoot("update", Route.Settings, lib, height = 1400)
    }

    /** With UTAKO_BACKUP set: restores a real backup and draws the pages with it, covers included. Pictures stay in build/. */
    @Test fun pagesWithARealBackup() {
        val path = System.getenv("UTAKO_BACKUP") ?: return
        Covers.client = okhttp3.OkHttpClient()
        val db = androidx.room.Room.inMemoryDatabaseBuilder<com.utako.app.data.db.AppDatabase>(factory = { com.utako.app.data.db.AppDatabase_Impl() })
            .setDriver(androidx.sqlite.driver.bundled.BundledSQLiteDriver()).setQueryCoroutineContext(kotlinx.coroutines.Dispatchers.IO).build()
        val dir = java.nio.file.Files.createTempDirectory("utako-real").toFile()
        val lib = Library(db, com.utako.app.data.MemoryPrefs(), com.utako.app.data.MemoryPrefs(), com.utako.app.data.MemoryPrefs(), dir, okhttp3.OkHttpClient(), com.utako.app.data.StreamResolver(fakeSource))
        kotlinx.coroutines.runBlocking { lib.backups.restore(com.utako.app.data.readBackup(File(path).inputStream())) }
        for ((name, route) in listOf("real-home" to Route.Home, "real-playlists" to Route.Playlists, "real-playlist" to Route.Playlist(1), "real-saved" to Route.Saved)) {
            val services = Services(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO), fakeSource, lib, fakePlayer, setVolume = {})
            val scene = ImageComposeScene(1280, 800, Density(1f)) { UtakoTheme { App(services, startOn = route) } }
            var t = 0L
            repeat(120) { scene.render(t); t += 50_000_000; Thread.sleep(40) }
            File("build/snapshots").apply { mkdirs() }.resolve("$name.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            scene.close()
        }
    }
}
