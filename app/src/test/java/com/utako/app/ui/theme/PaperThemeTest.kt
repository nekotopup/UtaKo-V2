package com.utako.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import com.utako.app.data.AppFont
import com.utako.app.data.EffectLevel
import com.utako.app.data.ThemeMode
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PaperThemeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun paperOverridesAppearanceAndTurningItOffRestoresSavedChoices() {
        val paper = mutableStateOf(true)
        val accent = AccentChoice.BLUE.accent!!
        compose.setContent {
            MusicTheme(
                mode = ThemeMode.DARK, accent = accent, black = true,
                liquidGlass = true, glassLens = true, glassBlur = EffectLevel.STRONG,
                font = AppFont.ROUNDED, fontWeight = 200, paperStyle = paper.value,
            ) {
                if (paper.value) {
                    assertFalse(isDark())
                    assertTrue(LocalPaperStyle.current)
                    assertFalse(LocalLiquidGlass.current)
                    assertFalse(LocalGlassLens.current)
                    assertEquals(EffectLevel.OFF, LocalGlassBlur.current)
                    assertEquals(accent, LocalAccent.current)
                    val expected = paperColors(accent)
                    val actual = MaterialTheme.colorScheme
                    assertEquals(expected.primary, actual.primary)
                    assertEquals(expected.onPrimary, actual.onPrimary)
                    assertEquals(expected.primaryContainer, actual.primaryContainer)
                    assertEquals(expected.onPrimaryContainer, actual.onPrimaryContainer)
                    assertEquals(expected.secondary, actual.secondary)
                    assertEquals(expected.secondaryContainer, actual.secondaryContainer)
                    assertEquals(expected.background, actual.background)
                    assertEquals(expected.surface, actual.surface)
                    assertEquals(expected.surfaceContainer, actual.surfaceContainer)
                    assertEquals(expected.surfaceContainerHigh, actual.surfaceContainerHigh)
                    assertEquals(expected.onSurface, actual.onSurface)
                    assertEquals(expected.onSurfaceVariant, actual.onSurfaceVariant)
                    assertEquals(PaperTypography, MaterialTheme.typography)
                    assertEquals(PaperShapes, MaterialTheme.shapes)
                } else {
                    assertTrue(isDark())
                    assertFalse(LocalPaperStyle.current)
                    assertTrue(LocalLiquidGlass.current)
                    assertTrue(LocalGlassLens.current)
                    assertEquals(EffectLevel.STRONG, LocalGlassBlur.current)
                    assertEquals(accent, LocalAccent.current)
                    val expected = darkColors(accent, true)
                    val actual = MaterialTheme.colorScheme
                    assertEquals(expected.primary, actual.primary)
                    assertEquals(expected.onPrimary, actual.onPrimary)
                    assertEquals(expected.background, actual.background)
                    assertEquals(expected.surface, actual.surface)
                    assertEquals(expected.surfaceContainer, actual.surfaceContainer)
                    assertEquals(expected.surfaceContainerHigh, actual.surfaceContainerHigh)
                    assertEquals(expected.onSurface, actual.onSurface)
                    assertEquals(expected.onSurfaceVariant, actual.onSurfaceVariant)
                    assertEquals(appTypography(AppFont.ROUNDED, 200), MaterialTheme.typography)
                    assertEquals(Shapes(), MaterialTheme.shapes)
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { paper.value = false }
        compose.waitForIdle()
    }

    @Test fun presetHasReadableSemanticColorsNativeFontsAndSquareShapes() {
        assertEquals(Color(0xFFF4F1E7), PaperColors.background)
        assertEquals(Color(0xFF171812), PaperColors.onBackground)
        assertEquals(Color(0xFF216248), PaperColors.primary)
        with(PaperColors) {
            listOf(
                onBackground to background, onSurface to surface, onSurfaceVariant to surfaceVariant,
                onPrimary to primary, onPrimaryContainer to primaryContainer,
                onSecondary to secondary, onSecondaryContainer to secondaryContainer,
                onTertiary to tertiary, onTertiaryContainer to tertiaryContainer,
                onError to error, onErrorContainer to errorContainer,
                inverseOnSurface to inverseSurface, inversePrimary to inverseSurface,
                primary to background, onSurfaceVariant to surfaceContainerHighest,
            ).forEach { (ink, surface) -> assertTrue("$ink on $surface", contrast(ink, surface) >= 4.5f) }
            assertTrue(contrast(outline, background) >= 3f)
        }
        with(PaperTypography) {
            listOf(bodyLarge, bodyMedium, bodySmall, labelLarge, labelMedium, labelSmall).forEach {
                assertEquals(FontFamily.Monospace, it.fontFamily)
            }
            listOf(displayLarge, displayMedium, displaySmall, headlineLarge, headlineMedium, headlineSmall, titleLarge, titleMedium, titleSmall).forEach {
                assertEquals(FontFamily.SansSerif, it.fontFamily)
                assertEquals(FontWeight.Bold, it.fontWeight)
            }
        }
        with(PaperShapes) {
            listOf(extraSmall, small, medium, large, extraLarge).forEach {
                assertEquals(0f, it.topStart.toPx(Size(100f, 100f), Density(1f)))
                assertEquals(0f, it.bottomEnd.toPx(Size(100f, 100f), Density(1f)))
            }
        }
    }
}
