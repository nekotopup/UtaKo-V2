package com.utako.app.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.utako.app.ui.components.LocalImageClient
import com.utako.app.ui.components.coverBitmap
import com.utako.app.ui.components.tintOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import com.utako.app.ui.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.db.PlaylistWithCounts
import com.utako.app.data.hourKind
import com.utako.app.data.TimeMix
import com.utako.app.data.pickTimeMixes
import com.utako.app.data.db.SongEntity
import com.utako.app.data.db.toEntity
import com.utako.app.data.source.Song
import com.utako.app.player.PlayerUiState
import com.utako.app.ui.Icons
import com.utako.app.ui.reportBarScroll
import com.utako.app.ui.components.CoverArt
import com.utako.app.ui.components.CoverMosaic
import com.utako.app.ui.components.ErrorRow
import com.utako.app.ui.components.CardRowShape
import com.utako.app.ui.components.FADE_MS
import com.utako.app.ui.components.fadeIn
import kotlinx.coroutines.delay
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.utako.app.ui.components.LoadingBox
import com.utako.app.ui.components.LoadingRow
import com.utako.app.ui.components.LoadingShapes
import com.utako.app.ui.components.PlaylistTile
import com.utako.app.ui.components.SectionTitle
import com.utako.app.ui.components.SongRow
import com.utako.app.ui.splashTarget
import com.utako.app.ui.theme.LocalNeoStyle
import com.utako.app.ui.theme.neoPanel
import java.time.LocalTime

@Composable
fun HomeScreen(
    vm: HomeViewModel, onMore: (Song) -> Unit, bottomInset: Dp,
    modifier: Modifier = Modifier, onOpenSettings: () -> Unit = {}, onOpenProfile: () -> Unit = {}, profileUrl: String? = null,
    listening: @Composable () -> Unit = {}, top: @Composable () -> Unit = {},
    artists: ArtistsHome = ArtistsHome(), onOpenArtist: (com.utako.app.data.PickedArtist) -> Unit = {}, onPickArtists: () -> Unit = {},
    player: PlayerUiState = PlayerUiState(), onToggle: () -> Unit = {}, onPause: () -> Unit = {}, onOpenPlayer: () -> Unit = {},
    playlists: List<PlaylistWithCounts> = emptyList(), libraryRead: Boolean = true, covers: Map<Long, List<SongEntity>> = emptyMap(),
    onOpenPlaylist: (Long) -> Unit = {}, onPlayPlaylist: (PlaylistWithCounts) -> Unit = {},
    onSearch: () -> Unit = {}, onImport: () -> Unit = {}, onMood: (Mood) -> Unit = {},
    onForYouMore: (Song) -> Unit = onMore,
    streak: com.utako.app.data.ListeningStreak? = null,
    onRecoverStreak: () -> Unit = {},
    onScrollProgress: (Float) -> Unit = {},
    onRefreshStreak: () -> Unit = {},
) {
    val recent by vm.recentOrNull.collectAsStateWithLifecycle()
    val forYou by vm.forYou.collectAsStateWithLifecycle()
    // Home is on screen: For you may rebuild, and holds a new list back once its row has been touched
    DisposableEffect(vm) { vm.homeVisible(true); onDispose { vm.homeVisible(false) } }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.homeVisible(true); onRefreshStreak() }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.homeVisible(false) }
    val saved by vm.savedIds.collectAsStateWithLifecycle()
    val savedRead by vm.savedRead.collectAsStateWithLifecycle()
    val most by vm.mostPlayed.collectAsStateWithLifecycle()
    val mixes by vm.timeMixes.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    LaunchedEffect(listState) { listState.reportBarScroll(onScrollProgress) }
    LaunchedEffect(Unit) { onRefreshStreak() }
    HomeContent(
        recent = recent.orEmpty(), loading = recent == null || !savedRead || !libraryRead, savedIds = saved, mostPlayed = most.orEmpty(), mostRead = most != null, timeMixes = pickTimeMixes(mixes, LocalTime.now().hour), listState = listState,
        onPlay = vm::play, onMore = onMore, modifier = modifier, bottomInset = bottomInset,
        onOpenSettings = onOpenSettings, onOpenProfile = onOpenProfile, profileUrl = profileUrl, listening = listening, top = top,
        artists = artists, onOpenArtist = onOpenArtist, onPickArtists = onPickArtists,
        player = player, onToggle = onToggle, onPause = onPause, onOpenPlayer = onOpenPlayer, playlists = playlists, covers = covers,
        onOpenPlaylist = onOpenPlaylist, onPlayPlaylist = onPlayPlaylist, onSearch = onSearch, onImport = onImport, onMood = onMood,
        forYou = forYou, onForYouMore = onForYouMore, onForYouTouched = vm::forYouTouched, streak = streak, onRecoverStreak = onRecoverStreak,
    )
}

