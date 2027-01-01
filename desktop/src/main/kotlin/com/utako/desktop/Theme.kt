package com.utako.desktop

import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import com.utako.app.data.AppFont

/** Accent colours with a bright shade for the dark theme and a deeper one for the light theme, as on the phone. */
enum class AccentChoice(val label: String, val dark: Color, val light: Color) {
    EMBER("Ember orange", Color(0xFFFF8A3D), Color(0xFFC2410C)),
    BLUE("Blue", Color(0xFF5B95FF), Color(0xFF1F5FD6)),
    GOLDEN("Golden", Color(0xFFF5B03D), Color(0xFF9A5800)),
    CHILI("Chili red", Color(0xFFFF6A55), Color(0xFFC42B1C)),
    /** Picked by hand: the real shades come from [readableAccent], so these two are only a start. */
    CUSTOM("Custom", Color(0xFFFF8A3D), Color(0xFFC2410C));

    companion object {
        /** A backup from the phone may hold "PHONE" (the wallpaper's colour), which has no meaning here: it shows as Ember. */
        fun of(name: String) = entries.firstOrNull { it.name == name } ?: EMBER
    }
}

/**
 * The colours in use. Reading them inside a composable follows [dark] and [accent], so changing either redraws the window.
 * Dark is the phone's dark theme; light is its light theme.
 */
object Palette {
    var paperStyle by mutableStateOf(false)
    var sakugaStyle by mutableStateOf(false)
    var neoStyle by mutableStateOf(false)
    var dark by mutableStateOf(true)
    var liquidGlass by mutableStateOf(false)
    var appFont by mutableStateOf(AppFont.DEFAULT)
    var fontWeight by mutableStateOf(0)
    var accentChoice by mutableStateOf(AccentChoice.EMBER)
    /** The dark and light shades of a hand-picked accent, set by the window while the choice is CUSTOM. */
    var custom by mutableStateOf<Pair<Color, Color>?>(null)
    /** The colour the window glows with: the playing cover's, or the accent when there is none. Set by the window. */
    var glow by mutableStateOf<Color?>(null)

    private val sakugaPalette = derivedStateOf { sakugaColors(dark) }
    internal val sakuga get() = sakugaPalette.value
    private val neoPalette = derivedStateOf {
        val a = custom?.let { Pair(it.first, it.second) } ?: Pair(accentChoice.dark, accentChoice.light)
        // Blue keeps neobrutalism.dev's exact #5294FF; other accents tint the page and drive the accent
        val blue = accentChoice == AccentChoice.BLUE && custom == null
        neoColors(dark, if (blue) NeoMain else if (dark) a.first else a.second)
    }
    internal val neo get() = neoPalette.value
    val bg get() = if (sakugaStyle) sakuga.background else if (neoStyle) neo.background else if (paperStyle) Color(0xFFF4F1E7) else if (dark) Color(0xFF0C0D10) else Color(0xFFF4F5F7)
    val surface get() = if (sakugaStyle) sakuga.surface else if (neoStyle) neo.surface else if (paperStyle) Color(0xFFF4F1E7) else if (dark) Color(0xFF17191E) else Color(0xFFFFFFFF)
    val high get() = if (sakugaStyle) sakuga.surfaceContainerHigh else if (neoStyle) neo.surfaceContainerHigh else if (paperStyle) Color(0xFFE6E2D6) else if (dark) Color(0xFF1F2228) else Color(0xFFE6E8EC)
    val line get() = if (sakugaStyle) sakuga.outline else if (neoStyle) neo.outline else if (paperStyle) Color(0xFF737565) else if (dark) Color(0xFF23262C) else Color(0xFFE1E4E8)
    val ink get() = if (sakugaStyle) sakuga.onSurface else if (neoStyle) neo.onSurface else if (paperStyle) Color(0xFF171812) else if (dark) Color(0xFFF2F3F5) else Color(0xFF15181C)
    val ink2 get() = if (sakugaStyle) sakuga.onSurfaceVariant else if (neoStyle) neo.onSurfaceVariant else if (paperStyle) Color(0xFF4B4E40) else if (dark) Color(0xFFA6ADB6) else Color(0xFF525A64)
    // paper is a light page: it takes the picked accent's light shade
    val accent get() = if (sakugaStyle) sakuga.primary else if (neoStyle) neo.primary else custom.takeIf { accentChoice == AccentChoice.CUSTOM }?.let { if (dark && !paperStyle) it.first else it.second }
        ?: if (paperStyle) accentChoice.light else if (dark) accentChoice.dark else accentChoice.light
    // text on the accent: white on the deep light-theme shade (an overdue orange/red stays dark ink on the dark shade)
    val onAccent get() = if (sakugaStyle) sakuga.onPrimary else if (neoStyle) neo.onPrimary else if (paperStyle) Color.White else if (dark) Color(0xFF2A1205) else Color.White
    val danger get() = if (sakugaStyle) sakuga.error else if (neoStyle) neo.error else if (paperStyle) Color(0xFF9C3027) else if (dark) Color(0xFFF2877A) else Color(0xFFB3261E)
}

