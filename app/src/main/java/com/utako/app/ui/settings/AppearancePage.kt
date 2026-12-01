package com.utako.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.AppFont
import com.utako.app.data.EffectLevel
import com.utako.app.data.IconStyle
import com.utako.app.data.Settings
import com.utako.app.data.ThemeMode
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.theme.AccentChoice
import com.utako.app.ui.theme.LocalIconStyle
import com.utako.app.ui.theme.LocalLiquidGlass
import com.utako.app.ui.theme.accentFor
import com.utako.app.ui.theme.appTypography
import com.utako.app.ui.theme.darkColors
import com.utako.app.ui.theme.isDark
import com.utako.app.ui.theme.lightColors
import com.utako.app.ui.theme.liquidSurface
import com.utako.app.ui.theme.onAccent
import com.utako.app.ui.theme.themeGlowAlpha
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.roundToInt

private val CardShape = RoundedCornerShape(22.dp)
private val TileShape = RoundedCornerShape(14.dp)

@Composable
internal fun AppearancePage(settings: Settings, onBack: () -> Unit, bottomInset: Dp, extra: @Composable () -> Unit = {}) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val theme by settings.theme.collectAsStateWithLifecycle()
    val black by settings.pureBlack.collectAsStateWithLifecycle()
    val accent by settings.accent.collectAsStateWithLifecycle()
    val customColor by settings.accentColor.collectAsStateWithLifecycle()
    val glass by settings.liquidGlass.collectAsStateWithLifecycle()
    val lens by settings.glassLens.collectAsStateWithLifecycle()
    val blur by settings.glassBlur.collectAsStateWithLifecycle()
    val glow by settings.themeGlow.collectAsStateWithLifecycle()
    val icons by settings.iconStyle.collectAsStateWithLifecycle()
    val font by settings.appFont.collectAsStateWithLifecycle()
    val weight by settings.fontWeight.collectAsStateWithLifecycle()
    var pickAccent by rememberSaveable { mutableStateOf(false) }
    var launcher by remember { mutableStateOf(currentLauncherIcon(context)) }
    var launcherError by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, "Back") }
            Text("Theme & colours", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleLarge)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = bottomInset + 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { ThemePreview() }
            item {
                AppearanceCard("Colours") {
                    Text("Theme mode", style = MaterialTheme.typography.bodyMedium)
                    val labels = listOf("Phone", "Light", "Dark", "Pure black")
                    val selected = if (theme == ThemeMode.DARK && black) 3 else theme.ordinal
                    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        labels.forEachIndexed { i, label ->
                            val color = listOf(scheme.surfaceContainerHigh, lightColors.background, darkColors.background, Color.Black)[i]
                            Box(
                                Modifier.size(48.dp).clip(CircleShape).background(color).choiceBorder(selected == i, CircleShape)
                                    .selectable(selected == i, role = Role.RadioButton) {
                                        settings.setPureBlack(i == 3)
                                        settings.setTheme(ThemeMode.entries[i.coerceAtMost(2)])
                                    }.semantics { contentDescription = label },
                                Alignment.Center,
                            ) { if (i == 0) Icon(Icons.Repeat, null, Modifier.size(22.dp), tint = scheme.onSurface) }
                        }
                    }
                    Text("Colour palette · ${AccentChoice.of(accent).label}", style = MaterialTheme.typography.bodyMedium)
                    Row(Modifier.selectableGroup().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(10.dp)) {
                        val options = listOf(AccentChoice.CUSTOM) + AccentChoice.entries.filter {
                            it != AccentChoice.CUSTOM && (it != AccentChoice.PHONE || android.os.Build.VERSION.SDK_INT >= 31)
                        }
                        options.forEach { choice ->
                            val swatch = remember(choice, customColor, context) { accentFor(choice, customColor, context) }
                            val selectedAccent = accent == choice.name
                            Column(
                                Modifier.size(50.dp).clip(TileShape).choiceBorder(selectedAccent, TileShape)
                                    .then(if (choice == AccentChoice.CUSTOM) Modifier.clickable(role = Role.Button) { pickAccent = true }
                                    else Modifier.selectable(selectedAccent, role = Role.RadioButton) { settings.setAccent(choice.name, customColor) })
                                    .semantics { contentDescription = if (choice == AccentChoice.CUSTOM) "Custom accent colour" else choice.label },
                            ) {
                                if (choice == AccentChoice.CUSTOM) {
                                    Box(Modifier.fillMaxSize().background(swatch.dark), Alignment.Center) {
                                        Icon(Icons.Palette, null, Modifier.size(22.dp), tint = onAccent(swatch.dark))
                                    }
                                } else {
                                    Box(Modifier.fillMaxWidth().weight(1f).background(swatch.light))
                                    Row(Modifier.fillMaxWidth().weight(1f)) {
                                        Box(Modifier.weight(1f).height(25.dp).background(swatch.dark))
                                        Box(Modifier.weight(1f).height(25.dp).background(swatch.dark.copy(alpha = .38f)))
                                    }
                                }
                            }
                        }
                    }
                    AppearanceSwitch("Liquid Glass", "Translucent bars and playback controls.", glass, settings::setLiquidGlass)
                    AppearanceSwitch("Glass lens effect", "Glossy rim and highlights on glass surfaces.", lens, settings::setGlassLens, enabled = glass)
                    Text("Glass blur effect", style = MaterialTheme.typography.bodyMedium)
                    OptionRow(listOf("Mati", "Lembut", "Kuat"), blur.ordinal, enabled = glass) { settings.setGlassBlur(EffectLevel.entries[it]) }
                    Text(if (glass) "Uses a tinted fallback on devices without backdrop blur." else "Turn on Liquid Glass to adjust its lens and blur.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    Text("Icon style", style = MaterialTheme.typography.bodyMedium)
                    OptionRow(IconStyle.entries.map { it.label }, icons.ordinal, preview = { i ->
                        CompositionLocalProvider(LocalIconStyle provides IconStyle.entries[i]) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Home, null, Modifier.size(19.dp), tint = scheme.onSurface)
                                Icon(Icons.Search, null, Modifier.size(19.dp), tint = scheme.onSurface)
                                Icon(Icons.Play, null, Modifier.size(19.dp), tint = scheme.onSurface)
                            }
                        }
                    }) { settings.setIconStyle(IconStyle.entries[it]) }
                    Text("App icon", style = MaterialTheme.typography.bodyMedium)
                    OptionRow(LauncherIcon.entries.map { it.label }, launcher.ordinal, preview = { i ->
                        Image(painterResource(LauncherIcon.entries[i].preview), null, Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)))
                    }) { i ->
                        launcherError = !setLauncherIcon(context, LauncherIcon.entries[i])
                        launcher = currentLauncherIcon(context)
                    }
                    Text(if (launcherError) "Could not change the app icon." else "Your launcher may take a moment to refresh.", style = MaterialTheme.typography.bodySmall, color = if (launcherError) scheme.error else scheme.onSurfaceVariant)
                }
            }
            item {
                AppearanceCard("Shading effect") {
                    val dark = isDark()
                    OptionRow(EffectLevel.entries.map { it.label }, glow.ordinal, preview = { i ->
                        val alpha = themeGlowAlpha(EffectLevel.entries[i], dark)
                        ListPreview(Modifier.fillMaxWidth().aspectRatio(.68f).clip(TileShape).background(scheme.background), alpha)
                    }) { settings.setThemeGlow(EffectLevel.entries[it]) }
                }
            }
            item {
                AppearanceCard("Font") {
                    Text("Utako", style = MaterialTheme.typography.headlineMedium)
                    Text("Your favourite music, your way.\nAa Bb Cc 0123456789", style = MaterialTheme.typography.bodyLarge)
                    OptionRow(AppFont.entries.map { it.label }, font.ordinal, labelStyle = { appTypography(AppFont.entries[it], 0).labelMedium }) {
                        settings.setAppFont(AppFont.entries[it])
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Weight")
                        Text(if (weight == 0) "Default" else if (weight > 0) "+$weight" else "$weight", color = scheme.onSurfaceVariant)
                    }
                    var draft by remember(weight) { mutableStateOf(weight.toFloat()) }
                    val adjustable = font != AppFont.ROUNDED
                    Slider(draft, { draft = it }, Modifier.semantics { contentDescription = "Font weight" }, enabled = adjustable,
                        valueRange = -200f..200f, steps = 3, onValueChangeFinished = { settings.setFontWeight(draft.roundToInt()) })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Thin", style = MaterialTheme.typography.bodySmall)
                        Text("Bold", style = MaterialTheme.typography.bodySmall)
                    }
                    if (!adjustable) Text("Rounded has a fixed weight.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    OutlinedButton(
                        onClick = { settings.setAppFont(AppFont.DEFAULT); settings.setFontWeight(0) },
                        modifier = Modifier.fillMaxWidth(), enabled = font != AppFont.DEFAULT || weight != 0,
                    ) { Text("Reset font") }
                }
            }
            item { extra() }
        }
    }
    if (pickAccent) AccentPicker(accent, customColor, { choice, color -> settings.setAccent(choice, color); pickAccent = false }, { pickAccent = false })
}

