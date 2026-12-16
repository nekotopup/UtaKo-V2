package com.utako.app.ui.settings

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.player.OutputMode
import com.utako.app.player.OutputRequest
import com.utako.app.player.PlaybackOutput
import com.utako.app.player.audioInterfaces
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import kotlin.math.roundToInt

@Composable
internal fun OutputSettings(output: PlaybackOutput) {
    val context = LocalContext.current
    val usb = remember(context) { context.getSystemService(UsbManager::class.java) }
    val action = "${context.packageName}.USB_AUDIO_PERMISSION"
    val request by output.request.collectAsStateWithLifecycle()
    val status by output.status.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<OutputMode?>(null) }
    var pending by remember { mutableStateOf<UsbDevice?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    fun select(mode: OutputMode, device: UsbDevice? = null) {
        pending = null
        confirm = null
        message = null
        if (mode == OutputMode.Usb) output.usbGain.value = .05f
        output.status.value = null
        output.request.value = OutputRequest(mode, device)
    }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val device = pending ?: return
                pending = null
                if (intent.action == action && usb?.hasPermission(device) == true) select(OutputMode.Usb, device)
                else message = "USB permission denied or DAC disconnected."
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }
    val modes = buildList {
        add(OutputMode.System)
        if (Build.VERSION.SDK_INT >= 34) add(OutputMode.Mixer)
        if (Build.VERSION.SDK_INT >= 26) add(OutputMode.Oboe)
        if (usb != null) add(OutputMode.Usb)
    }
    Group("Audio output") {
        Column {
            Item("Audio engine", message ?: status?.text ?: if (request.mode == OutputMode.System) "Off: no custom engine. Android AudioTrack controls volume and routing; music is not muted."
                else "Waiting for playback", onClick = { expanded = true }, role = Role.DropdownList) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(request.mode.label)
                    Icon(Icons.Down, null)
                }
            }
            DropdownMenu(expanded, { expanded = false }) {
                modes.forEach { mode ->
                    val current = mode == request.mode
                    DropdownMenuItem(
                        text = { Text(mode.label) }, modifier = Modifier.semantics { selected = current },
                        trailingIcon = { if (current) Icon(Icons.Check, null) },
                        onClick = {
                            expanded = false
                            if (mode == OutputMode.System) {
                                if (!current) select(mode) else { pending = null; message = null; output.status.value = null }
                            } else if (!current || status?.mode == OutputMode.System) confirm = mode
                        },
                    )
                }
            }
        }
        if (request.mode == OutputMode.Usb) {
            val gain by output.usbGain.collectAsStateWithLifecycle()
            Item("USB volume · ${(gain * 100).roundToInt()}%", "Android volume keys may have no effect.", below = true) {
                Slider(gain, { output.usbGain.value = it }, Modifier.semantics { contentDescription = "USB volume" })
            }
        }
    }
    confirm?.let { mode ->
        val devices = remember(mode, usb) {
            if (mode == OutputMode.Usb) usb?.deviceList?.values.orEmpty().filter { it.audioInterfaces().isNotEmpty() } else emptyList()
        }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Use ${mode.label}?") },
            text = {
                Column {
                    Text(when (mode) {
                        OutputMode.Mixer -> "Requests a matching USB mixer format on Android 14 or later. Bit-perfect mode can bypass volume controls. Turn down your DAC first."
                        OutputMode.Oboe -> "Requests exclusive audio. Android AudioTrack takes over if exclusive access is refused. Turn down the volume first."
                        else -> if (devices.isEmpty()) "Connect a USB audio device and try again." else
                            "Select a DAC for direct 16-bit PCM. Turn down your DAC first. Android volume may be bypassed. USB volume starts at 5%."
                    })
                    devices.forEach { device ->
                        TextButton(onClick = {
                            confirm = null
                            if (usb?.hasPermission(device) == true) select(mode, device)
                            else {
                                pending = device
                                message = "Waiting for USB permission"
                                val intent = Intent(action).setPackage(context.packageName)
                                val result = PendingIntent.getBroadcast(context, device.deviceId, intent,
                                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT)
                                try { usb?.requestPermission(device, result) } catch (_: RuntimeException) {
                                    pending = null
                                    message = "Could not request USB permission. Reconnect the DAC and try again."
                                }
                            }
                        }) { Text(device.productName ?: device.deviceName) }
                    }
                }
            },
            confirmButton = { if (mode != OutputMode.Usb) TextButton({ select(mode) }) { Text("Use for this session") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } },
        )
    }
}
