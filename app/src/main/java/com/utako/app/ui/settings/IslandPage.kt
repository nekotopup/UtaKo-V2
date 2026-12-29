package com.utako.app.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.utako.app.MusicApp
import com.utako.app.island.ButtonStyle
import com.utako.app.island.CardLayout
import com.utako.app.island.CoverShape
import com.utako.app.island.EqColor
import com.utako.app.island.EqStyle
import com.utako.app.island.GlowColor
import com.utako.app.island.IslandConfig
import com.utako.app.island.IslandPrefs
import com.utako.app.island.IslandStyle
import com.utako.app.island.LongPressAction
import com.utako.app.island.PillContent
import com.utako.app.island.PositionMode
import com.utako.app.island.TapAction
import com.utako.app.ui.components.ScreenHeader
import kotlin.math.roundToInt

private fun label(e: Enum<*>): String = e.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

private fun presetConfig(style: IslandStyle, base: IslandConfig): IslandConfig {
    val d = IslandConfig()
    val reset = base.copy(
        style = d.style, opacity = d.opacity, glow = d.glow, glowIntensity = d.glowIntensity, glowTint = d.glowTint, eqTint = d.eqTint,
        equalizer = d.equalizer, customTop = d.customTop, customBottom = d.customBottom, textColor = d.textColor, accentColor = d.accentColor,
        borderWidth = d.borderWidth, borderColor = d.borderColor, coverBlur = d.coverBlur, shine = d.shine,
    )
    return when (style) {
        IslandStyle.CLASSIC -> reset
        IslandStyle.GLASS -> reset.copy(style = IslandStyle.GLASS, glowIntensity = 35f, glowTint = GlowColor.WHITE, eqTint = EqColor.WHITE, opacity = 96f)
        IslandStyle.COVER -> reset.copy(style = IslandStyle.COVER, glowIntensity = 100f, glowTint = GlowColor.COVER, eqTint = EqColor.WHITE, equalizer = EqStyle.WAVE)
        IslandStyle.LIGHT -> reset.copy(glow = false)
        IslandStyle.LIQUID -> reset.copy(style = IslandStyle.LIQUID, glow = false, glowIntensity = 45f, glowTint = GlowColor.COVER, eqTint = EqColor.WHITE, coverBlur = 70f, shine = 85f)
        IslandStyle.CUSTOM -> reset.copy(style = IslandStyle.CUSTOM, customTop = 0xFF0A0F1C.toInt(), customBottom = 0xFF05070D.toInt(), accentColor = 0xFF22E6FF.toInt(), borderWidth = 1f, borderColor = 0xFF22E6FF.toInt(), glowIntensity = 80f, glowTint = GlowColor.WHITE, equalizer = EqStyle.WAVE, shine = 40f)
    }
}