@Composable
private fun AppearanceCard(title: String, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(CardShape).background(scheme.surface).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun AppearanceSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange, Modifier.semantics { contentDescription = title }, enabled = enabled, colors = switchColors())
    }
}

@Composable
private fun Modifier.choiceBorder(selected: Boolean, shape: androidx.compose.ui.graphics.Shape): Modifier =
    border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline, shape)

@Composable
private fun OptionRow(
    labels: List<String>, selected: Int, enabled: Boolean = true, preview: (@Composable (Int) -> Unit)? = null,
    labelStyle: (@Composable (Int) -> androidx.compose.ui.text.TextStyle)? = null, onSelect: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            val on = selected == i
            Column(
                Modifier.weight(1f).clip(TileShape).background(if (on) scheme.surfaceContainerHigh else scheme.surface)
                    .choiceBorder(on, TileShape).heightIn(min = 48.dp).selectable(on, enabled = enabled, role = Role.RadioButton) { onSelect(i) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                preview?.invoke(i)
                Text(label, textAlign = TextAlign.Center, style = labelStyle?.invoke(i) ?: MaterialTheme.typography.labelMedium,
                    color = if (enabled) scheme.onSurface else scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ThemePreview() {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(24.dp)
    val glass = LocalLiquidGlass.current
    val backdrop = rememberLayerBackdrop()
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), Alignment.Center) {
        Box(Modifier.size(128.dp, 226.dp).clip(shape).background(scheme.background).border(1.dp, scheme.outline, shape)) {
            Canvas(Modifier.fillMaxSize().then(if (glass) Modifier.layerBackdrop(backdrop) else Modifier)) {
                val w = size.width
                val h = size.height
                drawRect(scheme.surface, size = Size(w, h * .2f))
                drawCircle(scheme.primary, w * .05f, Offset(w * .11f, h * .10f))
                drawCircle(scheme.onSurfaceVariant, w * .05f, Offset(w * .89f, h * .10f))
                val radius = CornerRadius(5.dp.toPx())
                drawRoundRect(scheme.primary, Offset(w * .055f, h * .23f), Size(w * .89f, h * .24f), radius)
                repeat(2) { i ->
                    drawRoundRect(scheme.surfaceContainerHigh, Offset(w * (.055f + i * .46f), h * .49f), Size(w * .43f, h * .29f), radius)
                }
                drawRoundRect(scheme.primary.copy(alpha = .44f), Offset(w * .05f, h * .83f), Size(w * .38f, h * .12f), radius)
            }
            Box(Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().height(25.dp)
                .then(if (glass) Modifier.liquidSurface(CircleShape, backdrop) else Modifier.background(scheme.surfaceContainerHigh, CircleShape)), Alignment.Center) {
                Icon(Icons.Play, null, Modifier.size(17.dp), tint = scheme.onSurface)
            }
        }
    }
}

@Composable
private fun ListPreview(modifier: Modifier, glow: Float) {
    val scheme = MaterialTheme.colorScheme
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val radius = CornerRadius(3.dp.toPx())
        if (glow > 0f) drawRect(Brush.verticalGradient(listOf(scheme.primary.copy(alpha = glow), Color.Transparent), endY = h * .65f))
        drawRoundRect(scheme.onSurface.copy(alpha = .78f), Offset(w * .12f, h * .10f), Size(w * .42f, h * .045f), radius)
        repeat(4) { i ->
            val y = h * (.22f + .17f * i)
            drawRoundRect(scheme.surfaceContainerHigh, Offset(w * .12f, y), Size(w * .20f, h * .12f), radius)
            drawRoundRect(scheme.onSurfaceVariant, Offset(w * .38f, y + h * .025f), Size(w * (.45f - i * .04f), h * .03f), radius)
            drawRoundRect(scheme.onSurfaceVariant.copy(alpha = .5f), Offset(w * .38f, y + h * .071f), Size(w * .27f, h * .025f), radius)
        }
    }
}
