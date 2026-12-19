package com.utako.app.ui.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utako.app.Routes
import com.utako.app.ui.Icons
import com.utako.app.ui.Icon
import com.utako.app.ui.components.ScreenHeader

/** One entry in the settings search index: where it lives and which route opens it. */
private data class Entry(val label: String, val hint: String, val route: String, val icon: () -> ImageVector)

private val ENTRIES = listOf(
    Entry("Sound & playback", "Quality, crossfade, volume, headphones", Routes.SETTINGS_SOUND) { Icons.Mix },
    Entry("Tampilan", "Light, dark, colour, glass, slider", Routes.SETTINGS_LOOK) { Icons.Palette },
    Entry("Tema", "Theme styles: Normal, Paper, Sakuga, Neo", Routes.SETTINGS_THEME) { Icons.Sparkle },
    Entry("Music on your phone", "Show or hide clips and voice notes", Routes.SETTINGS_PHONE) { Icons.Phone },
    Entry("Lyrics", "Style, sources, size, spacing, lock screen", Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    Entry("Performa", "Effects, animation, refresh rate", Routes.SETTINGS_PERF) { Icons.Bolt },
    Entry("Streak", "Show or hide the streak on Home", Routes.SETTINGS_STREAK) { Icons.Flame },
    Entry("Dynamic Island & widget", "Song over other apps", Routes.SETTINGS_ISLAND) { Icons.Bolt },
    Entry("Listen Together", "Shared listening room", Routes.LISTEN_TOGETHER) { Icons.Headphones },
    Entry("History", "Searches and listening history", Routes.SETTINGS_HISTORY) { Icons.History },
    Entry("Storage & backup", "Space used, backup and restore", Routes.STORAGE) { Icons.Storage },
    Entry("About", "Version and update", Routes.SETTINGS_ABOUT) { Icons.Info },
    Entry("Change log", "What's new", Routes.SETTINGS_CHANGELOG) { Icons.Note },
)

/** Search the settings: type to filter every entry, tap to open it. */
@Composable
fun SettingsSearch(onBack: () -> Unit, bottomInset: Dp, onOpen: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val matches = remember(query) {
        if (query.isBlank()) ENTRIES else ENTRIES.filter { it.label.contains(query, true) || it.hint.contains(query, true) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Search settings", onBack = onBack) }
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                label = { Text("Search settings") }, singleLine = true,
            )
        }
        items(matches) { e ->
            Item(e.label, e.hint, onClick = { onOpen(e.route) }) { Icon(e.icon(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}