package com.utako.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import com.utako.app.ui.theme.Button
import com.utako.app.ui.theme.neoPanel
import kotlinx.coroutines.CancellationException

@Composable
internal fun ProfileCard(onOpen: (String) -> Unit) {
    val c = (LocalContext.current.applicationContext as MusicApp).container
    val email by c.account.email.collectAsStateWithLifecycle()
    val profile by c.account.profile.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val banner = profile?.bannerUrl
    val frame = if (com.utako.app.ui.theme.LocalNeoStyle.current) com.utako.app.ui.theme.uiShape(24.dp) else if (com.utako.app.ui.theme.LocalPaperStyle.current) RoundedCornerShape(0.dp) else RoundedCornerShape(24.dp)
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().then(
            if (com.utako.app.ui.theme.LocalNeoStyle.current) Modifier.neoPanel(scheme.surface, frame)
            else Modifier.clip(frame).background(scheme.surfaceContainer).border(1.dp, scheme.outlineVariant, frame),
        ).padding(16.dp),
    ) {
        val signedInEmail = email
        if (banner != null) {
            Box(Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(16.dp)).background(scheme.surfaceContainerHigh)) {
                Cover("banner", banner, null, 76.dp, shape = RoundedCornerShape(16.dp))
            }
            Spacer(Modifier.height(10.dp))
        }
        if (signedInEmail == null) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Utako account", style = MaterialTheme.typography.titleLarge)
                Text("Sign in with Google to sync playlists, listening history and last position across devices.",
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                if (c.supabase.configured) GoogleEmailSignIn(c.supabase)
            }
        } else {
            // avatar left, name and @username right, tap for the full profile
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onOpen(Routes.PROFILE) }, horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(scheme.surfaceContainerHigh), Alignment.Center) {
                    val avatar = profile?.avatarUrl
                    if (avatar != null) Cover("avatar", avatar, null, 52.dp, shape = CircleShape)
                    else Icon(Icons.Profile, null, Modifier.size(26.dp), tint = scheme.onSurfaceVariant)
                }
                Column(Modifier.weight(1f)) {
                    Text(profile?.name?.takeIf { it.isNotBlank() } ?: signedInEmail, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    profile?.username?.takeIf { it.isNotBlank() }?.let {
                        Text("@$it", style = MaterialTheme.typography.bodyMedium, color = scheme.primary, maxLines = 1)
                    } ?: Text(signedInEmail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1)
                }
                Icon(Icons.Chevron, null, tint = scheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CardChip("Titik Temu", Modifier.weight(1f)) { onOpen(Routes.TITIK_TEMU) }
                CardChip("Dengar Bersama", Modifier.weight(1f)) { onOpen(Routes.LISTEN_TOGETHER) }
            }
        }
    }
}

@Composable
private fun CardChip(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier.height(36.dp).clip(CircleShape).background(scheme.surfaceContainerHigh).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick),
        Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface, maxLines = 1) }
}

@Composable
internal fun YouTubeBrowser() {
    val context = LocalContext.current
    var error by remember { mutableStateOf<String?>(null) }
    Text("YouTube", style = MaterialTheme.typography.titleLarge)
    Text("Enter your Google email and password on Google's page in a separate browser tab. It does not use accounts already signed in on this phone, and does not sign in to Utako.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Button(onClick = { error = AccountBrowser.openYouTube(context) }, modifier = Modifier.fillMaxWidth()) { Text("Sign in to YouTube") }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}

@Composable
internal fun GoogleEmailSignIn(supabase: Supabase, currentEmail: String? = null) {
    val context = LocalContext.current
    val authMessage by supabase.authMessage.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    val scheme = MaterialTheme.colorScheme
    if (currentEmail == null) {
        Button(onClick = { error = AccountBrowser.open(context, supabase) }, modifier = Modifier.fillMaxWidth()) {
            Text("Sign in with Google")
        }
    } else TextButton({ error = AccountBrowser.open(context, supabase, currentEmail) }) { Text("Reconnect Utako sync") }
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
