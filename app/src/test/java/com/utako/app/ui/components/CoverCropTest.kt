package com.utako.app.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class CoverCropTest {
    @Test fun wideYouTubeFallbackCropsEqualSidesAroundItsCenter() {
        val source = Bitmap.createBitmap(8, 4, Bitmap.Config.ARGB_8888)
        for (y in 0 until source.height) for (x in 0 until source.width) {
            source.setPixel(x, y, when (x) { 0 -> AndroidColor.RED; 1, 6 -> AndroidColor.GREEN; 2, 3, 4, 5 -> AndroidColor.BLUE; else -> AndroidColor.YELLOW })
        }
        val square = centerSquare(source)
        assertEquals(4, square.width); assertEquals(4, square.height)
        assertEquals(AndroidColor.BLUE, square.getPixel(0, 0))
        assertEquals(AndroidColor.BLUE, square.getPixel(3, 3))
    }

    @Test fun squareCoverIsReturnedUnchanged() {
        val source = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        assertEquals(source, centerSquare(source))
    }

    @Test fun tallCoverCropsEqualTopAndBottom() {
        val source = Bitmap.createBitmap(4, 8, Bitmap.Config.ARGB_8888)
        for (y in 0 until 8) for (x in 0 until 4) source.setPixel(x, y, if (y in 2..5) AndroidColor.BLUE else AndroidColor.RED)
        val square = centerSquare(source)
        assertEquals(4, square.width); assertEquals(4, square.height)
        assertEquals(AndroidColor.BLUE, square.getPixel(0, 0))
        assertEquals(AndroidColor.BLUE, square.getPixel(3, 3))
    }
}
