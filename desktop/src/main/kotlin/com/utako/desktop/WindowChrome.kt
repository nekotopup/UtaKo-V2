package com.utako.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState

/** Native decorations are off; drag space stays separate from keyboard-accessible controls. */
@Composable
internal fun WindowScope.WindowChrome(state: WindowState, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        WindowDraggableArea(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.fillMaxSize().padding(start = 20.dp), contentAlignment = Alignment.CenterStart) {
                Text("Utako", color = Palette.ink, fontSize = 14.sp)
            }
        }
        Tip("Minimize", below = true) {
            IconButton(onClick = { state.isMinimized = true }) {
                WindowMark("Minimize")
            }
        }
        val expanded = state.placement != WindowPlacement.Floating
        val label = if (expanded) "Restore" else "Maximize"
        Tip(label, below = true) {
            IconButton(onClick = { toggleMaximized(state) }) {
                WindowMark(label)
            }
        }
        Tip("Close", below = true) {
            IconButton(onClick = onClose) { WindowMark("Close") }
        }
    }
}

internal fun toggleMaximized(state: WindowState) {
    state.placement = if (state.placement == WindowPlacement.Floating) WindowPlacement.Maximized else WindowPlacement.Floating
}

@Composable
private fun WindowMark(label: String) {
    androidx.compose.foundation.Canvas(Modifier.size(16.dp).semantics { contentDescription = label }) {
        val ink = Palette.ink
        val stroke = 1.5.dp.toPx()
        val low = size.width * .2f
        val high = size.width * .8f
        val middle = size.height / 2
        when (label) {
            "Minimize" -> drawLine(ink, androidx.compose.ui.geometry.Offset(low, middle), androidx.compose.ui.geometry.Offset(high, middle), stroke)
            "Close" -> {
                drawLine(ink, androidx.compose.ui.geometry.Offset(low, low), androidx.compose.ui.geometry.Offset(high, high), stroke)
                drawLine(ink, androidx.compose.ui.geometry.Offset(high, low), androidx.compose.ui.geometry.Offset(low, high), stroke)
            }
            else -> drawRect(ink, androidx.compose.ui.geometry.Offset(low, low), androidx.compose.ui.geometry.Size(high - low, high - low), style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
        }
    }
}
