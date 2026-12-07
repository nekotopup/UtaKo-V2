package com.utako.app.ui.nowplaying

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class AmbientPaletteTest {
    private fun art(): androidx.compose.ui.graphics.ImageBitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply {
        for (y in 0 until 4) for (x in 0 until 4) setPixel(x, y, if (x < 2) AndroidColor.RED else AndroidColor.BLUE)
    }.asImageBitmap()

    @Test fun coverPaletteSamplesDifferentPartsOfTheArt() {
        val colors = ambientPalette(art())
        assertEquals(3, colors.size)
        assertNotEquals(colors[0], colors[1])
    }

    @Test fun ambientTextPicksInkFromItsOwnContrastNotTheTheme() {
        assertEquals(Color.White, ambientInk(listOf(Color(0xFF101010), Color(0xFF202020), Color(0xFF303030)), Color.Red))
        assertEquals(Color(0xFF15181C), ambientInk(listOf(Color(0xFFF0F0F0), Color.White, Color(0xFFEEEEEE)), Color.Red))
    }
}
