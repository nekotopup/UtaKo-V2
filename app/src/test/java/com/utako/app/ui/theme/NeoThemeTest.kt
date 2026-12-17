package com.utako.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.utako.app.data.EffectLevel
import com.utako.app.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NeoThemeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun semanticColorsStayReadableInBothModes() {
        for (dark in listOf(false, true)) with(neoColors(dark)) {
            assertEquals(Color(if (dark) 0xFF121212 else 0xFFDCEBFE), background)
            listOf(
                onBackground to background, onSurface to surface, onSurfaceVariant to surfaceContainerHigh,
                onPrimary to primary, primary to background, primary to surface, onPrimaryContainer to primaryContainer,
                onSecondary to secondary, onSecondaryContainer to secondaryContainer,
                onTertiary to tertiary, onTertiaryContainer to tertiaryContainer,
                inverseOnSurface to inverseSurface, inversePrimary to inverseSurface,
                onError to error, onErrorContainer to errorContainer,
            ).forEach { (ink, fill) -> assertTrue("dark=$dark, $ink on $fill = ${contrast(ink, fill)}", contrast(ink, fill) >= 4.5f) }
            assertTrue(contrast(outline, background) >= 3f)
            // neobrutalism.dev's main blue with its black foreground
            assertEquals(Color(0xFF5294FF), NeoMain)
            assertTrue(contrast(NeoInk, NeoMain) >= 4.5f)
        }
    }

    @Test fun accentDrivesNeoPageAndPrimary() {
        val blueLight = neoColors(false, NeoAccent)
        val ember = AccentChoice.EMBER.accent!!
        val emberLight = neoColors(false, ember)
        // Blue keeps neobrutalism.dev's exact page; other accents tint it
        assertEquals(Color(0xFFDCEBFE), blueLight.background)
        assertEquals(ember.light, emberLight.primary)
        assertTrue(emberLight.background != blueLight.background)
        // every page still carries readable text in both modes
        for (dark in listOf(false, true)) for (accent in listOf(com.utako.app.ui.theme.Accent(Color(0xFFFF8A3D), Color(0xFFC2410C)), AccentChoice.BLUE.accent!!, NeoAccent, AccentChoice.GOLDEN.accent!!)) with(neoColors(dark, accent)) {
            assertTrue("dark=$dark", contrast(onBackground, background) >= 4.5f)
            assertTrue("dark=$dark", contrast(onPrimary, primary) >= 4.5f)
            assertTrue("dark=$dark", contrast(onSurface, surface) >= 4.5f)
            assertTrue("dark=$dark", contrast(onSurfaceVariant, surfaceContainerHigh) >= 4.5f)
        }
    }

    @Test fun presetUsesFiveDpCornersAndDmSansAndRestoresSavedChoices() {
        val neo = mutableStateOf(true)
        val saved = AccentChoice.BLUE.accent!!
        compose.setContent {
            MusicTheme(
                mode = ThemeMode.DARK, accent = saved, black = true,
                liquidGlass = true, glassLens = true, glassBlur = EffectLevel.STRONG,
                font = com.utako.app.data.AppFont.ROUNDED, fontWeight = 200, neoStyle = neo.value,
            ) {
                if (neo.value) {
                    assertTrue(LocalNeoStyle.current)
                    assertFalse(LocalLiquidGlass.current)
                    assertFalse(LocalGlassLens.current)
                    assertEquals(EffectLevel.OFF, LocalGlassBlur.current)
                    assertEquals(NeoAccent, LocalAccent.current)
                    // Neo follows the light/dark setting like the normal theme, not forced light like Paper
                    assertTrue(isDark())
                    val expected = neoColors(true)
                    val actual = MaterialTheme.colorScheme
                    assertEquals(expected.primary, actual.primary)
                    assertEquals(expected.onPrimary, actual.onPrimary)
                    assertEquals(expected.primaryContainer, actual.primaryContainer)
                    assertEquals(expected.secondary, actual.secondary)
                    assertEquals(expected.tertiary, actual.tertiary)
                    assertEquals(expected.background, actual.background)
                    assertEquals(expected.surface, actual.surface)
                    assertEquals(expected.surfaceContainerHigh, actual.surfaceContainerHigh)
                    assertEquals(expected.onSurface, actual.onSurface)
                    assertEquals(expected.onSurfaceVariant, actual.onSurfaceVariant)
                    assertEquals(expected.outline, actual.outline)
                    assertEquals(expected.outlineVariant, actual.outlineVariant)
                    assertEquals(expected.error, actual.error)
                    assertEquals(NeoTypography, MaterialTheme.typography)
                    assertEquals(NeoShapes, MaterialTheme.shapes)
                } else {
                    assertFalse(LocalNeoStyle.current)
                    assertTrue(LocalLiquidGlass.current)
                    assertEquals(saved, LocalAccent.current)
                    assertEquals(darkColors(saved, true).background, MaterialTheme.colorScheme.background)
                    assertEquals(darkColors(saved, true).primary, MaterialTheme.colorScheme.primary)
                    assertEquals(appTypography(com.utako.app.data.AppFont.ROUNDED, 200), MaterialTheme.typography)
                    assertEquals(Shapes(), MaterialTheme.shapes)
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { neo.value = false }
        compose.waitForIdle()
    }

    @Test fun presetHasSquareFiveDpShapesAndDmSansTypography() {
        with(NeoShapes) {
            listOf(extraSmall, small, medium, large, extraLarge).forEach {
                assertEquals(5f, it.topStart.toPx(Size(100f, 100f), Density(1f)))
                assertEquals(5f, it.bottomEnd.toPx(Size(100f, 100f), Density(1f)))
            }
        }
        with(NeoTypography) {
            listOf(displayLarge, headlineLarge, titleLarge).forEach {
                assertEquals(DmSans, it.fontFamily)
                assertEquals(androidx.compose.ui.text.font.FontWeight.Bold, it.fontWeight)
            }
            listOf(bodyLarge, bodyMedium, labelLarge).forEach {
                assertEquals(DmSans, it.fontFamily)
                assertEquals(androidx.compose.ui.text.font.FontWeight.Medium, it.fontWeight)
            }
        }
    }

    @Test fun paperWinsOverNeoWhenBothAreSet() {
        var neo = true
        var paper = true
        compose.setContent {
            MusicTheme(mode = ThemeMode.LIGHT, paperStyle = paper, neoStyle = neo) {
                assertFalse(LocalNeoStyle.current)
                assertTrue(LocalPaperStyle.current)
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { paper = false }
        compose.waitForIdle()
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w200dp-h200dp-mdpi")
    @Test fun neoPanelDrawsThickInkBorderAndHardOffsetShadow() {
        var view: android.view.View? = null
        compose.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            MusicTheme(mode = ThemeMode.LIGHT, accent = NeoAccent, neoStyle = true) {
                Box(Modifier.size(100.dp).background(MaterialTheme.colorScheme.background)) {
                    Box(Modifier.size(40.dp).neoPanel(MaterialTheme.colorScheme.surface, RoundedCornerShape(NeoRadius)))
                }
            }
        }
        compose.waitForIdle()
        val v = view!!
        val bitmap = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
        compose.runOnUiThread { v.draw(android.graphics.Canvas(bitmap)) }
        fun px(x: Int, y: Int) = Color(bitmap.getPixel(x, y))
        // top-left of the panel: 2 dp black border at (1, 1) mdpi
        assertEquals(Color.Black, px(1, 1))
        // inside the panel: the white fill at (20, 20)
        assertEquals(Color.White, px(20, 20))
        // 4 dp shadow below the panel, just outside the border (y = 42, x = 20): black ink on the blue page
        assertEquals(Color.Black, px(20, 42))
        // right of the shadow's column the blue page shows
        assertEquals(Color(0xFFDCEBFE), px(80, 42))
    }
}
