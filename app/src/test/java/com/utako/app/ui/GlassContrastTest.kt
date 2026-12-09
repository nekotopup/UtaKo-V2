package com.utako.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.utako.app.ui.theme.Ember
import com.utako.app.ui.theme.GlassTint
import com.utako.app.data.EffectLevel
import com.utako.app.ui.theme.themeBase
import com.utako.app.ui.theme.themeGlowAmount
import com.utako.app.ui.theme.contrastRatio
import com.utako.app.ui.theme.darkColors
import com.utako.app.ui.theme.lightColors
import com.utako.app.ui.theme.placeholderTones
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassContrastTest {
    private val backdrops = placeholderTones + Ember + Color.Black + Color.White + Color(0xFF22262E)

    private fun assertColor(expected: Color, actual: Color, message: String) {
        assertEquals(message, expected.red, actual.red, .001f)
        assertEquals(message, expected.green, actual.green, .001f)
        assertEquals(message, expected.blue, actual.blue, .001f)
    }

    @Test fun shadingLevelsMatchDesktopStrengthAndColour() {
        val base = Color(0xFF101010)
        val cover = Color(0xFF80A0C0)
        assertColor(base, themeBase(base, cover, EffectLevel.OFF, dark = true), "off keeps the page colour")
        assertColor(androidx.compose.ui.graphics.lerp(base, cover, .12f), themeBase(base, cover, EffectLevel.SOFT, dark = true), "dark soft")
        assertColor(androidx.compose.ui.graphics.lerp(base, cover, .10f), themeBase(base, cover, EffectLevel.SOFT, dark = false), "light soft")
        // desktop's own steps: (dark ? .12 : .10) × strength, with Strong at 1.5
        assertColor(androidx.compose.ui.graphics.lerp(base, cover, .18f), themeBase(base, cover, EffectLevel.STRONG, dark = true), "dark strong")
        assertEquals(.42f, themeGlowAmount(EffectLevel.SOFT, dark = true), .001f)
        assertEquals(.63f, themeGlowAmount(EffectLevel.STRONG, dark = true), .001f)
        assertEquals(0f, themeGlowAmount(EffectLevel.OFF, dark = false), .001f)
    }

    @Test fun contrastRatioMatchesWcagReference() {
        assertEquals(21.0, contrastRatio(Color.Black, Color.White), 0.01)
        assertEquals(1.0, contrastRatio(Color.White, Color.White), 0.001)
    }

    @Test fun darkGlassKeepsTextReadableOverWorstBackdrops() {
        backdrops.forEach { b ->
            val glass = GlassTint.dark.compositeOver(b)
            assertTrue("dark text contrast over $b", contrastRatio(darkColors.onSurface, glass) >= 4.5)
            assertTrue("dark secondary contrast over $b", contrastRatio(darkColors.onSurfaceVariant, glass) >= 4.5)
        }
    }

    @Test fun liquidGlassKeepsBothTextColoursReadableIncludingItsHighlight() {
        listOf(darkColors, lightColors, darkColors.copy(background = Color.Black)).forEach { scheme ->
            backdrops.forEach { backdrop ->
                val tinted = scheme.background.copy(alpha = GlassTint.LIQUID_ALPHA).compositeOver(backdrop)
                val highlighted = Color.White.copy(alpha = GlassTint.SHEEN_ALPHA).compositeOver(tinted)
                listOf(tinted, highlighted).forEach { glass ->
                    assertTrue("primary text over $backdrop", contrastRatio(scheme.onSurface, glass) >= 4.5)
                    assertTrue("secondary text over $backdrop", contrastRatio(scheme.onSurfaceVariant, glass) >= 4.5)
                }
            }
        }
    }

    @Test fun chromaticNavigationKeepsTextReadableWithOverlappingReflections() {
        val reflections = listOf(Color(0xFFFF646F), Color(0xFF6FE3AE), Color(0xFF729CFF)).map { it.copy(alpha = .02f) } + Color.White.copy(alpha = .04f)
        listOf(darkColors, lightColors, darkColors.copy(background = Color.Black)).forEach { scheme ->
            backdrops.forEach { backdrop ->
                val tinted = scheme.background.copy(alpha = GlassTint.NAV_ALPHA).compositeOver(backdrop)
                for (mask in 0..15) {
                    val glass = reflections.foldIndexed(tinted) { i, under, reflection ->
                        if (mask and (1 shl i) != 0) reflection.compositeOver(under) else under
                    }
                    assertTrue("navigation primary mask=$mask", contrastRatio(scheme.onSurface, glass) >= 4.5)
                    assertTrue("navigation secondary mask=$mask", contrastRatio(scheme.onSurfaceVariant, glass) >= 4.5)
                }
            }
        }
    }

    @Test fun lightGlassKeepsTextReadableOverWorstBackdrops() {
        backdrops.forEach { b ->
            val glass = GlassTint.light.compositeOver(b)
            assertTrue("light text contrast over $b", contrastRatio(lightColors.onSurface, glass) >= 4.5)
            assertTrue("light secondary contrast over $b", contrastRatio(lightColors.onSurfaceVariant, glass) >= 4.5)
        }
    }
}