@Composable
fun HomeContent(
    recent: List<SongEntity>, savedIds: Set<String>,
    onPlay: (List<Song>, Int, String) -> Unit, onMore: (Song) -> Unit,
    modifier: Modifier = Modifier, bottomInset: Dp = 0.dp,
    mostPlayed: List<SongEntity> = emptyList(), mostRead: Boolean = true, onOpenSettings: () -> Unit = {},
    onOpenProfile: () -> Unit = {}, profileUrl: String? = null,
    /** The history, saved songs or playlists aren't read yet, so nothing can be said about this person. */
    loading: Boolean = false,
    /** Shown under the greeting: the update card when there is one. */
    top: @Composable () -> Unit = {},
    /** Shown under the hero: the ways into Your rotation and Radio. */
    listening: @Composable () -> Unit = {},
    /** The artists picked on first launch, and their songs. */
    artists: ArtistsHome = ArtistsHome(), onOpenArtist: (com.utako.app.data.PickedArtist) -> Unit = {}, onPickArtists: () -> Unit = {},
    player: PlayerUiState = PlayerUiState(), onToggle: () -> Unit = {}, onPause: () -> Unit = {}, onOpenPlayer: () -> Unit = {},
    playlists: List<PlaylistWithCounts> = emptyList(), covers: Map<Long, List<SongEntity>> = emptyMap(),
    onOpenPlaylist: (Long) -> Unit = {}, onPlayPlaylist: (PlaylistWithCounts) -> Unit = {},
    onSearch: () -> Unit = {}, onImport: () -> Unit = {}, onMood: (Mood) -> Unit = {},
    /** Mixes of the songs most played at a time of day, already picked for the hour. */
    timeMixes: List<TimeMix> = emptyList(),
    /** For you: null while it's read for the first time, empty when there is none. */
    forYou: List<Song>? = emptyList(), onForYouMore: (Song) -> Unit = onMore, onForYouTouched: () -> Unit = {},
    streak: com.utako.app.data.ListeningStreak? = null,
    onRecoverStreak: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
) {
    val songs = recent.map { it.toSong() }
    // a song that has run to its end is back to being the last one played
    val inPlayer = player.current?.takeUnless { player.ended }
    val heroSong = inPlayer ?: songs.firstOrNull()
    // nothing played yet: the newest playlist with songs takes the hero, and leaves the row below
    val heroList = if (heroSong == null) playlists.filter { it.songCount > 0 }.maxByOrNull { it.id } else null
    val otherLists = playlists.filter { it.id != heroList?.id && it.songCount > 0 }.sortedBy { it.id }
    val firstStatus = when {
        inPlayer == null -> HeroStatus.LAST_PLAYED
        player.isPlaying -> HeroStatus.ACTIVE
        player.failed -> HeroStatus.FAILED
        player.wantsPlay && player.buffering -> HeroStatus.ACTIVE
        else -> HeroStatus.PAUSED
    }
    // shapes were up and the real shelves are replacing them: the rows fade in once, then nothing animates
    val shapes = loading || artists.loading || !mostRead
    var hadShapes by remember { mutableStateOf(false) }
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(shapes) { if (shapes) hadShapes = true else { delay(FADE_MS + 100L); settled = true } }
    val fade = hadShapes && !settled
    Box(modifier.fillMaxSize()) {
        HomeBackdrop(heroSong, Modifier.matchParentSize())
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 20.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                HomeTopRow(profileUrl, onOpenProfile, onOpenSettings)
                Greeting(if (heroSong != null) "Pick up where you left off" else "Let's find your first song")
            }
        }
        streak?.let { item { HomeStreak(it, onRecoverStreak) } }
        item { top() }
        if (songs.isNotEmpty()) item {
            val again = { onPlay(songs, 0, "Recently played") }
            LazyRow(Modifier.fadeIn(fade), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                itemsIndexed(recent, key = { _, it -> it.id }) { at, s ->
                    val hero = at == 0
                    RecentCard(
                        s,
                        onPlay = { onPlay(songs, at, "Recently played") },
                        onMore = { onMore(songs[at]) },
                        splashKey = if (at < 3) "card$at" else null,
                        status = if (hero) firstStatus else null,
                        onOpen = if (hero) (if (inPlayer == null) again else onOpenPlayer) else null,
                        onControl = if (hero) when (firstStatus) {
                            HeroStatus.LAST_PLAYED -> again
                            HeroStatus.ACTIVE -> onPause
                            else -> onToggle
                        } else null,
                    )
                }
            }
        }
        item { listening() }
        // fallback for a fresh install / no history: one hero card, or the ways to start
        if (!loading && songs.isEmpty()) {
            when {
                heroList != null -> item {
                    Hero(
                        heroList.name, "${heroList.songCount} ${if (heroList.songCount == 1) "song" else "songs"}",
                        { CoverMosaic(covers[heroList.id].orEmpty(), Modifier.fillMaxSize(), custom = com.utako.app.ui.components.playlistCoverPath(heroList)) },
                        "Your playlist", Icons.Play, "Play", "Open playlist", { onOpenPlaylist(heroList.id) }, { onPlayPlaylist(heroList) },
                    )
                }
                artists.songs.isNotEmpty() -> item {
                    val list = artists.songs
                    val play = { onPlay(list, 0, "From your artists") }
                    val who = list.map { it.artist }.distinct().size
                    Hero(
                        "Songs from your artists", "${list.size} ${if (list.size == 1) "song" else "songs"}, $who ${if (who == 1) "artist" else "artists"}",
                        { CoverMosaic(remember(list) { list.take(4).map { it.toEntity() } }, Modifier.fillMaxSize()) },
                        "Start here", Icons.Play, "Play", "Play", play, play,
                    )
                }
                artists.loading -> item { HeroShape() }
                artists.artists.isEmpty() -> item { StartCard(onSearch, onImport, onPickArtists) }
            }
        }
        // reads not finished: each shelf is a shape of its real size in its real place, and goes if its read comes back empty
        if (loading) {
            if (songs.isEmpty()) item { CardRowShape(150.dp, 9.dp, title = "Recently played", splashKey = "card") }
            item { LoadingShapes { HomeSection("A mix that starts with your last song", "Keep listening"); LoadingBox(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(128.dp), RoundedCornerShape(22.dp)) } }
            item { CardRowShape(138.dp, 8.dp, title = "Your playlists") }
            if (forYou == null) item { CardRowShape(152.dp, 9.dp, title = "For you") }
            mostPlayedShape()
            artistItems(artists, onOpenArtist, { list, i -> onPlay(list, i, "From your artists") }, onPickArtists)
            // the moods depend on how much was played, so they wait for the read
            return@LazyColumn
        }
        if (songs.isNotEmpty()) {
            item { HomeSection("A mix that starts with your last song", "Keep listening") }
            item {
                val s = recent[0]
                // one song queued alone: when it ends, the player adds similar songs, so this plays as a mix
                MixCard({ CoverArt(s.id, s.thumbnailUrl, s.thumbPath, it, RoundedCornerShape(16.dp)) }, "Mix from ${s.title}", "Plays it, then similar songs", Modifier.fadeIn(fade)) {
                    onPlay(listOf(songs[0]), 0, "Mix from ${songs[0].title}")
                }
            }
        }
        if (otherLists.isNotEmpty()) {
            item { HomeSection("Made by you", "Your playlists") }
            item {
                LazyRow(Modifier.fadeIn(fade), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(otherLists, key = { it.id }) { p -> PlaylistTile(p, covers[p.id].orEmpty(), { onOpenPlaylist(p.id) }, Modifier.width(138.dp), large = false) }
                }
            }
        }
        if (timeMixes.isNotEmpty()) {
            item { HomeSection("Made from when you listen", "Your times of day") }
            items(timeMixes, key = { "time-" + it.kind }) { m ->
                TimeMixBanner(m, Modifier.fadeIn(fade).padding(top = 8.dp)) {
                    onPlay(m.songs.map { it.toSong() }, 0, m.title)
                }
            }
        }
        if (forYou == null) item { CardRowShape(152.dp, 9.dp, title = "For you") }
        else if (forYou.isNotEmpty()) {
            item { HomeSection("New songs close to what you play", "For you") }
            item {
                val row = rememberLazyListState()
                LaunchedEffect(row) { snapshotFlow { row.isScrollInProgress }.collect { if (it) onForYouTouched() } }
                LazyRow(Modifier.fadeIn(fade), state = row, contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(forYou, key = { _, s -> "fy-" + s.id }) { i, s ->
                        RecentCard(s.toEntity(), { onForYouTouched(); onPlay(forYou, i, "Recommendation") }, { onForYouTouched(); onForYouMore(s) })
                    }
                }
            }
        }
        if (!mostRead) mostPlayedShape()
        // five or nothing: a top list of two isn't a top list yet
        else if (mostPlayed.size >= 5) {
            item { HomeSection("Played the most, all time", "Most played") }
            item {
                val top = mostPlayed.map { it.toSong() }
                Row(Modifier.fadeIn(fade).fillMaxWidth().padding(start = 20.dp, end = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    for (col in 0 until 2) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            val end = minOf(top.size, 10)
                            var i = col
                            while (i < end) {
                                val s = top[i]
                                MostPlayedCell(
                                    s, mostPlayed[i].thumbPath, s.id in savedIds,
                                    onPlay = { onPlay(top, i, "Most played") },
                                    onMore = { onMore(s) },
                                    modifier = Modifier.fadeIn(fade),
                                )
                                i += 2
                            }
                        }
                    }
                }
            }
        }
        artistItems(artists, onOpenArtist, { list, i -> onPlay(list, i, "From your artists") }, onPickArtists, fade)
        // the start card already offers this when no artists are picked
        if (recent.isEmpty() && playlists.isEmpty() && artists.artists.isNotEmpty()) item {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp).fillMaxWidth().then(if (LocalNeoStyle.current) Modifier.neoPanel(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp)) else Modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface))) {
                ImportWay(onImport)
            }
        }
        // built into the app, so they cost nothing until tapped; once there's history, Search has them
        if (recent.size < MOODS_UNTIL_PLAYED) {
            item { MoodsTitle(onSearch) }
            moodTiles(MOODS.take(if (recent.isEmpty() && artists.songs.isEmpty()) 6 else 4), onMood)
        }
        }
    }
}

