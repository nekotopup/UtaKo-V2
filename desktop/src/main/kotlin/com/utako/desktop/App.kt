package com.utako.desktop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utako.app.data.isFreshInstall
import com.utako.app.data.source.artAt
import com.utako.app.data.source.isRadio
import dev.chrisbanes.haze.hazeSource

/** Where the window is: a page, or a playlist opened from Playlists. */
sealed interface Route {
    val page: Page
    data object Home : Route { override val page = Page.Home }
    data object Search : Route { override val page = Page.Search }
    data object Saved : Route { override val page = Page.Saved }
    data object Playlists : Route { override val page = Page.Playlists }
    data class Playlist(val id: Long) : Route { override val page = Page.Playlists }
    data object Settings : Route { override val page = Page.Settings }
    data object Equalizer : Route { override val page = Page.Settings }
    data object ListenTogether : Route { override val page = Page.Settings }
    data object Rotation : Route { override val page = Page.Home }
    /** Live stations and nonstop mixes, opened from Home. */
    data object Radio : Route { override val page = Page.Home }
    data object Spotifried : Route { override val page = Page.Home }
    /** Pick the artists Home is made from. */
    data object Artists : Route { override val page = Page.Home }
    /** An album, artist or playlist found in Search or a mood; [back] is where Back goes. */
    data class Found(val link: com.utako.app.data.source.PageLink, val back: Route) : Route { override val page = back.page }
    /** A mood tile's playlists, opened from the empty Search. */
    data class MoodList(val mood: Mood) : Route { override val page = Page.Search }
    /** Make a picture of a song or playlist; [back] is where Back goes. */
    data class Picture(val target: ShareTarget, val back: Route) : Route { override val page = back.page }
}

enum class Page(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Home), Search("Search", Icons.Search), Saved("Saved", Icons.Saved), Playlists("Playlists", Icons.Playlists), Settings("Settings", Icons.Settings);
}

/**
 * Sets the colours from the settings (theme, accent), which a restored backup can change. The window calls this before
 * [UtakoTheme], so the first frame already has the right colours; written later from inside, text without a colour of its
 * own kept the first frame's light-on-light ink in the light theme.
 */
@Composable
fun ApplyTheme(services: Services) {
    val theme by services.library.settings.theme.collectAsState()
    val accent by services.library.settings.accent.collectAsState()
    val liquidGlass by services.library.settings.liquidGlass.collectAsState()
    val font by services.library.settings.appFont.collectAsState()
    val weight by services.library.settings.fontWeight.collectAsState()
    val paper by services.library.settings.paperStyle.collectAsState()
    val sakuga by services.library.settings.sakugaStyle.collectAsState()
    val neo by services.library.settings.neoStyle.collectAsState()
    Palette.sakugaStyle = sakuga
    Palette.paperStyle = paper && !sakuga
    Palette.neoStyle = neo && !sakuga && !paper
    Palette.appFont = font
    Palette.fontWeight = weight
    Palette.liquidGlass = liquidGlass && !Palette.paperStyle && !sakuga && !Palette.neoStyle
    val system = androidx.compose.foundation.isSystemInDarkTheme()
    Palette.dark = !Palette.paperStyle && when (theme) { com.utako.app.data.ThemeMode.DARK -> true; com.utako.app.data.ThemeMode.LIGHT -> false; else -> system }
    val accentColor by services.library.settings.accentColor.collectAsState()
    Palette.accentChoice = AccentChoice.of(accent)
    Palette.custom = if (Palette.accentChoice == AccentChoice.CUSTOM) readableAccent(androidx.compose.ui.graphics.Color(accentColor)) else null
}

