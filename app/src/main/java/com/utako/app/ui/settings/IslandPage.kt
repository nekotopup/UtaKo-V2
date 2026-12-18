package com.utako.app.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.IslandCardPart
import com.utako.app.data.IslandContent
import com.utako.app.data.Settings
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.theme.SakugaSwitch as Switch

/**
 * Dynamic Island and widget, like Auvalys: the song over other apps, what its pill and card show,
 * and a row to add the home screen widget. The overlay permission is asked for before the island turns on.
 */
@Composable
fun IslandPage(settings: Settings, onBack: () -> Unit, bottomInset: Dp) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val island by settings.island.collectAsStateWithLifecycle()
    val content by settings.islandContent.collectAsStateWithLifecycle()
    val cardParts by settings.islandCardParts.collectAsStateWithLifecycle()
    var pending by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (pending) {
            settings.setIsland(AndroidSettings.canDrawOverlays(context))
            error = if (AndroidSettings.canDrawOverlays(context)) null else "Izin belum diberikan. Dynamic Island tetap mati."
        }
        pending = false
    }
    DisposableEffect(lifecycle, settings) {
        fun recheck() { if (!AndroidSettings.canDrawOverlays(context)) settings.setIsland(false) }
        recheck()
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) recheck() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Dynamic Island", onBack = onBack) }
        item {
            Group("") {
                Item(
                    "Dynamic Island",
                    "Your song stays on top of other apps",
                    onClick = {
                        if (island) settings.setIsland(false)
                        else if (AndroidSettings.canDrawOverlays(context)) settings.setIsland(true)
                        else {
                            pending = true
                            try {
                                permission.launch(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")))
                            } catch (_: ActivityNotFoundException) {
                                pending = false
                                error = "Android's overlay permission settings are unavailable."
                            } catch (_: SecurityException) {
                                pending = false
                                error = "Android blocked the permission request."
                            }
                        }
                    },
                    role = androidx.compose.ui.semantics.Role.Switch,
                ) { Switch(island, null, colors = switchColors()) }
                error?.let { Item("Permission", it) }
                Item("Izin Android", subtitle = if (AndroidSettings.canDrawOverlays(context)) "Diberikan" else "Belum diberikan") { }
            }
        }
        if (island) item {
            Group("Kapsul") {
                Item("Isi", "What the pill shows beside the cover", below = true) {
                    Segments(IslandContent.entries.map { it.label }, content.ordinal, Modifier.fillMaxWidth(), fill = true) {
                        settings.setIslandContent(IslandContent.entries[it])
                    }
                }
            }
        }
        if (island) item {
            Group("Kartu") {
                Item("Yang tampil", "What the expanded card shows", below = true) {
                    for (part in IslandCardPart.entries) {
                        val on = part.name in cardParts
                        Item(part.label, null, onClick = { settings.setIslandCardPart(part.name, !on) }, role = androidx.compose.ui.semantics.Role.Switch) {
                            Switch(on, null, colors = switchColors())
                        }
                    }
                }
            }
        }
        item {
            Group("Widget") {
                Item("Tambah widget", "Put the song on your home screen", onClick = {
                    try {
                        context.startActivity(Intent("android.appwidget.action.APPWIDGET_PICK").apply {
                            putExtra("android.appwidget.extra.APPWIDGET_ID", 0)
                        })
                    } catch (_: ActivityNotFoundException) {
                        // some launchers skip the picker
                        context.startActivity(Intent(Intent.ACTION_CREATE_SHORTCUT))
                    }
                })
            }
        }
    }
}