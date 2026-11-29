package com.utako.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassTest {
    @Test fun primaryAndSecondaryTextStayReadableThroughTintAndSheen() {
        val wasDark = Palette.dark
        try {
            for (dark in listOf(true, false)) {
                Palette.dark = dark
                // RGB cube corners include black, white and the brightest saturated backdrops.
                for (r in listOf(0f, 1f)) for (g in listOf(0f, 1f)) for (b in listOf(0f, 1f)) {
                    val backdrop = Color(r, g, b)
                    val surface = LiquidSheen.compositeOver(liquidTint(dark).compositeOver(backdrop))
                    for (text in listOf(Palette.ink, Palette.ink2)) {
                        val a = text.luminance(); val z = surface.luminance()
                        val contrast = (maxOf(a, z) + .05f) / (minOf(a, z) + .05f)
                        assertTrue("dark=$dark backdrop=$backdrop text=$text contrast=$contrast", contrast >= 4.5f)
                    }
                }
            }
        } finally {
            Palette.dark = wasDark
        }
    }
}
