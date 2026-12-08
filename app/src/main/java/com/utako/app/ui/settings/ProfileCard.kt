package com.utako.app.ui.settings

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.MusicApp
import com.utako.app.Routes
import com.utako.app.data.streakMilestoneIndex
import com.utako.app.data.supabase.AccountRedirectActivity
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import com.utako.app.ui.components.Pill
import com.utako.app.ui.theme.isDark
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val streakLight = listOf(0xFF257DE0, 0xFFF47230, 0xFF00B894, 0xFFF2A600, 0xFFEE7FAC, 0xFF008A17, 0xFF6A4CE2, 0xFFEC4647)
private val streakDark = listOf(0xFF338CED, 0xFFE76624, 0xFF00A888, 0xFFD28E05, 0xFFE24D8B, 0xFF0AAC23, 0xFF9887EF, 0xFFEB6263)

@Composable
internal fun ProfileCard(vm: SettingsViewModel, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val c = (context.applicationContext as MusicApp).container
    val profile by c.account.profile.collectAsStateWithLifecycle()
    val authMessage by c.supabase.authMessage.collectAsStateWithLifecycle()
    val streak by vm.streak.collectAsStateWithLifecycle()
    var message by remember { mutableStateOf<String?>(null) }
    var channel by remember(profile) { mutableStateOf<com.utako.app.data.youtube.YouTubeAccount.Profile?>(null) }
    var channelError by remember(profile) { mutableStateOf<String?>(null) }
    LaunchedEffect(profile, c.supabase.providerToken) {
        channel = null
        channelError = null
        if (profile != null) {
            try { channel = c.youtube.profile() }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { channelError = "Couldn't load your YouTube profile. Check YouTube access in Manage account." }
        }
    }
    val scheme = MaterialTheme.colorScheme
    val tier = streakMilestoneIndex(streak.count)
    val dark = isDark()
    val palette = if (dark) streakDark else streakLight
    // Milestone badge, not a chart series: later tiers keep changing hue; the numeric label carries meaning.
    val color = when {
        tier == 0 -> scheme.onSurfaceVariant
        tier <= streakLight.size -> Color(palette[tier - 1])
        else -> Color.hsv(((tier - 1) * 137.508f) % 360f, .72f, if (dark) .9f else .78f)
    }
    val milestone = if (tier == 0) 0 else if (tier == 1) 10 else (tier - 1) * 50
    LaunchedEffect(vm) {
        // Refresh on opening and across midnight even when listening history hasn't emitted.
        while (isActive) { vm.refreshStreak(); delay(30_000) }
    }
    val frame = if (com.utako.app.ui.theme.LocalPaperStyle.current) RoundedCornerShape(0.dp) else RoundedCornerShape(24.dp)
    Column(
        Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().clip(frame)
            .background(scheme.surfaceContainer).border(1.dp, scheme.outlineVariant, frame).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            val p = profile
            Box(Modifier.size(72.dp).clip(CircleShape).background(scheme.surfaceContainerHigh)
                .semantics { contentDescription = if (channel?.avatarUrl == null) "Empty profile" else "YouTube channel profile photo" }, Alignment.Center) {
                val youtubeProfile = channel
                if (youtubeProfile?.avatarUrl != null) Cover(youtubeProfile.id, youtubeProfile.avatarUrl, null, 72.dp, shape = CircleShape)
                else Icon(Icons.Profile, null, Modifier.size(36.dp), tint = scheme.onSurfaceVariant)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(channel?.name?.takeIf { it.isNotBlank() } ?: if (p != null) "YouTube account" else "Your profile", style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)
                Text(p?.email ?: "Not signed in", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
        if (profile == null) {
            Pill(Icons.YouTube, "Login with Youtube", Color(0xFFB91C1C), Color.White, {
                message = null
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.supabase.oauthUrl("google", AccountRedirectActivity.REDIRECT))))
                }.onFailure { message = "Couldn't start sign-in. Check account configuration and your browser." }
            }, Modifier.fillMaxWidth())
            Text("Sign in with Google to sync playlists and allow read-only access to your YouTube playlists.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton({ onOpen(Routes.ACCOUNT) }) { Text("Manage account") }
                TextButton({
                    runCatching { c.supabase.signOut(); c.account.refreshAccount(); message = null }
                        .onFailure { message = "Couldn't save sign-out. Please try again." }
                }) { Text("Sign out") }
            }
        }
        (message ?: authMessage ?: channelError)?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodySmall) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(color.copy(alpha = .15f)), Alignment.Center) {
                Icon(Icons.Flame, null, Modifier.size(32.dp), tint = color)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("${streak.count} day streak", style = MaterialTheme.typography.titleLarge, color = scheme.onSurface)
                Text(if (milestone == 0) "Next milestone: 10 days" else "Milestone: $milestone days",
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                Text("Recoveries: ${5 - streak.recoveriesUsed}/5 remaining", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            }
        }
        Text("Listen for at least 30 seconds each day. Streak stays on this device.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        if (streak.canRecover) {
            Text("${streak.recoverableDates.size} missed day(s). Each recovery restores one day.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            TextButton({ vm.refreshStreak(recover = true) }) { Text("Recover ${streak.recoverableDates.first()}") }
        }
    }
}
