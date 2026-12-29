package com.utako.app.ui.settings

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import com.utako.app.Routes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.BuildConfig
import com.utako.app.data.ThemeMode
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.home.SearchField
import com.utako.app.data.UpdateState
import com.utako.app.ui.theme.Button
import com.utako.app.ui.theme.LocalLiquidGlass
import com.utako.app.ui.theme.LocalPaperStyle
import com.utako.app.ui.theme.LocalSakugaStyle
import com.utako.app.ui.theme.neoPanel
import com.utako.app.ui.theme.sakugaPanel
import kotlinx.coroutines.flow.collect

/** The main Settings page: category rows with a live line each. Every option lives on the page behind its row. */
@Composable
fun SettingsScreen(vm: SettingsViewModel, onBack: () -> Unit, bottomInset: Dp, onOpen: (String) -> Unit, modifier: Modifier = Modifier, updates: com.utako.app.data.Updates? = null, onBottomChanged: (Boolean) -> Unit = {}) {
    val s = vm.settings
    val fade by s.fadeSeconds.collectAsStateWithLifecycle()
    val eqOn by s.eqOn.collectAsStateWithLifecycle()
    val eqPreset by s.eqPreset.collectAsStateWithLifecycle()
    val monochrome by s.monochrome.collectAsStateWithLifecycle()
    val theme by s.theme.collectAsStateWithLifecycle()
    val accent by s.accent.collectAsStateWithLifecycle()
    val themeStyle by s.themeStyle.collectAsStateWithLifecycle()
    val appearance = "${when (theme) { ThemeMode.PHONE -> "Phone theme"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" }}, ${com.utako.app.ui.theme.AccentChoice.of(accent).label} accent"
    val themeStyleSummary = when (themeStyle) {
        com.utako.app.data.ThemeStyle.NORMAL -> "Your colours and layout"
        com.utako.app.data.ThemeStyle.PAPER -> "Cream paper, dark ink, monospace"
        com.utako.app.data.ThemeStyle.SAKUGA -> "Lavender, pink and ink"
        com.utako.app.data.ThemeStyle.NEO -> "Accent page, white cards, hard shadows"
    }
    val hideNonMusic by s.hideNonMusic.collectAsStateWithLifecycle()
    val lyricsOff by s.lyricsOff.collectAsStateWithLifecycle()
    val storage by vm.storage.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.count() }

    val sound = listOfNotNull(
        if (fade > 0) "Crossfade $fade s" else null,
        if (eqOn) "Equalizer: ${eqPreset ?: "Custom"}" else null,
    ).joinToString(", ").ifEmpty { if (monochrome) "Lossless on" else "Default" }
    val sources = com.utako.app.data.Lyrics.SOURCES
    val checked = updates?.lastChecked?.collectAsStateWithLifecycle()?.value ?: 0L
    val listState = rememberLazyListState()
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { onBottomChanged(false) } }
    androidx.compose.runtime.LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow { !listState.canScrollForward && listState.canScrollBackward }
            .collect(onBottomChanged)
    }

    // every settings entry, so search can filter them
    data class Entry(val title: String, val summary: String, val route: String)
    val entries = listOf(
        Entry("Sound & playback", sound, Routes.SETTINGS_SOUND),
        Entry("Tampilan", appearance, Routes.SETTINGS_LOOK),
        Entry("Tema", themeStyleSummary, Routes.SETTINGS_THEME),
        Entry("Music on your phone", if (hideNonMusic) "Hiding clips and voice notes" else "Showing everything", Routes.SETTINGS_PHONE),
        Entry("Lyrics", "${sources.count { it !in lyricsOff }} of ${sources.size} sources on", Routes.SETTINGS_LYRICS),
    Entry("Dynamic Island", "Floating music pill over other apps", Routes.SETTINGS_ISLAND),
        Entry("Performa", "Effects and animation", Routes.SETTINGS_PERF),
        Entry("Storage & backup", storage?.let { "${Formatter.formatShortFileSize(context, it.savedBytes + it.songCacheBytes + it.coverBytes + it.dbBytes)} used by Utako" } ?: "Counting…", Routes.STORAGE),
        Entry("Listen Together", "Create or join a shared listening room", Routes.LISTEN_TOGETHER),
        Entry("History", "Searches and listening history", Routes.SETTINGS_HISTORY),
        Entry("About", "Version ${BuildConfig.VERSION_NAME}" + if (checked > 0) " · checked ${checkedText(checked)}" else "", Routes.SETTINGS_ABOUT),
        Entry("Spotify", "Bring your Spotify playlists and Liked Songs here, matched to YouTube", Routes.SPOTIFY),
        Entry("Change log", "What's new in each version", Routes.SETTINGS_CHANGELOG),
    )
    val shown = if (query.isBlank()) entries else entries.filter { it.title.contains(query, true) || it.summary.contains(query, true) }
    val matchedItems = if (query.isBlank()) emptyList() else SETTING_ITEMS.filter {
        it.title.contains(query, true) || it.hint.contains(query, true) || it.page.contains(query, true)
    }

    LazyColumn(state = listState, modifier = modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Settings", onBack = onBack, trailing = {
            IconButton({ onOpen(Routes.SETTINGS_ASK) }) { com.utako.app.ui.Icon(com.utako.app.ui.Icons.Info, "Ask", Modifier.size(22.dp)) }
        }) }
        item { SearchField(query, { query = it }, {}, Modifier.padding(horizontal = 8.dp, vertical = 8.dp), hint = "Search settings") }
        if (query.isBlank()) item { ProfileCard(onOpen) }
        if (updates != null && query.isBlank()) item { UpdateBanner(updates) }
        item {
            Group("") {
                shown.forEach { e ->
                    NavRow(iconFor(e.title), e.title, e.summary) { onOpen(e.route) }
                }
                matchedItems.forEach { e ->
                    NavRow(e.icon(), e.title, "${e.page} - ${e.hint}") { onOpen(e.route) }
                }
                if (shown.isEmpty() && matchedItems.isEmpty()) Text("No settings match \"$query\"", Modifier.padding(20.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (query.isBlank()) {
                DiscordGroup()
            }
        }
    }
}

/** Pick the icon for a settings entry by its title. */
private fun iconFor(title: String) = settingsIcon(title)

/** Connect or disconnect the Discord profile card. Connecting says first what the user is taking on. */
@Composable
private fun DiscordGroup() {
    val context = LocalContext.current
    val discord = (context.applicationContext as com.utako.app.MusicApp).container.discord
    val connected by discord.connected.collectAsStateWithLifecycle()
    var asking by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    Group("") {
        NavRow(com.utako.app.ui.Icons.Discord, if (connected) "Disconnect Discord" else "Connect Discord", if (connected) "Your profile shows what you're playing" else "Show what you're playing on your profile") {
            if (connected) discord.disconnect() else asking = true
        }
    }
    if (asking) androidx.compose.material3.AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text("Connect Discord?") },
        text = { Text("Your Discord profile will show the song, artist and cover while you play. Others can see it.\n\nThis is unofficial on phones: it can stop working, and Discord could act against accounts that use it. Use it at your own risk.") },
        confirmButton = {
            androidx.compose.material3.TextButton({
                asking = false
                runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, discord.signInPage())) }
            }) { Text("Connect") }
        },
        dismissButton = { androidx.compose.material3.TextButton({ asking = false }) { Text("Cancel") } },
    )
}