/**
 * Albert Sans at weights 400 to 800, one file each, cut from the phone's variable font: the desktop's text drawing
 * ignores a variable font's weight setting. [shift] draws each weight that much heavier.
 */
private fun albertAt(shift: Int = 0) = FontFamily(listOf(400, 500, 600, 700, 800).map { w ->
    Font(resource = "font/albertsans-${minOf(w + shift, 800)}.ttf", weight = FontWeight(w))
})

private val DefaultAlbert = albertAt()
private val DefaultDisplay = albertAt(200)
private val DefaultManrope = FontFamily(Font(resource = "font/manrope-700.ttf", weight = FontWeight.Bold), Font(resource = "font/manrope-800.ttf", weight = FontWeight.ExtraBold))
private val DefaultHeading = FontFamily(Font(resource = "font/manrope-800.ttf"))

// Resolve existing explicit font aliases as well as Material typography, without replacing Compose's sealed resolver.
private val bodyFont = derivedStateOf { when { Palette.neoStyle -> NeoBody; Palette.paperStyle -> FontFamily.Monospace; else -> appearanceFamily(DefaultAlbert) } }
private val displayFont = derivedStateOf { when { Palette.neoStyle -> NeoDisplay; Palette.paperStyle -> FontFamily.SansSerif; else -> appearanceFamily(DefaultDisplay) } }
private val titleFont = derivedStateOf { when { Palette.neoStyle -> NeoTitle; Palette.paperStyle -> FontFamily.SansSerif; else -> appearanceFamily(DefaultManrope) } }
private val headingFont = derivedStateOf { when { Palette.neoStyle -> NeoHeading; Palette.paperStyle -> FontFamily.SansSerif; else -> appearanceFamily(DefaultHeading) } }
val Albert get() = bodyFont.value
val Display get() = displayFont.value
val Manrope get() = titleFont.value
val Heading get() = headingFont.value

private val Rounded = FontFamily((100..900 step 100).map { w -> Font(resource = "font/tiltneon.ttf", weight = FontWeight(w)) })

/** DM Sans at weights 400 to 800, the neobrutalism.dev font. */
private val DefaultDmSans = FontFamily(listOf(400, 500, 600, 700, 800).map { w ->
    Font(resource = "font/dmsans-${w}.ttf", weight = FontWeight(w))
})
private val NeoBody = DefaultDmSans
private val NeoHeading = DefaultDmSans
private val NeoDisplay = FontFamily(listOf(500, 600, 700, 800).map { w -> Font(resource = "font/dmsans-${w}.ttf", weight = FontWeight(w)) })
private val NeoTitle = DefaultDmSans

