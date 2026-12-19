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
import com.utako.app.ui.home.SearchField

/** Searchable settings page (the category rows under Settings). */
internal data class SearchPage(val label: String, val hint: String, val route: String, val icon: () -> ImageVector)

/** One setting inside a page, so search finds the item and not just the page it lives on. */
internal data class SettingItem(val title: String, val hint: String, val page: String, val route: String, val icon: () -> ImageVector)

internal fun settingsIcon(title: String) = when {
    title.startsWith("Sound") -> Icons.Mix
    title == "Tampilan" -> Icons.Palette
    title == "Tema" -> Icons.Sparkle
    title.startsWith("Music on") -> Icons.Phone
    title == "Lyrics" -> Icons.Lyrics
    title == "Performa" -> Icons.Bolt
    title.startsWith("Dynamic") -> Icons.Island
    title.startsWith("Storage") -> Icons.Storage
    title.startsWith("Listen") -> Icons.Headphones
    title == "History" -> Icons.History
    title == "About" -> Icons.Info
    else -> Icons.Note
}

internal val SEARCH_PAGES = listOf(
    SearchPage("Sound & playback", "Quality, crossfade, volume, headphones", Routes.SETTINGS_SOUND) { Icons.Mix },
    SearchPage("Tampilan", "Light, dark, colour, glass, slider", Routes.SETTINGS_LOOK) { Icons.Palette },
    SearchPage("Tema", "Theme styles: Normal, Paper, Sakuga, Neo", Routes.SETTINGS_THEME) { Icons.Sparkle },
    SearchPage("Music on your phone", "Show or hide clips and voice notes", Routes.SETTINGS_PHONE) { Icons.Phone },
    SearchPage("Lyrics", "Style, sources, size, spacing, lock screen", Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SearchPage("Performa", "Effects, animation, refresh rate", Routes.SETTINGS_PERF) { Icons.Bolt },
    SearchPage("Dynamic Island & widget", "Song over other apps", Routes.SETTINGS_ISLAND) { Icons.Island },
    SearchPage("Listen Together", "Shared listening room", Routes.LISTEN_TOGETHER) { Icons.Headphones },
    SearchPage("History", "Searches and listening history", Routes.SETTINGS_HISTORY) { Icons.History },
    SearchPage("Storage & backup", "Space used, backup and restore", Routes.STORAGE) { Icons.Storage },
    SearchPage("About", "Version and update", Routes.SETTINGS_ABOUT) { Icons.Info },
    SearchPage("Change log", "What's new", Routes.SETTINGS_CHANGELOG) { Icons.Note },
)

private const val SOUND = "Sound & playback"
private const val LOOK = "Tampilan"
private const val THEME = "Tema"
private const val PHONE = "Music on your phone"
private const val LYRICS = "Lyrics"
private const val PERF = "Performa"
private const val ISLAND = "Dynamic Island & widget"
private const val STORAGE = "Storage & backup"
private const val HISTORY = "History"
private const val ABOUT = "About"

/** Every setting row inside the pages, with its page so search opens the right place. */
internal val SETTING_ITEMS = listOf(
    // Sound & playback
    SettingItem("Audio engine", "Output mode and USB volume", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Quality", "Used for every song. Your own picks switch this to Custom.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Hi-Fi on Wi-Fi", "Highest quality when on Wi-Fi.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Hi-Fi on mobile data", "Highest quality on mobile data too.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Data saver", "Lower quality on mobile data. Wi-Fi stays high.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Lossless (Monochrome)", "FLAC, 5-10x the data. Unofficial, can stop working any day.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("JioSaavn 320 kbps", "Unofficial, may not work outside India.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Save quality", "Songs you save to the phone", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Crossfade", "Songs overlap, on the beat when they can.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Transition", "How one song runs into the next.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("A song already waiting", "The next songs are prepared ahead so they start at once.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Shuffle order", "How songs are picked when shuffling.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Same loudness for every song", "Quiet songs up, loud ones down.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Song loudness", "How much loudness is levelled.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Level on the phone speaker too", "Also level when playing through the speaker.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Prefer a USB DAC", "Used as soon as it's plugged in.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Precision", "Bit-perfect output when the DAC supports it.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Skip silence", "Jumps over long silences.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Smart trim", "Skips talking at the start and end of music videos.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Mono audio", "Left and right mixed into one.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Spatial audio", "A little of each side reaches the other ear.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("Equalizer & tuning", "Equalizer presets and tuning.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("When the app opens", "What the player does when you open Utako again.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("When Bluetooth connects", "What happens when headphones connect.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("When the queue ends", "What happens when all songs have finished.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("When another app plays sound", "Headphones in, another app takes over.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("In full screen", "Lower the volume in full screen.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    SettingItem("When the app is closed", "What happens when you swipe Utako away.", SOUND, Routes.SETTINGS_SOUND) { Icons.Mix },
    // Tampilan
    SettingItem("Theme mode", "Phone, Light, Dark or Pure black.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Pure black", "Near-black page in the dark theme.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Colour palette", "Colour accent of the app.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Custom accent colour", "Pick your own accent colour.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Follow the cover", "Now playing's lyrics and queue take their background from the cover.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Cover glow", "Colour glow behind the app.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Typeface", "Bundled, system or rounded font.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Font weight", "Thin to bold text.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Reset font", "Back to the bundled font and weight.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Display size", "Small to large app scale.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Liquid Glass", "Translucent bars and playback controls.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Glass lens effect", "Glossy rim and highlights on glass surfaces.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Glass blur effect", "Tinted, soft or strong blur behind glass.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("App icon", "Launcher icon style.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Slider style", "Changes the seek bar in Now playing.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    SettingItem("Reset look", "Colour, type and size go back to default.", LOOK, Routes.SETTINGS_LOOK) { Icons.Palette },
    // Tema
    SettingItem("Gaya", "Normal, Paper, Sakuga, Neo.", THEME, Routes.SETTINGS_THEME) { Icons.Sparkle },
    // Music on your phone
    SettingItem("Hide non-music audio", "Clips under 30 seconds, voice notes, recordings, system sounds.", PHONE, Routes.SETTINGS_PHONE) { Icons.Phone },
    // Lyrics
    SettingItem("Gaya lirik", "Lines or Chat bubble style.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Ukuran huruf", "Lyrics letter size.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Jarak baris", "Lyrics line spacing.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Ikuti baris yang dinyanyikan", "Off: the lyrics stay where you scrolled them.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Baris lain dibuat samar", "Soften the other lines while the song plays.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Ketuk baris untuk putar dari situ", "Tap a timed line to play from there.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Lock screen lyrics", "Full-screen timed lyrics on the lock screen.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Lock screen text size", "Lock screen lyrics text size.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Lock screen line spacing", "Lock screen lyrics line spacing.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Lock screen text alignment", "Start or Center.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Lyrics animation", "Word timing and smooth following; respects reduced motion.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Blur effects", "Soft cover background and out-of-focus lines.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    SettingItem("Lyrics sources", "BetterLyrics, LRC Red, Portato, SimpMusic, NetEase, Deezer, Unison, KuGou and more.", LYRICS, Routes.SETTINGS_LYRICS) { Icons.Lyrics },
    // Performa
    SettingItem("Performance mode", "Lighter effects on slower phones.", PERF, Routes.SETTINGS_PERF) { Icons.Bolt },
    SettingItem("Frosted glass", "Softer blur behind glass surfaces.", PERF, Routes.SETTINGS_PERF) { Icons.Bolt },
    SettingItem("Glass lens", "Glossy rim and highlights on glass surfaces.", PERF, Routes.SETTINGS_PERF) { Icons.Bolt },
    SettingItem("Blur lyric lines", "Soft cover background and out-of-focus lines while reading.", PERF, Routes.SETTINGS_PERF) { Icons.Bolt },
    SettingItem("Moving covers", "Covers slide and animate while songs change.", PERF, Routes.SETTINGS_PERF) { Icons.Bolt },
    SettingItem("High refresh rate", "90 or 120 Hz when the screen lets it.", PERF, Routes.SETTINGS_PERF) { Icons.Bolt },
    SettingItem("Picture quality", "Covers load sharper on slower connections.", PERF, Routes.SETTINGS_PERF) { Icons.Bolt },
    SettingItem("Load screens early", "The player and lyrics open faster.", PERF, Routes.SETTINGS_PERF) { Icons.Bolt },
    SettingItem("Shared video quality", "Quality of shared video cards: 720p or 1080p.", PERF, Routes.SETTINGS_PERF) { Icons.Bolt },
    // Dynamic Island & widget
    SettingItem("Dynamic Island", "Your song stays on top of other apps.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Izin Android", "Display over other apps permission.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Isi kapsul", "What the small pill shows beside the cover.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Kapsul lebar", "Width of the small pill.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Kapsul tinggi", "Height of the small pill.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Kapsul sudut", "Corner radius of the small pill.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Menyatu dengan tepi atas", "Docked around the front camera.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Kartu lebar", "Width of the expanded card.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Kartu sudut", "Corner radius of the expanded card.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Kartu yang tampil", "Card parts: cover, title, artist, controls, progress.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Jarak dari atas", "Island distance from the top edge.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Ukuran", "Island scale.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Kembali ke tengah", "Reset island position.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Ketuk", "What a tap on the island does.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Tahan", "What a hold on the island does.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Tutup otomatis setelah", "Auto close the card after 3, 5 or 10 seconds.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Getar saat disentuh", "Small vibration on tap and hold.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Layar miring", "Show the island in landscape.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Layar penuh", "Show the island in full screen.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Atur ulang Dynamic Island", "Back to the default size, position and touch.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    SettingItem("Tambah widget", "Put the song, cover and controls on your home screen.", ISLAND, Routes.SETTINGS_ISLAND) { Icons.Island },
    // Storage & backup
    SettingItem("Saved songs", "Space used by saved songs.", STORAGE, Routes.STORAGE) { Icons.Storage },
    SettingItem("Played songs kept for replay", "Cache of played songs.", STORAGE, Routes.STORAGE) { Icons.Storage },
    SettingItem("Covers", "Space used by cached covers.", STORAGE, Routes.STORAGE) { Icons.Storage },
    SettingItem("Database", "Playlists, history, settings.", STORAGE, Routes.STORAGE) { Icons.Storage },
    SettingItem("Replay storage limit", "Most space for played songs.", STORAGE, Routes.STORAGE) { Icons.Storage },
    SettingItem("Clear played songs kept for replay", "Free cached song space.", STORAGE, Routes.STORAGE) { Icons.Storage },
    SettingItem("Clear covers kept for speed", "Free cached cover space.", STORAGE, Routes.STORAGE) { Icons.Storage },
    SettingItem("Save backup", "Playlists, history, trims and settings in one file.", STORAGE, Routes.STORAGE) { Icons.Storage },
    SettingItem("Restore backup", "Brings a backup into this phone.", STORAGE, Routes.STORAGE) { Icons.Storage },
    // History
    SettingItem("Clear recent searches", "Recent search history.", HISTORY, Routes.SETTINGS_HISTORY) { Icons.History },
    SettingItem("Clear listening history", "Empties Recently played, Most played and Taste.", HISTORY, Routes.SETTINGS_HISTORY) { Icons.History },
    // About
    SettingItem("Periksa pembaruan", "Check for a newer Utako.", ABOUT, Routes.SETTINGS_ABOUT) { Icons.Info },
    SettingItem("Media sosial", "Utako on social media.", ABOUT, Routes.SETTINGS_ABOUT) { Icons.Info },
    SettingItem("Error log", "Problems the app logged.", ABOUT, Routes.SETTINGS_ABOUT) { Icons.Info },
)

/** Search the settings: type to filter every page and every setting row, tap to open it. */
@Composable
fun SettingsSearch(onBack: () -> Unit, bottomInset: Dp, onOpen: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val pages = remember(query) { SEARCH_PAGES.filter { query.isBlank() || it.label.contains(query, true) || it.hint.contains(query, true) } }
    val rows = remember(query) {
        if (query.isBlank()) emptyList() else SETTING_ITEMS.filter { it.title.contains(query, true) || it.hint.contains(query, true) || it.page.contains(query, true) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Search settings", onBack = onBack) }
        item { SearchField(query, { query = it }, {}, Modifier.padding(horizontal = 8.dp, vertical = 8.dp), hint = "Search settings") }
        items(pages) { e -> Item(e.label, e.hint, onClick = { onOpen(e.route) }) { Icon(e.icon(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
        items(rows) { e -> Item(e.title, "${e.page} - ${e.hint}", onClick = { onOpen(e.route) }) { Icon(e.icon(), null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}
