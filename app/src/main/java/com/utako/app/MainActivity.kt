package com.utako.app

import androidx.lifecycle.createSavedStateHandle
import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.consumeWindowInsets
import com.utako.app.ui.FadeBarSpec
import com.utako.app.ui.SlideOverlay
import com.utako.app.ui.FadeBar
import com.utako.app.ui.BarTab
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import com.utako.app.ui.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import android.net.Uri
import com.utako.app.data.source.PageLink
import com.utako.app.data.source.SearchType
import com.utako.app.data.source.Song
import com.utako.app.ui.home.PageActions
import com.utako.app.ui.home.MOODS
import com.utako.app.ui.home.Mood
import com.utako.app.ui.home.MoodScreen
import com.utako.app.ui.home.MoodViewModel
import com.utako.app.ui.home.PageScreen
import com.utako.app.ui.home.PageViewModel
import com.utako.app.ui.AddToPlaylistSheet
import com.utako.app.ui.Icons
import com.utako.app.ui.MenuAction
import com.utako.app.ui.SongMenuSheet
import com.utako.app.ui.SleepTimerSheet
import com.utako.app.player.SleepState
import com.utako.app.player.SoundStyle
import com.utako.app.player.clockText
import com.utako.app.player.Trim
import com.utako.app.player.canEndAt
import com.utako.app.player.canStartAt
import com.utako.app.player.clipText
import com.utako.app.ui.components.LocalImageClient
import com.utako.app.ui.goToTab
import com.utako.app.ui.components.MiniPlayer
import com.utako.app.ui.home.HomeScreen
import com.utako.app.ui.home.HomeViewModel
import com.utako.app.ui.home.SearchScreen
import com.utako.app.ui.settings.SettingsScreen
import com.utako.app.ui.settings.SettingsViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.ui.nowplaying.KeepScreenOn
import com.utako.app.ui.nowplaying.NowPlayingContent
import com.utako.app.player.hasOutputPicker
import com.utako.app.player.showOutputPicker
import com.utako.app.ui.nowplaying.NowPlayingViewModel
import com.utako.app.ui.nowplaying.SoundStyleSheet
import com.utako.app.ui.playlists.NameDialog
import com.utako.app.ui.playlists.PlaylistDetailScreen
import com.utako.app.ui.playlists.PlaylistsScreen
import com.utako.app.ui.playlists.PlaylistsViewModel
import com.utako.app.ui.playlists.ImportViewModel
import com.utako.app.data.SpotifyImport
import com.utako.app.data.ShareText
import com.utako.app.ui.share.ImportSharedPage
import com.utako.app.ui.share.MakePicturePage
import com.utako.app.ui.share.SharePlaylistSheet
import com.utako.app.ui.share.ShareSongSheet
import com.utako.app.ui.share.ShareTarget
import kotlinx.coroutines.launch
import com.utako.app.ui.saved.SavedScreen
import com.utako.app.data.source.isLocal
import com.utako.app.data.source.isRadio
import com.utako.app.data.source.toStation
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import com.utako.app.ui.saved.SavedViewModel
import com.utako.app.ui.theme.MusicTheme

object Routes {
    const val LISTEN = "listen"
    const val SEARCH = "search"
    const val SETTINGS = "settings"
    const val LISTEN_TOGETHER = "settings/listen-together"
    const val EQUALIZER = "settings/equalizer"
    const val STORAGE = "settings/storage"
    const val SETTINGS_SOUND = "settings/sound"
    const val SETTINGS_LOOK = "settings/look"
    const val SETTINGS_THEME = "settings/theme"
    const val SETTINGS_PHONE = "settings/phone"
    const val SETTINGS_LYRICS = "settings/lyrics"
    const val SETTINGS_PERF = "settings/perf"
    const val SETTINGS_ISLAND = "settings/island"
    const val SETTINGS_SEARCH = "settings/search"
    const val SETTINGS_ASK = "settings/ask"
    const val SETTINGS_HISTORY = "settings/history"
    const val SETTINGS_ABOUT = "settings/about"
    const val SETTINGS_CHANGELOG = "settings/changelog"
    const val ACCOUNT = "settings/account"
    const val SPOTIFY = "spotify"
    const val SPOTIFY_LIBRARY = "spotify/library"
    const val SPOTIFY_PLAYLIST = "spotify/playlist?uri={uri}&name={name}&owner={owner}&cover={cover}"
    fun spotifyPlaylist(p: com.utako.app.data.spotify.SpotifyPlaylistInfo) = "spotify/playlist?uri=${Uri.encode(p.uri)}&name=${Uri.encode(p.name)}&owner=${Uri.encode(p.owner.orEmpty())}&cover=${Uri.encode(p.coverUrl.orEmpty())}"
    const val PROFILE = "profile"
    const val TITIK_TEMU = "profile/titik-temu"
    const val SAVED = "saved"
    const val PLAYLISTS = "playlists"
    const val PLAYLIST = "playlist/{id}"
    fun playlist(id: Long) = "playlist/$id"
    const val PAGE = "page?type={type}&url={url}&name={name}&by={by}&art={art}"
    fun page(l: PageLink) = "page?type=${l.type.name}&url=${Uri.encode(l.url)}&name=${Uri.encode(l.name)}&by=${Uri.encode(l.by)}&art=${Uri.encode(l.thumbnailUrl.orEmpty())}"
    const val MOOD = "mood?name={name}"
    const val LISTENING = "listening"
    const val SPOTIFRIED = "spotifried"
    const val RADIO = "radio"
    fun mood(m: Mood) = "mood?name=${Uri.encode(m.name)}"
}

private val barTabs = listOf(
    BarTab(Routes.LISTEN, "Home", Icons.Home),
    BarTab(Routes.SEARCH, "Search", Icons.Search),
    BarTab(Routes.SAVED, "Saved", Icons.Saved),
    BarTab(Routes.PLAYLISTS, "Playlists", Icons.List),
)

class MainActivity : ComponentActivity() {
    /** Text another app shared with Utako, until the app has read it. */
    private val shared = mutableStateOf<String?>(null)
    /** A song a link asked for (utako://song/<id>), until it has been found and played. */
    private val songLink = mutableStateOf<String?>(null)