private fun LazyListScope.mostPlayedShape() {
    item { LoadingShapes { SectionTitle("Most played"); repeat(5) { LoadingRow(Modifier.padding(start = 48.dp, end = 20.dp)) } } }
}

/** Full-screen tinted cover behind Home, like Spotifry: the playing song's cover blurred into the page. */
@Composable
private fun HomeBackdrop(song: Song?, modifier: Modifier = Modifier) {
    val bg = MaterialTheme.colorScheme.background
    val primary = MaterialTheme.colorScheme.primary
    val context = LocalContext.current
    val client = LocalImageClient.current
    val resolver = context.contentResolver
    val cover by produceState<android.graphics.Bitmap?>(null, song?.id, song?.thumbnailUrl, client) {
        value = song?.let { s -> withContext(Dispatchers.IO) { runCatching { coverBitmap(client, s.thumbnailUrl, s.localThumbPath, resolver) }.getOrNull() } }
    }
    val tint by produceState<Color?>(null, cover) {
        value = cover?.let { bmp -> withContext(Dispatchers.Default) { runCatching { tintOf(bmp) }.getOrNull() } }
    }
    Box(modifier) {
        cover?.let { bmp ->
            Image(
                bmp.asImageBitmap(), null,
                Modifier.fillMaxSize().graphicsLayer { scaleX = 1.16f; scaleY = 1.16f; alpha = .5f }.blur(42.dp),
                contentScale = ContentScale.Crop,
            )
            tint?.let { t ->
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to t.copy(alpha = .34f), .55f to Color.Transparent, 1f to bg)))
            }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to Color.Transparent,
                .18f to bg.copy(alpha = .28f),
                .48f to bg.copy(alpha = .86f),
                .72f to bg,
                1f to bg,
            )))
        } ?: Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to primary.copy(alpha = .22f),
            .32f to primary.copy(alpha = .07f),
            .66f to bg,
            1f to bg,
        )))
    }
}

