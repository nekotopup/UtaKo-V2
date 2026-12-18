package com.utako.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.utako.app.data.AppFont
import com.utako.app.data.EffectLevel
import com.utako.app.data.IconStyle
import com.utako.app.data.ThemeMode

val LocalPaperStyle = staticCompositionLocalOf { false }
val LocalSakugaStyle = staticCompositionLocalOf { false }
val LocalNeoStyle = staticCompositionLocalOf { false }
val LocalLiquidGlass = staticCompositionLocalOf { false }
internal val LocalGlassLens = staticCompositionLocalOf { true }
internal val LocalGlassBlur = staticCompositionLocalOf { EffectLevel.SOFT }
internal val LocalIconStyle = staticCompositionLocalOf { IconStyle.IOS }
private val LocalDark = staticCompositionLocalOf { false }
/** The accent picked in Settings, both shades: for places that need the dark-theme one in light mode too. */
val LocalAccent = staticCompositionLocalOf { AccentChoice.EMBER.accent!! }

/** Dark or light as the app shows it: the phone's setting, unless Settings picks one. Use this, not isSystemInDarkTheme. */
@Composable
fun isDark(): Boolean = LocalDark.current

internal val PaperShapes = RoundedCornerShape(0).let { Shapes(it, it, it, it, it) }

@Composable
fun MusicTheme(
    mode: ThemeMode = ThemeMode.PHONE, accent: Accent = AccentChoice.EMBER.accent!!, black: Boolean = false,
    liquidGlass: Boolean = false, glassLens: Boolean = true, glassBlur: EffectLevel = EffectLevel.SOFT,
    iconStyle: IconStyle = IconStyle.IOS, font: AppFont = AppFont.DEFAULT, fontWeight: Int = 0,
    paperStyle: Boolean = false, sakugaStyle: Boolean = false, neoStyle: Boolean = false,
    displaySize: Int = 100,
    content: @Composable () -> Unit,
) {
    // one look at a time; Sakuga wins a persisted conflict, as before
    val sakuga = sakugaStyle
    val paper = paperStyle && !sakuga
    val neo = neoStyle && !sakuga && !paper
    val flat = paper || sakuga || neo
    val dark = !paper && when (mode) { ThemeMode.PHONE -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val colors = if (sakuga) sakugaColors(dark) else if (paper) paperColors(accent) else if (neo) neoColors(dark, accent) else if (dark) darkColors(accent, black) else lightColors(accent)
    val activeAccent = if (sakuga) SakugaAccent else accent
    // the status and gesture bar icons follow the app's theme, not the phone's, when Settings forces one
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        (view.context as? Activity)?.window?.let { w ->
            WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
        }
    }
    val typography = remember(font, fontWeight, paper, neo) { when { paper -> PaperTypography; neo -> NeoTypography; else -> appTypography(font, fontWeight) } }
    val density = LocalDensity.current
    val scaledDensity = remember(displaySize, density) { object : androidx.compose.ui.unit.Density by density { override val fontScale = displaySize / 100f } }
    CompositionLocalProvider(
        LocalDark provides dark, LocalPaperStyle provides paper, LocalSakugaStyle provides sakuga, LocalNeoStyle provides neo, LocalAccent provides activeAccent,
        LocalLiquidGlass provides (liquidGlass && !flat),
        LocalGlassLens provides (glassLens && !flat),
        LocalGlassBlur provides if (flat) EffectLevel.OFF else glassBlur, LocalIconStyle provides iconStyle,
        LocalDensity provides scaledDensity,
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = typography, shapes = if (sakuga) SakugaShapes else if (paper) PaperShapes else if (neo) NeoShapes else MaterialTheme.shapes,
        ) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground, content = content)
        }
    }
}

/**
 * The dark theme on [background] whatever the app's theme, with the user's accent. The status and navigation bar icons
 * are light while it shows (set after every recomposition, so they win over [MusicTheme]'s), and go back to what they
 * were when it leaves.
 */
/** White status bar icons while this is shown, for a page whose top is a photo; the icons go back as they were when it leaves. */
@Composable
fun WhiteStatusIcons() {
    val view = LocalView.current
    val bars = remember(view) { (view.context as? Activity)?.window?.takeIf { !view.isInEditMode }?.let { WindowCompat.getInsetsController(it, view) } } ?: return
    val before = remember(bars) { arrayOfNulls<Boolean>(1) }
    SideEffect {
        if (before[0] == null) before[0] = bars.isAppearanceLightStatusBars
        bars.isAppearanceLightStatusBars = false
    }
    DisposableEffect(bars) { onDispose { before[0]?.let { bars.isAppearanceLightStatusBars = it } } }
}

@Composable
fun AlwaysDark(background: Color, systemBars: Boolean = true, content: @Composable () -> Unit) {
    val view = LocalView.current
    // [systemBars] false: colours only, for a second dark part next to one that already sets the bars
    val bars = remember(view, systemBars) { (view.context as? Activity)?.window?.takeIf { systemBars && !view.isInEditMode }?.let { WindowCompat.getInsetsController(it, view) } }
    if (bars != null) {
        // read in the first SideEffect, not in DisposableEffect: those run before any SideEffect, so before MusicTheme's has set them
        val before = remember(bars) { arrayOfNulls<Boolean>(2) }
        SideEffect {
            if (before[0] == null) { before[0] = bars.isAppearanceLightStatusBars; before[1] = bars.isAppearanceLightNavigationBars }
            bars.isAppearanceLightStatusBars = false; bars.isAppearanceLightNavigationBars = false
        }
        DisposableEffect(bars) {
            onDispose { before[0]?.let { bars.isAppearanceLightStatusBars = it }; before[1]?.let { bars.isAppearanceLightNavigationBars = it } }
        }
    }
    CompositionLocalProvider(LocalDark provides true) {
        val colors = darkColors(LocalAccent.current).copy(background = background, surface = background)
        // the text colour comes from around it, and in light mode that is dark: plain text here would be dark on dark
        MaterialTheme(colorScheme = colors, typography = MaterialTheme.typography) {
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides colors.onBackground, content = content)
        }
    }
}
