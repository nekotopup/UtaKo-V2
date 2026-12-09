package com.utako.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Ember orange, the flame under the pan: the one accent. Buttons, the selected tab, progress, the saved mark and the glow at the top of each screen. */
val Ember = Color(0xFFFF8A3D)
val EmberDeep = Color(0xFFC2410C)
/** The background of the Spotifried story, on either theme. */
val StoryBlack = Color(0xFF0B0B0C)

/** Muted tones for covers that have no image yet. Not part of the interface palette. */
val placeholderTones = listOf(Color(0xFF6D8FB0), Color(0xFF4F6D63), Color(0xFF8A4A5A), Color(0xFF5D5785), Color(0xFF7A5B37))

val darkColors = darkColorScheme(
    background = Color(0xFF0C0D10),
    surface = Color(0xFF17191E),
    surfaceContainer = Color(0xFF17191E),
    surfaceContainerHigh = Color(0xFF1F2228),
    outlineVariant = Color(0xFF1F2228),
    outline = Color(0xFF2A2E35),
    onBackground = Color(0xFFF2F3F5),
    onSurface = Color(0xFFF2F3F5),
    onSurfaceVariant = Color(0xFFA6ADB6),
    primary = Ember,
    onPrimary = Color(0xFF2A1205),
    secondaryContainer = Color(0xFF1F2228),
    onSecondaryContainer = Color(0xFFF2F3F5),
    error = Color(0xFFF2877A),
)

val lightColors = lightColorScheme(
    background = Color(0xFFF4F5F7),
    surface = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE6E8EC),
    outlineVariant = Color(0xFFE1E4E8),
    outline = Color(0xFFC9CDD3),
    onBackground = Color(0xFF15181C),
    onSurface = Color(0xFF15181C),
    onSurfaceVariant = Color(0xFF525A64),
    primary = EmberDeep,
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFE6E8EC),
    onSecondaryContainer = Color(0xFF15181C),
    error = Color(0xFFB3261E),
)

/** Opaque paper surfaces and high-contrast ink; the accent is the one picked in Colours. */
internal val Paper = Color(0xFFF4F1E7)
internal val PaperInk = Color(0xFF171812)
/** Paper's own accent: green until Colours picks another. */
internal val PaperGreen = Color(0xFF216248)
internal val PaperAccent = Accent(Color(0xFF9CD5B3), PaperGreen)

/** [a] is the accent picked in Colours, so paper keeps the same one as the rest of the app. */
internal fun paperColors(a: Accent) = lightColorScheme(
    primary = a.light, onPrimary = onAccent(a.light),
    primaryContainer = androidx.compose.ui.graphics.lerp(Paper, a.light, .16f), onPrimaryContainer = PaperInk,
    secondary = a.light, onSecondary = onAccent(a.light),
    secondaryContainer = androidx.compose.ui.graphics.lerp(Paper, a.light, .10f), onSecondaryContainer = PaperInk,
    tertiary = Color(0xFF70512D), onTertiary = Paper,
    tertiaryContainer = Color(0xFFF0DFC3), onTertiaryContainer = PaperInk,
    background = Paper, onBackground = PaperInk,
    surface = Paper, onSurface = PaperInk,
    surfaceVariant = Color(0xFFE8E4D8), onSurfaceVariant = Color(0xFF4B4E40),
    surfaceTint = Color.Transparent,
    surfaceDim = Color(0xFFDDD9CD), surfaceBright = Paper,
    surfaceContainerLowest = Color(0xFFFCFAF3), surfaceContainerLow = Color(0xFFF0EDE2),
    surfaceContainer = Color(0xFFECE8DC), surfaceContainerHigh = Color(0xFFE6E2D6),
    surfaceContainerHighest = Color(0xFFDFDBCE),
    outline = Color(0xFF737565), outlineVariant = Color(0xFF737565),
    inverseSurface = PaperInk, inverseOnSurface = Paper, inversePrimary = a.dark,
    error = Color(0xFF9C3027), onError = Paper,
    errorContainer = Color(0xFFF8DDD5), onErrorContainer = Color(0xFF5D1710),
    scrim = PaperInk,
)

/** The green paper palette, kept for previews and tests. */
internal val PaperColors = paperColors(PaperAccent)

/** The colour schemes with [a] as the accent; [black] swaps the dark greys for true black, cards a step above it. */
fun darkColors(a: Accent, black: Boolean = false) = darkColors.copy(primary = a.dark, onPrimary = onAccent(a.dark)).let {
    if (!black) it else it.copy(
        background = Color.Black, surface = Color(0xFF0E0F12), surfaceContainer = Color(0xFF0E0F12),
        surfaceContainerHigh = Color(0xFF191B20), outlineVariant = Color(0xFF191B20), secondaryContainer = Color(0xFF191B20),
    )
}
fun lightColors(a: Accent) = lightColors.copy(primary = a.light, onPrimary = onAccent(a.light))

/** The "saved on this phone" mark takes the accent. */
@Composable
fun savedMarkColor(): Color = LocalAccent.current.forTheme(isDark())
