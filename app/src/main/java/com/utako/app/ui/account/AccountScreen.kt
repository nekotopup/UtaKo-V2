package com.utako.app.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.youtube.YouTubeAccount
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Pill
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.data.supabase.SyncState
import kotlinx.coroutines.launch

/**
 * Settings → Account: sign in, see what the sync is doing, connect YouTube. Kept apart from the Discord row because
 * the account is Utako's own: playlists, the listening log and the last position, not a status card.
 */
@Composable
fun AccountScreen(
    supabase: com.utako.app.data.supabase.Supabase,
    account: com.utako.app.data.supabase.AccountSync,
    youtube: YouTubeAccount,
    deviceId: String,
    onBack: () -> Unit,
    bottomInset: Dp,
    onImport: (String, List<com.utako.app.data.source.Song>) -> Unit,
) {
    val signedIn by account.signedIn.collectAsStateWithLifecycle()
    val email by account.email.collectAsStateWithLifecycle()
    val state by account.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var emailIn by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var registering by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var youtubeConnected by remember { mutableStateOf(youtube.connected) }
    var playlists by remember { mutableStateOf<List<YouTubeAccount.Playlist>?>(null) }

    fun say(what: String?) { message = what }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Account", onBack = onBack) }
        if (!signedIn) item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Sign in to keep your playlists, what you listen to and where you stopped on every device, and on the web.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                OutlinedTextField(emailIn, { emailIn = it }, Modifier.fillMaxWidth(), label = { Text("Email") }, singleLine = true, shape = RoundedCornerShape(14.dp))
                OutlinedTextField(
                    password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true,
                    shape = RoundedCornerShape(14.dp), visualTransformation = if (registering) VisualTransformation.None else PasswordVisualTransformation(),
                )
                if (registering) Text("At least 6 characters. Your account has no name or photo.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                Pill(Icons.Check, if (registering) "Create account" else "Sign in", scheme.primary, scheme.onPrimary, {
                    if (!busy) {
                        busy = true; say(null)
                        scope.launch {
                            try {
                                if (registering) {
                                    val s = supabase.signUp(emailIn.trim(), password)
                                    if (s == null) say("Check your email for a link, then sign in.")
                                } else supabase.signIn(emailIn.trim(), password)
                                if (supabase.signedIn) { account.refreshAccount(); account.syncNow() }
                            } catch (e: Exception) { say(e.message) } finally { busy = false }
                        }
                    }
                }, Modifier.fillMaxWidth())
                TextButton({ registering = !registering; say(null) }) { Text(if (registering) "I already have an account" else "Create an account") }
                message?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        } else item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(email.orEmpty(), style = MaterialTheme.typography.titleMedium)
                Text(
                    when (val s = state) {
                        is SyncState.Busy -> "Syncing…"
                        is SyncState.Done -> "Synced: playlists, what you listened to, where you stopped."
                        is SyncState.Failed -> "Couldn't sync: ${s.message}"
                        SyncState.SignedOut -> ""
                    },
                    style = MaterialTheme.typography.bodySmall, color = if (state is SyncState.Failed) scheme.error else scheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill(null, "Sync now", scheme.surfaceContainerHigh, scheme.onSurface, { account.syncNow() }, Modifier.weight(1f))
                    Pill(null, "Sign out", scheme.surfaceContainerHigh, scheme.onSurface, {
                        supabase.signOut(); account.refreshAccount(); say(null)
                    }, Modifier.weight(1f))
                }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This phone", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                Text("Its own name in the listening log: ${deviceId.take(8)}. Two phones never both claim the same listen.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        item {
            Column(Modifier.padding(horizontal = 20.dp).padding(top = 22.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("YouTube", style = MaterialTheme.typography.labelLarge, color = scheme.onSurfaceVariant)
                if (!youtube.configured) {
                    Text("Off: no YouTube client id is set for this build. The public playlist import in Playlists still works.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                } else if (!signedIn) {
                    Text("Sign in to Utako first; then your own YouTube playlists can be brought in.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                } else if (!youtubeConnected) {
                    Text("Read-only: Utako sees the playlists you made and their songs. It never sees your watch history and never changes anything.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    Pill(Icons.Link, "Connect YouTube", scheme.primary, scheme.onPrimary, {
                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(youtube.signInUrl()))) }
                    }, Modifier.fillMaxWidth())
                } else {
                    if (playlists == null) Pill(null, "Load my YouTube playlists", scheme.primary, scheme.onPrimary, {
                        message = null
                        scope.launch { playlists = youtube.playlists(); if (playlists.isNullOrEmpty()) message = "No playlists in this account." }
                    }, Modifier.fillMaxWidth())
                    playlists?.forEach { p -> YouTubeRow(p, youtube) { name, songs -> message = null; onImport(name, songs) } }
                    TextButton({ youtube.disconnect(); youtubeConnected = false; playlists = null }) { Text("Disconnect YouTube") }
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.primary) }
            }
        }
    }
}

@Composable
private fun YouTubeRow(p: YouTubeAccount.Playlist, youtube: YouTubeAccount, onImport: (String, List<com.utako.app.data.source.Song>) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${p.songs} ${if (p.songs == 1) "song" else "songs"}" + (message?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else TextButton({
            busy = true; message = null
            scope.launch {
                val songs = youtube.songs(p.id)
                busy = false
                if (songs.isEmpty()) message = "nothing to import" else onImport(p.name, songs)
            }
        }) { Text("Bring in") }
    }
}