/** Shown only when a newer version is out (or being fetched). */
@Composable
private fun UpdateBanner(updates: com.utako.app.data.Updates) {
    val update by updates.state.collectAsStateWithLifecycle()
    val newer = when (val u = update) {
        is UpdateState.Available -> u.release; is UpdateState.Failed -> u.release; is UpdateState.Ready -> u.release
        is UpdateState.Downloading -> u.release; UpdateState.None -> null
    } ?: return
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(scheme.primary.copy(alpha = .12f))
            .border(1.dp, scheme.primary.copy(alpha = .4f), RoundedCornerShape(18.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Version ${newer.version} is out", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
            Text(if (update is UpdateState.Downloading) "Downloading…" else "You have ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        if (update !is UpdateState.Downloading) Button(updates::update, colors = ButtonDefaults.buttonColors(containerColor = scheme.primary, contentColor = scheme.onPrimary)) { Text("Update") }
    }
}

/** A category: icon, title, a line on what is set now, and a chevron. */
@Composable
internal fun NavRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, summary: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(scheme.surfaceContainerHigh), Alignment.Center) {
            com.utako.app.ui.Icon(icon, null, Modifier.size(22.dp), tint = scheme.onSurface)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface, maxLines = 1)
            Text(summary, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        com.utako.app.ui.Icon(com.utako.app.ui.Icons.Chevron, null, tint = scheme.onSurfaceVariant)
    }
    HorizontalDivider(color = scheme.outlineVariant)
}

@Composable
internal fun Group(title: String, content: @Composable () -> Unit) {
    if (title.isNotEmpty()) Text(title, Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    else androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 12.dp))
    val shape = RoundedCornerShape(if (com.utako.app.ui.theme.LocalNeoStyle.current) com.utako.app.ui.theme.NeoRadius else 18.dp)
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth()
        .then(
            when {
                LocalSakugaStyle.current -> Modifier.sakugaPanel()
                com.utako.app.ui.theme.LocalNeoStyle.current -> Modifier.neoPanel(shape = shape)
                else -> Modifier.clip(shape).background(MaterialTheme.colorScheme.surface.copy(alpha = if (LocalLiquidGlass.current) .12f else 1f))
            },
        )) {
        content()
    }
}

