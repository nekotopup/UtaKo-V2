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
import com.utako.app.data.Settings

@Composable
fun LockScreenLyricsSettings(settings: Settings) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val enabled by settings.lockScreenLyrics.collectAsStateWithLifecycle()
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
        Item("Device limitations", "Optional Display over other apps access. Android or your phone maker may hide the overlay; it does not replace or change the system lock screen, clock, wallpaper, or player. Its position may differ by device. No accessibility or unlock access is used.")
        error?.let { Item("Permission", it) }
    }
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