/** Spotifry's top bar: profile picture on the left, the settings button in glass on the right. */
@Composable
private fun HomeTopRow(profileUrl: String?, onOpenProfile: () -> Unit, onOpenSettings: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).clickable(onClickLabel = "Profile", role = Role.Button, onClick = onOpenProfile),
            Alignment.Center,
        ) {
            if (profileUrl != null) {
                CoverArt("profile", profileUrl, null, Modifier.matchParentSize(), shape = CircleShape, label = "Profile")
            } else {
                Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
                    Icon(Icons.Profile, "Profile", Modifier.size(24.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        val neo = LocalNeoStyle.current
        Box(
            Modifier.size(44.dp).then(
                if (neo) Modifier.clip(CircleShape).neoPanel(shape = CircleShape)
                else Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surface),
            ).clickable(onClickLabel = "Settings", role = Role.Button, onClick = onOpenSettings),
            Alignment.Center,
        ) { Icon(Icons.Settings, "Settings", Modifier.size(22.dp)) }
    }
}

/** Spotifry-style two-line section heading: a small overline over the bold title. */
@Composable
private fun HomeSection(overline: String?, title: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 10.dp)) {
        if (overline != null) Text(
            overline, Modifier.padding(bottom = 2.dp),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp, lineHeight = 18.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** One compact cell in Spotifry's two-column Most played grid. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MostPlayedCell(
    s: Song, localPath: String?, saved: Boolean, onPlay: () -> Unit, onMore: () -> Unit, modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 54.dp).clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClickLabel = "Play", onLongClickLabel = "More options", onLongClick = onMore, onClick = onPlay)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CoverArt(s.id, s.thumbnailUrl, localPath, Modifier.size(52.dp), RoundedCornerShape(11.dp), large = false, shelf = false)
        Column(Modifier.weight(1f)) {
            Text(
                s.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (saved) Icon(Icons.Download, "Saved on this phone", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    s.artist,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Spotifry's time-of-day banner: big gradient card, stacked covers, mix title and a white play button. */
@Composable
private fun TimeMixBanner(m: TimeMix, modifier: Modifier = Modifier, onPlay: () -> Unit) {
    val dark = com.utako.app.ui.theme.isDark()
    val colors = when (m.kind) {
        "Morning" -> if (dark) listOf(Color(0xFF98622C), Color(0xFF5B3821), Color(0xFF1C1612)) else listOf(Color(0xFFFFE2C6), Color(0xFFFFD2B0), Color(0xFFF7B98B))
        "Afternoon" -> if (dark) listOf(Color(0xFF9A4A35), Color(0xFF5A2E3A), Color(0xFF1F2238)) else listOf(Color(0xFFFFD7B8), Color(0xFFFFBE90), Color(0xFFF39A67))
        "Evening" -> if (dark) listOf(Color(0xFF7D3555), Color(0xFF3D2452), Color(0xFF161A36)) else listOf(Color(0xFFFFC8D4), Color(0xFFF7A8BC), Color(0xFFE58AA5))
        else -> if (dark) listOf(Color(0xFF25346F), Color(0xFF141B3D), Color(0xFF0B0E22)) else listOf(Color(0xFF2C3E8F), Color(0xFF2A3172), Color(0xFF1A1D4A))
    }
    val lightCard = !dark && m.kind != "Night"
    val textColor = if (lightCard) Color(0xFF201720) else Color.White
    Box(
        modifier.padding(horizontal = 20.dp).fillMaxWidth().heightIn(min = 104.dp).clip(RoundedCornerShape(22.dp))
            .background(Brush.linearGradient(colors))
            .clickable(onClickLabel = "Play ${m.title}", role = Role.Button, onClick = onPlay)
            .padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(m.title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold), color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    m.line, Modifier.padding(top = 3.dp),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
                    color = textColor.copy(alpha = .82f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Box(Modifier.width(96.dp).height(78.dp)) {
                m.songs.take(3).forEachIndexed { i, s ->
                    val angle = when (i) { 0 -> -11f; 1 -> 9f; else -> 0f }
                    val dx = when (i) { 0 -> -14f; 1 -> 16f; else -> 0f }
                    val dy = when (i) { 0 -> 4f; 1 -> -2f; else -> 8f }
                    CoverArt(
                        s.id, s.thumbnailUrl, s.thumbPath,
                        Modifier.align(Alignment.Center).size(58.dp).graphicsLayer {
                            rotationZ = angle
                            translationX = dx
                            translationY = dy
                        },
                        RoundedCornerShape(10.dp), large = false, shelf = false,
                    )
                }
            }
            Box(Modifier.size(46.dp).clip(CircleShape).background(Color.White), Alignment.Center) {
                Icon(Icons.Play, null, Modifier.size(25.dp), tint = Color(0xFF0C0D10))
            }
        }
    }
}

/** Past this many songs in the history, Home has enough of your own to show. */
private const val MOODS_UNTIL_PLAYED = 5

/** "Good evening." for [hour], the full stop in [accent]; the splash writes the same words. */
fun greetingText(hour: Int, accent: Color) = buildAnnotatedString {
    val part = hourKind(hour).lowercase()
    append("Good $part"); withStyle(SpanStyle(color = accent)) { append(".") }
}

@Composable
private fun HomeStreak(streak: com.utako.app.data.ListeningStreak, onRecover: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val fire = Color(0xFFE53935)
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 2.dp).clip(RoundedCornerShape(50))
            .background(fire.copy(alpha = .10f)).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Flame, null, Modifier.size(18.dp), tint = fire)
        Text("${streak.count} day streak", style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
        if (streak.canRecover) {
            Text("· ${streak.recoverableDates.size} missed", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
            Text("Recover", Modifier.clickable(onClick = onRecover), style = MaterialTheme.typography.labelLarge, color = scheme.primary)
        }
    }
}

@Composable
private fun Greeting(subtitle: String) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 2.dp).splashTarget("greeting")) {
        Text(
            greetingText(LocalTime.now().hour, MaterialTheme.colorScheme.primary),
            style = MaterialTheme.typography.displaySmall.copy(fontSize = 33.sp, lineHeight = 39.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        )
        Text(
            subtitle,
            style = MaterialTheme.typography.titleMedium.copy(fontSize = 23.sp, lineHeight = 29.sp, fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = .55f),
        )
    }
}