    private fun sharedText(intent: Intent?) = intent?.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        sharedText(intent)?.let { shared.value = it }
        intent.getStringExtra(EXTRA_SONG_ID)?.let { songLink.value = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // the manifest's starting theme only paints the splash; the app itself keeps the plain theme
        setTheme(android.R.style.Theme_DeviceDefault_NoActionBar)
        super.onCreate(savedInstanceState)
        // only on a fresh start: after turning the phone the same message would be read again
        if (savedInstanceState == null) { shared.value = sharedText(intent); songLink.value = intent.getStringExtra(EXTRA_SONG_ID) }
        enableEdgeToEdge()
        val container = (application as MusicApp).container
        // the account sync runs while the app is open; starting it here rather than in MusicApp keeps it out of tests
        container.account
        setContent {
            val theme by container.settings.theme.collectAsStateWithLifecycle()
            val accent by container.settings.accent.collectAsStateWithLifecycle()
            val accentColor by container.settings.accentColor.collectAsStateWithLifecycle()
            val context = androidx.compose.ui.platform.LocalContext.current
            val colors = androidx.compose.runtime.remember(accent, accentColor) {
                com.utako.app.ui.theme.accentFor(com.utako.app.ui.theme.AccentChoice.of(accent), accentColor, context)
            }
            val black by container.settings.pureBlack.collectAsStateWithLifecycle()
            val liquidGlass by container.settings.liquidGlass.collectAsStateWithLifecycle()
            val lens by container.settings.glassLens.collectAsStateWithLifecycle()
            val blur by container.settings.glassBlur.collectAsStateWithLifecycle()
            val icons by container.settings.iconStyle.collectAsStateWithLifecycle()
            val font by container.settings.appFont.collectAsStateWithLifecycle()
            val weight by container.settings.fontWeight.collectAsStateWithLifecycle()
            val paperStyle by container.settings.paperStyle.collectAsStateWithLifecycle()
            val sakugaStyle by container.settings.sakugaStyle.collectAsStateWithLifecycle()
            val neoStyle by container.settings.neoStyle.collectAsStateWithLifecycle()
            val displaySize by container.settings.displaySize.collectAsStateWithLifecycle()
            MusicTheme(theme, colors, black, liquidGlass, lens, blur, icons, font, weight, paperStyle = paperStyle, sakugaStyle = sakugaStyle, neoStyle = neoStyle, displaySize = displaySize) {
                AppShell(container, shared.value, { shared.value = null }, songLink.value, { songLink.value = null })
            }
        }
    }

    companion object {
        const val EXTRA_SONG_ID = "utako.song_id"
    }
}

/** [queueIndex]: where the song sits in the queue, for a suggestion's "Not this song". */
private data class MenuTarget(val song: Song, val playlistId: Long? = null, val fromPlayer: Boolean = false, val queueIndex: Int? = null, val forYou: Boolean = false)

