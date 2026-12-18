package com.utako.desktop

import com.utako.app.data.discord.DISCORD_APP_ID
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.window.Tray
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.utako.app.data.StreamResolver
import com.utako.app.data.source.MusicSource
import com.utako.app.data.source.NewPipeSource
import com.utako.app.player.MusicPlayer
import com.utako.app.data.source.OkHttpDownloader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.conflate
import okhttp3.OkHttpClient
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization
import java.io.File
import java.util.concurrent.TimeUnit

// ponytail: retain legacy data path; migrate only when storage layout changes.
fun dataDir(): File = File(Platform.dataRoot(), "spotifry").also { it.mkdirs() }

/** What the screens use. The real one is built by [productionServices]; tests build their own. */
class Services(
    val scope: CoroutineScope, val source: MusicSource, val library: Library, val player: MusicPlayer, setVolume: (Int) -> Unit,
    /** Lyrics for a song; null when no source has them. */
    val lyrics: suspend (com.utako.app.data.source.Song) -> com.utako.app.data.Lyrics? = { null },
    /** Stops the player and closes the database, before the window is built again. */
    val close: () -> Unit = {},
    /** Null in tests that have no real player. */
    val sleep: SleepTimer? = null,
    /** Played songs kept on this computer; null in tests. */
    val replay: ReplayStore? = null,
    /** The song heard (what mpv reads) and where it is in it, in ms; null when nothing plays or in tests. */
    val listening: () -> Pair<String, Long>? = { null },
    /** Starts looking up release years for played songs, for Spotifried; nothing in tests. */
    val lookUpYears: () -> Unit = {},
    /** A line to show over the player bar: a song that couldn't load. Nothing in tests. */
    val notice: kotlinx.coroutines.flow.StateFlow<String?> = kotlinx.coroutines.flow.MutableStateFlow(null),
    /** Headphones or speakers, as the sound server says; null when it can't tell, and in tests. */
    val output: kotlinx.coroutines.flow.StateFlow<SoundOutput?> = kotlinx.coroutines.flow.MutableStateFlow(null),
    /** The playing song's path through mpv, for the Sound path panel; empty in tests. */
    val sound: kotlinx.coroutines.flow.StateFlow<MpvSound> = kotlinx.coroutines.flow.MutableStateFlow(MpvSound()),
    /** Songs whose better copy is on its way for the next play: id to its source. */
    val betterComing: kotlinx.coroutines.flow.StateFlow<Map<String, String>> = kotlinx.coroutines.flow.MutableStateFlow(emptyMap()),
    val getVolume: () -> Float = { 1f },
) {
    internal val volume = PlaybackVolume((getVolume() * 100).toInt(), setVolume)
    val youtubeWeb by lazy { com.utako.app.data.youtube.YouTubeWebAccount(library.client, YouTubeSessionStore(File(library.dir, "private/youtube-web.session"))) }
    val setVolume: (Int) -> Unit = volume::set

    private val listeningRoom = lazy {
        com.utako.app.listentogether.ListenTogether(
            library.client, FilePrefs(File(library.dir, "listen_together.json")), player,
            CoroutineScope(scope.coroutineContext + Dispatchers.Main.immediate),
            getVolume = { volume.percent / 100f }, setVolume = { this.setVolume((it * 100).toInt().coerceIn(0, 100)) },
        )
    }
    val listenTogether get() = listeningRoom.value
    fun closeListenTogether() { if (listeningRoom.isInitialized()) listeningRoom.value.close() }

    /** Set by the window: bring it to the front (the media widget's "open"), and quit. */
    var raise: () -> Unit = {}
    var quit: () -> Unit = {}
    /** Media keys and the desktop's player widget; null without a D-Bus session. */
    var mpris: Mpris? = null

    /** Songs from the picked artists, kept for the run so Home doesn't reshuffle. */
    val artistSongs = com.utako.app.data.ArtistSongs(source)

    /** A song or playlist whose Share dialog is open, from any menu. */
    var sharing by androidx.compose.runtime.mutableStateOf<ShareTarget?>(null)

    /** Playlists brought in from Spotify or YouTube. Lives with the window, so changing pages doesn't stop an import. */
    val importer = com.utako.app.ui.playlists.PlaylistImport(scope, { com.utako.app.data.SpotifyImport.fetch(library.client, it) }, source, library.db.playlists(), library.db.songs())
}

