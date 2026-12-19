package com.utako.app.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
    val pillWidth by settings.islandPillWidth.collectAsStateWithLifecycle()
    val pillHeight by settings.islandPillHeight.collectAsStateWithLifecycle()
    val pillCorner by settings.islandPillCorner.collectAsStateWithLifecycle()
    val docked by settings.islandDocked.collectAsStateWithLifecycle()
    val cardWidth by settings.islandCardWidth.collectAsStateWithLifecycle()
    val cardCorner by settings.islandCardCorner.collectAsStateWithLifecycle()
    val drop by settings.islandDrop.collectAsStateWithLifecycle()
    val scale by settings.islandScale.collectAsStateWithLifecycle()
    val tap by settings.islandTap.collectAsStateWithLifecycle()
    val hold by settings.islandHold.collectAsStateWithLifecycle()
    val stay by settings.islandStay.collectAsStateWithLifecycle()
    val haptics by settings.islandHaptics.collectAsStateWithLifecycle()
    val showLandscape by settings.islandShowLandscape.collectAsStateWithLifecycle()
    val showFullscreen by settings.islandShowFullscreen.collectAsStateWithLifecycle()
    var pending by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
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
        if (island) item { IslandPreview(pillWidth, pillHeight, pillCorner, cardWidth, cardCorner, content, docked, drop, scale) }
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
        if (island) {
            item {
                Group("Kapsul · Isi") {
                    Item("Isi kapsul", "What the small pill shows beside the cover.", below = true) {
                        Segments(IslandContent.entries.map { it.label }, content.ordinal, Modifier.fillMaxWidth(), fill = true) {
                            settings.setIslandContent(IslandContent.entries[it])
                        }
                    }
                }
            }
            item {
                Group("Kapsul · Ukuran") {
                    Item("Lebar", "${pillWidth} dp", below = true) {
                        Slider(pillWidth.toFloat(), { settings.setIslandPillWidth(it.toInt()) }, Modifier.fillMaxWidth(), valueRange = 160f..360f, steps = 19,
                            onValueChangeFinished = { settings.setIslandPillWidth(pillWidth) })
                    }
                    Item("Tinggi", "${pillHeight} dp", below = true) {
                        Slider(pillHeight.toFloat(), { settings.setIslandPillHeight(it.toInt()) }, Modifier.fillMaxWidth(), valueRange = 28f..56f, steps = 13,
                            onValueChangeFinished = { settings.setIslandPillHeight(pillHeight) })
                    }
                    Item("Sudut", "${pillCorner} dp", below = true) {
                        Slider(pillCorner.toFloat(), { settings.setIslandPillCorner(it.toInt()) }, Modifier.fillMaxWidth(), valueRange = 4f..28f, steps = 11,
                            onValueChangeFinished = { settings.setIslandPillCorner(pillCorner) })
                    }
                    SwitchItem("Menyatu dengan tepi atas", "Melingkari kamera depan.", docked, settings::setIslandDocked)
                }
            }
            item {
                Group("Kartu · Bentuk") {
                    Item("Lebar", "${cardWidth} dp", below = true) {
                        Slider(cardWidth.toFloat(), { settings.setIslandCardWidth(it.toInt()) }, Modifier.fillMaxWidth(), valueRange = 240f..400f, steps = 15,
                            onValueChangeFinished = { settings.setIslandCardWidth(cardWidth) })
                    }
                    Item("Sudut", "${cardCorner} dp", below = true) {
                        Slider(cardCorner.toFloat(), { settings.setIslandCardCorner(it.toInt()) }, Modifier.fillMaxWidth(), valueRange = 8f..32f, steps = 11,
                            onValueChangeFinished = { settings.setIslandCardCorner(cardCorner) })
                    }
                }
            }
            item {
                Group("Kartu · Yang tampil") {
                    for (part in IslandCardPart.entries) {
                        val on = part.name in cardParts
                        Item(part.label, null, onClick = { settings.setIslandCardPart(part.name, !on) }, role = androidx.compose.ui.semantics.Role.Switch) {
                            Switch(on, null, colors = switchColors())
                        }
                    }
                }
            }
            item {
                Group("Letak dan ukuran") {
                    Item("Jarak dari atas", "${drop} dp", below = true) {
                        Slider(drop.toFloat(), { settings.setIslandDrop(it.toInt()) }, Modifier.fillMaxWidth(), valueRange = 0f..48f, steps = 11,
                            onValueChangeFinished = { settings.setIslandDrop(drop) })
                    }
                    Item("Ukuran", "${(scale * 100).toInt()}%", below = true) {
                        Slider(scale, { settings.setIslandScale(it) }, Modifier.fillMaxWidth(), valueRange = 0.7f..1.3f, steps = 11,
                            onValueChangeFinished = { settings.setIslandScale(scale) })
                    }
                    Item("Kembali ke tengah", "Reset posisi.", onClick = { settings.setIslandDrop(8); settings.setIslandScale(1f) })
                }
            }
            item {
                Group("Sentuhan · Ketuk dan tahan") {
                    Item("Ketuk", "What a tap does.", below = true) {
                        Segments(listOf("Buka kartu", "Putar/jeda", "Lagu berikutnya"),
                            listOf("expand", "play", "next").indexOf(tap).coerceAtLeast(0), Modifier.fillMaxWidth(), fill = true) {
                            settings.setIslandTap(listOf("expand", "play", "next")[it])
                        }
                    }
                    Item("Tahan", "What a hold does.", below = true) {
                        Segments(listOf("Tutup", "Suka", "Tidak suka"),
                            listOf("close", "like", "dislike").indexOf(hold).coerceAtLeast(0), Modifier.fillMaxWidth(), fill = true) {
                            settings.setIslandHold(listOf("close", "like", "dislike")[it])
                        }
                    }
                    Item("Tutup otomatis setelah", if (stay == 0) "Jangan" else "$stay detik", below = true) {
                        Segments(listOf("Jangan", "3", "5", "10"),
                            listOf(0, 3, 5, 10).indexOf(stay).coerceAtLeast(0), Modifier.fillMaxWidth(), fill = true) {
                            settings.setIslandStay(listOf(0, 3, 5, 10)[it])
                        }
                    }
                    SwitchItem("Getar saat disentuh", "Small vibration on tap and hold.", haptics, settings::setIslandHaptics)
                }
            }
            item {
                Group("Sentuhan · Tampil saat") {
                    SwitchItem("Layar miring", "Show the island in landscape.", showLandscape, settings::setIslandShowLandscape)
                    SwitchItem("Layar penuh", "Show the island in full screen.", showFullscreen, settings::setIslandShowFullscreen)
                }
            }
            item {
                Group("Atur") {
                    Item("Atur ulang Dynamic Island", "Back to the default size, position and touch.", onClick = { confirmReset = true })
                }
            }
        }
        item {
            Group("Widget") {
                Item("Tambah widget", "Put the song, cover and controls on your home screen.", onClick = {
                    try {
                        context.startActivity(Intent("android.appwidget.action.APPWIDGET_PICK").apply {
                            putExtra("android.appwidget.extra.APPWIDGET_ID", 0)
                        })
                    } catch (_: ActivityNotFoundException) {
                        context.startActivity(Intent(Intent.ACTION_CREATE_SHORTCUT))
                    }
                })
            }
        }
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("Atur ulang Dynamic Island?") },
        text = { Text("Size, position, touch and card settings go back to default. The island stays on.") },
        confirmButton = {
            TextButton({
                settings.setIslandPillWidth(180); settings.setIslandPillHeight(36); settings.setIslandPillCorner(18)
                settings.setIslandDocked(false); settings.setIslandCardWidth(344); settings.setIslandCardCorner(24)
                settings.setIslandDrop(8); settings.setIslandScale(1f)
                settings.setIslandTap("expand"); settings.setIslandHold("close"); settings.setIslandStay(5)
                settings.setIslandHaptics(true); settings.setIslandShowLandscape(true); settings.setIslandShowFullscreen(true)
                confirmReset = false
            }) { Text("Atur ulang") }
        },
        dismissButton = { TextButton({ confirmReset = false }) { Text("Batal") } },
    )
}