/** [ACTIVE] is playing, or loading with the intent to play: either way the button must be able to stop it. */
private enum class HeroStatus { ACTIVE, PAUSED, FAILED, LAST_PLAYED }

/** A song as the hero. The button and the picture say what the player is doing; a failed song says so in place of the artist. */
@Composable
private fun SongHero(s: Song, status: HeroStatus, onOpen: () -> Unit, onControl: () -> Unit) {
    val active = status == HeroStatus.ACTIVE
    Hero(
        s.title, if (status == HeroStatus.FAILED) "Couldn't play" else s.artist,
        {
            CoverArt(s.id, s.thumbnailUrl, s.localThumbPath, Modifier.fillMaxSize().then(if (status == HeroStatus.PAUSED) Modifier.greyed() else Modifier))
            if (status == HeroStatus.PAUSED) Box(Modifier.fillMaxSize().background(Color(0x47000000)))
        },
        "Last played",
        if (active) Icons.Pause else Icons.Play,
        when (status) { HeroStatus.LAST_PLAYED -> "Play again"; HeroStatus.FAILED -> "Try again"; HeroStatus.PAUSED -> "Play"; else -> "Pause" },
        if (status == HeroStatus.LAST_PLAYED) "Play again" else "Open Now playing",
        onOpen, onControl, accent = active,
    )
}

