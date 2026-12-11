package com.utako.app.ui.theme

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.utako.app.data.EffectLevel
import com.utako.app.data.ThemeMode
import com.utako.app.ui.components.PlayButtons
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SakugaThemeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun semanticColorsStayReadableInBothModes() {
        listOf(false, true).forEach { dark ->
            with(sakugaColors(dark)) {
                assertEquals(Color(if (dark) 0xFF0F0D1D else 0xFFFAF9FF), background)
                listOf(onBackground to background, onSurface to surface, onSurfaceVariant to surfaceContainerHighest,
                    onPrimary to primary, primary to background, onPrimaryContainer to primaryContainer,
                    onSecondary to secondary, onSecondaryContainer to secondaryContainer,
                    onTertiary to tertiary, onTertiaryContainer to tertiaryContainer,
                    inverseOnSurface to inverseSurface, inversePrimary to inverseSurface,
                    onError to error, onErrorContainer to errorContainer).forEach { (ink, fill) ->
                    assertTrue("dark=$dark, $ink on $fill", contrast(ink, fill) >= 4.5f)
                }
                assertTrue(contrast(outline, background) >= 3f)
            }
        }
    }

    @Test fun upstreamButtonTokensStayReadable() {
        assertEquals(Color(0xFF8F8DF7), SakugaButtonFill)
        assertEquals(Color(0xFF1D1A4A), SakugaButtonInk)
        assertTrue(contrast(SakugaButtonInk, SakugaButtonFill) >= 4.5f)
        assertEquals(15f, SakugaShapes.medium.topStart.toPx(
            androidx.compose.ui.geometry.Size(100f, 100f), androidx.compose.ui.unit.Density(1f)))
    }

    @Test fun touchReleaseClicksOnceAndCancelledPressDoesNotClick() {
        var plays = 0
        var shuffles = 0
        compose.setContent {
            MusicTheme(sakugaStyle = true) { PlayButtons({ plays++ }, { shuffles++ }) }
        }
        compose.onNodeWithText("Play").performTouchInput { down(center); up() }
        compose.onNodeWithText("Shuffle").performTouchInput { down(center); up() }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, plays); assertEquals(1, shuffles) }
        compose.onNodeWithText("Play").performTouchInput { down(center); cancel() }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, plays) }
    }

    @Test fun themeFollowsModeRestoresSavedChoicesAndButtonsStillWork() {
        val enabled = mutableStateOf(true)
        val mode = mutableStateOf(ThemeMode.LIGHT)
        var plays = 0
        var shuffles = 0
        val saved = AccentChoice.BLUE.accent!!
        compose.setContent {
            MusicTheme(mode = mode.value, accent = saved, liquidGlass = true, glassBlur = EffectLevel.STRONG, sakugaStyle = enabled.value) {
                if (enabled.value) {
                    assertTrue(LocalSakugaStyle.current)
                    assertFalse(LocalLiquidGlass.current)
                    assertEquals(EffectLevel.OFF, LocalGlassBlur.current)
                    assertEquals(mode.value == ThemeMode.DARK, isDark())
                    assertEquals(sakugaColors(isDark()).background, MaterialTheme.colorScheme.background)
                    assertEquals(SakugaShapes, MaterialTheme.shapes)
                } else {
                    assertFalse(LocalSakugaStyle.current)
                    assertTrue(LocalLiquidGlass.current)
                    assertEquals(EffectLevel.STRONG, LocalGlassBlur.current)
                    assertEquals(saved, LocalAccent.current)
                }
                Column { PlayButtons({ plays++ }, { shuffles++ }) }
            }
        }
        compose.onNodeWithText("Play").assertExists().performClick()
        compose.onNodeWithText("Shuffle").assertExists().performClick()
        compose.runOnIdle { assertEquals(1, plays); assertEquals(1, shuffles); mode.value = ThemeMode.DARK }
        compose.waitForIdle()
        compose.runOnIdle { enabled.value = false }
        compose.waitForIdle()
    }
}