/** A small preview of the pill and card, like Auvalys shows at the top of its island page. */
@Composable
private fun IslandPreview(
    pillWidth: Int, pillHeight: Int, pillCorner: Int, cardWidth: Int, cardCorner: Int,
    content: IslandContent, docked: Boolean, drop: Int, scale: Float,
) {
    val scheme = MaterialTheme.colorScheme
    val glass = androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFF1B1C22), Color(0xFF060607), Color.Black))
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
    ) {
        // pill preview
        Box(
            Modifier
                .padding(top = (drop * scale).dp)
                .size((pillWidth * scale).dp, (pillHeight * scale).dp)
                .clip(RoundedCornerShape((pillCorner * scale).dp))
                .background(glass),
            Alignment.Center,
        ) {
            Row(Modifier.fillMaxSize().padding(horizontal = (5 * scale).dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy((7 * scale).dp)) {
                Box(Modifier.size(((pillHeight - 8) * scale).dp).clip(RoundedCornerShape((8 * scale).dp)).background(scheme.primary.copy(alpha = .85f)))
                when (content) {
                    IslandContent.COVER -> Unit
                    IslandContent.TEXT -> Text("Song title", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Color.White, maxLines = 1)
                    IslandContent.BARS -> Row(Modifier.weight(1f), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End, verticalAlignment = Alignment.Bottom) {
                        repeat(4) { i -> Box(Modifier.padding(horizontal = 1.dp).size(width = (2.5 * scale).dp, height = ((5 + (i % 3) * 3 + 3) * scale).dp).background(scheme.primary)) }
                    }
                }
                if (content == IslandContent.COVER) androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            }
        }
        // card preview
        Column(
            Modifier
                .size((cardWidth * scale).dp, (150 * scale).dp)
                .clip(RoundedCornerShape((cardCorner * scale).dp))
                .background(glass)
                .padding((14 * scale).dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy((11 * scale).dp)) {
                Box(Modifier.size((54 * scale).dp).clip(RoundedCornerShape((11 * scale).dp)).background(scheme.primary.copy(alpha = .85f)))
                Column(Modifier.weight(1f)) {
                    Text("Song title", style = MaterialTheme.typography.bodyMedium, color = Color.White, maxLines = 1)
                    Text("Artist", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .62f), maxLines = 1)
                }
            }
            androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth().height((4 * scale).dp).clip(CircleShape).background(Color.White.copy(alpha = .18f))) {
                Box(Modifier.fillMaxWidth(.48f).height((4 * scale).dp).clip(CircleShape).background(scheme.primary))
            }
            androidx.compose.foundation.layout.Spacer(Modifier.height((10 * scale).dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size((30 * scale).dp).clip(CircleShape).background(Color.White.copy(alpha = .1f)))
                androidx.compose.foundation.layout.Spacer(Modifier.width((26 * scale).dp))
                Box(Modifier.size((38 * scale).dp).clip(CircleShape).background(scheme.primary))
                androidx.compose.foundation.layout.Spacer(Modifier.width((26 * scale).dp))
                Box(Modifier.size((30 * scale).dp).clip(CircleShape).background(Color.White.copy(alpha = .1f)))
            }
        }
        if (docked) Text("Melingkari kamera depan", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
    }
}
