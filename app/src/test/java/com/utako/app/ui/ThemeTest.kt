package com.utako.app.ui

import androidx.compose.ui.graphics.Color
import com.utako.app.ui.theme.darkColors
import com.utako.app.ui.theme.lightColors
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeTest {
    @Test fun darkIsDefaultPalette() {
        assertEquals(Color(0xFF0C0D10), darkColors.background)
        assertEquals(Color(0xFFF4F5F7), lightColors.background)
        assertEquals(Color(0xFFFF8A3D), darkColors.primary)
        assertEquals(Color(0xFFFFFFFF), lightColors.onPrimary)
    }

    @Test fun pureBlackKeepsCardsVisibleAndTextReadable() {
        val a = com.utako.app.ui.theme.AccentChoice.EMBER.accent!!
        val black = com.utako.app.ui.theme.darkColors(a, black = true)
        assertEquals(Color.Black, black.background)
        org.junit.Assert.assertTrue(black.surface != black.background)
        org.junit.Assert.assertTrue(com.utako.app.ui.theme.contrastRatio(black.onSurfaceVariant, black.surfaceContainerHigh) >= 4.5)
        assertEquals(com.utako.app.ui.theme.darkColors(a).primary, black.primary)
    }
}