@Composable
fun IslandSettingsPage(onBack: () -> Unit, bottomInset: Dp) {
    val context = LocalContext.current
    val prefs = remember(context) { (context.applicationContext as MusicApp).container.prefs }
    var cfg by remember(prefs) { mutableStateOf(IslandPrefs.read(prefs)) }
    var granted by remember { mutableStateOf(AndroidSettings.canDrawOverlays(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, context) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = AndroidSettings.canDrawOverlays(context)
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    fun update(c: IslandConfig) {
        cfg = c
        IslandPrefs.save(prefs, c)
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader("Dynamic Island", onBack = onBack) }
        item {
            Group("Dynamic Island") {
                SwitchItem("Show Dynamic Island", "Keep music in view in other apps", cfg.enabled) { update(cfg.copy(enabled = it)) }
                Item("Display over other apps", if (granted) "Allowed" else "Not allowed yet. Tap to allow.", onClick = {
                    runCatching {
                        context.startActivity(Intent(AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure { _ -> }
                })
            }
            if (!granted) Text("Without this permission the island can't show over other apps.", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Group("Presets") {
                Item("Look", "Tap to apply", below = true) {
                    val styles = listOf(IslandStyle.CLASSIC, IslandStyle.GLASS, IslandStyle.COVER, IslandStyle.LIGHT, IslandStyle.LIQUID, IslandStyle.CUSTOM)
                    Segments(styles.map { label(it) }, styles.indexOf(cfg.style), Modifier.fillMaxWidth(), fill = true) { update(presetConfig(styles[it], cfg)) }
                }
            }
        }
        item {
            Group("Look") {
                Item("Glow", "Soft halo around the island", below = true) {
                    Segments(listOf("Off", "On"), if (cfg.glow) 1 else 0, Modifier.fillMaxWidth(), fill = true) { update(cfg.copy(glow = it == 1)) }
                }
                Item("Pill content", "What the small pill shows", below = true) {
                    Segments(PillContent.entries.map { label(it) }, cfg.content.ordinal, Modifier.fillMaxWidth(), fill = true) { update(cfg.copy(content = PillContent.entries[it])) }
                }
                Item("Equalizer", below = true) {
                    Segments(EqStyle.entries.map { label(it) }, cfg.equalizer.ordinal, Modifier.fillMaxWidth(), fill = true) { update(cfg.copy(equalizer = EqStyle.entries[it])) }
                }
                Item("Cover shape", below = true) {
                    Segments(CoverShape.entries.map { label(it) }, cfg.shape.ordinal, Modifier.fillMaxWidth(), fill = true) { update(cfg.copy(shape = CoverShape.entries[it])) }
                }
                SwitchItem("Spinning cover", "The cover turns while the song plays", cfg.spin) { update(cfg.copy(spin = it)) }
            }
        }
        item {
            Group("Size & position") {
                Slide("Opacity", "${cfg.opacity.roundToInt()}%", cfg.opacity, 30f..100f, { cfg = cfg.copy(opacity = it) }) { IslandPrefs.save(prefs, cfg) }
                Slide("Pill width", "${cfg.pillWidth.roundToInt()} dp", cfg.pillWidth, 120f..280f, { cfg = cfg.copy(pillWidth = it) }) { IslandPrefs.save(prefs, cfg) }
                Slide("Pill height", "${cfg.pillHeight.roundToInt()} dp", cfg.pillHeight, 28f..60f, { cfg = cfg.copy(pillHeight = it) }) { IslandPrefs.save(prefs, cfg) }
                Slide("Card width", "${cfg.cardWidth.roundToInt()} dp", cfg.cardWidth, 240f..460f, { cfg = cfg.copy(cardWidth = it) }) { IslandPrefs.save(prefs, cfg) }
                Slide("Distance from top", "${cfg.distance.roundToInt()} dp", cfg.distance, 0f..120f, { cfg = cfg.copy(distance = it) }) { IslandPrefs.save(prefs, cfg) }
                Item("Position", "Floating or attached under the camera", below = true) {
                    Segments(PositionMode.entries.map { label(it) }, cfg.mode.ordinal, Modifier.fillMaxWidth(), fill = true) { update(cfg.copy(mode = PositionMode.entries[it])) }
                }
                SwitchItem("Fit to front camera", "Line the pill up with the camera cut-out", cfg.fitCamera) { update(cfg.copy(fitCamera = it)) }
            }
        }
        item {
            Group("Expanded card") {
                Item("Layout", below = true) {
                    Segments(CardLayout.entries.map { label(it) }, cfg.layout.ordinal, Modifier.fillMaxWidth(), fill = true) { update(cfg.copy(layout = CardLayout.entries[it])) }
                }
                SwitchItem("Show artist", "Artist under the song title", cfg.showArtist) { update(cfg.copy(showArtist = it)) }
                SwitchItem("Show progress", "Seek bar and time", cfg.showProgress) { update(cfg.copy(showProgress = it)) }
                SwitchItem("Show lyrics", "Current sung line, and lyric page in the card", cfg.showLyrics) { update(cfg.copy(showLyrics = it)) }
                SwitchItem("Show buttons", "Previous, play/pause and next", cfg.showButtons) { update(cfg.copy(showButtons = it)) }
                Item("Button style", below = true) {
                    Segments(ButtonStyle.entries.map { label(it) }, cfg.buttons.ordinal, Modifier.fillMaxWidth(), fill = true) { update(cfg.copy(buttons = ButtonStyle.entries[it])) }
                }
                Slide("Auto close", if (cfg.autoClose <= 0f) "Off" else "${cfg.autoClose.roundToInt()} s", cfg.autoClose, 0f..15f, { cfg = cfg.copy(autoClose = it) }) { IslandPrefs.save(prefs, cfg) }
            }
        }
        item {
            Group("Gestures") {
                Item("Tap the pill", below = true) {
                    Segments(TapAction.entries.map { label(it) }, cfg.tap.ordinal, Modifier.fillMaxWidth(), fill = true) { update(cfg.copy(tap = TapAction.entries[it])) }
                }
                Item("Hold the pill", below = true) {
                    Segments(LongPressAction.entries.map { label(it) }, cfg.longPress.ordinal, Modifier.fillMaxWidth(), fill = true) { update(cfg.copy(longPress = LongPressAction.entries[it])) }
                }
                SwitchItem("Haptics", "Short vibration on taps", cfg.haptics) { update(cfg.copy(haptics = it)) }
            }
        }
        item {
            Group("") {
                Item("Reset Dynamic Island", "Back to the default look and position", onClick = { update(IslandConfig()) })
            }
        }
    }
}
