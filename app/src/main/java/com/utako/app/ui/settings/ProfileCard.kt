package com.utako.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.utako.app.MusicApp
import com.utako.app.Routes
import com.utako.app.data.supabase.AccountBrowser
import com.utako.app.data.supabase.AuthError
import com.utako.app.data.supabase.Supabase
import com.utako.app.data.youtube.YouTubeAccount
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import kotlinx.coroutines.CancellationException

@Composable
internal fun ProfileCard(onOpen: (String) -> Unit) {
    val c = (LocalContext.current.applicationContext as MusicApp).container
    val email by c.account.email.collectAsStateWithLifecycle()
    val youtubeProfile by c.youtubeWeb.profile.collectAsStateWithLifecycle()
    var message by remember(email) { mutableStateOf<String?>(null) }
    val scheme = MaterialTheme.colorScheme
    val frame = if (com.utako.app.ui.theme.LocalPaperStyle.current) RoundedCornerShape(0.dp) else RoundedCornerShape(24.dp)
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().clip(frame)
            .background(scheme.surfaceContainer).border(1.dp, scheme.outlineVariant, frame).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        YouTubeBrowser()
        youtubeProfile?.let { Text(it.name, style = MaterialTheme.typography.titleMedium) }
        TextButton({ onOpen(Routes.ACCOUNT) }) { Text("YouTube account and private playlists") }
        if (email == null) {
            if (c.supabase.configured) TextButton({ onOpen(Routes.ACCOUNT) }) { Text("Sync Utako account") }
        } else {
            Text(email.orEmpty(), style = MaterialTheme.typography.titleLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton({ onOpen(Routes.ACCOUNT) }) { Text("Manage account") }
                TextButton({
                    runCatching { c.supabase.signOut(); c.account.refreshAccount(); message = null }
                        .onFailure { message = "Couldn't save sign-out. Please try again." }
                }) { Text("Sign out") }
            }
        }
        message?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
internal fun YouTubeBrowser() {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    Text("YouTube", style = MaterialTheme.typography.titleLarge)
    Text("Sign in directly on YouTube. No Google Cloud configuration is needed. Your browser may keep you signed in; choose another account on YouTube to enter a different email. Import public or unlisted playlists by pasting their links under “Import a playlist”. Private playlists and Utako account sync are not connected by this login.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick = { error = AccountBrowser.openYouTube(context) }, modifier = Modifier.fillMaxWidth()) { Text("Sign in to YouTube") }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

@Composable
internal fun GoogleEmailSignIn(supabase: Supabase, currentEmail: String? = null) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val authMessage by supabase.authMessage.collectAsStateWithLifecycle()
    var expanded by rememberSaveable(currentEmail) { mutableStateOf(currentEmail == null) }
    var email by rememberSaveable(currentEmail) { mutableStateOf(currentEmail.orEmpty()) }
    var invalid by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun submit() {
        invalid = !AccountBrowser.validEmail(email.trim())
        if (invalid) return
        focus.clearFocus()
        error = AccountBrowser.open(context, supabase, email)
        if (error == null && currentEmail != null) expanded = false
    }
    val scheme = MaterialTheme.colorScheme
    if (expanded) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (currentEmail == null) Text("Sync Utako account", style = MaterialTheme.typography.titleLarge)
            Text("Verify your email with Google to sync your Utako library. Your YouTube web account is connected separately.",
                style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            OutlinedTextField(
                value = email, onValueChange = { email = it; invalid = false; error = null },
                modifier = Modifier.fillMaxWidth().semantics { contentType = ContentType.EmailAddress },
                label = { Text("Google Account email") }, singleLine = true, isError = invalid,
                supportingText = if (invalid) {{ Text("Enter a valid email address.") }} else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { submit() }),
            )
            Button(onClick = ::submit, enabled = email.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                Text("Authorize sync")
            }
        }
    } else TextButton({ expanded = true }) { Text("Reconnect Utako sync") }
    (error ?: authMessage)?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodySmall) }
}

@Composable
internal fun YouTubeProfile(youtube: YouTubeAccount, email: String) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scheme = MaterialTheme.colorScheme
    var result by remember(youtube, email) { mutableStateOf<Result<YouTubeAccount.Profile?>?>(null) }
    var retry by remember { mutableStateOf(0) }
    // Returning from Chromium can renew YouTube access without changing the Google email.
    LaunchedEffect(lifecycle, youtube, email, retry) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            result = try { Result.success(youtube.profile()) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Result.failure(e) }
        }
    }
    val channel = result?.getOrNull()
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(72.dp).clip(CircleShape).background(scheme.surfaceContainerHigh), Alignment.Center) {
            if (channel?.avatarUrl != null) Cover(channel.id, channel.avatarUrl, null, 72.dp,
                modifier = Modifier.semantics { contentDescription = "YouTube channel profile photo" }, shape = CircleShape)
            else Icon(Icons.Profile, null, Modifier.size(36.dp), tint = scheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val title = when {
                result == null -> "Loading YouTube profile…"
                result?.isFailure == true -> "YouTube profile unavailable"
                channel == null -> "No YouTube channel"
                else -> channel.name.ifBlank { "YouTube channel" }
            }
            Text(title, style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)
            channel?.handle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = scheme.primary) }
            Text(email, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
        }
    }
    result?.exceptionOrNull()?.let { cause ->
        Text((cause as? AuthError)?.message ?: "Couldn't load your YouTube profile. Check your connection and try again.",
            color = scheme.error, style = MaterialTheme.typography.bodySmall)
        TextButton({ result = null; retry++ }) { Text("Retry") }
    }
}