@Composable
fun AppShell(c: AppContainer, sharedText: String? = null, onSharedRead: () -> Unit = {}, linkedSongId: String? = null, onSongLinkRead: () -> Unit = {}) {
    val nav = rememberNavController()
    val backEntry by nav.currentBackStackEntryAsState()
    val route = backEntry?.destination?.route
    var settingsAtBottom by remember { mutableStateOf(false) }
    var barScrollProgress by remember { mutableStateOf(0f) }
    // each tab starts with its bar whole; only that page's own scroll shrinks it
    LaunchedEffect(route) { barScrollProgress = 0f }
    // an artist's photo and a playlist's cover run up under the status bar, so those pages get no top padding and no orange glow
    val artistPage = route == Routes.PLAYLIST || (route == Routes.PAGE && backEntry?.arguments?.getString("type") == SearchType.ARTISTS.name)

    val listeningOwner by c.supabase.userIdFlow.collectAsStateWithLifecycle()
    val home: HomeViewModel = viewModel(key = "home-listening:$listeningOwner", factory = viewModelFactory { initializer { HomeViewModel(c.source, c.db.history(), c.db.songs(), c.player, c.recentSearches, c.db.plays().observeMostPlayed(5), c.localMusic.songs, c::warm, c.listens.observeAll(), c.forYou) } })
    val savedVm: SavedViewModel = viewModel(factory = viewModelFactory { initializer { SavedViewModel(c.db.songs(), c.downloads, c.player, c.localMusic, c.db.history(), c.restoreQueue) } })
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val backupActions = com.utako.app.ui.settings.rememberBackupActions(viewModel(factory = viewModelFactory { initializer {
        com.utako.app.ui.settings.BackupViewModel(c.backups, { appContext.contentResolver.openOutputStream(it, "wt") }, { appContext.contentResolver.openInputStream(it) }) {
            // Settings reads its values once, so the restored ones need a fresh start
            appContext.startActivity(android.content.Intent.makeRestartActivityTask(android.content.ComponentName(appContext, MainActivity::class.java)))
            Runtime.getRuntime().exit(0)
        }
    } }))
    val artistNames = remember { com.utako.app.ui.names.ArtistNames(c.settings, com.utako.app.data.NameLogos(java.io.File(c.filesDir, "artist_logos")), c.artistLogos) }
    val playlistCovers = remember { com.utako.app.data.PlaylistCovers(java.io.File(c.filesDir, "playlist_covers")) }
    val plVm: PlaylistsViewModel = viewModel(factory = viewModelFactory { initializer { PlaylistsViewModel(c.db.playlists(), c.db.songs(), c.player, com.utako.app.data.PlaylistOrders(c.prefs), playlistCovers, com.utako.app.data.NameLogos(java.io.File(c.filesDir, "playlist_logos")), c.downloads) } })
    val listeningRow: com.utako.app.ui.listening.ListeningRowViewModel = viewModel(key = "listening-row:$listeningOwner", factory = viewModelFactory { initializer { com.utako.app.ui.listening.ListeningRowViewModel(c.listens) } })
    val settingsVm: SettingsViewModel = viewModel(key = "settings-listening:$listeningOwner", factory = viewModelFactory { initializer {
        SettingsViewModel(c.settings, c.recentSearches, c.db.history(), c.db.plays(), c.listens, c.db.songs(), java.io.File(c.filesDir, "songs"), c.imageClient.cache, c.songCache, c.resolver::clear, appContext.getDatabasePath("music.db").parentFile, c::setFanartKey, streakPrefs = c.prefs, accountListening = c.accountListening)
    } })
    val importVm: ImportViewModel = viewModel(factory = viewModelFactory { initializer { ImportViewModel({ SpotifyImport.fetch(c.client, it) }, c.source, c.db.playlists(), c.db.songs()) } })
    val artistsVm: com.utako.app.ui.home.ArtistsHomeViewModel = viewModel(factory = viewModelFactory { initializer { com.utako.app.ui.home.ArtistsHomeViewModel(c.settings, com.utako.app.data.ArtistSongs(c.source)) } })
    val npVm: NowPlayingViewModel = viewModel(factory = viewModelFactory { initializer { NowPlayingViewModel(c.player, c.downloads, c.db.songs(), c.lyrics, c.db.notes(), picks = c.settings.lyricsPick) } })

    val player by c.player.state.collectAsStateWithLifecycle()
    val accountProfile by c.account.profile.collectAsStateWithLifecycle()
    // not read here, only inside the progress bars and lyrics, so its ticks don't redraw the whole app
    val positionState = c.player.position.collectAsStateWithLifecycle()
    val position = remember { { positionState.value } }
    val saved by savedVm.saved.collectAsStateWithLifecycle()
    val homeStreak by settingsVm.streak.collectAsStateWithLifecycle()
    val playlists by plVm.playlists.collectAsStateWithLifecycle()
    val save by npVm.save.collectAsStateWithLifecycle()
    val keepScreenOn by c.settings.keepScreenOn.collectAsStateWithLifecycle()
    val lyrics by npVm.lyrics.collectAsStateWithLifecycle()
    val note by npVm.note.collectAsStateWithLifecycle()
    // the song and its note as the editor opened, so a song change while typing doesn't move the note
    var editNote by remember { mutableStateOf<Pair<Song, String>?>(null) }
    val sleep by c.sleepTimer.state.collectAsStateWithLifecycle()
    var showSleep by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    var showSoundStyle by remember { mutableStateOf(false) }
    val soundStyle by c.settings.soundStyle.collectAsStateWithLifecycle()
    var showTrim by remember { mutableStateOf(false) }
    var showAudioPath by remember { mutableStateOf(false) }
    var showLyricsSource by remember { mutableStateOf(false) }
    val speed by c.settings.speed.collectAsStateWithLifecycle()
    val lyricsShifts by c.settings.lyricsShift.collectAsStateWithLifecycle()
    val lyricsPicks by c.settings.lyricsPick.collectAsStateWithLifecycle()
    val pitch by c.settings.pitch.collectAsStateWithLifecycle()
    val speedLabel = com.utako.app.data.speedPitchLabel(speed, pitch)

    var menu by remember { mutableStateOf<MenuTarget?>(null) }
    var addTo by remember { mutableStateOf<Song?>(null) }
    var newFor by remember { mutableStateOf<Song?>(null) }
    var showPlayer by remember { mutableStateOf(false) }
    var showOutput by remember { mutableStateOf(false) }
    var npMode by remember { mutableStateOf(com.utako.app.ui.nowplaying.NowPlayingMode.Cover) }
    // "Pick artists for Home" on an empty Home: each tap counts up, so the screen opens fresh
    var pickArtists by remember { mutableStateOf(0) }
    var pickingOpen by remember { mutableStateOf(false) }
    LaunchedEffect(pickArtists) { if (pickArtists > 0) pickingOpen = true }
    var shareSong by remember { mutableStateOf<Song?>(null) }
    var sharePlaylist by remember { mutableStateOf<ShareTarget?>(null) }
    var picture by remember { mutableStateOf<ShareTarget?>(null) }
    var incoming by remember { mutableStateOf<ShareText.Shared?>(null) }
    LaunchedEffect(showPlayer) { if (!showPlayer) npMode = com.utako.app.ui.nowplaying.NowPlayingMode.Cover }
    val liquidGlass = com.utako.app.ui.theme.LocalLiquidGlass.current
    val glow by c.settings.themeGlow.collectAsStateWithLifecycle()
    val ambient by c.settings.ambient.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    // at most once a day: is a newer Utako out on GitHub?
    LaunchedEffect(Unit) { c.updates.checkDaily() }
    LaunchedEffect(Unit) {
        c.downloads.failures.collect { snackbar.showSnackbar("Couldn't save ${it.title}. Check your connection, then try again.") }
    }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    /** Sets a song's trim at once and offers Undo, which puts [old] back. */
    fun trimWithUndo(id: String, trim: Trim?, old: Trim?, message: String, skip: Boolean = false) {
        c.player.setTrim(id, trim, skip)
        snackbar.currentSnackbarData?.dismiss()
        scope.launch {
            if (snackbar.showSnackbar(message, "Undo", duration = androidx.compose.material3.SnackbarDuration.Short) == androidx.compose.material3.SnackbarResult.ActionPerformed) c.player.setTrim(id, old)
        }
    }
    LaunchedEffect(sharedText) {
        val text = sharedText ?: return@LaunchedEffect
        val got = ShareText.read(text)
        // its own scope: marking the text read restarts this effect, which would cut the message short
        if (got == null) scope.launch { snackbar.showSnackbar("Nothing to import in that message.") } else incoming = got
        onSharedRead()
    }
    LaunchedEffect(Unit) {
        c.events.failed.collect { snackbar.showSnackbar("Couldn't load $it. Check your connection, then try again.") }
    }
    LaunchedEffect(Unit) {
        c.events.gone.collect { snackbar.showSnackbar("$it isn't available on YouTube any more.") }
    }
    // a link like utako://song/<id> from c21.utako.biz.id: found on YouTube, then played at once
    LaunchedEffect(linkedSongId) {
        val id = linkedSongId ?: return@LaunchedEffect
        val found = com.utako.app.data.source.NewPipeSource().songById(id)
        if (found == null) snackbar.showSnackbar("That song isn't on YouTube any more.") else c.player.playList(listOf(found), 0, null)
        onSongLinkRead()
    }

    // the first time something plays, ask once for permission to show the lock-screen controls
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(player.current != null) { if (player.current != null && Build.VERSION.SDK_INT >= 33) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }
    LaunchedEffect(player.current == null) { if (player.current == null) showPlayer = false }
    val cover = player.current?.let { it.thumbnailUrl ?: it.localThumbPath }
    val coverResolver = LocalContext.current.contentResolver
    val coverShade by produceState<androidx.compose.ui.graphics.Color?>(null, cover, c.imageClient) {
        value = com.utako.app.ui.components.coverGlow(c.imageClient, player.current?.thumbnailUrl, player.current?.localThumbPath, coverResolver)
    }
    val shading by c.settings.themeGlow.collectAsStateWithLifecycle()
    val shadingDark = com.utako.app.ui.theme.isDark()
    val shadedBase by androidx.compose.animation.animateColorAsState(
        com.utako.app.ui.theme.themeBase(MaterialTheme.colorScheme.background, coverShade ?: com.utako.app.ui.theme.LocalAccent.current.forTheme(shadingDark), if (com.utako.app.ui.theme.LocalPaperStyle.current || com.utako.app.ui.theme.LocalSakugaStyle.current || com.utako.app.ui.theme.LocalNeoStyle.current) com.utako.app.data.EffectLevel.OFF else shading, shadingDark),
        androidx.compose.animation.core.tween(600), label = "shading base",
    )

    // the bar fades over the page, so every list keeps this much clear at its end (164 dp playing, 104 dp not, on a 16 dp gesture area)
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val mini = com.utako.app.ui.miniPlayerShown(route, player.current != null)
    val inset = FadeBarSpec.reserve(mini, navInset)
    val suggestionMenu: (Int) -> Unit = { i -> player.queue.getOrNull(i)?.let { menu = MenuTarget(it, queueIndex = i) } }
    val openMenu: (Song) -> Unit = { menu = MenuTarget(it) }
    val context = LocalContext.current
    val canPickOutput = remember { hasOutputPicker(context) }
    val pageActions = remember {
        PageActions(
            open = { nav.navigate(Routes.page(it)) },
            save = { link, songs ->
                scope.launch {
                    val list = songs ?: runCatching { c.source.page(link).songs }.getOrDefault(emptyList())
                    if (list.isEmpty()) { snackbar.showSnackbar("Couldn't load ${link.name}. Check your connection, then try again."); return@launch }
                    plVm.createWith(link.name, list) { id, name ->
                        scope.launch {
                            if (snackbar.showSnackbar("Saved as playlist \"$name\"", "Open", duration = androidx.compose.material3.SnackbarDuration.Short) == androidx.compose.material3.SnackbarResult.ActionPerformed) nav.navigate(Routes.playlist(id))
                        }
                    }
                }
            },
            share = { com.utako.app.ui.share.sendText(context, "${it.name}\n${it.url}") },
        )
    }
    val goTo: (String) -> Unit = { r -> nav.goToTab(r) }

    // the first launch covers everything, mini player included; an update never shows it (see isFreshInstall)
    val firstSeen by c.settings.firstLaunchSeen.collectAsStateWithLifecycle()
    // kept through a rotation: the answer must not change once the screens' own import has made a playlist
    var fresh by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<Boolean?>(if (firstSeen) false else null) }
    LaunchedEffect(Unit) {
        if (!firstSeen && fresh == null) {
            // a failed check counts as "not fresh": nobody is shown first launch by mistake
            val isFresh = try { com.utako.app.data.isFreshInstall(c.db.history(), c.db.songs(), c.db.playlists()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { false }
            fresh = isFresh
            if (!isFresh) c.settings.markFirstLaunchSeen()
        }
    }
    val plCovers by plVm.covers.collectAsStateWithLifecycle()
    var starting by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(true) }
    val recentForStartup by home.recentOrNull.collectAsStateWithLifecycle()
    val mostPlayedForStartup by home.mostPlayed.collectAsStateWithLifecycle()
    val savedReadForStartup by home.savedRead.collectAsStateWithLifecycle()
    val startupReady = (firstSeen || fresh != null) && recentForStartup != null && mostPlayedForStartup != null && savedReadForStartup
    val covered = starting || (!firstSeen && fresh != false) || (pickArtists > 0 && pickingOpen)

    CompositionLocalProvider(LocalImageClient provides c.imageClient) {
        com.utako.app.ui.effects.SakugaStage(Modifier.fillMaxSize(), com.utako.app.ui.theme.LocalSakugaStyle.current) {
            // under the first-launch screens the app is not drawn, so touches and screen readers can't reach it
            if (!covered) Scaffold(
                // the Spotifried story is dark on either theme, up under the status bar too
                containerColor = if (route == Routes.SPOTIFRIED) com.utako.app.ui.theme.StoryBlack else shadedBase,
                snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = FadeBarSpec.solid(mini, navInset))) },
                contentWindowInsets = ScaffoldDefaults.contentWindowInsets.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top),
            ) { pad ->
                com.utako.app.ui.theme.GlassBackdrop(Modifier.fillMaxSize(), background = {
                    if (route != Routes.SPOTIFRIED) {
                        // an artist's photo and a playlist's cover carry their own colour, under them the page stays plain
                        val effect = if (artistPage || com.utako.app.ui.theme.LocalPaperStyle.current || com.utako.app.ui.theme.LocalSakugaStyle.current || com.utako.app.ui.theme.LocalNeoStyle.current) com.utako.app.data.EffectLevel.OFF else glow
                        val tint = coverShade ?: com.utako.app.ui.theme.LocalAccent.current.forTheme(shadingDark)
                        if (liquidGlass) com.utako.app.ui.theme.LiquidGlassBackdrop(effect, shade = tint)
                        else TopGlow(effect, tint)
                    }
                }) {
                Box(Modifier.padding(if (artistPage) { val dir = androidx.compose.ui.platform.LocalLayoutDirection.current; androidx.compose.foundation.layout.PaddingValues(start = pad.calculateStartPadding(dir), end = pad.calculateEndPadding(dir), bottom = pad.calculateBottomPadding()) } else pad).consumeWindowInsets(pad).fillMaxSize()) {
                    val inLists by remember { c.db.playlists().observeSongIdsInPlaylists().map { it.toSet() } }.collectAsStateWithLifecycle(emptySet())
                    CompositionLocalProvider(
                        com.utako.app.ui.components.LocalNowPlaying provides com.utako.app.ui.components.NowPlayingMark(player.current?.id, player.isPlaying) { showPlayer = true },
                        com.utako.app.ui.components.LocalInPlaylist provides inLists,
                        com.utako.app.ui.components.LocalPlaylistCovers provides playlistCovers,
                    ) {
                    NavHost(nav, startDestination = Routes.LISTEN, modifier = Modifier.fillMaxSize().imePadding().then(if (photoOnTop(route)) Modifier else Modifier.fadeTop())) {
                        composable(Routes.LISTEN) {
                            LaunchedEffect(Unit) { artistsVm.refresh() }
                            val artistsHome by artistsVm.state.collectAsStateWithLifecycle()
                            val homePlaylists by plVm.playlists.collectAsStateWithLifecycle()
                            val homePlaylistsRead by plVm.playlistsRead.collectAsStateWithLifecycle()
                            val homeListensRead by listeningRow.anyRead.collectAsStateWithLifecycle()
                            HomeScreen(home, openMenu, inset, onForYouMore = { menu = MenuTarget(it, forYou = true) }, player = player, onOpenProfile = { nav.navigate(Routes.PROFILE) }, profileUrl = accountProfile?.avatarUrl, onToggle = c.player::toggle, onPause = c.player::pause, onOpenPlayer = { showPlayer = true }, playlists = homePlaylists, libraryRead = homePlaylistsRead && homeListensRead, covers = plCovers, onOpenPlaylist = { nav.navigate(Routes.playlist(it)) }, onPlayPlaylist = plVm::playAll, onSearch = { home.onQueryChanged(""); goTo(Routes.SEARCH) }, onImport = {
                                // not restored: a playlist left open on that tab would hide the sheet, which lives on the tab's first page
                                importVm.open()
                                nav.navigate(Routes.PLAYLISTS) { popUpTo(Routes.LISTEN) { saveState = true }; launchSingleTop = true }
                            }, onMood = { nav.navigate(Routes.mood(it)) { launchSingleTop = true } }, artists = artistsHome, onOpenArtist = { nav.navigate(Routes.page(it.link)) }, onPickArtists = { pickArtists++ }, onOpenSettings = { nav.navigate(Routes.SETTINGS) }, streak = homeStreak, onRecoverStreak = { settingsVm.refreshStreak(recover = true) }, onRefreshStreak = { settingsVm.refreshStreak() }, onScrollProgress = { barScrollProgress = it }, listening = {
                                // both entrances in one card split by a wave; with nothing heard yet Your rotation isn't there and Radio is alone
                                val heard by listeningRow.any.collectAsStateWithLifecycle()
                                val stationOn = player.current?.takeIf { it.isRadio && player.isPlaying }?.title
                                com.utako.app.ui.components.WaveCard(
                                    heard, stationOn != null,
                                    { com.utako.app.ui.listening.ListeningRow(listeningRow, player.isPlaying && !showPlayer, { nav.navigate(Routes.LISTENING) { launchSingleTop = true } }, Modifier.fillMaxSize()) },
                                    { com.utako.app.ui.radio.RadioRow({ nav.navigate(Routes.RADIO) { launchSingleTop = true } }, live = stationOn) },
                                    Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp),
                                )
                            }, top = {
                                val update by c.updates.state.collectAsStateWithLifecycle()
                                val later by c.updates.laterFor.collectAsStateWithLifecycle()
                                val u = update
                                // "Later" hides the card for that version only; a download in progress always shows
                                if (u != com.utako.app.data.UpdateState.None && !(u is com.utako.app.data.UpdateState.Available && u.release.version == later)) {
                                    com.utako.app.ui.components.UpdateCard(
                                        u, c.updates::update, { (u as? com.utako.app.data.UpdateState.Available)?.let { c.updates.later(it.release) } },
                                        Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp),
                                    )
                                }
                            })
                        }
                        composable(Routes.LISTENING) {
                            val vm: com.utako.app.ui.listening.ListeningViewModel = viewModel(key = "listening:$listeningOwner", factory = viewModelFactory { initializer { com.utako.app.ui.listening.ListeningViewModel(c.listens) } })
                            val savedIds by home.savedIds.collectAsStateWithLifecycle()
                            com.utako.app.ui.listening.ListeningScreen(vm, savedIds, player.isPlaying && !showPlayer, { nav.popBackStack() }, plVm::play, openMenu, { name -> home.onQueryChanged(name); goTo(Routes.SEARCH) }, { nav.navigate(Routes.SPOTIFRIED) { launchSingleTop = true } }, inset)
                        }
                        composable(Routes.RADIO) {
                            val vm: com.utako.app.ui.radio.RadioViewModel = viewModel(factory = viewModelFactory { initializer { com.utako.app.ui.radio.RadioViewModel(c.radioBrowser, c.radioFavourites, c.player, c.source, c.forYou.shown) } })
                            com.utako.app.ui.radio.RadioScreen(vm, player.current?.id, { nav.popBackStack() }, inset)
                        }
                        composable(Routes.SPOTIFRIED) {
                            val vm: com.utako.app.ui.spotifried.SpotifriedViewModel = viewModel(key = "recap:$listeningOwner", factory = viewModelFactory { initializer { com.utako.app.ui.spotifried.SpotifriedViewModel(c.listens.observeAll(), c.db.songYears().observeAll(), name = c.settings.name) } })
                            LaunchedEffect(Unit) { com.utako.app.data.spotifried.enqueueYearLookup(context) }
                            com.utako.app.ui.spotifried.SpotifriedScreen(vm, { nav.popBackStack() }, inset)
                        }
                        composable(Routes.LISTEN_TOGETHER) { com.utako.app.ui.listentogether.ListenTogetherScreen(c.listenTogether, c.player, { nav.popBackStack() }, inset, search = c.source::search, supabase = c.supabase) }
                        composable(Routes.SETTINGS) { SettingsScreen(settingsVm, { nav.popBackStack() }, inset, { nav.navigate(it) }, updates = c.updates, onBottomChanged = { settingsAtBottom = it }) }
                        composable(Routes.SETTINGS_SOUND) { com.utako.app.ui.settings.SoundSettings(settingsVm, c.playbackOutput, { nav.popBackStack() }, inset, { nav.navigate(Routes.EQUALIZER) }) }
                        composable(Routes.SETTINGS_LOOK) { com.utako.app.ui.settings.LookSettings(settingsVm, { nav.popBackStack() }, inset) }
                        composable(Routes.SETTINGS_THEME) { com.utako.app.ui.settings.ThemePage(c.settings, { nav.popBackStack() }, inset) }
                        composable(Routes.SETTINGS_PHONE) { com.utako.app.ui.settings.PhoneSettings(settingsVm, { nav.popBackStack() }, inset) }
                        composable(Routes.SETTINGS_LYRICS) { com.utako.app.ui.settings.LyricsSettings(settingsVm, { nav.popBackStack() }, inset) }
                        composable(Routes.SETTINGS_PERF) { com.utako.app.ui.settings.PerfSettings(settingsVm, { nav.popBackStack() }, inset) }
                        composable(Routes.SETTINGS_ISLAND) { com.utako.app.ui.settings.IslandSettingsPage({ nav.popBackStack() }, inset) }
                        composable(Routes.SETTINGS_SEARCH) { com.utako.app.ui.settings.SettingsSearch({ nav.popBackStack() }, inset, { nav.navigate(it) }) }
                        composable(Routes.SETTINGS_ASK) { com.utako.app.ui.settings.AskPage({ nav.popBackStack() }, inset, { nav.navigate(it) }) }
                        composable(Routes.SETTINGS_HISTORY) { com.utako.app.ui.settings.HistorySettings(settingsVm, { nav.popBackStack() }, inset) }
                        composable(Routes.SETTINGS_ABOUT) { com.utako.app.ui.settings.AboutSettings(c.updates, c.errorLog, { nav.popBackStack() }, inset) }
                        composable(Routes.SETTINGS_CHANGELOG) { com.utako.app.ui.settings.ChangeLogSettings(c.updates, { nav.popBackStack() }, inset) }
                        composable(Routes.ACCOUNT) {
                            com.utako.app.ui.account.AccountScreen(
                                c.supabase, c.account, c.deviceId, { nav.popBackStack() }, inset,
                                accountListening = c.accountListening,
                                guestRecoveryDates = c.prefs.getStringSet("streak_recovered_dates", emptySet()).orEmpty()
                                    .mapNotNull { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }.toSet(),
                                onImport = { name, songs ->
                                    plVm.createWith(name, songs) { id, _ ->
                                        // the callback is not a coroutine: the snackbar needs one of its own
                                        scope.launch { snackbar.showSnackbar("$name is in your playlists") }
                                        nav.navigate(Routes.playlist(id))
                                    }
                                },
                            )
                        }
                        composable(Routes.SPOTIFY) {
                            com.utako.app.ui.spotify.SpotifyScreen(
                                c.spotify, { nav.popBackStack() }, inset,
                                onOpenLibrary = { nav.navigate(Routes.SPOTIFY_LIBRARY) },
                                onLogin = { context.startActivity(android.content.Intent(context, com.utako.app.data.spotify.SpotifyLoginActivity::class.java)) },
                            )
                        }
                        composable(Routes.SPOTIFY_LIBRARY) {
                            com.utako.app.ui.spotify.SpotifyLibraryScreen(
                                c.spotify, { nav.popBackStack() }, inset,
                                onOpenPlaylist = { nav.navigate(Routes.spotifyPlaylist(it)) },
                                onLogin = { context.startActivity(android.content.Intent(context, com.utako.app.data.spotify.SpotifyLoginActivity::class.java)) },
                            )
                        }
                        composable(Routes.SPOTIFY_PLAYLIST, listOf("uri", "name", "owner", "cover").map { navArgument(it) { type = NavType.StringType; defaultValue = "" } }) { e ->
                            val a = e.arguments!!
                            com.utako.app.ui.spotify.SpotifyPlaylistScreen(
                                c.spotify,
                                uri = a.getString("uri")?.takeIf { it.isNotBlank() } ?: com.utako.app.data.spotify.SpotifyPlaylistInfo.LIKED_SONGS_URI,
                                initialName = a.getString("name").orEmpty(),
                                initialOwner = a.getString("owner")?.ifBlank { null },
                                initialCover = a.getString("cover")?.ifBlank { null },
                                onBack = { nav.popBackStack() },
                                bottomInset = inset,
                                onImport = { list ->
                                    // the sheet lives on the Playlists tab: start the import, then show it there
                                    importVm.startWith(list)
                                    nav.goToTab(Routes.PLAYLISTS)
                                },
                                onLogin = { context.startActivity(android.content.Intent(context, com.utako.app.data.spotify.SpotifyLoginActivity::class.java)) },
                            )
                        }
                        composable(Routes.EQUALIZER) { com.utako.app.ui.settings.EqualizerScreen(c.settings, c.spectrum, c.autoEq, player.isPlaying, { nav.popBackStack() }, inset) }
                        composable(Routes.PROFILE) {
                            val stats by produceState<com.utako.app.data.ListeningStats?>(null, c.listens) {
                                value = com.utako.app.data.listeningStats(c.listens.observeAll().first())
                            }
                            com.utako.app.ui.account.ProfileScreen(c.supabase, c.account, stats, homeStreak, { nav.popBackStack() }, inset,
                                onSignOut = { nav.popBackStack(Routes.SETTINGS, inclusive = false) },
                                onDeleteAccount = { nav.popBackStack(Routes.SETTINGS, inclusive = false) },
                                onTitikTemu = { nav.navigate(Routes.TITIK_TEMU) })
                        }
                        composable(Routes.TITIK_TEMU) {
                            val liked by remember { c.db.songs().observeSaved() }.collectAsStateWithLifecycle(emptyList())
                            com.utako.app.ui.account.TitikTemuScreen(
                                liked, { nav.popBackStack() }, inset,
                                onInvite = {
                                    val who = c.account.profile.value?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
                                        ?: c.settings.name.value.takeIf { it.isNotBlank() }
                                    com.utako.app.ui.share.sendText(context, "Yuk dengerin bareng di Utako" + (who?.let { " — $it" } ?: "") + ". Lagu yang kita sama-sama suka ada di Titik Temu.")
                                },
                                onPlay = plVm::play,
                                supabase = c.supabase,
                                loadTaste = {
                                    val now = System.currentTimeMillis()
                                    val listens = c.listens.since(now - 180L * 24 * 60 * 60 * 1000)
                                    val saved = c.db.songs().savedSongs()
                                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                                        com.utako.app.temu.TemuTaste.build(listens, saved, now)
                                    }
                                },
                            )
                        }
                        composable(Routes.STORAGE) { com.utako.app.ui.settings.StorageScreen(settingsVm, { nav.popBackStack() }, inset, backup = backupActions) }
                        composable(Routes.SEARCH) { SearchScreen(home, openMenu, inset, pageActions, onMood = { nav.navigate(Routes.mood(it)) { launchSingleTop = true } }, onScrollProgress = { barScrollProgress = it }) }
                        composable(Routes.MOOD, listOf(navArgument("name") { type = NavType.StringType; defaultValue = "" })) { e ->
                            // a name no tile has (saved state after a rename): nothing to show, back to Search
                            val mood = MOODS.firstOrNull { it.name == e.arguments!!.getString("name") }
                            if (mood == null) { LaunchedEffect(Unit) { nav.popBackStack() }; return@composable }
                            val vm: MoodViewModel = viewModel(factory = viewModelFactory { initializer { MoodViewModel(c.source, mood, home.moodLists, c::streamLow) } })
                            MoodScreen(vm, { nav.popBackStack() }, pageActions, inset)
                        }
                        composable(Routes.PAGE, listOf("type", "url", "name", "by", "art").map { navArgument(it) { type = NavType.StringType; defaultValue = "" } }) { e ->
                            val a = e.arguments!!
                            val link = PageLink(SearchType.valueOf(a.getString("type")!!), a.getString("url")!!, a.getString("name")!!, a.getString("by")!!, a.getString("art")!!.ifEmpty { null })
                            val vm: PageViewModel = viewModel(factory = viewModelFactory { initializer { PageViewModel(c.source, link, c::warm, { ids -> c.db.plays().counts(ids).associate { it.songId to it.n } }) } })
                            val savedIds by home.savedIds.collectAsStateWithLifecycle()
                            val artists by c.settings.artists.collectAsStateWithLifecycle()
                            PageScreen(
                                vm, savedIds, { nav.popBackStack() }, plVm::play, plVm::shuffle, openMenu, pageActions, inset,
                                starred = artists.any { it.key == link.name.trim().lowercase() },
                                onStar = { c.settings.setArtists(com.utako.app.ui.home.toggleArtist(c.settings.artists.value, link)) },
                                artistNames = artistNames,
                            )
                        }
                        composable(Routes.SAVED) {
                            SavedScreen(savedVm, { goTo(Routes.SEARCH) }, openMenu, inset, onScrollProgress = { barScrollProgress = it })
                        }
                        composable(Routes.PLAYLISTS) {
                            val account by c.account.signedIn.collectAsStateWithLifecycle()
                            PlaylistsScreen(
                                plVm, importVm, { nav.navigate(Routes.playlist(it)) }, { q -> home.onQueryChanged(q); goTo(Routes.SEARCH) }, inset,
                                onScrollProgress = { barScrollProgress = it }, onShared = { incoming = it },
                                onSignIn = if (account || !c.supabase.configured) null else ({ nav.navigate(Routes.ACCOUNT) }),
                            )
                        }
                        composable(Routes.PLAYLIST, listOf(navArgument("id") { type = NavType.LongType })) { e ->
                            CompositionLocalProvider(com.utako.app.ui.components.LocalInPlaylist provides emptySet()) { PlaylistDetailScreen(plVm, e.arguments!!.getLong("id"), { nav.popBackStack() }, { s, pid -> menu = MenuTarget(s, pid) }, inset, onShare = { name, songs -> sharePlaylist = ShareTarget.of(name, songs) }) }
                        }
                    }
                    }
                    val bar = @Composable {
                        CompositionLocalProvider(com.utako.app.ui.LocalBarScrollProgress provides barScrollProgress) {
                        FadeBar(barTabs, route, goTo, mini, Modifier.align(Alignment.BottomCenter), compact = settingsAtBottom && route == Routes.SETTINGS) {
                            MiniPlayer(player, position, c.player::toggle, c.player::next, { showPlayer = true }, onPrev = c.player::previous, onClose = c.player::dismissQueue)
                        }
                        }
                    }
                    // under the story the bar fades into its black, not into a light page on the light theme
                    if (route == Routes.SPOTIFRIED) com.utako.app.ui.theme.AlwaysDark(com.utako.app.ui.theme.StoryBlack, systemBars = false) { bar() } else bar()
                }
                }
            }

            SlideOverlay(showPlayer, onBack = {
                if (npMode != com.utako.app.ui.nowplaying.NowPlayingMode.Cover) npMode = com.utako.app.ui.nowplaying.NowPlayingMode.Cover else showPlayer = false
            }) {
                KeepScreenOn(keepScreenOn && player.wantsPlay)
                val radioStars by c.radioFavourites.stations.collectAsStateWithLifecycle()
                val lyricsSize by c.settings.lyricsSize.collectAsStateWithLifecycle()
                val lyricsSpacing by c.settings.lyricsSpacing.collectAsStateWithLifecycle()
                val lyricsFollow by c.settings.lyricsFollow.collectAsStateWithLifecycle()
                val lyricsSoften by c.settings.lyricsSoften.collectAsStateWithLifecycle()
                val lyricsTapSeek by c.settings.lyricsTapSeek.collectAsStateWithLifecycle()
                val lyricsStyle by c.settings.lyricsStyle.collectAsStateWithLifecycle()
                NowPlayingContent(
                    player, save,
                    onClose = { showPlayer = false }, onToggle = c.player::toggle, onNext = c.player::next, onPrev = c.player::previous,
                    onSeek = c.player::seekTo, onShuffle = c.player::cycleShuffle, onRepeat = c.player::cycleRepeat,
                    starred = player.current?.let { s -> radioStars.any { "radio:" + it.uuid == s.id } } == true,
                    onStar = { player.current?.takeIf { it.isRadio }?.let { s -> (radioStars.firstOrNull { "radio:" + it.uuid == s.id } ?: s.toStation()).let(c.radioFavourites::toggle) } },
                    ambient = ambient,
                    lyricsSize = lyricsSize, lyricsSpacing = lyricsSpacing, lyricsFollow = lyricsFollow, lyricsSoften = lyricsSoften, lyricsTapSeek = lyricsTapSeek, lyricsStyle = lyricsStyle,
                    onPoster = { player.current?.let { context.startActivity(com.utako.app.ui.share.poster.PosterActivity.intent(context, ShareTarget.of(it), player.queue)) } },
                    onSave = npVm::onSave, onMore = { player.current?.let { menu = MenuTarget(it, fromPlayer = true, queueIndex = player.currentIndex) } },
                    saved = saved.map { it.id }.toSet(), onPick = c.player::skipTo,
                    lyrics = lyrics, onRetryLyrics = npVm::retryLyrics, mode = npMode, onMode = { npMode = it },
                    position = position,
                    sleep = sleep, sleepLeft = c.sleepTimer::remainingMs, onSleep = { showSleep = true },
                    speedLabel = speedLabel, onSpeed = { showSpeed = true }, speed = speed,
                    onSuggestionMore = suggestionMenu, onTrim = { showTrim = true }, onQuality = { showAudioPath = true },
                    lyricsShift = player.current?.let { lyricsShifts[it.id] } ?: 0,
                    onLyricsShift = { ms -> player.current?.let { c.settings.setLyricsShift(it.id, ms) } },
                    onLyricsSource = { showLyricsSource = true; npVm.checkSources() },
                    note = note, onNote = { player.current?.let { editNote = it to note.orEmpty() } },
                    onOutput = { showOutput = true }, onMove = c.player::move,
                    onRemove = { i -> player.queue.getOrNull(i)?.let { s ->
                        // with shuffle on, Undo also needs what was still to come, to put the song back in its place
                        val upcoming = player.order?.drop(1)
                        c.player.remove(i, s.id)
                        snackbar.currentSnackbarData?.dismiss()
                        scope.launch {
                            if (snackbar.showSnackbar("Removed from queue", "Undo", duration = androidx.compose.material3.SnackbarDuration.Short) == androidx.compose.material3.SnackbarResult.ActionPerformed) c.player.insert(i, s, upcoming)
                        }
                    } },
                )
                // the app's own snackbar sits under Now playing; this one shows the same message on top of it
                Box(Modifier.fillMaxSize()) { SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding()) }
            }
            // after Now playing, so a picture made from its menu opens on top of it
            incoming?.let { got ->
                ImportSharedPage(
                    got, onPlay = { songs, i, name -> c.player.playList(songs, i, name); incoming = null },
                    onAdd = { name -> plVm.createWith(name, got.songs) { id, _ -> incoming = null; showPlayer = false; nav.navigate(Routes.playlist(id)) } },
                ) { incoming = null }
            }
            // lyric times count from the whole song's start, the player from the trim's
            picture?.let { t -> MakePicturePage(t, c.lyrics, player.current?.id == t.songs.firstOrNull()?.id && !t.playlist, { position() + (player.trim?.startMs ?: 0) + (lyricsShifts[player.current?.id] ?: 0) }) { picture = null } }
            if (starting) {
                com.utako.app.ui.StartupScreen(startupReady) { starting = false }
            } else if (!firstSeen && fresh == true) {
                val vm: com.utako.app.ui.firstlaunch.FirstLaunchViewModel = viewModel(key = "first-launch", factory = viewModelFactory { initializer { com.utako.app.ui.firstlaunch.FirstLaunchViewModel(c.source, c.settings, saved = createSavedStateHandle()) } })
                com.utako.app.ui.firstlaunch.FirstLaunchScreen(vm, importVm, plCovers, onRestore = backupActions.restore, supabase = c.supabase, account = c.account)
            } else if (pickArtists > 0 && pickingOpen) {
                val vm: com.utako.app.ui.firstlaunch.FirstLaunchViewModel = viewModel(key = "pick-artists-$pickArtists", factory = viewModelFactory { initializer { com.utako.app.ui.firstlaunch.FirstLaunchViewModel(c.source, c.settings, reopen = true, saved = createSavedStateHandle()) } })
                com.utako.app.ui.firstlaunch.FirstLaunchScreen(vm, importVm, plCovers, onClose = { pickingOpen = false })
            }
        }

        menu?.let { target ->
            val isSaved = saved.any { it.id == target.song.id }
            val actions = buildList {
                add(MenuAction("Masukkan ke playlist", Icons.Plus) { addTo = target.song })
                if (!target.song.isLocal) add(if (isSaved) MenuAction("Hapus dari lagu disukai", Icons.Trash) { savedVm.remove(target.song.id) } else MenuAction("Unduh", Icons.Download) { savedVm.save(target.song) })
                // copies a saved song out to the Music folder; a song already there is left alone, not copied twice
                suspend fun copyOut(song: com.utako.app.data.source.Song) {
                    val where = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        c.db.songs().get(song.id)?.filePath?.let {
                            if (com.utako.app.data.isExported(appContext, it, song.title, song.artist)) "Already in your Music folder"
                            else com.utako.app.data.exportToMusic(appContext, it, song.title, song.artist)?.let { f -> "Copied to $f" }
                        }
                    }
                    snackbar.showSnackbar(where ?: "Couldn't copy ${song.title}")
                }
                if (isSaved && !target.song.isLocal && com.utako.app.data.canExport) add(MenuAction("Export to Music folder", Icons.Download) { scope.launch { copyOut(target.song) } })
                // both steps at once: saved first, and when the file has arrived it is copied
                if (!isSaved && !target.song.isLocal && com.utako.app.data.canExport) add(MenuAction("Save and export to Music folder", Icons.Download) {
                    scope.launch { c.downloads.save(target.song); copyOut(target.song) }
                })
                add(MenuAction("Bagikan", Icons.Share) { shareSong = target.song })
                add(MenuAction("Buat poster", Icons.Picture) { context.startActivity(com.utako.app.ui.share.poster.PosterActivity.intent(context, ShareTarget.of(target.song), player.queue)) })
                target.playlistId?.let { pid -> add(MenuAction("Remove from this playlist", Icons.Trash) { plVm.removeSong(pid, target.song.id) }) }
                if (target.fromPlayer) {
                    val left = when (sleep) {
                        is SleepState.Minutes -> " · ${clockText(c.sleepTimer.remainingMs() ?: 0)} left"
                        SleepState.EndOfSong -> " · after this song"
                        SleepState.Off -> ""
                    }
                    add(MenuAction("Keep screen on", Icons.ScreenOn, lineAbove = true, switch = keepScreenOn) { c.settings.setKeepScreenOn(!keepScreenOn) })
                    add(MenuAction("Timer tidur$left", Icons.Clock) { showSleep = true })
                    add(MenuAction("Atur suara", Icons.Sparkle) { showSoundStyle = true })
                    add(MenuAction("Speed and pitch" + (speedLabel?.let { " · $it" } ?: ""), Icons.Speed) { showSpeed = true })
                    add(MenuAction(if (note == null) "Add a note" else "Edit note", Icons.Edit) { editNote = target.song to note.orEmpty() })
                    // Trim: only here, as setting a point needs the song playing. Once trimmed, the sheet moves the points.
                    val s = target.song
                    val old = player.trim
                    val at = position() + (old?.startMs ?: 0)
                    if (old == null) {
                        if (canStartAt(at, player.wholeMs)) add(MenuAction("Start this song here · ${clipText(at)}", Icons.StartHere, lineAbove = true) {
                            trimWithUndo(s.id, Trim(at), null, "Starts at ${clipText(at)} from now on")
                        })
                        if (canEndAt(at)) add(MenuAction("End this song here", Icons.EndHere, lineAbove = !canStartAt(at, player.wholeMs)) {
                            trimWithUndo(s.id, Trim(endMs = at), null, "Ends at ${clipText(at)} from now on", skip = true)
                        })
                    } else {
                        add(MenuAction("Adjust trim", Icons.Cut, lineAbove = true) { showTrim = true })
                        add(MenuAction("Play the whole song", Icons.Whole) { trimWithUndo(s.id, null, old, "Plays the whole song again") })
                    }
                }
                val at = target.queueIndex
                if (target.song.suggested && at != null) add(MenuAction("Not this song", Icons.None, lineAbove = true) {
                    // out of the queue (the playing one skips to the next) and never suggested again
                    val s = target.song
                    val upcoming = player.order?.drop(1)
                    c.setNotSuggested(s.id, true)
                    c.player.remove(at, s.id)
                    scope.launch {
                        if (snackbar.showSnackbar("Won't suggest this song again", "Undo", duration = androidx.compose.material3.SnackbarDuration.Short) == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                            c.setNotSuggested(s.id, false)
                            c.player.insert(at, s, upcoming)
                        }
                    }
                })
                if (target.forYou) add(MenuAction("Not this song", Icons.None, lineAbove = true) {
                    // out of For you now, and out of every later list and suggestion
                    val s = target.song
                    c.setNotSuggested(s.id, true)
                    scope.launch {
                        if (snackbar.showSnackbar("Won't suggest this song again", "Undo", duration = androidx.compose.material3.SnackbarDuration.Short) == androidx.compose.material3.SnackbarResult.ActionPerformed)
                            c.setNotSuggested(s.id, false)
                    }
                })
            }
            SongMenuSheet(target.song, actions, player.trim?.takeIf { target.fromPlayer }?.note(player.wholeMs)?.let { if (c.trims[target.song.id] == null) "smart trim · $it" else it }) { menu = null }
        }
        addTo?.let { song ->
            val holding by remember(song.id) { plVm.playlistsWith(song.id) }.collectAsStateWithLifecycle(emptySet())
            AddToPlaylistSheet(song.title, playlists, holding, { p, has ->
                snackbar.currentSnackbarData?.dismiss()
                if (!has) {
                    plVm.addSong(p.id, song)
                    scope.launch { snackbar.showSnackbar("Added to \"${p.name}\"", duration = androidx.compose.material3.SnackbarDuration.Short) }
                } else scope.launch {
                    val row = plVm.takeOut(p.id, song.id) ?: return@launch
                    if (snackbar.showSnackbar("Removed from \"${p.name}\"", "Undo", duration = androidx.compose.material3.SnackbarDuration.Short) == androidx.compose.material3.SnackbarResult.ActionPerformed) plVm.putBack(row)
                }
            }, { newFor = song }) { addTo = null }
        }
        newFor?.let { song -> NameDialog("New playlist", "Create", "", { newFor = null }) { plVm.create(it, thenAdd = song); newFor = null } }
        if (showSleep) SleepTimerSheet(
            sleep, c.sleepTimer::remainingMs, onMinutes = c.sleepTimer::start, onEndOfSong = c.sleepTimer::startEndOfSong,
            onOff = c.sleepTimer::off, onDismiss = { showSleep = false },
        )
        if (showLyricsSource) player.current?.let { s ->
            val rows by npVm.sources.collectAsStateWithLifecycle()
            val now = (lyrics as? com.utako.app.ui.nowplaying.LyricsUi.Ready)?.lyrics?.let { (it as? com.utako.app.data.Lyrics.Timed)?.from ?: com.utako.app.data.Lyrics.LRCLIB }
            com.utako.app.ui.nowplaying.LyricsSourceSheet(rows, lyricsPicks[s.id], now, { c.settings.setLyricsPick(s.id, it) }) { showLyricsSource = false }
        }
        if (showAudioPath) player.current?.let { s ->
            com.utako.app.ui.nowplaying.AudioPipelineHost(c, s.id, player.wholeMs, player.trim) { showAudioPath = false }
        }
        if (showTrim) player.current?.let { s ->
            val old = player.trim
            com.utako.app.ui.TrimSheet(
                s, old, player.wholeMs, { position() + (player.trim?.startMs ?: 0) }, c.player::listen,
                onSave = { t ->
                    if (t != old) trimWithUndo(s.id, t, old, when {
                        t == null -> "Plays the whole song again"
                        t.startMs != (old?.startMs ?: 0) -> "Starts at ${clipText(t.startMs)} from now on"
                        else -> t.endMs?.let { "Ends at ${clipText(it)} from now on" } ?: "Plays to the end again"
                    })
                },
            ) { showTrim = false }
        }
        editNote?.let { (s, old) -> com.utako.app.ui.nowplaying.NoteDialog(old, { npVm.setNote(s.id, it) }) { editNote = null } }
        if (showSoundStyle) SoundStyleSheet(soundStyle, c.settings::setSoundStyle,
            onAdvanced = { showSoundStyle = false; showSpeed = true },
            onDismiss = { showSoundStyle = false },
        ) else if (showSpeed) com.utako.app.ui.SpeedPitchSheet(
            speed, pitch, c.settings::setSpeed, c.settings::setPitch,
            linkedPitch = soundStyle.linkedPitch, styleActive = soundStyle != SoundStyle.NORMAL,
            onReset = { c.settings.setSoundStyle(SoundStyle.NORMAL) },
        ) { showSpeed = false }
        shareSong?.let { s -> ShareSongSheet(s, { picture = ShareTarget.of(s) }) { shareSong = null } }
        sharePlaylist?.let { t -> SharePlaylistSheet(t, { picture = t }) { sharePlaylist = null } }
        if (showOutput) {
            val readings by c.audioTap.readings.collectAsStateWithLifecycle()
            val status by c.playbackOutput.status.collectAsStateWithLifecycle()
            val device = com.utako.app.ui.nowplaying.rememberOutput()
            com.utako.app.ui.nowplaying.OutputSheet(
                device, canPickOutput && status?.usbOutput == null, com.utako.app.ui.nowplaying.formatSummary(readings),
                onOtherDevice = {
                    showOutput = false
                    if (!showOutputPicker(context)) scope.launch { snackbar.showSnackbar("Can't open the output choice here") }
                },
                onPipeline = { showOutput = false; showAudioPath = true },
                onListenTogether = { showOutput = false; nav.navigate(Routes.LISTEN_TOGETHER) },
            ) { showOutput = false }
        }
    }
}

/** Pages that start with a photo under the status bar: fading their top would show the window colour (white in light mode) as a pale strip over it. */
private fun photoOnTop(route: String?) = route == Routes.PAGE || route == Routes.PLAYLIST

/** A soft wash of the accent in the top right corner, behind the status bar and the screen title. */
/** Fades the page out over its top 16 dp, so content scrolled up softens away under the status bar instead of being cut flat. */
private fun Modifier.fadeTop() = graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Black), endY = 16.dp.toPx(),
            ),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
    }

@Composable
private fun TopGlow(level: com.utako.app.data.EffectLevel, tint: androidx.compose.ui.graphics.Color) {
    val dark = com.utako.app.ui.theme.isDark()
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxSize().drawBehind {
            val amount = com.utako.app.ui.theme.themeGlowAmount(level, dark)
            if (amount > 0f) drawRect(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    listOf(tint.copy(alpha = amount), androidx.compose.ui.graphics.Color.Transparent),
                    center = androidx.compose.ui.geometry.Offset(size.width * .85f, 0f), radius = size.width * .9f,
                ),
            )
        },
    )
}
