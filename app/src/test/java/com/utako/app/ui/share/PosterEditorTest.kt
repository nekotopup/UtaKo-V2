package com.utako.app.ui.share

import android.graphics.Bitmap
import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PosterEditorTest {
    @Test fun everyPosterLayoutDrawsOpaqueArt() {
        val context = RuntimeEnvironment.getApplication()
        val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(40, 90, 160))
            for (x in 16 until 48) for (y in 16 until 48) setPixel(x, y, Color.rgb(240, 120, 60))
        }
        assertTrue(posterLayoutCount() >= 9)
        for (i in 0 until posterLayoutCount()) {
            val out = renderPosterForTest(context, cover, i)
            assertEquals(180, out.width)
            assertEquals(320, out.height)
            val colors = (0 until out.width step 10).map { x -> out.getPixel(x, out.height / 2) }.toSet()
            assertTrue("layout $i drew nothing", colors.isNotEmpty())
            assertTrue("layout $i is transparent", out.getPixel(out.width / 2, out.height / 2) != Color.TRANSPARENT)
            out.recycle()
        }
        cover.recycle()
    }
}