fun productionServices(): Services {
    // idle connections are dropped after 10 s: some networks silently end them, as on the phone
    val client = OkHttpClient.Builder().connectionPool(okhttp3.ConnectionPool(5, 10, TimeUnit.SECONDS)).build()
    Covers.client = client
    NewPipe.init(OkHttpDownloader(client), Localization("en", "US"))
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    lateinit var library: Library
    // a song's sound from Monochrome (lossless) or JioSaavn when turned on and sure of the match, else YouTube
    val source = com.utako.app.data.source.ChoosingSource(
        NewPipeSource(), com.utako.app.data.source.JioSaavnSource(client)::find, { library.settings.jioSaavn.value },
        com.utako.app.data.source.MonochromeSource(client, log = { System.err.println("${java.time.LocalTime.now().withNano(0)} lossless: $it") })::find, { library.settings.monochrome.value },
    )
    val resolver = StreamResolver(source, scope)
    val dir = dataDir()
    library = Library.open(dir, client, resolver)
    val settings = library.settings
    // UTAKO_MPV_ARGS="--ao=null" turns the sound off, for tests
    val args = System.getenv("UTAKO_MPV_ARGS")?.split(' ')?.filter { it.isNotBlank() }.orEmpty()
    val replay = ReplayStore(client, scope, File(dir, "replay")) { settings.cacheMb.value }
    lateinit var better: BetterCopies
    val player = MpvPlayer(resolver, scope, File(dir, "last_queue.json"), args, localFile = library::localFile, recorder = library.recorder, trims = library.trims,
        smartTrims = library.smartTrims, smartTrimOn = { settings.smartTrim.value }, fadeSeconds = { settings.fadeSeconds.value }, transition = { settings.transition.value },
        playFrom = { song, s, alongside -> replay.open(song.id, s.origin, s.url, alongside) },
        related = source::related, notSuggested = library::notSuggested, beatsAllowed = { !settings.skipSilence.value },
        keptCopy = replay::best, onHeard = { s, o -> better.onHeard(s, o) }, onSongChange = { better.upgradeWhenFree(it) },
        onFellBack = { s, b -> if (b != null) { better.offer(s, b); better.download(s) } },
        // the retry in BetterCopies then puts a waiting better copy of the song before in place within 5 s
        onFadeDone = replay::fadedOut,
        audioOutput = library.desktopAudio.value.value,
    )
    // a lossless or JioSaavn copy that answers after the song started is fetched for the next play
    better = BetterCopies(client, source, replay, { player.bufferedAheadMs }, scope)
    source.onBetter = better::offer
    scope.launch { kotlinx.coroutines.flow.combine(settings.speed, settings.pitch, settings.soundStyle) { s, p, style -> Triple(s, p, style) }.collect { (s, p, style) -> player.setSpeedPitch(s, p, style) } }
    scope.launch {
        kotlinx.coroutines.flow.combine(settings.soundStyle, settings.compare) { style, cmp -> if (cmp) null else Sound.style(style) }
            .collect { player.setFilter("style", it) }
    }
    scope.launch { settings.sameLoudness.collect { player.setFilter("loud", if (it) Sound.LOUDNESS else null) } }
    // a drag changes the levels many times a second; mpv gets the latest at most ten times a second
    scope.launch {
        // Compare hears the music without the equalizer and the tuning, as on the phone
        kotlinx.coroutines.flow.combine(settings.eqOn, settings.eqLevels, settings.eqShape, settings.compare) { on, l, shape, cmp -> if (on && !cmp) Sound.equalizer(l, shape) else null }.conflate()
            .collect { player.setFilter("eq", it); kotlinx.coroutines.delay(100) }
    }
    // headphones and speakers keep their own sound, when that is on: the set follows the output as it changes
    val output = SoundOutputWatch(scope).output
    scope.launch {
        kotlinx.coroutines.flow.combine(output, settings.perDevice, ::Pair).collect { (o, on) ->
            if (o != null && on) settings.useSoundSet(if (o.headphones) com.utako.app.data.Settings.HEADPHONES else com.utako.app.data.Settings.SPEAKER)
        }
    }
    scope.launch(Dispatchers.IO) {
        val afs = Sound.available()
        kotlinx.coroutines.flow.combine(settings.tune, settings.compare) { t, cmp -> if (cmp) null else Sound.tune(t) { afs.isEmpty() || it in afs } }.conflate()
            .collect { player.setFilter("tune", it); kotlinx.coroutines.delay(100) }
    }
    scope.launch { settings.mono.collect { player.setFilter("mono", if (it) Sound.MONO else null) } }
    scope.launch { settings.spatial.collect { player.setFilter("space", it?.let(Sound::spatial)); kotlinx.coroutines.delay(100) } }
    // a new strength is heard at once: the filter is set again, as when it is turned on
    scope.launch {
        kotlinx.coroutines.flow.combine(settings.skipSilence, settings.silenceDb, settings.silenceCut) { on, db, cut -> if (on) Sound.skipQuiet(db, cut) else null }
            .conflate().collect { player.setFilter("quiet", it); kotlinx.coroutines.delay(100) }
    }
    // a song already looked up keeps its old source; forget the links so the next play asks again
    scope.launch { kotlinx.coroutines.flow.combine(settings.jioSaavn, settings.monochrome, ::Pair).drop(1).collect { resolver.clear() } }
    val brainz = com.utako.app.data.spotifried.MusicBrainz(client, userAgent = "Utako/$APP_VERSION (https://github.com/nekotopup/Utako-App)")
    lateinit var services: Services
    services = Services(scope, source, library, player, player::setVolume, lyrics = library.lyrics::get, close = { services.closeListenTogether(); services.mpris?.close(); player.close(); replay.close(); library.db.close() }, sleep = SleepTimer(scope, player), replay = replay, listening = player::listening,
        lookUpYears = { lookUpSongYears(library, scope, brainz) }, notice = player.notice, output = output, sound = player.sound, betterComing = better.coming, getVolume = { player.volumeLevel })
    services.lookUpYears()
    library.forYou = com.utako.app.data.ForYouShelf(library.db, source, library.prefs, settings, library::notSuggested, scope).also { it.start() }
    scope.launch { library.musicFolder.refresh() }
    library.updates.checkDaily()
    // media keys and the desktop's player widget go through D-Bus, which only Linux has
    if (Platform.isLinux) services.mpris = Mpris.start(player, scope, services.setVolume, raise = { services.raise() }, quit = { services.quit() })
    if (DISCORD_APP_ID.isNotEmpty()) scope.discordPresence(player, library.discord)
    return services
}

