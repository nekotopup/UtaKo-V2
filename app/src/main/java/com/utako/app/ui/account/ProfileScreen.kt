package com.utako.app.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.supabase.GoogleProfile
import com.utako.app.data.supabase.Supabase
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.theme.Button
import com.utako.app.ui.theme.OutlinedButton
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Profile page: avatar, name, username, stats, public profile link, log out, delete account.
 */
@Composable
fun ProfileScreen(
    supabase: Supabase,
    account: com.utako.app.data.supabase.AccountSync,
    stats: com.utako.app.data.ListeningStats?,
    streak: com.utako.app.data.ListeningStreak?,
    onBack: () -> Unit,
    bottomInset: androidx.compose.ui.unit.Dp,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit,
    onTitikTemu: () -> Unit = {},
) {
    val profile by account.profile.collectAsStateWithLifecycle()
    val signedIn by account.signedIn.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    var editing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var bannerBusy by remember { mutableStateOf(false) }
    var bannerError by remember { mutableStateOf<String?>(null) }
    val bannerPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            bannerBusy = true
            bannerError = null
            scope.launch {
                try {
                    val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }
                    if (bytes == null || bytes.isEmpty()) { bannerError = "Gambar tidak bisa dibaca"; return@launch }
                    val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
                    supabase.uploadImage("banners", bytes, mime)
                    account.refreshAccount()
                } catch (e: Exception) {
                    bannerError = e.message ?: "Gagal mengunggah banner"
                } finally {
                    bannerBusy = false
                }
            }
        }
    }

    LaunchedEffect(profile) {
        name = profile?.name.orEmpty()
        username = profile?.name?.lowercase(Locale.ROOT)?.replace(Regex("[^a-z0-9]"), "")?.take(20).orEmpty()
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Profile", onBack = onBack) }

        if (!signedIn) {
            item {
                Column(Modifier.padding(horizontal = 20.dp, vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Not signed in", style = MaterialTheme.typography.titleLarge)
                    Text("Sign in to see your profile, stats and sync.", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                }
            }
            return@LazyColumn
        }

        // banner above the avatar, like Auvalys' profile header
        val banner = profile?.bannerUrl
        if (banner != null) item {
            Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(16.dp)).background(scheme.surfaceContainerHigh), Alignment.Center) {
                Cover("banner", banner, null, 120.dp, shape = RoundedCornerShape(16.dp))
            }
        }
        item {
            OutlinedButton(
                onClick = {
                    runCatching {
                        bannerPicker.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                            )
                        )
                    }
                },
                enabled = !bannerBusy,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            ) { Text(if (bannerBusy) "Mengunggah banner…" else if (banner != null) "Ganti banner" else "Tambah banner") }
            bannerError?.let { msg -> Text(msg, Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = scheme.error) }
        }

        // avatar + name + username
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(88.dp).clip(CircleShape).background(scheme.surfaceContainerHigh), Alignment.Center) {
                    val avatar = profile?.avatarUrl
                    if (avatar != null) Cover("avatar", avatar, null, 88.dp, shape = CircleShape)
                    else Icon(Icons.Profile, null, Modifier.size(44.dp), tint = scheme.onSurfaceVariant)
                }
                if (editing) {
                    OutlinedTextField(name, { name = it }, label = { Text("Display name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    OutlinedTextField(username, { username = it.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "").take(20) }, label = { Text("Username") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton({ editing = false; saveError = null }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                        Button({
                            saving = true; saveError = null
                            scope.launch {
                                try { supabase.updateProfile(name.trim().ifBlank { null }, username.trim().ifBlank { null }); account.refreshAccount(); editing = false }
                                catch (e: Exception) { saveError = e.message ?: "Couldn't save." }
                                finally { saving = false }
                            }
                        }, enabled = !saving, modifier = Modifier.weight(1f)) { Text(if (saving) "Saving…" else "Save") }
                    }
                    saveError?.let { Text(it, color = scheme.error, style = MaterialTheme.typography.bodySmall) }
                } else {
                    Text(profile?.name ?: profile?.email ?: "Listener", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                    profile?.username?.takeIf { it.isNotBlank() }?.let { Text("@$it", style = MaterialTheme.typography.bodyMedium, color = scheme.primary) }
                    Text(profile?.email.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    OutlinedButton({ editing = true }) { Icon(Icons.Edit, null, Modifier.size(16.dp)); Text(" Edit profile", Modifier.padding(start = 4.dp)) }
                }
            }
        }

        // stats
        if (stats != null) {
            item { StatsGrid(stats, streak) }
        }

        // Titik Temu: invite a friend, see the songs you both like
        item {
            ProfileRow(Icons.Sparkle, "Titik Temu", "Invite a friend to see the songs you both like.", null, onClick = onTitikTemu)
        }

        // public profile
        item {
            ProfileRow(Icons.Share, "Public profile", "Anyone with the link can see your listening stats.", null) {
                // open the web profile in the browser
                val url = "https://utako.app/u/${username.ifBlank { profile?.email?.substringBefore('@') ?: "me" }}"
                runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
            }
        }

        // log out
        item {
            ProfileRow(Icons.Profile, "Log out", "Sign out of this device. Your data stays in the account.", null) {
                scope.launch { runCatching { supabase.signOut(); onSignOut() } }
            }
        }

        // delete account
        item {
            ProfileRow(Icons.Trash, "Delete account", "Permanently remove your account and all synced data.", null, danger = true) {
                confirmDelete = true
            }
        }
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete account?") },
        text = { Text("This removes your playlists, listening history and streak from the account. It cannot be undone. Saved songs on this phone stay.") },
        confirmButton = {
            TextButton({
                confirmDelete = false; deleting = true
                scope.launch {
                    try { supabase.deleteAccount(); onDeleteAccount() }
                    catch (e: Exception) { /* ignore */ }
                    finally { deleting = false }
                }
            }) { Text("Delete", color = scheme.error) }
        },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
    )
}

@Composable
private fun StatsGrid(stats: com.utako.app.data.ListeningStats, streak: com.utako.app.data.ListeningStreak?) {
    val scheme = MaterialTheme.colorScheme
    val all = stats.periods.firstOrNull { it.id == com.utako.app.data.PeriodId.ALL }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Your stats", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Minutes", all?.let { com.utako.app.data.minutesOf(it.seconds).toString() } ?: "—", Modifier.weight(1f))
            StatCard("Songs", all?.songs?.toString() ?: "—", Modifier.weight(1f))
            StatCard("Artists", all?.artistCount?.toString() ?: "—", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard("Days", stats.daysPlayed.toString(), Modifier.weight(1f))
            StatCard("Longest run", "${stats.longestRun}d", Modifier.weight(1f))
            StatCard("Streak", streak?.count?.let { "${it}d" } ?: "—", Modifier.weight(1f))
        }
        all?.topSongs?.firstOrNull()?.let { top ->
            Text("Top song: ${top.song.title} · ${top.song.artist}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp), textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier.clip(RoundedCornerShape(14.dp)).background(scheme.surfaceContainerHigh).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
    }
}

@Composable
private fun ProfileRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String, trailing: (@Composable () -> Unit)?, danger: Boolean = false, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (danger) scheme.errorContainer else scheme.surfaceContainerHigh), Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (danger) scheme.onErrorContainer else scheme.onSurface)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (danger) scheme.error else scheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        trailing?.invoke()
    }
    HorizontalDivider(color = scheme.outlineVariant, modifier = Modifier.padding(horizontal = 20.dp))
}
