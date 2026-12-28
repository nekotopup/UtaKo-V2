package com.utako.app.ui.share.poster

import android.graphics.Bitmap
import android.graphics.Color
import com.utako.app.ui.share.poster.cutout.PersonCutout
import com.utako.app.ui.share.poster.render.CardFonts
import com.utako.app.ui.share.poster.render.CoverColors
import com.utako.app.ui.share.poster.render.PhotoLayer
import com.utako.app.ui.share.poster.render.PosterRenderer
import com.utako.app.ui.share.poster.render.RenderInput
import com.utako.app.ui.share.poster.support.Gfx
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PosterRenderPhotoTest {
    @Test fun everyBackgroundDrawsWithAPhotoAndCutout() {
        val ctx = RuntimeEnvironment.getApplication()
        val cover = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(40, 90, 160)) }
        val photo = Bitmap.createBitmap(320, 480, Bitmap.Config.ARGB_8888)
        for (y in 0 until 480) for (x in 0 until 320) photo.setPixel(x, y, if (x in 80..240 && y in 60..460) Color.RED else Color.BLUE)
        val mask = Bitmap.createBitmap(320, 480, Bitmap.Config.ALPHA_8)
        val px = ByteArray(320 * 480) { i -> if ((i % 320) in 80..240 && (i / 320) in 60..460) 255.toByte() else 0 }
        mask.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(px))
        val pm = Bitmap.createScaledBitmap(mask, 200, 300, true)
        val preview = Bitmap.createScaledBitmap(photo, 200, 300, true)
        val person = PersonCutout.personLayer(preview, pm)
        val box = PersonCutout.bounds(mask)
        val fonts = CardFonts(Gfx.jakarta(ctx, 700), Gfx.jakarta(ctx, 500), Gfx.jakarta(ctx, 600), Gfx.jakarta(ctx, 800))
        val colors = CoverColors.of(listOf(cover))
        val renderer = PosterRenderer()
        val layer = PhotoLayer(preview, 320, 480, person, pm)
        val input = RenderInput(listOf(cover), colors, layer, emptyList(), emptyMap(), emptyMap(), fonts, box)
        for (bg in Background.entries) {
            val doc = PosterDoc(songs = listOf(PosterSong("s", "Judul", "Artis")), cards = PosterLayouts.arrange(Arrangement.ORBIT, 1, PosterShape.R9x16), background = bg)
            val out = renderer.render(doc, input, 0.15f, full = false, lite = true)
            assertNotNull(out)
            out.recycle()
        }
        renderer.clear()
    }
}
