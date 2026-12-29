package com.utako.app.ui.spotify

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.SpotifyPlaylist
import com.utako.app.data.spotify.SpotifyAccount
import com.utako.app.data.spotify.SpotifyPlaylistInfo
import com.utako.app.data.spotify.SpotifyTrack
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import com.utako.app.ui.components.Pill
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.theme.Button
import com.utako.app.ui.theme.OutlinedButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val LIKED_NAME = "Liked Songs"

/**
 * Spotify account page (ported from Auvalys 19.7): connect through Spotify's own web sign-in, show the connected
 * profile, open the Spotify library, disconnect. Spotify audio is never played; playlists are imported as Utako
 * playlists matched to YouTube.
 */
@Composable
fun SpotifyScreen(
    account: SpotifyAccount,
    onBack: () -> Unit,
    bottomInset: Dp,
    onOpenLibrary: () -> Unit,
    onLogin: () -> Unit,
) {
    val connected by account.connected.collectAsStateWithLifecycle()
    val profile by account.profile.collectAsStateWithLifecycle()
    val changes by account.changes.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    var confirmDisconnect by remember { mutableStateOf(false) }

    LaunchedEffect(connected, changes) { if (connected) account.loadProfile() }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Spotify", onBack = onBack, subtitle = if (connected) "Connected" else "Bring your Spotify playlists to Utako") }
        if (!connected) {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Sign in with your Spotify account to read your playlists and Liked Songs. Utako finds each song on YouTube and saves the list as a playlist here. Spotify audio is never played.",
                        style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant,
                    )
                    Button(onClick = onLogin, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Connect Spotify") }
                    Text(
                        "Your Spotify sign-in stays only on this phone, encrypted and outside backups. Utako never sees your password.",
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            item {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Box(Modifier.size(64.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                            val avatar = profile?.avatarUrl
                            if (avatar != null) Cover("spotify-avatar", avatar, null, 64.dp, shape = CircleShape)
                            else Icon(Icons.Profile, null, Modifier.size(36.dp), tint = scheme.onSurfaceVariant)
                        }
                        Column(Modifier.weight(1f)) {
                            Text(profile?.name ?: profile?.username ?: "Spotify account", style = MaterialTheme.typography.titleLarge, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = listOfNotNull(profile?.username?.takeIf { it.isNotBlank() && it != profile?.name }?.let { "@$it" }, "Connected").joinToString(" · ")
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    Button(onClick = onOpenLibrary, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) { Text("Open Spotify playlists") }
                    OutlinedButton(onClick = { confirmDisconnect = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Disconnect") }
                    Text(
                        "Spotify playlists and Liked Songs are read from your account and matched to YouTube. Only playlists you import are saved in Utako.",
                        style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    if (confirmDisconnect) AlertDialog(
        onDismissRequest = { confirmDisconnect = false },
        title = { Text("Disconnect Spotify?") },
        text = { Text("Spotify playlists disappear from Utako. Playlists you saved stay, and Spotify is signed out on this phone.") },
        confirmButton = {
            TextButton({
                confirmDisconnect = false
                scope.launch { account.disconnect() }
            }) { Text("Disconnect", color = scheme.error) }
        },
        dismissButton = { TextButton({ confirmDisconnect = false }) { Text("Cancel") } },
    )
}

/** The signed-in Spotify library: Liked Songs first, then the user's playlists (read page by page). */
@Composable
fun SpotifyLibraryScreen(
    account: SpotifyAccount,
    onBack: () -> Unit,
    bottomInset: Dp,
    onOpenPlaylist: (SpotifyPlaylistInfo) -> Unit,
    onLogin: () -> Unit,
) {
    val connected by account.connected.collectAsStateWithLifecycle()
    val changes by account.changes.collectAsStateWithLifecycle()
    var items by remember { mutableStateOf<List<SpotifyPlaylistInfo>?>(null) }
    var problem by remember { mutableStateOf<SpotifyProblem?>(null) }
    var loading by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(changes, attempt) {
        if (!connected) {
            problem = SpotifyProblem.EXPIRED
            items = null
            return@LaunchedEffect
        }
        loading = true
        problem = null
        try {
            items = account.playlists(LIKED_NAME, force = attempt > 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = SpotifyProblem.of(e)
        } finally {
            loading = false
        }
    }
    LaunchedEffect(connected) {
        if (!connected) {
            items = null
            problem = SpotifyProblem.EXPIRED
        }
    }

    val scheme = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Spotify playlists", onBack = onBack, subtitle = items?.let { "${it.size} ${if (it.size == 1) "playlist" else "playlists"}" })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val list = items
            val p = problem
            when {
                p != null && list == null -> ProblemView(p, onRetry = { account.clearFailure(); attempt++ }, onLogin = onLogin)
                list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                list.isEmpty() -> Text("No playlists", Modifier.fillMaxWidth().padding(32.dp), color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
                    items(list, key = { it.uri }) { p2 ->
                        SpotifyPlaylistRow(p2) { onOpenPlaylist(p2) }
                    }
                    if (loading) item { Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) } }
                }
            }
        }
    }
}

@Composable
private fun SpotifyPlaylistRow(p: SpotifyPlaylistInfo, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Cover(p.uri, p.coverUrl, null, 52.dp, radius = 10.dp)
        Column(Modifier.weight(1f)) {
            Text(p.name.ifBlank { if (p.isLikedSongs) LIKED_NAME else "Spotify playlist" }, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = when {
                p.isLikedSongs -> "Your liked songs"
                !p.owner.isNullOrBlank() -> p.owner
                else -> null
            }
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.Chevron, null, tint = scheme.onSurfaceVariant)
    }
}

/**
 * One Spotify playlist (or Liked Songs), read page by page from Spotify and listed at once. "Save as Utako
 * playlist" hands the songs to UtaKo's PlaylistImport, which finds each one on YouTube and saves the playlist.
 */
@Composable
fun SpotifyPlaylistScreen(
    account: SpotifyAccount,
    uri: String,
    initialName: String,
    initialOwner: String?,
    initialCover: String?,
    onBack: () -> Unit,
    bottomInset: Dp,
    onImport: (SpotifyPlaylist) -> Unit,
    onLogin: () -> Unit,
) {
    val connected by account.connected.collectAsStateWithLifecycle()
    val likes = uri == SpotifyPlaylistInfo.LIKED_SONGS_URI
    var name by remember(uri) { mutableStateOf(initialName.ifBlank { if (likes) LIKED_NAME else "Spotify playlist" }) }
    var owner by remember(uri) { mutableStateOf(initialOwner) }
    var cover by remember(uri) { mutableStateOf(initialCover) }
    var total by remember(uri) { mutableStateOf<Int?>(null) }
    var skipped by remember(uri) { mutableIntStateOf(0) }
    var tracks by remember(uri) { mutableStateOf<List<SpotifyTrack>>(emptyList()) }
    var loading by remember(uri) { mutableStateOf(true) }
    var problem by remember(uri) { mutableStateOf<SpotifyProblem?>(null) }
    var attempt by remember(uri) { mutableIntStateOf(0) }

    LaunchedEffect(uri, attempt, connected) {
        if (!connected) {
            problem = SpotifyProblem.EXPIRED
            loading = false
            return@LaunchedEffect
        }
        loading = true
        problem = null
        tracks = emptyList()
        skipped = 0
        total = null
        try {
            account.tracks(uri).collect { page ->
                val header = page.name?.takeIf { it.isNotBlank() && !likes }
                if (header != null) name = header
                page.owner?.let { owner = it }
                if (!likes || cover == null) page.coverUrl?.let { cover = it }
                page.total?.let { total = it }
                skipped += page.skipped
                if (page.tracks.isNotEmpty()) tracks = tracks + page.tracks
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = SpotifyProblem.of(e)
        } finally {
            loading = false
        }
    }

    val scheme = MaterialTheme.colorScheme
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        val p = problem
        if (p != null && tracks.isEmpty()) {
            Column(Modifier.fillMaxSize()) {
                ScreenHeader(name, onBack = onBack, subtitle = if (likes) LIKED_NAME else owner)
                Box(Modifier.weight(1f).fillMaxWidth()) { ProblemView(p, onRetry = { account.clearFailure(); attempt++ }, onLogin = onLogin) }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
                item { ScreenHeader(name, onBack = onBack, subtitle = if (likes) LIKED_NAME else owner) }
                item {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Box(Modifier.size(112.dp).clip(RoundedCornerShape(12.dp))) { Cover(uri, cover, null, 112.dp, radius = 12.dp) }
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(name, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = scheme.onSurface, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                if (!likes) owner?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                val count = total ?: tracks.size
                                Text("$count ${if (count == 1) "song" else "songs"}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                if (loading) Text("Reading songs… ${tracks.size} of ${total ?: "?"}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                            }
                        }
                        if (skipped > 0) Text("$skipped entries skipped (episodes, local files or unavailable songs).", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                        val enabled = !loading && problem == null && tracks.isNotEmpty()
                        Pill(
                            null,
                            if (loading) "Reading songs…" else "Save as Utako playlist",
                            if (enabled) scheme.primary else scheme.surfaceContainerHigh,
                            if (enabled) scheme.onPrimary else scheme.onSurfaceVariant,
                            {
                                if (enabled) {
                                    val title = if (likes) "$LIKED_NAME (Spotify)" else name
                                    onImport(SpotifyPlaylist(title, tracks.map { it.toImportTrack() }))
                                }
                            },
                            Modifier.fillMaxWidth(),
                        )
                        Text(
                            "Utako finds each song on YouTube and saves the list as a playlist. Nothing is saved until you tap the button.",
                            style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
                        )
                    }
                }
                if (!loading && tracks.isEmpty() && problem == null) {
                    item { Text("This playlist is empty", Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp), color = scheme.onSurfaceVariant, textAlign = TextAlign.Center) }
                }
                if (loading && tracks.isEmpty()) {
                    item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                }
                itemsIndexed(tracks) { i, t ->
                    SpotifyTrackRow(i + 1, t)
                }
                val tailProblem = problem
                if (tailProblem != null && tracks.isNotEmpty()) {
                    item { ProblemView(tailProblem, onRetry = { account.clearFailure(); attempt++ }, onLogin = onLogin, compact = true) }
                }
            }
        }
    }
}

@Composable
private fun SpotifyTrackRow(number: Int, t: SpotifyTrack) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("$number", Modifier.width(24.dp), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.End)
        Cover(t.uri ?: t.title, t.coverUrl, null, 44.dp, radius = 8.dp)
        Column(Modifier.weight(1f)) {
            Text(t.title, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t.artistLine.ifBlank { t.album.orEmpty() }, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        t.durationMs?.takeIf { it > 0 }?.let {
            val sec = it / 1000
            Text("${sec / 60}:${(sec % 60).toString().padStart(2, '0')}", style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp), color = scheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ProblemView(problem: SpotifyProblem, onRetry: () -> Unit, onLogin: () -> Unit, compact: Boolean = false) {
    val scheme = MaterialTheme.colorScheme
    Column(
        if (compact) Modifier.fillMaxWidth().padding(24.dp) else Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(problem.title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface, textAlign = TextAlign.Center)
        problem.message?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(16.dp))
        if (problem.expired) Button(onClick = onLogin) { Text("Connect again") }
        else Button(onClick = onRetry) { Text("Try again") }
    }
}

private fun SpotifyTrack.toImportTrack() =
    com.utako.app.data.SpotifyTrack(title, artists.joinToString(", ").ifBlank { album.orEmpty() }, (durationMs ?: 0L) / 1000)
