package com.utako.app.ui.nowplaying

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.utako.app.player.SoundStyle

/** Only opened from the player; the advanced speed/pitch controls stay separate. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundStyleSheet(style: SoundStyle, onStyle: (SoundStyle) -> Unit, onAdvanced: () -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text("Sound style", Modifier.padding(horizontal = 24.dp), style = MaterialTheme.typography.headlineSmall)
            Text("Changes speed and pitch. Your EQ and tuning stay saved.", Modifier.padding(horizontal = 24.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
            SoundStyle.entries.forEach { preset ->
                Row(
                    Modifier.fillMaxWidth().selectable(style == preset, role = Role.RadioButton) { onStyle(preset) }.padding(horizontal = 24.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(style == preset, onClick = null)
                    Column(Modifier.padding(start = 16.dp).weight(1f)) {
                        Text(preset.label, style = MaterialTheme.typography.titleMedium)
                        Text(preset.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            TextButton(onAdvanced, Modifier.fillMaxWidth().padding(horizontal = 24.dp)) { Text("Speed and pitch · Advanced") }
        }
    }
}
