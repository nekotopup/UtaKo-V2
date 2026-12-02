package com.utako.app.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Slider
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.semantics.contentDescription
import com.utako.app.data.Settings

@Composable
fun LockScreenLyricsSettings(settings: Settings) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val enabled by settings.lockScreenLyrics.collectAsStateWithLifecycle()
    val fullScreen by settings.lockLyricsFullScreen.collectAsStateWithLifecycle()
    val size by settings.lockLyricsSize.collectAsStateWithLifecycle()
    val spacing by settings.lockLyricsSpacing.collectAsStateWithLifecycle()
    val centered by settings.lockLyricsCentered.collectAsStateWithLifecycle()
    val motion by settings.lockLyricsMotion.collectAsStateWithLifecycle()
    val blur by settings.lockLyricsBlur.collectAsStateWithLifecycle()
    var explainFullScreen by rememberSaveable { mutableStateOf(false) }
    var explain by rememberSaveable { mutableStateOf(false) }
    var pending by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val granted = AndroidSettings.canDrawOverlays(context)
        if (pending) {
            settings.setLockScreenLyrics(granted)
            error = if (granted) null else "Permission not granted. Lock screen lyrics stay off."
        }
        pending = false
    }
    DisposableEffect(lifecycle, settings) {
        fun recheck() {
            if (!AndroidSettings.canDrawOverlays(context)) settings.setLockScreenLyrics(false)
        }
        recheck()
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) recheck() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    Group("Lock screen") {
        Item(
            "Lock screen lyrics",
            "Timed lyrics while music plays and your screen is locked. Off by default; plain lyrics and radio are not shown.",
            onClick = { if (enabled) settings.setLockScreenLyrics(false) else explain = true },
            role = Role.Switch,
        ) { Switch(enabled, null, modifier = Modifier.semantics { toggleableState = ToggleableState(enabled) }, colors = switchColors()) }
        Item("Display mode", "Full screen adds cover art, scrolling lyrics and playback controls. Overlay keeps the system lock screen visible.", below = true) {
            Segments(listOf("Overlay", "Full screen"), if (fullScreen) 1 else 0, Modifier.fillMaxWidth(), fill = true) {
                if (it == 1 && !fullScreen) explainFullScreen = true else if (it == 0) settings.setLockLyricsFullScreen(false)
            }
        }
        if (fullScreen) {
            Item("Text size", "$size sp", below = true) {
                Slider(size.toFloat(), { settings.setLockLyricsSize(it.toInt()) }, valueRange = 18f..36f, steps = 17,
                    modifier = Modifier.semantics { contentDescription = "Lock screen lyrics text size" })
            }
            Item("Line spacing", "$spacing dp", below = true) {
                Slider(spacing.toFloat(), { settings.setLockLyricsSpacing(it.toInt()) }, valueRange = 4f..32f, steps = 27,
                    modifier = Modifier.semantics { contentDescription = "Lock screen lyrics line spacing" })
            }
            Item("Text alignment", below = true) {
                Segments(listOf("Start", "Center"), if (centered) 1 else 0, Modifier.fillMaxWidth(), fill = true) { settings.setLockLyricsCentered(it == 1) }
            }
            Item("Lyrics animation", "Word timing and smooth following; respects reduced motion.", onClick = { settings.setLockLyricsMotion(!motion) }, role = Role.Switch) {
                Switch(motion, null, Modifier.semantics { toggleableState = ToggleableState(motion) }, colors = switchColors())
            }
            Item("Blur effects", "Soft cover background and out-of-focus lines.", onClick = { settings.setLockLyricsBlur(!blur) }, role = Role.Switch) {
                Switch(blur, null, Modifier.semantics { toggleableState = ToggleableState(blur) }, colors = switchColors())
            }
        }
        Item("Device limitations", "Optional Display over other apps access. Full screen appears above the keyguard and can be dismissed back to it. Android or your phone maker may block automatic opening. No accessibility or unlock access is used.")
        error?.let { Item("Permission", it) }
    }
    if (explainFullScreen) AlertDialog(
        onDismissRequest = { explainFullScreen = false },
        title = { Text("Use full-screen lock lyrics?") },
        text = { Text("An optional Utako music screen will cover the system lock screen while music is playing. Anyone holding your locked phone can read lyrics, pause, skip and seek music. Close or Back returns to the system lock screen. Device authentication is unchanged; the screen does not unlock your phone. Android or your phone maker may block automatic opening.") },
        confirmButton = { TextButton({ settings.setLockLyricsFullScreen(true); explainFullScreen = false }) { Text("Use full screen") } },
        dismissButton = { TextButton({ explainFullScreen = false }) { Text("Cancel") } },
    )
    if (explain) AlertDialog(
        onDismissRequest = { explain = false },
        title = { Text("Show lyrics on the lock screen?") },
        text = { Text("Optional: allow Display over other apps in Android settings. Timed lyrics will be visible to anyone viewing your locked screen while music plays, and are removed when you unlock or turn the screen off. Android or your phone maker may block this overlay. It cannot change the system lock screen, clock, or media controls. Music works without this access; no accessibility or unlock permission is requested.") },
        confirmButton = {
            TextButton({
                explain = false
                error = null
                if (AndroidSettings.canDrawOverlays(context)) settings.setLockScreenLyrics(true)
                else {
                    settings.setLockScreenLyrics(false)
                    pending = true
                    try {
                        permission.launch(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                    } catch (_: ActivityNotFoundException) {
                        pending = false
                        error = "Android's overlay permission settings are unavailable. Lock screen lyrics stay off."
                    } catch (_: SecurityException) {
                        pending = false
                        error = "Android blocked the permission request. Lock screen lyrics stay off."
                    }
                }
            }) { Text(if (AndroidSettings.canDrawOverlays(context)) "Turn on" else "Open permission settings") }
        },
        dismissButton = { TextButton({ explain = false }) { Text("Cancel") } },
    )
}
