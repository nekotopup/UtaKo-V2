package com.utako.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.utako.app.ui.theme.neoPanel

/**
 * Home's two entrance cards, like Spotifry: Your rotation and Radio side by side. Each is a tall rounded dark card
 * with its icon above the title and line. The wave helper stays for themed fallbacks.
 */
@Composable
fun WaveCard(hasUpper: Boolean, live: Boolean, upper: @Composable () -> Unit, lower: @Composable () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val neo = com.utako.app.ui.theme.LocalNeoStyle.current
    val shape = RoundedCornerShape(if (neo) com.utako.app.ui.theme.NeoRadius else 22.dp)
    @Composable
    fun card(modifier: Modifier, content: @Composable () -> Unit) {
        Box(
            modifier.fillMaxWidth().height(184.dp).then(
                if (neo) Modifier.neoPanel(scheme.surface, shape)
                else Modifier.clip(shape).background(scheme.surfaceContainerHigh).border(1.dp, scheme.outlineVariant.copy(alpha = .28f), shape),
            ),
        ) { content() }
    }
    Row(
        modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (hasUpper) {
            card(Modifier.weight(1f)) { upper() }
            card(Modifier.weight(1f)) { lower() }
        } else {
            card(Modifier.weight(1f)) { lower() }
            Box(Modifier.weight(1f))
        }
    }
}

// Kept for any call site/tests that referenced the old seam; the new cards have no wave.
@Composable
internal fun EntranceTone(live: Boolean): Color = MaterialTheme.colorScheme.surfaceContainerHigh
