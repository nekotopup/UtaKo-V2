package com.utako.desktop

import com.utako.app.data.AppFont
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FontAppearanceTest {
    @Test fun paperStyleOverridesPaletteAndFontsWithoutReplacingSavedChoices() {
        val before = Palette.paperStyle
        try {
            val oldColor = Palette.bg
            val oldFont = Albert
            Palette.paperStyle = true
            assertEquals(androidx.compose.ui.graphics.Color(0xFFF4F1E7), Palette.bg)
            assertEquals(androidx.compose.ui.graphics.Color(0xFF171812), Palette.ink)
            // paper keeps the accent picked in Colours
            assertEquals(Palette.accentChoice.light, Palette.accent)
            assertEquals(androidx.compose.ui.text.font.FontFamily.Monospace, Albert)
            assertEquals(androidx.compose.ui.text.font.FontFamily.SansSerif, Heading)
            assertEquals(androidx.compose.ui.text.font.FontWeight.Bold, desktopTypography().titleLarge.fontWeight)
            assertEquals(0f, uiShape(androidx.compose.ui.unit.Dp(12f)).topStart.toPx(
                androidx.compose.ui.geometry.Size(100f, 100f), androidx.compose.ui.unit.Density(1f)))
            Palette.paperStyle = false
            assertEquals(oldColor, Palette.bg)
            assertEquals(oldFont, Albert)
        } finally { Palette.paperStyle = before }
    }

    @Test fun neoStyleOverridesPaletteShapesAndFontsWithoutReplacingSavedChoices() {
        val beforeNeo = Palette.neoStyle
        val beforeSakuga = Palette.sakugaStyle
        val beforePaper = Palette.paperStyle
        val beforeDark = Palette.dark
        val beforeAccent = Palette.accentChoice
        val beforeCustom = Palette.custom
        try {
            Palette.sakugaStyle = false; Palette.paperStyle = false; Palette.neoStyle = true
            Palette.dark = false
            // Blue is neobrutalism.dev's page; palette accent is the picked choice
            Palette.accentChoice = AccentChoice.BLUE
            Palette.custom = null
            val light = neoColors(false, NeoMain)
            assertEquals(androidx.compose.ui.graphics.Color(0xFFDCEBFE), Palette.bg)
            assertEquals(light.surface, Palette.surface)
            assertEquals(light.onSurface, Palette.ink)
            assertEquals(light.primary, Palette.accent)
            assertEquals(light.onPrimary, Palette.onAccent)
            assertEquals(light.error, Palette.danger)
            // Another accent tints the page and sets the primary
            Palette.accentChoice = AccentChoice.EMBER
            val ember = neoColors(false, AccentChoice.EMBER.light)
            assertEquals(ember.background, Palette.bg)
            assertEquals(AccentChoice.EMBER.light, Palette.accent)
            Palette.accentChoice = AccentChoice.BLUE
            val resources = (Albert as androidx.compose.ui.text.font.FontListFontFamily).map {
                (it as androidx.compose.ui.text.platform.ResourceFont).name
            }
            assertEquals(listOf("font/dmsans-400.ttf", "font/dmsans-500.ttf", "font/dmsans-600.ttf", "font/dmsans-700.ttf", "font/dmsans-800.ttf"), resources)
            assertEquals(Albert, Heading)
            assertEquals(androidx.compose.ui.text.font.FontWeight.Bold, desktopTypography().titleLarge.fontWeight)
            assertEquals(androidx.compose.ui.text.font.FontWeight.Medium, desktopTypography().bodyMedium.fontWeight)
            assertEquals(5f, uiShape(androidx.compose.ui.unit.Dp(12f)).topStart.toPx(
                androidx.compose.ui.geometry.Size(100f, 100f), androidx.compose.ui.unit.Density(1f)))
            // dark is the dark blue scheme with white borders
            Palette.accentChoice = AccentChoice.BLUE
            Palette.dark = true
            assertEquals(neoColors(true, NeoMain).background, Palette.bg)
            assertEquals(neoColors(true, NeoMain).onSurface, Palette.ink)
            assertEquals(neoColors(true, NeoMain).outline, Palette.line)
            assertTrue(javaClass.classLoader.getResource("licenses/neobrutalism-MIT.txt") != null)
        } finally {
            Palette.neoStyle = beforeNeo; Palette.sakugaStyle = beforeSakuga; Palette.paperStyle = beforePaper; Palette.dark = beforeDark
            Palette.accentChoice = beforeAccent; Palette.custom = beforeCustom
        }
    }

    private var previousFont = AppFont.DEFAULT
    private var previousWeight = 0

    @org.junit.Before fun resetAppearance() {
        previousFont = Palette.appFont
        previousWeight = Palette.fontWeight
        Palette.appFont = AppFont.DEFAULT
        Palette.fontWeight = 0
    }

    @org.junit.After fun restoreAppearance() {
        Palette.appFont = previousFont
        Palette.fontWeight = previousWeight
    }

    @Test fun liveAliasesMapEveryRequestedWeightToBundledResources() {
        val beforeFont = Palette.appFont
        val beforeWeight = Palette.fontWeight
        try {
            for (shift in listOf(-200, 0, 200)) {
                Palette.appFont = AppFont.DEFAULT
                Palette.fontWeight = shift
                for (family in listOf(Albert, Display, Manrope, Heading)) {
                    for (font in family as androidx.compose.ui.text.font.FontListFontFamily) {
                        val resource = font as androidx.compose.ui.text.platform.ResourceFont
                        assertTrue(resource.name, javaClass.classLoader.getResource(resource.name) != null)
                    }
                }
            }
            Palette.appFont = AppFont.ROUNDED
            for (family in listOf(Albert, Display, Manrope, Heading)) {
                val resources = (family as androidx.compose.ui.text.font.FontListFontFamily).map {
                    (it as androidx.compose.ui.text.platform.ResourceFont).name
                }
                assertEquals(setOf("font/tiltneon.ttf"), resources.toSet())
                assertEquals(9, resources.size)
            }
        } finally {
            Palette.appFont = beforeFont
            Palette.fontWeight = beforeWeight
        }
    }

    @Test fun defaultUsesOnlyBundledStaticWeights() {
        for (shift in -200..200) for (requested in 100..900 step 100) {
            for (family in listOf(Albert, Display)) {
                assertTrue(appearanceWeight(AppFont.DEFAULT, family, requested, shift) in 400..800 step 100)
            }
            for (family in listOf(Manrope, Heading)) {
                assertTrue(appearanceWeight(AppFont.DEFAULT, family, requested, shift) in 700..800 step 100)
            }
        }
        assertEquals(500, appearanceWeight(AppFont.DEFAULT, Albert, 400, 100))
        assertEquals(600, appearanceWeight(AppFont.DEFAULT, Display, 400, 0))
        assertEquals(700, appearanceWeight(AppFont.DEFAULT, Heading, 400, -200))
        assertEquals(400, appearanceWeight(AppFont.DEFAULT, Albert, 400, 50))
        assertEquals(500, appearanceWeight(AppFont.DEFAULT, Albert, 400, 51))
    }

    @Test fun systemAppliesExactShiftAndClamps() {
        assertEquals(473, appearanceWeight(AppFont.SYSTEM, Albert, 400, 73))
        assertEquals(100, appearanceWeight(AppFont.SYSTEM, Albert, 100, -200))
        assertEquals(900, appearanceWeight(AppFont.SYSTEM, Albert, 900, 200))
        assertEquals(600, appearanceWeight(AppFont.SYSTEM, Heading, 400, -200))
        assertEquals(600, appearanceWeight(AppFont.SYSTEM, Albert, 400, Int.MAX_VALUE))
    }

    @Test fun roundedAlwaysUsesFixedNormalWeight() {
        for (family in listOf(null, Albert, Display, Manrope, Heading)) {
            for (shift in -200..200) for (requested in 100..900 step 100) {
                assertEquals(400, appearanceWeight(AppFont.ROUNDED, family, requested, shift))
            }
        }
    }
}