/** The picture goes grey, so a paused song looks switched off at a glance. Drawn once; nothing here moves. */
private fun Modifier.greyed() = drawWithCache {
    val paint = Paint().apply { colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(.45f) }) }
    onDrawWithContent { drawIntoCanvas { it.saveLayer(size.toRect(), paint); drawContent(); it.restore() } }
}

/** One shape in every state: a picture, a tag at the top, the words and one round button at the bottom. Grows with very large text. */
@Composable
private fun Hero(
    title: String, subtitle: String, art: @Composable () -> Unit, tag: String,
    controlIcon: ImageVector, controlLabel: String, openLabel: String, onOpen: () -> Unit, onControl: () -> Unit, accent: Boolean = false,
) {
    val shape = RoundedCornerShape(if (LocalNeoStyle.current) com.utako.app.ui.theme.NeoRadius else 26.dp)
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp).fillMaxWidth().splashTarget("hero")
            .then(if (LocalNeoStyle.current) Modifier.neoPanel(scheme.surface, shape) else Modifier.clip(shape))
            .clickable(onClickLabel = openLabel, onClick = onOpen),
    ) {
        Box(Modifier.matchParentSize().clip(shape)) { art() }
        // always dark, in both themes: the words sit on a picture
        Box(
            Modifier.matchParentSize().clip(shape).background(
                Brush.verticalGradient(0f to Color(0x6108090C), .34f to Color(0x1408090C), .64f to Color(0xB808090C), 1f to Color(0xEB08090C)),
            ),
        )
        Column(Modifier.fillMaxWidth().heightIn(min = 212.dp).padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 16.dp), Arrangement.SpaceBetween) {
            HeroTag(tag)
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp), Arrangement.spacedBy(14.dp), Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 26.sp, lineHeight = 30.sp), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotBlank()) Text(subtitle, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.bodyLarge, color = Color(0xFFD3D7DD), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(
                    Modifier.size(56.dp).clip(CircleShape).background(if (accent) scheme.primary else Color.White)
                        .clickable(onClickLabel = controlLabel, role = Role.Button, onClick = onControl),
                    Alignment.Center,
                ) { Icon(controlIcon, controlLabel, Modifier.size(28.dp), tint = if (accent) scheme.onPrimary else Color(0xFF0C0D10)) }
            }
        }
    }
}