internal fun appearanceWeight(font: AppFont, family: FontFamily?, requested: Int, shift: Int): Int {
    if (font == AppFont.ROUNDED) return 400
    val base = when (family) {
        DefaultDisplay -> (requested.coerceIn(400, 800) + 200).coerceAtMost(800)
        DefaultHeading -> 800
        DefaultManrope -> requested.coerceIn(700, 800)
        else -> requested
    }
    val adjusted = (base + shift.coerceIn(-200, 200)).coerceIn(100, 900)
    // the system font has every weight; the bundled ones snap onto the nearest real cut
    if (font == AppFont.SYSTEM) return adjusted
    // ponytail: desktop bundles static cuts only, so every weight maps onto the nearest real one.
    val supported = if (family == DefaultManrope || family == DefaultHeading) 700..800 step 100 else 400..800 step 100
    return supported.minBy { kotlin.math.abs(it - adjusted) }
}

/** Map requested text weights onto real bundled cuts; Rounded maps every weight to the same file. */
private fun appearanceFamily(base: FontFamily): FontFamily {
    val font = Palette.appFont
    val shift = Palette.fontWeight.coerceIn(-200, 200)
    if (font == AppFont.DEFAULT && shift == 0) return base
    if (font == AppFont.ROUNDED) return Rounded
    if (font == AppFont.SYSTEM) {
        val names = when {
            System.getProperty("os.name").startsWith("Win") -> listOf("Segoe UI", "Arial")
            System.getProperty("os.name") == "Mac OS X" -> listOf(".AppleSystemUIFont", "Helvetica Neue")
            else -> listOf("Noto Sans", "DejaVu Sans")
        }
        val weight = appearanceWeight(font, base, 400, shift)
        val style = org.jetbrains.skia.FontStyle(weight, org.jetbrains.skia.FontWidth.NORMAL, org.jetbrains.skia.FontSlant.UPRIGHT)
        val face = names.firstNotNullOfOrNull { org.jetbrains.skia.FontMgr.default.matchFamilyStyle(it, style) }
        return face?.let { FontFamily(androidx.compose.ui.text.platform.Typeface(it)) } ?: FontFamily.SansSerif
    }
    val name = if (base == DefaultHeading || base == DefaultManrope) "manrope" else "albertsans"
    return FontFamily((100..900 step 100).map { requested ->
        Font(resource = "font/$name-${appearanceWeight(font, base, requested, shift)}.ttf", weight = FontWeight(requested))
    })
}

private fun Typography.with(f: FontFamily) = copy(
    displayLarge = displayLarge.copy(fontFamily = f), displayMedium = displayMedium.copy(fontFamily = f), displaySmall = displaySmall.copy(fontFamily = f),
    headlineLarge = headlineLarge.copy(fontFamily = f), headlineMedium = headlineMedium.copy(fontFamily = f), headlineSmall = headlineSmall.copy(fontFamily = f),
    titleLarge = titleLarge.copy(fontFamily = f), titleMedium = titleMedium.copy(fontFamily = f), titleSmall = titleSmall.copy(fontFamily = f),
    bodyLarge = bodyLarge.copy(fontFamily = f), bodyMedium = bodyMedium.copy(fontFamily = f), bodySmall = bodySmall.copy(fontFamily = f),
    labelLarge = labelLarge.copy(fontFamily = f), labelMedium = labelMedium.copy(fontFamily = f), labelSmall = labelSmall.copy(fontFamily = f),
)

internal fun uiShape(radius: androidx.compose.ui.unit.Dp) = androidx.compose.foundation.shape.RoundedCornerShape(when {
    Palette.paperStyle -> androidx.compose.ui.unit.Dp(0f)
    Palette.sakugaStyle -> radius.coerceAtMost(androidx.compose.ui.unit.Dp(15f))
    Palette.neoStyle -> androidx.compose.ui.unit.Dp(5f)
    else -> radius
})

