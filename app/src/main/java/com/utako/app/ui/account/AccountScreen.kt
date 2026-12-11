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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.youtube.YouTubeAccount
import com.utako.app.ui.components.Pill
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.data.supabase.SyncState
import kotlinx.coroutines.launch

/**
 * Settings → Account: sync and read YouTube playlists using the shared Google sign-in.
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
    accountListening: com.utako.app.data.AccountListening? = null,
    guestRecoveryDates: Set<java.time.LocalDate> = emptySet(),
) {
    val signedIn by account.signedIn.collectAsStateWithLifecycle()
    val email by account.email.collectAsStateWithLifecycle()
    val state by account.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val owner by supabase.userIdFlow.collectAsStateWithLifecycle()
    var message by remember(owner) { mutableStateOf<String?>(null) }
    var playlists by remember(signedIn, email) { mutableStateOf<List<YouTubeAccount.Playlist>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var importOwner by remember(owner) { mutableStateOf<String?>(null) }
    var importing by remember(owner) { mutableStateOf(false) }

    importOwner?.let { owner ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { importOwner = null },
            title = { Text("Link this device's listening history?") },
            text = { Text("Copy this device's old listening history and streak recoveries to the currently signed-in account. This uploads them for sync across your devices. Only continue if this history belongs to you. The local copy is kept.") },
            confirmButton = {
                TextButton({
                    importOwner = null
                    importing = true
                    scope.launch {
                        try {
                            val imported = accountListening?.importGuest(expectedUserId = owner, recoveredDates = guestRecoveryDates) == true
                            if (supabase.userId == owner) {
                                message = if (imported) "History linked. Syncing your account…" else "Couldn't link history. Check the signed-in account and try again."
                                if (imported) account.syncNow()
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                        catch (e: Exception) { if (supabase.userId == owner) message = "Couldn't link history. The local copy is unchanged." }
                        finally { if (supabase.userId == owner) importing = false }
                    }
                }) { Text("Link history") }
            },
            dismissButton = { TextButton({ importOwner = null }) { Text("Cancel") } },
        )
    }

    fun say(what: String?) { message = what }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Account", onBack = onBack) }
        if (!signedIn) item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Sign in from the profile card in Settings.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                TextButton(onBack) { Text("Back to Settings") }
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
                Text("Streak, milestones, recovery dates and recap follow this Google account. Old device-only history stays separate until you link it.",
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                if (accountListening != null) TextButton(
                    { importOwner = supabase.userId }, enabled = !importing,
                ) { Text(if (importing) "Linking history…" else "Link this device's old listening history") }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill(null, "Sync now", scheme.surfaceContainerHigh, scheme.onSurface, { account.syncNow() }, Modifier.weight(1f))
                    Pill(null, "Sign out", scheme.surfaceContainerHigh, scheme.onSurface, {
                        runCatching { supabase.signOut(); account.refreshAccount(); say(null) }
                            .onFailure { say("Couldn't save sign-out on this device. Please try again.") }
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
                if (!signedIn) {
                    Text("Sign in with Google from Settings to sync and read your YouTube playlists.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                } else {
                    Text("Uses your Google sign-in. Read-only: your playlists and songs; nothing is changed.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    if (loading) CircularProgressIndicator(Modifier.size(24.dp))
                    else Pill(null, "Load my YouTube playlists", scheme.primary, scheme.onPrimary, {
                        message = null
                        loading = true
                        scope.launch {
                            try {
                                playlists = youtube.playlists()
                                if (playlists.isNullOrEmpty()) message = "No playlists in this account."
                            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (e: Exception) { message = e.message ?: "Couldn't load YouTube playlists. Try again." }
                            finally { loading = false }
                        }
                    }, Modifier.fillMaxWidth())
                    playlists?.forEach { p -> YouTubeRow(p, youtube) { name, songs -> message = null; onImport(name, songs) } }
                    TextButton({
                        runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                            android.net.Uri.parse(supabase.oauthUrl("google", com.utako.app.data.supabase.AccountRedirectActivity.REDIRECT)))) }
                            .onFailure { say("Couldn't open Google sign-in. Check your browser and try again.") }
                    }) { Text("Sign in with Google again") }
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
                try {
                    val songs = youtube.songs(p.id)
                    if (songs.isEmpty()) message = "nothing to import" else onImport(p.name, songs)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (e: Exception) { message = e.message ?: "Couldn't import this playlist. Try again." }
                finally { busy = false }
            }
        }) { Text("Bring in") }
    }
}