@Composable
private fun HeroTag(label: String) {
    Box(Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x9E08090C)).heightIn(min = 28.dp).padding(horizontal = 11.dp), Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
    }
}

@Composable
private fun HeroShape() {
    LoadingShapes { LoadingBox(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp).fillMaxWidth().height(212.dp).splashTarget("hero"), RoundedCornerShape(22.dp)) }
}

/** Nothing played, no artists, no playlists: says so, and what to do. */
@Composable
private fun StartCard(onSearch: () -> Unit, onImport: () -> Unit, onPickArtists: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val neo = LocalNeoStyle.current
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp).fillMaxWidth().splashTarget("hero")
        .then(if (neo) Modifier.neoPanel(scheme.surface, RoundedCornerShape(22.dp)) else Modifier.clip(RoundedCornerShape(22.dp)).background(scheme.surface))) {
        Text("Nothing played yet", Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 2.dp), style = MaterialTheme.typography.headlineSmall)
        Text("What you play shows up here.", Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        HorizontalDivider(color = scheme.outlineVariant)
        Way(Icons.Search, "Search for a song", "Any song, artist or album", onSearch)
        HorizontalDivider(color = scheme.outlineVariant)
        ImportWay(onImport)
        HorizontalDivider(color = scheme.outlineVariant)
        Way(Icons.List, "Pick your artists", "Choose artists for Home", onPickArtists)
    }
}