@Composable
fun App(services: Services, startOn: Route = Route.Home, initialQuery: String = "", restart: () -> Unit = {}, startNowPlaying: Boolean = false) {
    val flow = remember(services) { BackupFlow(services.library, services.scope, restart) }
    ApplyTheme(services)
    var route by remember { mutableStateOf(startOn) }
    var nowPlaying by remember { mutableStateOf(startNowPlaying) }
    var query by remember { mutableStateOf(initialQuery) }
    var queueOpen by remember { mutableStateOf(false) }
    // on Now playing the queue stands on the right in place of the side panel, until it is closed
    var npQueue by remember { mutableStateOf(true) }
    // on Now playing the Sound path panel takes the queue's place while open
    var soundPath by remember { mutableStateOf(false) }
    // the words last searched for stay as the page's title even after the bar is emptied
    var searchTerm by remember { mutableStateOf(initialQuery) }
    var searchRun by remember { mutableStateOf(if (initialQuery.isBlank()) 0 else 1) }
    // the welcome shows once, on an empty library that never saw it
    val lib = services.library
    var welcomed by remember { mutableStateOf(false) }
    val fresh by produceState<Boolean?>(null, services) { value = !lib.settings.firstLaunchSeen.value && isFreshInstall(true, lib.db.history(), lib.db.songs(), lib.db.playlists()) }
    val live by services.player.state.collectAsState()
    // nothing queued yet, but a song was played before: show it, paused, so the panel and the bar are not empty
    val recent by lib.db.history().observeRecent().collectAsState(emptyList())
    val last = if (live.current == null) recent.firstOrNull()?.toSong() else null
    val state = if (last != null) live.copy(current = last, wantsPlay = false, durationMs = last.durationSec * 1000L) else live
    val onToggle: () -> Unit = {
        if (last != null) services.player.playList(listOf(last), 0, "Home") else services.player.toggle()
    }

    // the window takes the colour of the cover that plays
    val cover = state.current?.let { it.thumbnailUrl ?: it.localThumbPath }
    val tint by produceState<Color?>(null, cover) { value = cover?.let { c -> Covers.load(artAt(c, false))?.tint() } }
    Palette.glow = if (Palette.paperStyle || Palette.sakugaStyle || Palette.neoStyle) null else tint
    val glow by animateColorAsState(tint ?: Palette.accent, tween(600))
    val shading by lib.settings.themeGlow.collectAsState()
    val shadingStrength = if (Palette.paperStyle || Palette.sakugaStyle || Palette.neoStyle) 0f else when (shading) { com.utako.app.data.EffectLevel.OFF -> 0f; com.utako.app.data.EffectLevel.SOFT -> 1f; com.utako.app.data.EffectLevel.STRONG -> 1.5f }
    val base by animateColorAsState(lerp(Palette.bg, tint ?: Palette.accent, (if (Palette.dark) 0.12f else 0.10f) * shadingStrength), tween(600))

    val update by services.library.updates.available.collectAsState()
    val updating by services.library.updates.progress.collectAsState()
    // the pill by the search bar updates inside the app, like the Update in Settings: download, then install or restart
    val updateLabel = when (updating?.step) { UpdateStep.Working -> updating!!.text; UpdateStep.Done -> if (Platform.isWindows) "Install" else "Restart"; else -> "Update" }
    val onUpdate: () -> Unit = {
        val u = services.library.updates
        when (updating?.step) { UpdateStep.Working -> {}; UpdateStep.Done -> { u.finish(); services.quit() }; else -> update?.let { u.install(it) } }
    }
    val haze = remember { dev.chrisbanes.haze.HazeState() }
    val homeList = androidx.compose.foundation.lazy.rememberLazyListState()
    val bannerHaze = remember { dev.chrisbanes.haze.HazeState() }
    val jump = remember { FocusRequester() }
    val root = remember { FocusRequester() }
    val shortcuts = remember { PlaybackShortcuts() }
    var rootFocused by remember { mutableStateOf(false) }
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(windowFocused) { shortcuts.reset() }
    LaunchedEffect(Unit) { root.requestFocus() }
    fun search(words: String = query) {
        if (words.isBlank()) return
        lib.recentSearches.add(words)
        searchTerm = words.trim(); route = Route.Search; nowPlaying = false; searchRun++
    }
    val tab = when { nowPlaying -> Tab.NowPlaying; route.page == Page.Home -> Tab.Home; route.page == Page.Saved || route.page == Page.Playlists -> Tab.Saved; else -> null }

    com.utako.app.ui.effects.SakugaStage(
        Modifier.fillMaxSize().background(base).focusRequester(root)
            .onFocusChanged { rootFocused = it.isFocused; if (!it.isFocused) shortcuts.reset() }
            .onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown && (it.isCtrlPressed || (isMac && it.isMetaPressed)) && it.key == Key.K) {
                    jump.requestFocus()
                    true
                } else if (!rootFocused || !windowFocused) false
                else {
                    val action = shortcuts.action(it.key, it.type, it.isCtrlPressed, it.isAltPressed, it.isShiftPressed, it.isMetaPressed)
                    when (action) {
                        PlaybackShortcut.Toggle -> onToggle()
                        PlaybackShortcut.Next -> if (state.current?.isRadio != true) services.player.next()
                        PlaybackShortcut.Previous -> if (state.current?.isRadio != true) services.player.previous()
                        PlaybackShortcut.Mute -> services.volume.toggleMute()
                        PlaybackShortcut.VolumeUp -> services.volume.adjust(5)
                        PlaybackShortcut.VolumeDown -> services.volume.adjust(-5)
                        null -> Unit
                    }
                    action != null
                }
            }
            .focusable()
            .pointerInput(Unit) { awaitPointerEventScope { while (true) { val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial); if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) root.requestFocus() } } },
        enabled = Palette.sakugaStyle,
    ) {
        // the window's colour and glow, and Home's picture over them, are what the frosted search bar, gear and card blur:
        // the same glass on every page, with the picture only where there is one
        Box(Modifier.fillMaxSize().hazeSource(bannerHaze, zIndex = 0f).background(base).background(Brush.radialGradient(listOf(glow.copy(alpha = (if (Palette.dark) 0.42f else 0.22f) * shadingStrength), Color.Transparent), center = androidx.compose.ui.geometry.Offset(1500f, -100f), radius = 1100f)))
        if (fresh == true && !welcomed) { FirstLaunch(services, flow) { welcomed = true }; BackupDialogs(flow); return@SakugaStage }
        if (fresh == null) return@SakugaStage
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val compact = maxWidth < 1150.dp
            Row(Modifier.fillMaxSize().hazeSource(haze)) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                // Home's picture runs behind the top row (not in Neo Brutalism, which keeps a flat page)
                androidx.compose.animation.AnimatedVisibility(route == Route.Home && !nowPlaying && !Palette.neoStyle, enter = androidx.compose.animation.fadeIn(tween(350)), exit = androidx.compose.animation.fadeOut(tween(350))) {
                    HomeBanner(services, homeList, base, Modifier.hazeSource(bannerHaze, zIndex = 1f))
                }
                androidx.compose.animation.AnimatedVisibility(nowPlaying && !Palette.neoStyle, enter = androidx.compose.animation.fadeIn(tween(350)), exit = androidx.compose.animation.fadeOut(tween(350))) {
                    NowPlayingBackdrop(state.current, base, Modifier.hazeSource(bannerHaze, zIndex = 1f))
                }
                androidx.compose.runtime.CompositionLocalProvider(LocalBannerHaze provides bannerHaze) {
                Column(Modifier.fillMaxSize()) {
                    TopBar(
                        tab, { t -> when (t) { Tab.Home -> { route = Route.Home; nowPlaying = false }; Tab.NowPlaying -> nowPlaying = true; Tab.Saved -> { route = Route.Saved; nowPlaying = false } } },
                        { route = Route.Settings; nowPlaying = false }, route == Route.Settings && !nowPlaying,
                        compact, update, onUpdate, updateLabel = updateLabel,
                    ) { tight ->
                        JumpBar(services, query, { query = it }, jump, { root.requestFocus() }, if (tight) 200.dp else if (compact) 220.dp else 260.dp, { route = it; nowPlaying = false }, { nowPlaying = true }, { search() }, { searchTerm = ""; route = Route.Search; nowPlaying = false })
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().padding(start = if (compact) 28.dp else 40.dp, end = if (compact) 28.dp else 40.dp)) {
                        val pad = Modifier.widthIn(max = if (nowPlaying || route.page == Page.Home) 1400.dp else 1180.dp).fillMaxHeight().padding(top = 10.dp)
                        // pages fade into each other instead of snapping
                        androidx.compose.runtime.CompositionLocalProvider(LocalBottomInset provides (if (state.current != null) 112.dp else 0.dp)) { androidx.compose.animation.Crossfade(if (nowPlaying) "now" else route, animationSpec = tween(350)) { shown ->
                            if (shown == "now") NowPlayingPage(services, state, pad) { soundPath = !soundPath || !npQueue; npQueue = true }
                            else when (val r = shown as Route) {
                                Route.Home -> HomePage(services, { route = it }, homeList, pad)
                                Route.Search -> SearchPage(services, state, searchTerm, searchRun, { query = it; search(it) }, { route = Route.Found(it, Route.Search) }, { route = Route.MoodList(it) }, pad)
                                is Route.MoodList -> MoodPage(services, r.mood, { route = Route.Search }, { route = Route.Found(it, r) }, pad)
                                is Route.Found -> PageView(services, r.link, backName(r.back), { route = r.back }, { route = Route.Found(it, r) }, { route = it }, pad)
                                Route.Saved -> SavedPage(services, { route = it }, pad)
                                Route.Playlists -> PlaylistsPage(services, { route = it }, pad)
                                is Route.Playlist -> PlaylistPage(services, r.id, { route = it }, pad)
                                Route.Settings -> SettingsPage(services, flow, { route = Route.Equalizer }, pad, onListenTogether = { route = Route.ListenTogether })
                                Route.ListenTogether -> ListenTogetherPage(services.listenTogether, services.player, { route = Route.Settings }, pad, search = services.source::search)
                                Route.Equalizer -> EqualizerPage(services, { route = Route.Settings }, pad)
                                Route.Radio -> RadioPage(services, { route = Route.Home }, pad)
                                Route.Rotation -> RotationPage(services, { route = Route.Home }, { route = Route.Spotifried }, { route = Route.Found(it, Route.Rotation) }, pad)
                                Route.Artists -> ArtistPicker(services, false, { route = Route.Home }, pad)
                                Route.Spotifried -> SpotifriedPage(services, { route = Route.Rotation }, pad)
                                is Route.Picture -> PicturePage(services, r.target, { route = r.back }, pad)
                            }
                        } }
                    }
                }
                }
                }
                // on Now playing the song is shown in the page itself, so the queue takes the side panel's place
                val showQueue = if (nowPlaying) npQueue else queueOpen
                androidx.compose.animation.AnimatedVisibility(
                    !nowPlaying || npQueue, enter = androidx.compose.animation.fadeIn(tween(350)) + androidx.compose.animation.expandHorizontally(tween(350)),
                    exit = androidx.compose.animation.fadeOut(tween(350)) + androidx.compose.animation.shrinkHorizontally(tween(350)),
                ) {
                    // on Now playing it stays the queue while it slides away, so the side panel's cover never flashes in
                    if (nowPlaying && soundPath) SoundPathPanel(services, if (compact) 330.dp else 380.dp, { soundPath = false; npQueue = false }, { soundPath = false; route = Route.Equalizer; nowPlaying = false })
                    else if (showQueue || nowPlaying) QueuePanel(services, state, if (compact) 330.dp else 380.dp, { if (nowPlaying) npQueue = false else queueOpen = false })
                    else SidePanel(services, state, if (compact) 330.dp else 380.dp, this@BoxWithConstraints.maxHeight)
                }
            }
            PlayerBar(services, state, haze, if (nowPlaying) npQueue else queueOpen, { if (nowPlaying) { if (soundPath) soundPath = false else npQueue = !npQueue } else queueOpen = !queueOpen }, onToggle, Modifier.align(Alignment.BottomCenter).padding(start = 24.dp, end = 24.dp, bottom = 20.dp))
            val notice by services.notice.collectAsState()
            androidx.compose.animation.AnimatedVisibility(notice != null, Modifier.align(Alignment.BottomCenter).padding(bottom = 112.dp), enter = androidx.compose.animation.fadeIn(tween(200)), exit = androidx.compose.animation.fadeOut(tween(300))) {
                var shown by remember { mutableStateOf("") }
                notice?.let { shown = it }
                androidx.compose.material3.Text(shown, color = Palette.ink, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                    modifier = Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(17.dp)).background(Palette.high).padding(horizontal = 16.dp, vertical = 9.dp))
            }
        }
        BackupDialogs(flow)
        ImportDialog(services) { route = Route.Playlist(it) }
        ShareDialog(services) { route = Route.Picture(it, if (nowPlaying) Route.Home else route); nowPlaying = false }
    }
}

