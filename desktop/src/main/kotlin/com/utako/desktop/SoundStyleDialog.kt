package com.utako.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.utako.app.data.Settings
import com.utako.app.player.SoundStyle

/** Player-only shortcuts; never added to the app-wide settings pages. */
@Composable
fun SoundStyleDialog(settings: Settings, onDismiss: () -> Unit, onAdvanced: () -> Unit) {
    val style by settings.soundStyle.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Palette.surface,
        title = { Text("Sound style", fontFamily = Heading) },
        text = {
            Column(Modifier.width(360.dp).heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text("Your EQ and tuning stay saved. Normal removes only the style effects.", color = Palette.ink2)
                SoundStyle.entries.forEach { preset ->
                    Row(
                        Modifier.fillMaxWidth().selectable(style == preset, role = Role.RadioButton) { settings.setSoundStyle(preset) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(style == preset, onClick = null)
                        Column(Modifier.padding(start = 12.dp).weight(1f)) {
                            Text(preset.label, color = Palette.ink)
                            Text(preset.description, color = Palette.ink2, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("Done", color = Palette.accent) } },
        dismissButton = { TextButton(onAdvanced) { Text("Speed and pitch · Advanced", color = Palette.ink2) } },
    )
}