@Composable
private fun ImportWay(onImport: () -> Unit) = Way(Icons.Link, "Import a Spotify playlist", "Public link", onImport)

@Composable
private fun Way(icon: ImageVector, title: String, line: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(onClick = onClick).padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(scheme.primary.copy(alpha = .16f)), Alignment.Center) {
            Icon(icon, null, Modifier.size(22.dp), tint = scheme.primary)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(line, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        Icon(Icons.Chevron, null, tint = scheme.onSurfaceVariant)
    }
}

@Composable
private fun MoodsTitle(onSeeAll: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Moods and genres", Modifier.weight(1f).padding(top = 12.dp, bottom = 12.dp), style = MaterialTheme.typography.headlineSmall)
        Text(
            "See all", Modifier.clip(CircleShape).clickable(onClick = onSeeAll, role = Role.Button).padding(horizontal = 12.dp, vertical = 12.dp),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentCard(
    s: SongEntity, onPlay: () -> Unit, onMore: () -> Unit, splashKey: String? = null,
    status: HeroStatus? = null, onOpen: (() -> Unit)? = null, onControl: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val statusLabel = when (status) {
        HeroStatus.LAST_PLAYED -> "Play again"
        HeroStatus.ACTIVE -> "Pause"
        HeroStatus.FAILED -> "Try again"
        HeroStatus.PAUSED -> "Play"
        null -> "Play"
    }
    val icon = if (status == HeroStatus.ACTIVE) Icons.Pause else Icons.Play
    Column(Modifier.width(150.dp).combinedClickable(onClickLabel = "Play", onLongClickLabel = "More options", onLongClick = onMore, onClick = onOpen ?: onPlay)) {
        Box {
            CoverArt(
                s.id, s.thumbnailUrl, s.thumbPath,
                Modifier.size(150.dp).splashTarget(splashKey).then(if (status != null) Modifier.splashTarget("hero") else Modifier),
                RoundedCornerShape(20.dp), shelf = true,
            )
            val overlay = Modifier.align(Alignment.BottomEnd).padding(10.dp).size(38.dp).clip(CircleShape).background(Color(0x990C0D10))
            Box(if (onControl != null) overlay.clickable(onClickLabel = statusLabel, role = Role.Button, onClick = onControl) else overlay, Alignment.Center) {
                Icon(icon, if (onControl != null) statusLabel else null, Modifier.size(20.dp), tint = Color.White)
            }
        }
        Text(
            s.title, Modifier.padding(top = 9.dp),
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 15.5.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Text(
            if (status == HeroStatus.FAILED) "Couldn't play" else s.artist,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 18.sp),
            color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MixCard(art: @Composable (Modifier) -> Unit, title: String, line: String, modifier: Modifier, onPlay: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val neo = LocalNeoStyle.current
    val shape = RoundedCornerShape(if (neo) com.utako.app.ui.theme.NeoRadius else 22.dp)
    Row(
        // grows with very large text instead of cutting the words off
        modifier.padding(horizontal = 20.dp).fillMaxWidth().heightIn(min = 136.dp)
            .then(if (neo) Modifier.neoPanel(scheme.surface, shape) else Modifier.clip(shape)
                .background(scheme.surfaceContainerHigh)
                .border(1.dp, scheme.outlineVariant.copy(alpha = .26f), shape))
            .clickable(onClickLabel = "Play mix", onClick = onPlay)
            .padding(12.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        art(Modifier.size(116.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Mix", style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.5.sp), color = scheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 25.sp, fontWeight = FontWeight.Bold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(line, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp, lineHeight = 18.sp), color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Box(
                Modifier.padding(top = 6.dp).align(Alignment.End).height(42.dp).clip(CircleShape).background(scheme.primary).padding(horizontal = 18.dp),
                Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Play, null, Modifier.size(18.dp), tint = scheme.onPrimary)
                    Text("Play", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = scheme.onPrimary)
                }
            }
        }
    }
}