fun clock(ms: Long): String { val s = (ms / 1000).coerceAtLeast(0); return "%d:%02d".format(s / 60, s % 60) }

/** A thin seek bar: drag or click to set a value between 0 and [max]; [onDone] runs when the finger or the button lets go. */
@Composable
fun Track(value: Float, max: Float, color: Color, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    var width by remember { mutableStateOf(1) }
    val frac = (value / max).coerceIn(0f, 1f)
    Box(
        modifier.height(20.dp).onSizeChanged { width = it.width.coerceAtLeast(1) }
            .pointerInput(max) { detectTapGestures { onChange(it.x / width * max); onDone() } }
            .pointerInput(max) { detectHorizontalDragGestures(onDragEnd = onDone, onDragCancel = onDone) { change, _ -> onChange((change.position.x / width).coerceIn(0f, 1f) * max) } },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Palette.ink.copy(alpha = 0.12f)))
        Box(Modifier.fillMaxWidth(frac).height(4.dp).clip(CircleShape).background(color))
        Box(Modifier.offset { IntOffset((frac * width).toInt() - 6.dp.roundToPx(), 0) }.size(12.dp).clip(CircleShape).background(Palette.ink))
    }
}

/** What a Back link names: the page it goes back to. */
private fun backName(r: Route): String = when (r) {
    Route.Search -> "Search"
    Route.Rotation -> "Your rotation"
    is Route.MoodList -> r.mood.name
    is Route.Found -> r.link.name
    else -> r.page.label
}