/** The app's messages also go to last.log, written anew each start: opened from a menu, it has no terminal to show them. */
private fun keepLog() = runCatching {
    val file = java.io.FileOutputStream(File(dataDir(), "last.log"))
    val terminal = System.err
    System.setErr(java.io.PrintStream(object : java.io.OutputStream() {
        override fun write(b: Int) { terminal.write(b); file.write(b) }
        override fun write(b: ByteArray, off: Int, len: Int) { terminal.write(b, off, len); file.write(b, off, len) }
        override fun flush() { terminal.flush(); file.flush() }
    }, true))
}

fun main() {
    keepLog()
    window()
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private fun window() = application {
    com.utako.app.data.AppVersion.name = desktopVersion
    // a restored backup changes every setting: the window is built again from the files
    var generation by remember { mutableStateOf(0) }
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.window.LocalWindowExceptionHandlerFactory provides LoggedErrors) { key(generation) {
        val started = remember { runCatching { productionServices() }.onFailure { System.err.println("${java.time.LocalTime.now().withNano(0)} start failed:"); it.printStackTrace() } }
        val services = started.getOrNull()
        var restarting by remember { mutableStateOf(false) }
        if (services == null) StartFailedWindow(started.exceptionOrNull())
        else {
            MainWindow(services, restarting, restart = { restarting = true })
            // the old screens leave first: one last redraw of them would read from the closed database and crash
            if (restarting) LaunchedEffect(Unit) { services.close(); generation++ }
        }
    } }
}

/** A crash inside a window still shows Compose's error box, but its full story goes to last.log first, so a report can say where. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
private object LoggedErrors : androidx.compose.ui.window.WindowExceptionHandlerFactory {
    override fun exceptionHandler(window: java.awt.Window) = androidx.compose.ui.window.WindowExceptionHandler { e ->
        System.err.println("${java.time.LocalTime.now().withNano(0)} window crashed ($APP_VERSION, ${System.getProperty("os.name")}):")
        e.printStackTrace()
        androidx.compose.ui.window.DefaultWindowExceptionHandlerFactory.exceptionHandler(window).onException(e)
    }
}

@androidx.compose.runtime.Composable
private fun ApplicationScope.StartFailedWindow(error: Throwable?) {
    val state = rememberWindowState(size = DpSize(720.dp, 480.dp))
    Window(onCloseRequest = ::exitApplication, title = "Utako", state = state, undecorated = true) {
        UtakoTheme {
            androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Palette.bg)) {
                WindowChrome(state, ::exitApplication)
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) { StartFailed(error) }
            }
        }
    }
}

/** Close everything and kill the process for good, so nothing lingers in Task Manager. */
private fun quitApplication(s: com.utako.desktop.Services) {
    runCatching { s.close() }
    System.exit(0)
}

