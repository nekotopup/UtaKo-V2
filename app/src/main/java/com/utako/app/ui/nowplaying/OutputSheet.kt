package com.utako.app.ui.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import com.utako.app.ui.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.MusicApp
import com.utako.app.player.AudioReadings
import com.utako.app.player.OutputInfo
import com.utako.app.player.OutputKind
import com.utako.app.player.OutputLook
import com.utako.app.player.PipelineIcon
import com.utako.app.player.bitsOf
import com.utako.app.player.codecName
import com.utako.app.player.hzText
import com.utako.app.player.outputInfo
import com.utako.app.ui.Icons

/** Where the sound goes now, updated when headphones come or go. */
@Composable
fun rememberOutput(): OutputInfo {
    val context = LocalContext.current
    val app = context.applicationContext as? MusicApp ?: return outputInfo(context)
    return app.container.currentOutput.collectAsStateWithLifecycle().value
}

fun outputIcon(look: OutputLook): ImageVector = when (look) {
    OutputLook.Speaker -> Icons.Output
    OutputLook.Headphones -> Icons.Headphones
    OutputLook.Earbuds -> Icons.Earbuds
}

/** "FLAC · 24-bit · 96 kHz", from the same readings as the Audio pipeline; null before anything has played. */
internal fun formatSummary(r: AudioReadings): String? {
    if (r.mime == null) return null
    return listOfNotNull(codecName(r.mime), r.decodedEncoding?.let(::bitsOf)?.let { "$it-bit" }, r.sampleRate?.let(::hzText)).joinToString(" · ")
}

/**
 * The output button's sheet: the device playing now, the way to Android's own output choice ([onOtherDevice], left out
 * when the phone has none), and the Audio pipeline. No volume (the volume keys do that) and no Cast.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OutputSheet(output: OutputInfo, canPick: Boolean, format: String?, onOtherDevice: () -> Unit, onPipeline: () -> Unit, onListenTogether: (() -> Unit)? = null, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismiss, containerColor = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.navigationBarsPadding().padding(start = 14.dp, end = 14.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val scheme = MaterialTheme.colorScheme
            val kind = when (output.kind) { OutputKind.Phone -> "Speaker ponsel"; OutputKind.Bluetooth -> "Bluetooth"; OutputKind.Usb -> "USB"; OutputKind.Wired -> "Kabel" }
            Row(Modifier.fillMaxWidth().height(190.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                // big white card: current device
                Column(
                    Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(scheme.surfaceContainerHigh)
                        .let { if (canPick) it.clickable(onClick = onOtherDevice) else it }.padding(16.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Icon(outputIcon(output.look), null, Modifier.size(26.dp), tint = scheme.onSurface)
                    Column {
                        Text("Speaker ponsel", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = scheme.onSurface)
                        Text("Ganti perangkat", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
                Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutputCard(outputIcon(output.look), kind, output.name, Modifier.weight(1f), onClick = onOtherDevice.takeIf { canPick })
                    OutputCard(com.utako.app.ui.Icons.Headphones, "Dengar Bersama", "Ajak teman", Modifier.weight(1f), onClick = onListenTogether)
                }
            }
            OutputCard(com.utako.app.ui.Icons.Clock, "Timer tidur", "Mati", Modifier.fillMaxWidth(), onClick = onPipeline)
        }
    }
}

@Composable
private fun OutputCard(icon: ImageVector, title: String, detail: String, modifier: Modifier = Modifier, on: Boolean = false, onClick: (() -> Unit)? = null) {
    val scheme = MaterialTheme.colorScheme
    fun mix(a: Float) = scheme.onSurface.copy(alpha = a).compositeOver(scheme.surface)
    Row(
        modifier.clip(RoundedCornerShape(24.dp))
            .background(mix(if (on) .13f else .06f)).let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(mix(.10f)), Alignment.Center) { Icon(icon, null, Modifier.size(20.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, Modifier.padding(top = 1.dp), fontSize = 12.5.sp, color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (on) Icon(Icons.Check, "Playing here", Modifier.size(20.dp))
    }
}

internal val SheetTitle @Composable get() = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