internal fun desktopTypography(): Typography {
    val base = Typography().with(Albert)
    if (Palette.neoStyle) {
        // DM Sans headings are bold; body text stays at medium (500)
        fun androidx.compose.ui.text.TextStyle.heading() = copy(fontWeight = FontWeight.Bold)
        fun androidx.compose.ui.text.TextStyle.body() = copy(fontWeight = FontWeight.Medium)
        return base.copy(
            displayLarge = base.displayLarge.heading(), displayMedium = base.displayMedium.heading(), displaySmall = base.displaySmall.heading(),
            headlineLarge = base.headlineLarge.heading(), headlineMedium = base.headlineMedium.heading(), headlineSmall = base.headlineSmall.heading(),
            titleLarge = base.titleLarge.heading(), titleMedium = base.titleMedium.heading(), titleSmall = base.titleSmall.heading(),
            bodyLarge = base.bodyLarge.body(), bodyMedium = base.bodyMedium.body(), bodySmall = base.bodySmall.body(),
            labelLarge = base.labelLarge.body(), labelMedium = base.labelMedium.body(), labelSmall = base.labelSmall.body(),
        )
    }
    if (!Palette.paperStyle) return base
    fun androidx.compose.ui.text.TextStyle.title() = copy(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold)
    return base.copy(
        displayLarge = base.displayLarge.title(), displayMedium = base.displayMedium.title(), displaySmall = base.displaySmall.title(),
        headlineLarge = base.headlineLarge.title(), headlineMedium = base.headlineMedium.title(), headlineSmall = base.headlineSmall.title(),
        titleLarge = base.titleLarge.title(), titleMedium = base.titleMedium.title(), titleSmall = base.titleSmall.title(),
    )
}

@Composable
fun UtakoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (Palette.sakugaStyle) Palette.sakuga else if (Palette.neoStyle) Palette.neo else (if (Palette.dark) darkColorScheme() else lightColorScheme()).copy(
            background = Palette.bg, surface = Palette.surface, surfaceContainer = Palette.surface, surfaceContainerHigh = Palette.high,
            outline = Palette.line, outlineVariant = Palette.line, onBackground = Palette.ink, onSurface = Palette.ink,
            onSurfaceVariant = Palette.ink2, primary = Palette.accent, onPrimary = Palette.onAccent,
        ),
        typography = desktopTypography(),
        shapes = if (Palette.paperStyle || Palette.sakugaStyle || Palette.neoStyle) uiShape(androidx.compose.ui.unit.Dp(15f)).let { androidx.compose.material3.Shapes(it, it, it, it, it) } else androidx.compose.material3.Shapes(),
    ) { CompositionLocalProvider(LocalContentColor provides Palette.ink, content = content) }
}


private fun contrast(a: Color, b: Color): Float {
    val x = a.luminance(); val y = b.luminance()
    return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
}

/** Hue 0..360, saturation and brightness 0..1. */
fun hsv(c: Color): Triple<Float, Float, Float> {
    val r = c.red; val g = c.green; val b = c.blue
    val max = maxOf(r, g, b); val d = max - minOf(r, g, b)
    val h = when {
        d == 0f -> 0f
        max == r -> 60 * (((g - b) / d) % 6)
        max == g -> 60 * ((b - r) / d + 2)
        else -> 60 * ((r - g) / d + 4)
    }
    return Triple((h + 360) % 360, if (max == 0f) 0f else d / max, max)
}

/**
 * Any picked colour made easy to read in both themes (at least 4.5 to 1): same hue, lighter on the dark theme if it would
 * sink into the background, deeper on the light theme if white text on it would fade. The phone's `readableAccent`, which is
 * written with Android's Compose Color; kept in step by hand. Returns the dark and the light shade.
 */
fun readableAccent(picked: Color): Pair<Color, Color> {
    val (h, s0, v0) = hsv(picked)
    var s = s0; var v = v0; var dark = picked
    repeat(60) {
        if (contrast(dark, Color(0xFF0C0D10)) >= 4.5f) return@repeat
        if (v < 1f) v = minOf(1f, v + .03f) else s = maxOf(0f, s - .03f)
        dark = Color.hsv(h, s, v)
    }
    s = s0; v = v0; var light = picked
    repeat(60) {
        if (contrast(light, Color.White) >= 4.5f) return@repeat
        v = maxOf(0f, v - .03f); s = minOf(1f, s + .02f)
        light = Color.hsv(h, s, v)
    }
    return dark to light
}