@androidx.compose.runtime.Composable
private fun ApplicationScope.MainWindow(services: Services, restarting: Boolean, restart: () -> Unit) {
    // with "keep playing in the tray" on, the close button hides the window and the music goes on; Quit in Settings stops it.
    // Off (the default), closing quits. The tray's own menu can't be trusted: on KDE it never opens.
    val keepInTray by services.library.keepInTray.collectAsState()
    val trayOk = remember { androidx.compose.ui.window.isTraySupported } && keepInTray
    var shown by remember { mutableStateOf(true) }
    val icon = Logo.painter()
    if (trayOk && !restarting) {
        val st by services.player.state.collectAsState()
        Tray(
            Logo.painter(), tooltip = "Utako", onAction = { shown = true; services.raise() },
            menu = {
                Item("Open Utako", onClick = { shown = true; services.raise() })
                Item(if (st.wantsPlay) "Pause" else "Play", onClick = { services.player.toggle() })
                Item("Next", onClick = { services.player.next() })
                Separator()
                Item("Quit", onClick = { services.quit() })
            },
        )
    }
    val windowState = rememberWindowState(size = DpSize(1280.dp, 800.dp))
    val before = remember { arrayOf(androidx.compose.ui.window.WindowPlacement.Floating) }
    val closeWindow: () -> Unit = { if (trayOk) shown = false else quitApplication(services) }
    Window(
        visible = shown, onCloseRequest = closeWindow, title = "Utako", icon = icon, undecorated = true,
        state = windowState, onPreviewKeyEvent = { fullScreenKey(it, windowState, before) },
    ) {
        LaunchedEffect(services) {
            services.raise = { shown = true; window.toFront(); window.requestFocus() }
            services.quit = { quitApplication(services) }
        }
        window.minimumSize = java.awt.Dimension(900, 600)
        if (!restarting) ApplyTheme(services)
        UtakoTheme {
            androidx.compose.foundation.layout.Column(Modifier.fillMaxSize().background(Palette.bg)) {
                WindowChrome(windowState, closeWindow)
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                    if (!restarting) App(services, restart = restart)
                }
            }
        }
    }
}

/**
 * Full screen: F11 turns it on and off (on a Mac also Ctrl ⌘ F, its own shortcut), Esc leaves it. The window's earlier
 * size, or maximized, comes back on leaving ([before] keeps it).
 */
private fun fullScreenKey(e: androidx.compose.ui.input.key.KeyEvent, state: androidx.compose.ui.window.WindowState, before: Array<androidx.compose.ui.window.WindowPlacement>): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    val full = state.placement == androidx.compose.ui.window.WindowPlacement.Fullscreen
    val toggle = e.key == Key.F11 || (Platform.isMac && e.key == Key.F && e.isCtrlPressed && e.isMetaPressed)
    if (!toggle && !(full && e.key == Key.Escape)) return false
    if (full) state.placement = before[0]
    else { before[0] = state.placement; state.placement = androidx.compose.ui.window.WindowPlacement.Fullscreen }
    return true
}

/** What the window says when the app can't start, in plain words with the one thing to do. */
@androidx.compose.runtime.Composable
fun StartFailed(error: Throwable?) {
    val missing = error is MpvMissing || error?.cause is MpvMissing
    androidx.compose.foundation.layout.Column(
        // mpv's own words can run long: the text scrolls, and can be selected to copy into a bug report
        androidx.compose.ui.Modifier.fillMaxSize().background(Palette.bg).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(40.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        androidx.compose.material3.Text(if (missing) "Utako needs mpv" else "Utako couldn't start", fontSize = 28.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        androidx.compose.foundation.text.selection.SelectionContainer { androidx.compose.material3.Text(
            if (missing && Platform.isWindows) "Utako plays music through mpv, which should come inside Utako, and it can't be started. Install Utako again, or put mpv.exe next to Utako's own files."
            else if (missing && Platform.isMac) "Utako plays music through mpv, which should come inside Utako, and it can't be started. Download Utako again and drag it into Applications."
            else if (missing) "Utako plays music through mpv, and mpv isn't installed. Install it with your package manager, for example:\n\n    sudo pacman -S mpv\n    sudo apt install mpv\n\nThen open Utako again."
            else "Something went wrong while starting: ${error?.message ?: "unknown error"}",
            color = Palette.ink2, fontSize = 15.sp, lineHeight = 22.sp, modifier = androidx.compose.ui.Modifier.padding(top = 14.dp),
        ) }
    }
}

/** Runs [block] when Enter is pressed in a text field. */
fun Modifier.onEnter(block: () -> Unit): Modifier = onKeyEvent { if (it.type == KeyEventType.KeyDown && it.key == Key.Enter) { block(); true } else false }
