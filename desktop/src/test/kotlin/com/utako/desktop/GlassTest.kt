package com.utako.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassTest {
    @Test fun chromeTextStaysReadableAtEveryReflectionStrength() {
        val wasDark = Palette.dark
        try {
            for (dark in listOf(true, false)) {
                Palette.dark = dark
                for (r in listOf(0f, 1f)) for (g in listOf(0f, 1f)) for (b in listOf(0f, 1f)) {
                    val base = liquidChromeTint(dark).compositeOver(Color(r, g, b))
                    // Each radial reflection ranges from transparent to its peak; include overlaps and gradients.
                    for (mask in 0 until (1 shl LiquidReflections.size)) {
                        val surface = LiquidReflections.foldIndexed(base) { i, under, reflection ->
                            if (mask and (1 shl i) != 0) reflection.compositeOver(under) else under
                        }
                        for (text in listOf(Palette.ink, Palette.ink2, Palette.ink.copy(alpha = .7f))) {
                            val a = text.compositeOver(surface).luminance(); val z = surface.luminance()
                            val contrast = (maxOf(a, z) + .05f) / (minOf(a, z) + .05f)
                            assertTrue("dark=$dark backdrop=($r,$g,$b) mask=$mask text=$text contrast=$contrast", contrast >= 4.5f)
                        }
                    }
                }
            }
        } finally {
            Palette.dark = wasDark
        }
    }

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
