package com.utako.app.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.Slider
import com.utako.app.ui.theme.SakugaSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.AppFont
import com.utako.app.data.EffectLevel
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import com.utako.app.data.PlayerSliderStyle
import com.utako.app.data.Settings
import com.utako.app.data.ThemeMode
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.theme.AccentChoice
import com.utako.app.ui.theme.GlassSurface
import com.utako.app.ui.theme.LocalLiquidGlass
import com.utako.app.ui.theme.accentFor
import com.utako.app.ui.theme.appTypography
import com.utako.app.ui.theme.darkColors
import com.utako.app.ui.theme.isDark
import com.utako.app.ui.theme.lightColors
import com.utako.app.ui.theme.onAccent
import com.utako.app.ui.theme.themeGlowAlpha
import com.utako.app.ui.theme.LocalSakugaStyle
import com.utako.app.ui.theme.OutlinedButton
import com.utako.app.ui.theme.neoPanel
import com.utako.app.ui.theme.sakugaPanel
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import kotlin.math.sin
import kotlin.math.roundToInt

private val CardShape = RoundedCornerShape(22.dp)
private val TileShape = RoundedCornerShape(14.dp)

/** Tampilan: the look settings, after Auvalys' Appearance page (Light and dark, Pure black, Colour, cover glow, typeface, weight, display size, restore). */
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
    val ambient by settings.ambient.collectAsStateWithLifecycle()
    val font by settings.appFont.collectAsStateWithLifecycle()
    val weight by settings.fontWeight.collectAsStateWithLifecycle()
    val displaySize by settings.displaySize.collectAsStateWithLifecycle()
    val sliderStyle by settings.playerSliderStyle.collectAsStateWithLifecycle()
    val paper by settings.paperStyle.collectAsStateWithLifecycle()
    val sakuga by settings.sakugaStyle.collectAsStateWithLifecycle()
    val neo by settings.neoStyle.collectAsStateWithLifecycle()
    var launcher by remember { mutableStateOf(currentLauncherIcon(context)) }
    var launcherError by remember { mutableStateOf(false) }
    var pickAccent by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.Back, "Back") }
            Text("Tampilan", Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleLarge)
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = bottomInset + 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item { ThemePreview() }
            item {
                AppearanceCard("Terang dan gelap") {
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
                    Text("Pure black keeps a near-black page in the dark theme.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            item {
                AppearanceCard("Warna") {
                    if (sakuga) Text("Sakuga uses its own palette. Your chosen accent returns when you pick another theme.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    if (neo) Text("Neo Brutalism follows your accent colour, light or dark; Blue keeps its original page. Glass returns when you pick another theme.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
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
                }
            }
            if (!paper && !sakuga && !neo) item {
                AppearanceCard("Sampul") {
                    AppearanceSwitch("Ikuti sampul yang diputar", "Now playing's lyrics and queue take their background from the cover.", ambient, settings::setAmbient)
                    AppearanceSwitch("Cahaya sampul", "Colour glow behind the app.", glow != EffectLevel.OFF, { on -> settings.setThemeGlow(if (on) EffectLevel.SOFT else EffectLevel.OFF) })
                    val dark = isDark()
                    OptionRow(EffectLevel.entries.map { it.label }, glow.ordinal, preview = { i ->
                        val alpha = themeGlowAlpha(EffectLevel.entries[i], dark)
                        ListPreview(Modifier.fillMaxWidth().aspectRatio(.68f).clip(TileShape).background(scheme.background), alpha)
                    }) { settings.setThemeGlow(EffectLevel.entries[it]) }
                }
            }
            item {
                AppearanceCard("Huruf") {
                    val previewTypography = appTypography(font, weight)
                    Text("Utako", style = previewTypography.headlineMedium)
                    Text("Your favourite music, your way.\nAa Bb Cc 0123456789", style = previewTypography.bodyLarge)
                    AppearanceDropdown("Typeface", AppFont.entries.map { it.label }, font.ordinal,
                        descriptions = listOf("Bundled Albert Sans.", "Your device's sans-serif font.", "Rounded lettering with Tilt Neon.")) {
                        settings.setAppFont(AppFont.entries[it])
                    }
                    Text(when (font) {
                        AppFont.DEFAULT -> "Albert Sans is Utako's bundled default, not the phone font."
                        AppFont.SYSTEM -> "Uses Android's sans-serif font, which depends on your device."
                        AppFont.ROUNDED -> "Tilt Neon gives text a rounded, fixed-weight look."
                    } + " Applies immediately across the app.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Bobot huruf")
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
            item {
                AppearanceCard("Ukuran tampilan") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Display size")
                        Text("$displaySize%", color = scheme.onSurfaceVariant)
                    }
                    var draft by remember(displaySize) { mutableStateOf(displaySize.toFloat()) }
                    Slider(draft, { draft = it }, Modifier.semantics { contentDescription = "Display size" },
                        valueRange = 85f..115f, steps = 5, onValueChangeFinished = { settings.setDisplaySize(draft.roundToInt()) })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Small", style = MaterialTheme.typography.bodySmall)
                        Text("Large", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (!sakuga && !neo) item {
                AppearanceCard("Liquid Glass") {
                    AppearanceSwitch("Liquid Glass", "Translucent bars and playback controls.", glass, settings::setLiquidGlass)
                    AppearanceSwitch("Glass lens effect", "Glossy rim and highlights on glass surfaces.", lens, settings::setGlassLens, enabled = glass)
                    AppearanceDropdown("Glass blur effect", EffectLevel.entries.map { it.label }, blur.ordinal, enabled = glass,
                        descriptions = listOf("Tinted surfaces without blur.", "Gentle blur behind glass surfaces.", "Stronger blur behind glass surfaces.")) {
                        settings.setGlassBlur(EffectLevel.entries[it])
                    }
                    Text(if (glass) "Uses a tinted fallback on devices without backdrop blur." else "Turn on Liquid Glass to adjust its lens and blur.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            item {
                AppearanceCard("Home screen") {
                    AppearanceDropdown("App icon", LauncherIcon.entries.map { it.label }, launcher.ordinal, preview = { i ->
                        val style = LauncherIcon.entries[i]
                        // Layer-list dimensions are in dp; render all styles on the same density-correct canvas.
                        val icon = remember(context, style) {
                            val size = (108 * context.resources.displayMetrics.density).toInt()
                            context.getDrawable(style.preview)!!.toBitmap(size, size).asImageBitmap()
                        }
                        Image(icon, null, Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)))
                    }) { i ->
                        launcherError = !setLauncherIcon(context, LauncherIcon.entries[i])
                        launcher = currentLauncherIcon(context)
                    }
                    Text(if (launcherError) "Could not change the app icon." else "Your launcher may take a moment to refresh.", style = MaterialTheme.typography.bodySmall, color = if (launcherError) scheme.error else scheme.onSurfaceVariant)
                }
            }
            item {
                AppearanceCard("Player slider") {
                    AppearanceDropdown("Slider style", PlayerSliderStyle.entries.map { it.label }, sliderStyle.ordinal) {
                        settings.setPlayerSliderStyle(PlayerSliderStyle.entries[it])
                    }
                    PlayerSliderPreview(sliderStyle)
                    Text("Changes the seek bar in Now playing.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            item {
                AppearanceCard("") {
                    OutlinedButton(
                        onClick = { settings.resetLook() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Kembalikan tema bawaan") }
                    Text("Colour, type and size go back to default.", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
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
    val sakuga = LocalSakugaStyle.current
    val neo = com.utako.app.ui.theme.LocalNeoStyle.current
    Column(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth()
            .then(
                when {
                    sakuga -> Modifier.sakugaPanel()
                    neo -> Modifier.neoPanel(scheme.surface, RoundedCornerShape(com.utako.app.ui.theme.NeoRadius))
                    com.utako.app.ui.theme.LocalPaperStyle.current -> Modifier.clip(RoundedCornerShape(0.dp)).background(scheme.surface).border(1.dp, scheme.outline)
                    else -> Modifier.clip(CardShape).background(scheme.surface)
                },
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (title.isNotEmpty()) Text(title, style = MaterialTheme.typography.titleMedium)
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
internal fun AppearanceDropdown(
    title: String, labels: List<String>, selected: Int, enabled: Boolean = true,
    preview: (@Composable (Int) -> Unit)? = null, descriptions: List<String?>? = null, onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = { expanded = true }, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.weight(1f), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                preview?.invoke(selected)
                Text(labels[selected], Modifier.weight(1f), textAlign = TextAlign.Start)
            }
            Icon(Icons.Down, null, Modifier.size(20.dp))
        }
    }
    if (expanded && enabled) androidx.compose.ui.window.Dialog(onDismissRequest = { expanded = false }) {
        val neo = com.utako.app.ui.theme.LocalNeoStyle.current
        androidx.compose.material3.Surface(
            shape = if (neo) RoundedCornerShape(com.utako.app.ui.theme.NeoRadius) else RoundedCornerShape(28.dp),
            color = if (neo) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = if (neo) Modifier.neoPanel(MaterialTheme.colorScheme.surface, RoundedCornerShape(com.utako.app.ui.theme.NeoRadius)) else Modifier,
        ) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                Text(title, Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 20.dp),
                    style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).selectableGroup()) {
                    labels.forEachIndexed { i, label ->
                        if (i > 0) androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 64.dp)
                                .selectable(i == selected, role = Role.RadioButton) { expanded = false; onSelect(i) }
                                .padding(vertical = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                        ) {
                            preview?.invoke(i)
                            Column(Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.titleMedium)
                                descriptions?.getOrNull(i)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            if (i == selected) Icon(Icons.Check, null, Modifier.size(24.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerSliderPreview(style: PlayerSliderStyle) {
    val scheme = MaterialTheme.colorScheme
    Canvas(Modifier.fillMaxWidth().height(36.dp).semantics { contentDescription = "${style.label} slider preview" }) {
        val start = 8.dp.toPx()
        val end = size.width - start
        val y = size.height / 2
        val thumb = start + (end - start) * .42f
        val stroke = (if (style == PlayerSliderStyle.SLIM) 2.dp else 5.dp).toPx()
        drawLine(scheme.surfaceContainerHigh, Offset(start, y), Offset(end, y), stroke, StrokeCap.Round)
        if (style == PlayerSliderStyle.WAVE) {
            val wave = Path().apply {
                moveTo(start, y)
                for (x in 1..(thumb - start).toInt()) {
                    lineTo(start + x, y + sin(x / 6.dp.toPx()) * 4.dp.toPx())
                }
            }
            drawPath(wave, scheme.primary, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = StrokeCap.Round))
        } else drawLine(scheme.primary, Offset(start, y), Offset(thumb, y), stroke, StrokeCap.Round)
        drawCircle(scheme.primary, (if (style == PlayerSliderStyle.SLIM) 5.dp else 7.dp).toPx(), Offset(thumb, y))
    }
}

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
internal fun ThemePreview() {
    val scheme = MaterialTheme.colorScheme
    val neo = com.utako.app.ui.theme.LocalNeoStyle.current
    val shape = RoundedCornerShape(if (neo) com.utako.app.ui.theme.NeoRadius else 24.dp)
    val glass = LocalLiquidGlass.current
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), Alignment.Center) {
        Box(Modifier.size(128.dp, 226.dp).then(if (neo) Modifier.neoPanel(scheme.background, shape) else Modifier.clip(shape).background(scheme.background).border(1.dp, scheme.outline, shape))) {
            Canvas(Modifier.fillMaxSize()) {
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
            val bar = Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().height(25.dp)
            if (glass) {
                GlassSurface(CircleShape, bar) {
                    Icon(Icons.Play, null, Modifier.align(Alignment.Center).size(17.dp), tint = scheme.onSurface)
                }
            } else {
                Box(bar.background(scheme.surfaceContainerHigh, CircleShape), Alignment.Center) {
                    Icon(Icons.Play, null, Modifier.size(17.dp), tint = scheme.onSurface)
                }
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