@Composable
internal fun Item(
    title: String, subtitle: String? = null, danger: Boolean = false, onClick: (() -> Unit)? = null, role: Role? = null,
    below: Boolean = false, trailing: @Composable () -> Unit = {},
) {
    val scheme = MaterialTheme.colorScheme
    val text = @Composable { m: Modifier ->
        Column(m) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (danger) scheme.error else scheme.onSurface)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
    }
    val box = Modifier.fillMaxWidth().heightIn(min = 60.dp)
        .let { if (onClick != null) it.clickable(role = role, onClick = onClick) else it }
        .padding(horizontal = 16.dp, vertical = 12.dp)
    // a wide control (five choices) goes under the text instead of squeezing it
    if (below) Column(box, Arrangement.spacedBy(10.dp)) { text(Modifier); trailing() }
    else Row(box, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { text(Modifier.weight(1f)); trailing() }
    // Sakuga draws its own separators; the plain line reads as an extra white edge there
    if (!com.utako.app.ui.theme.LocalSakugaStyle.current) HorizontalDivider(color = scheme.outlineVariant)
}

/** A small row of choices, one picked. */
@Composable
internal fun Segments(options: List<String>, selected: Int, modifier: Modifier = Modifier, fill: Boolean = false, inline: Boolean = false, onPick: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    if (options.size > 3 && !inline) {
        // more than three choices read better as a dropdown than as slivers
        var open by remember { mutableStateOf(false) }
        Box(modifier) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(scheme.surfaceContainerHigh)
                    .clickable(role = Role.DropdownList) { open = true }.padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(options.getOrElse(selected) { options.first() }, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
                com.utako.app.ui.Icon(com.utako.app.ui.Icons.Chevron, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEachIndexed { i, label ->
                    DropdownMenuItem(
                        text = { Text(label, color = if (i == selected) scheme.primary else scheme.onSurface) },
                        onClick = { open = false; onPick(i) },
                    )
                }
            }
        }
        return
    }
    Row(modifier.clip(CircleShape).background(scheme.surfaceContainerHigh).padding(3.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val style = MaterialTheme.typography.labelLarge
            // equal-width segments can be too narrow for a long word ("Headphone" next to three others, or a big
            // font size): the word gets a little smaller instead of being cut off
            androidx.compose.foundation.text.BasicText(
                label,
                // the picked one is filled with the accent, so it reads at a glance in light and dark
                (if (fill) Modifier.weight(1f) else Modifier).clip(CircleShape).background(if (on) scheme.primary else scheme.surfaceContainerHigh)
                    .clickable(role = Role.RadioButton, onClickLabel = label) { onPick(i) }.padding(horizontal = if (fill) 6.dp else 12.dp, vertical = 8.dp),
                style = style.copy(color = if (on) scheme.onPrimary else scheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                autoSize = if (fill) androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = style.fontSize) else null,
            )
        }
    }
}

internal fun cacheLabel(mb: Int) = when { mb == 0 -> "∞"; mb >= 1024 -> "${mb / 1024} GB"; else -> "$mb MB" }
internal val CACHE_MB = listOf(512, 1024, 2048, 5120, 0) // 0 = no limit
internal val FADES = listOf(0, 2, 5, 8, 12)

// off must still read as a switch on the dark card: a lighter track, an outline and a pale knob
@Composable
internal fun switchColors(): androidx.compose.material3.SwitchColors {
    val scheme = MaterialTheme.colorScheme
    if (com.utako.app.ui.theme.LocalNeoStyle.current) return SwitchDefaults.colors(
        checkedThumbColor = if (com.utako.app.ui.theme.isDark()) scheme.onSurface else scheme.surface,
        checkedTrackColor = scheme.primary,
        checkedBorderColor = scheme.outline,
        uncheckedThumbColor = scheme.surface,
        uncheckedTrackColor = scheme.surfaceContainerHigh,
        uncheckedBorderColor = scheme.outline,
    )
    return SwitchDefaults.colors(
        checkedTrackColor = scheme.primary,
        uncheckedTrackColor = scheme.surfaceContainerHigh,
        uncheckedBorderColor = scheme.outline,
        uncheckedThumbColor = scheme.onSurfaceVariant,
    )
}

/** "today, 09.12", "yesterday, 21.40" or "3 Nov, 09.12": the phone's own time format. */
@Composable
internal fun checkedText(at: Long): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    val time = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(at))
    val days = (java.time.LocalDate.now().toEpochDay() - java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay())
    return when (days) {
        0L -> "today, $time"
        1L -> "yesterday, $time"
        else -> android.text.format.DateUtils.formatDateTime(context, at, android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_MONTH) + ", $time"
    }
}
