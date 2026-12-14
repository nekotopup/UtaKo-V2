package com.utako.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.utako.app.data.EffectLevel
import com.utako.app.data.ThemeMode
import com.utako.app.ui.components.PlayButtons
import com.utako.app.ui.effects.SakugaStage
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
            MusicTheme(sakugaStyle = true) {
                SakugaStage(androidx.compose.ui.Modifier, enabled = true) { PlayButtons({ plays++ }, { shuffles++ }) }
            }
        }
        compose.onNodeWithText("Play").performTouchInput { down(center); up() }
        compose.onNodeWithText("Shuffle").performTouchInput { down(center); up() }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, plays); assertEquals(1, shuffles) }
        compose.onNodeWithText("Play").performTouchInput { down(center); cancel() }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, plays) }
    }

    @Test
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun playerAndIconControlsDrawReleaseAnimationAndSettleAfterCancel() {
        compose.mainClock.autoAdvance = false
        var view: android.view.View? = null
        var clicks = 0
        compose.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            MusicTheme(mode = ThemeMode.LIGHT, sakugaStyle = true) {
                Column(androidx.compose.ui.Modifier
                    .background(MaterialTheme.colorScheme.background).padding(100.dp)) {
                    com.utako.app.ui.nowplaying.PlayPauseButton(com.utako.app.player.PlayerUiState()) { clicks++ }
                    com.utako.app.ui.components.SakugaIconButton({ clicks++ }) {
                        androidx.compose.material3.Text("Next")
                    }
                }
            }
        }
        fun pixels(): IntArray {
            compose.waitForIdle()
            val v = view!!
            val bitmap = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888)
            return try {
                compose.runOnUiThread { v.draw(android.graphics.Canvas(bitmap)) }
                IntArray(bitmap.width * bitmap.height).also {
                    bitmap.getPixels(it, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                }
            } finally { bitmap.recycle() }
        }
        compose.mainClock.advanceTimeBy(1_500)
        assertNotNull(com.utako.app.ui.effects.don)
        assertNotNull(com.utako.app.ui.effects.shu)
        val idle = pixels()
        for (node in listOf(compose.onNodeWithContentDescription("Play"), compose.onNodeWithText("Next"))) {
            node.performTouchInput { down(center); up() }
            compose.mainClock.advanceTimeBy(80)
            assertFalse("Release must draw visible motion", idle.contentEquals(pixels()))
            compose.mainClock.advanceTimeBy(2_000)
            assertTrue("Effects must stop when settled", idle.contentEquals(pixels()))
            node.performTouchInput { down(center); cancel() }
            compose.mainClock.advanceTimeBy(2_000)
            assertTrue("Cancelled presses must settle without effects", idle.contentEquals(pixels()))
        }
        compose.runOnIdle { assertEquals(2, clicks) }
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
