package com.utako.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.Settings
import com.utako.app.data.ThemeStyle
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.theme.LocalSakugaStyle
import com.utako.app.ui.theme.sakugaPanel
import com.utako.app.ui.theme.neoPanel

/**
 * Tema: the theme styles that moved out of Theme & colours (now Tampilan): Normal, Paper, Sakuga VFX and
 * Neo Brutalism. Each one overrides colours, shapes and fonts until another theme is picked.
 */
@Composable
internal fun ThemePage(settings: Settings, onBack: () -> Unit, bottomInset: Dp) {
    val scheme = MaterialTheme.colorScheme
    val themeStyle by settings.themeStyle.collectAsStateWithLifecycle()
    val sakuga = LocalSakugaStyle.current
    val paper by settings.paperStyle.collectAsStateWithLifecycle()
    val neo by settings.neoStyle.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, "Back") }
            Text("Tema", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleLarge)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = bottomInset + 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { ThemePreview() }
            item {
                ThemeCard("Gaya") {
                    val labels = ThemeStyle.entries.map { it.label }
                    val descriptions = listOf(
                        "Your colours and layout, with Light, Dark or Pure black.",
                        "Cream paper, dark ink, your chosen accent and monospace text.",
                        "Lavender controls, bold ink borders and hard shadows. Play bursts into smoke and shards; Shuffle flicks pink wedges.",
                        "Neo Brutalism: flat page tinted from your accent, white cards, thick black borders, hard shadows and DM Sans.",
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeStyle.entries.forEachIndexed { i, style ->
                            val selected = i == themeStyle.ordinal
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.RadioButton, onClick = { settings.setThemeStyle(style) }),
                                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                            ) {
                                androidx.compose.material3.RadioButton(selected = selected, onClick = { settings.setThemeStyle(style) })
                                Column(Modifier.weight(1f)) {
                                    Text(style.label, style = MaterialTheme.typography.bodyLarge)
                                    Text(descriptions[i], style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    if (sakuga) Text("Native Compose port of finktheartist/sakuga-vfx (MIT), with light and dark palettes. Saved colours and glass return when another theme is picked.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    if (neo) Text("After neobrutalism.dev/styling (MIT). Blue keeps its exact light and dark page; other accents tint the page from their hue. Glass returns when another theme is picked.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    if (paper) Text("Paper: cream paper, dark ink, your chosen accent and monospace text.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun ThemeCard(title: String, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val sakuga = LocalSakugaStyle.current
    val neo = com.utako.app.ui.theme.LocalNeoStyle.current
    Column(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth()
            .then(
                when {
                    sakuga -> Modifier.sakugaPanel()
                    neo -> Modifier.neoPanel(scheme.surface, androidx.compose.foundation.shape.RoundedCornerShape(com.utako.app.ui.theme.NeoRadius))
                    com.utako.app.ui.theme.LocalPaperStyle.current -> Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(0.dp)).background(scheme.surface).border(1.dp, scheme.outline)
                    else -> Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(22.dp)).background(scheme.surface)
                },
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}
