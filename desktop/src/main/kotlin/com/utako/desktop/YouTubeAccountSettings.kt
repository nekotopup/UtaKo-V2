package com.utako.desktop

import androidx.compose.material3.Text
import androidx.compose.runtime.*
import com.utako.app.data.youtube.YouTubeAccount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun YouTubeAccountSettings(services: Services) {
    if (!Platform.isWindows) { Item("YouTube account", "Web account login is currently available on Android and Windows."); return }
    val account = services.youtubeWeb
    val profile by account.profile.collectAsState()
    val scope = rememberCoroutineScope()
    var login by remember { mutableStateOf<YouTubeLogin?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var playlists by remember(profile) { mutableStateOf<List<YouTubeAccount.Playlist>>(emptyList()) }
    DisposableEffect(login) {
        val opened = login
        onDispose { if (opened != null) Thread({ opened.close() }, "youtube-login-cleanup").apply { isDaemon = true }.start() }
    }
    fun work(action: suspend () -> Unit) {
        busy = true; message = null
        scope.launch {
            try { action() }
            catch (error: kotlinx.coroutines.CancellationException) { throw error }
            catch (error: com.utako.app.data.supabase.AuthError) { message = error.message }
            catch (error: IllegalStateException) { message = error.message }
            catch (_: Exception) { message = "Couldn't connect, read or save your YouTube account. Existing library is unchanged." }
            finally { busy = false }
        }
    }
    Section("YouTube Music · local web account") {
        Item(profile?.name ?: "Not connected", profile?.email ?: "No YouTube Data API v3, OAuth client or verification setup. Read-only imports; no changes are sent to YouTube.")
        if (login == null) Item(if (profile == null) "Sign in to YouTube" else "Update YouTube login", "Opens a fresh, separate Chrome or Edge window.", onClick = if (busy) null else { { confirm = true } }) { Action("Sign in") }
        else {
            Item("Finish Google sign-in in the login window", "After YouTube Music opens, close the separate browser window, then connect this account. Passwords stay on Google's page.",
                onClick = if (busy) null else { { work {
                    val opened = checkNotNull(login)
                    val cookies = withContext(Dispatchers.IO) { opened.cookies() }
                    account.connect(cookies)
                    login = null
                } } }) { Action(if (busy) "Connecting…" else "Connect") }
            Item("Cancel login", onClick = if (busy) null else { { login = null } }) { Action("Cancel") }
        }
        if (profile != null) {
            Item("My YouTube library", "Liked songs and private playlists. Import creates a new local playlist.", onClick = if (busy) null else { { work { playlists = account.playlists() } } }) { Action(if (busy) "Working…" else "Load") }
            playlists.forEach { playlist ->
                Item(playlist.name, "Import available songs into Utako.", onClick = if (busy) null else { { work {
                    val owner = profile
                    val songs = account.songs(playlist.id)
                    check(owner == account.profile.value) { "YouTube account changed" }
                    if (songs.isEmpty()) message = "No available songs in ${playlist.name}."
                    else {
                        services.library.db.playlists().importPlaylist(playlist.name, songs)
                        message = "Imported ${songs.size} songs from ${playlist.name}."
                    }
                } } }) { Action("Import") }
            }
            Item("Disconnect YouTube", "Removes Utako's saved session, not your Google account.", onClick = if (busy) null else { { work { account.disconnect() } } }) { Action("Disconnect") }
        }
        message?.let { Text(it, color = Palette.accent) }
    }
    if (confirm) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirm = false }, title = { Text("Connect a YouTube web session?") },
        text = { Text("Utako will read your YouTube profile, liked songs and private playlists using session cookies. Cookies grant account access: they stay encrypted with Windows DPAPI, outside Utako backups, and are never sent to Supabase. Only a fresh browser profile created for this login is read; existing Chrome and Edge accounts are untouched. Finish Google sign-in and close the separate browser window before connecting. Utako then opens a temporary local debugging connection to read that session; other local programs may be able to access it. Use a trusted computer. This unofficial integration can stop working when YouTube changes. Enter passwords only on Google's page.") },
        confirmButton = { androidx.compose.material3.TextButton({ confirm = false; work { login = withContext(Dispatchers.IO) { YouTubeLogin() } } }) { Text("Open Google sign-in") } },
        dismissButton = { androidx.compose.material3.TextButton({ confirm = false }) { Text("Cancel") } },
    )
}
