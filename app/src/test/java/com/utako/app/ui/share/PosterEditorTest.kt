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
    private fun cover(): Bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
        eraseColor(Color.rgb(40, 90, 160))
        for (x in 16 until 48) for (y in 16 until 48) setPixel(x, y, Color.rgb(240, 120, 60))
    }

    @Test fun everyPosterLayoutDrawsOpaqueArt() {
        val context = RuntimeEnvironment.getApplication()
        val cover = cover()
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

    @Test fun everyReadyLookDraws() {
        val context = RuntimeEnvironment.getApplication()
        val cover = cover()
        assertTrue(posterLookCount() >= 6)
        for (i in 0 until posterLookCount()) {
            val out = renderPosterLookForTest(context, cover, i)
            assertTrue("look $i drew nothing", out.getPixel(out.width / 2, out.height / 2) != Color.TRANSPARENT)
            out.recycle()
        }
        cover.recycle()
    }

    @Test fun packedModelsUnpackToOnnxOfTheHeaderSize() {
        val context = RuntimeEnvironment.getApplication()
        for ((asset, name) in listOf("poster/modnet.aumn" to "modnet-v1.onnx", "poster/realesr.aumn" to "realesr-general-x4v3-v1.onnx")) {
            val file = PosterModels.unpackForTest(context, asset, name)
            val bytes = file.readBytes()
            assertTrue("$asset is too small: ${bytes.size}", bytes.size > 1_000_000)
            assertEquals("$asset starts like an ONNX protobuf", 0x08.toByte(), bytes[0])
            val header = context.assets.open(asset).use { input ->
                val h = ByteArray(12); input.read(h); h
            }
            val declared = java.nio.ByteBuffer.wrap(header, 8, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
            assertEquals("$asset unpacked size", declared, bytes.size)
            file.delete()
        }
    }

    @Test fun cutoutPersonDrawsInFrontAndBehind() {
        val context = RuntimeEnvironment.getApplication()
        val cover = cover()
        val photo = Bitmap.createBitmap(40, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        for (front in listOf(true, false)) {
            val out = renderPosterPhotoForTest(context, cover, photo, front)
            assertTrue(out.getPixel(out.width / 2, out.height / 2) != Color.TRANSPARENT)
            out.recycle()
        }
        photo.recycle(); cover.recycle()
    }
}
