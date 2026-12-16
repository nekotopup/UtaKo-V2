package com.utako.app.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.source.Song
import com.utako.app.data.youtube.YouTubeAccount
import com.utako.app.data.youtube.YouTubeLoginActivity
import com.utako.app.data.youtube.YouTubeWebAccount
import kotlinx.coroutines.launch

@Composable
internal fun YouTubeWebSettings(account: YouTubeWebAccount, onImport: (String, List<Song>) -> Unit) {
    val context = LocalContext.current
    val profile by account.profile.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var playlists by remember(profile) { mutableStateOf<List<YouTubeAccount.Playlist>>(emptyList()) }
    var message by remember(profile) { mutableStateOf<String?>(null) }
    fun work(action: suspend () -> Unit) {
        busy = true; message = null
        scope.launch {
            try { action() }
            catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (error: com.utako.app.data.supabase.AuthError) { message = error.message }
            catch (_: Exception) { message = "Couldn't read or save your YouTube library. Existing playlists are unchanged." }
            finally { busy = false }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("YouTube Music account", style = MaterialTheme.typography.titleLarge)
        profile?.let { Text(it.name); it.email?.let { email -> Text(email, style = MaterialTheme.typography.bodySmall) } }
        Text("Local web login, no YouTube Data API v3. Import liked songs and private playlists read-only. This does not sign in to Supabase or upload changes to YouTube.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button({ confirm = true }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text(if (profile == null) "Sign in to YouTube Music" else "Update YouTube login") }
        if (profile != null) {
            Button({ work { playlists = account.playlists() } }, enabled = !busy) { Text(if (busy) "Working…" else "Load my YouTube library") }
            playlists.forEach { playlist ->
                TextButton({ work {
                    val owner = profile
                    val songs = account.songs(playlist.id)
                    check(account.profile.value == owner) { "YouTube account changed" }
                    if (songs.isEmpty()) message = "No available songs in ${playlist.name}." else onImport(playlist.name, songs)
                } }, enabled = !busy) { Text("Import ${playlist.name}") }
            }
            TextButton({ work { account.disconnect() } }, enabled = !busy) { Text("Disconnect YouTube account") }
        }
        message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Connect your YouTube web session?") },
        text = { Text("Utako will use this device's YouTube session to read your profile, liked songs and private playlists. Session cookies grant access to your account: they stay encrypted on this phone, outside backups, and are never sent to Supabase. Enter your password only on Google's page. This is unofficial and Google may block embedded login. Disconnect removes Utako's saved session, not the Google account itself.") },
        confirmButton = { TextButton({ confirm = false; context.startActivity(Intent(context, YouTubeLoginActivity::class.java)) }) { Text("Open Google sign-in") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
    )
}
