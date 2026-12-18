package com.utako.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowScope
import androidx.compose.ui.window.WindowState

/** Modern chrome for the undecorated window: rounded corners, a flat top bar, hover-able window buttons. */
@Composable
internal fun WindowScope.WindowChrome(state: WindowState, onClose: () -> Unit) {
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Palette.bg)) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            WindowDraggableArea(Modifier.weight(1f).fillMaxHeight().padding(start = 20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(24.dp).clip(RoundedCornerShape(4.dp)).background(Palette.accent), contentAlignment = Alignment.Center) {
                        androidx.compose.foundation.Image(Logo.painter(), null, Modifier.size(18.dp), contentScale = ContentScale.Fit)
                    }
                    Text("Utako", color = Palette.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
                }
            }
            WindowButton("Minimize", { state.isMinimized = true }, Palette.ink) {
                drawLine(Color.Black, Offset(4f, size.height / 2f), Offset(size.width - 4f, size.height / 2f), 1.5f)
            }
            val expanded = state.placement != WindowPlacement.Floating
            WindowButton(if (expanded) "Restore" else "Maximize", { toggleMaximized(state) }, Palette.ink) {
                val s = size.width - 8f
                if (expanded) drawRect(Color.Black, Offset(6f, 3f), Size(s - 2f, s - 2f), style = Stroke(1.5f))
                else drawRect(Color.Black, Offset(4f, 4f), Size(s, s), style = Stroke(1.5f))
            }
            WindowButton("Close", onClose, Color(0xFFFF6B6B)) {
                drawLine(Color.Black, Offset(6f, 6f), Offset(size.width - 6f, size.height - 6f), 1.5f)
                drawLine(Color.Black, Offset(size.width - 6f, 6f), Offset(6f, size.height - 6f), 1.5f)
            }
        }
    }
}

/** One window button: soft tint on hover, stronger on press. */
@Composable
private fun WindowButton(label: String, onClick: () -> Unit, tint: Color, icon: DrawScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val pressed by source.collectIsPressedAsState()
    Box(
        Modifier.size(38.dp)
            .then(if (hovered || pressed) Modifier.background(tint.copy(alpha = if (pressed) .28f else .12f), CircleShape) else Modifier)
            .hoverable(source)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Canvas(Modifier.size(18.dp)) { icon() } }
}

internal fun toggleMaximized(state: WindowState) {
    state.placement = if (state.placement == WindowPlacement.Floating) WindowPlacement.Maximized else WindowPlacement.Floating
}
