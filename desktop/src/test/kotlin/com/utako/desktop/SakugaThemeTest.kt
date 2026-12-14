package com.utako.desktop

import com.utako.app.ui.effects.SakugaPressEvents

import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Test

class SakugaThemeTest {
    @Test fun bundledLetteringAndAllToggleFramesDecode() {
        for (word in listOf(com.utako.app.ui.effects.don, com.utako.app.ui.effects.shu)) {
            assertTrue(word!!.getBounds().width > 500f)
        }
        val bytes = javaClass.getResourceAsStream("/sakuga/toggle.webp")!!.use { it.readBytes() }
        org.jetbrains.skia.Image.makeFromEncoded(bytes).use {
            assertEquals(8 * 300, it.width)
            assertEquals(6 * 325, it.height)
        }
    }

    @Test fun semanticColorsStayReadableInBothModes() {
        fun contrast(a: Color, b: Color): Float {
            val x = a.luminance(); val y = b.luminance()
            return (maxOf(x, y) + .05f) / (minOf(x, y) + .05f)
        }
        for (dark in listOf(false, true)) with(sakugaColors(dark)) {
            assertEquals(Color(if (dark) 0xFF0F0D1D else 0xFFFAF9FF), background)
            listOf(onBackground to background, onSurface to surface,
                onSurfaceVariant to surfaceContainerHighest, primary to background,
                onPrimary to primary, onSecondary to secondary,
                onPrimaryContainer to primaryContainer, onSecondaryContainer to secondaryContainer,
                onTertiary to tertiary, onTertiaryContainer to tertiaryContainer,
                inverseOnSurface to inverseSurface, inversePrimary to inverseSurface,
                onError to error, onErrorContainer to errorContainer).forEach { (ink, fill) ->
                assertTrue("dark=$dark: $ink on $fill", contrast(ink, fill) >= 4.5f)
            }
            assertTrue(contrast(outline, background) >= 3f)
        }
    }

    @Test fun quickReleasesBurstButCancelsAndReducedMotionDoNot() {
        val events = SakugaPressEvents()
        val tap = PressInteraction.Press(Offset.Zero)
        assertFalse(events.accept(tap, true))
        assertTrue(events.held)
        assertTrue(events.accept(PressInteraction.Release(tap), true))
        assertFalse(events.held)
        assertFalse(events.accept(PressInteraction.Release(tap), true))
        assertFalse(events.accept(tap, true))
        assertFalse(events.accept(PressInteraction.Cancel(tap), true))
        assertFalse(events.accept(PressInteraction.Release(tap), true))
        assertFalse(events.accept(tap, false))
        assertFalse(events.accept(PressInteraction.Release(tap), false))
        assertFalse(events.held)

        val first = PressInteraction.Press(Offset.Zero)
        val second = PressInteraction.Press(Offset.Zero)
        events.accept(first, true)
        events.accept(second, true)
        assertFalse(events.accept(PressInteraction.Cancel(first), true))
        assertTrue(events.held)
        assertTrue(events.accept(PressInteraction.Release(second), true))
        assertFalse(events.held)
    }

    @Test fun originalActionFillUsesReadableInkInsteadOfWhite() {
        val contrast = (SakugaPrimary.luminance() + .05f) / (SakugaInk.luminance() + .05f)
        assertEquals(Color(0xFF8F8DF7), SakugaPrimary)
        assertEquals(Color(0xFF1D1A4A), SakugaInk)
        assertTrue(contrast >= 4.5f)
    }

    @Test fun presetRestoresPaletteAndKeepsPaperAvailable() {
        val oldSakuga = Palette.sakugaStyle
        val oldPaper = Palette.paperStyle
        val oldDark = Palette.dark
        try {
            Palette.sakugaStyle = false; Palette.paperStyle = false
            val saved = listOf(Palette.bg, Palette.ink, Palette.accent)
            Palette.sakugaStyle = true
            for (dark in listOf(false, true)) {
                Palette.dark = dark
                assertEquals(sakugaColors(dark).background, Palette.bg)
                assertEquals(sakugaColors(dark).onPrimary, Palette.onAccent)
                assertEquals(15f, uiShape(22.dp).topStart.toPx(Size(100f, 100f), Density(1f)))
            }
            Palette.sakugaStyle = false; Palette.dark = oldDark
            assertEquals(saved, listOf(Palette.bg, Palette.ink, Palette.accent))
            Palette.paperStyle = true
            assertEquals(Color(0xFFF4F1E7), Palette.bg)
            assertEquals(androidx.compose.ui.text.font.FontFamily.Monospace, Albert)
            assertEquals(0f, uiShape(22.dp).topStart.toPx(Size(100f, 100f), Density(1f)))
            assertNotNull(javaClass.classLoader.getResource("licenses/sakuga-vfx-MIT.txt"))
        } finally {
            Palette.sakugaStyle = oldSakuga; Palette.paperStyle = oldPaper; Palette.dark = oldDark
        }
    }
}
