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

    @Test fun auvalysGeometryMatchesBaseSizesAndCardProjection() {
        assertEquals(1080 to 1920, posterBaseSize(9.0, 16.0))
        assertEquals(1663 to 1247, posterBaseSize(4.0, 3.0))
        // A single hero card is centred and its local centre projects to its CardSpot.
        val (w, h) = posterBaseSize(9.0, 16.0)
        val hero = posterLayoutSpots(3, 1, w, h)
        assertEquals(1, hero.size)
        val spot = hero[0]
        assertTrue(spot.x > 400f && spot.x < 680f && spot.y > 800f && spot.y < 1200f)
        val m = cardMatrix(spot)
        val p = projectCard(m, 240f, 360f)
        assertEquals(spot.x, p.first, 0.5f)
        assertEquals(spot.y, p.second, 0.5f)
        // Every layout yields the requested number of clamped spots inside the safe area.
        for (ord in 0..8) {
            val spots = posterLayoutSpots(ord, 3, w, h)
            assertEquals("layout $ord", 3, spots.size)
            spots.forEach { s ->
                assertTrue("layout $ord width", s.width in 160f..960f)
                assertTrue("layout $ord x", s.x in 0f..w.toFloat())
                assertTrue("layout $ord y", s.y >= 0f && s.y <= h.toFloat())
            }
        }
    }

    @Test fun formatsAndVideoSizesMatchAuvalys() {
        assertEquals(9, posterFormatCount())
        val ratios = posterFormatRatios()
        assertEquals(9f / 16f, ratios[0], 1e-4f)
        assertEquals(4f / 3f, ratios[5], 1e-4f)
        assertEquals(3f / 2f, ratios[6], 1e-4f)
        assertEquals(16f / 9f, ratios[7], 1e-4f)
        assertEquals(1080 to 1920, posterVideoSize(9f / 16f, 1080))
        assertEquals(1440 to 1080, posterVideoSize(4f / 3f, 1080))
        assertEquals(1080 to 1080, posterVideoSize(1f, 1080))
    }

    @Test fun cutoutMaskCleanupDropsSpecksAndKeepsPerson() {
        val mask = ByteArray(100)
        mask[2 * 10 + 2] = 255.toByte()
        for (y in 5..8) for (x in 5..8) mask[y * 10 + x] = 255.toByte()
        PosterModels.cleanMask(10, 10, mask)
        assertEquals(0, mask[2 * 10 + 2].toInt() and 255)
        assertTrue((mask[6 * 10 + 6].toInt() and 255) > 200)
    }

    @Test fun retouchMaskErasesRestoresAndUndoes() {
        val rgb = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val cut = Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            for (y in 0 until 20) for (x in 0 until 20) if (x in 5..14 && y in 5..14) setPixel(x, y, Color.WHITE)
        }
        val mask = PosterMask(rgb, cut)
        assertEquals(255, mask.alphaAt(10, 10))
        assertEquals(0, mask.alphaAt(1, 1))
        mask.tap(10f, 10f, 3f)
        assertEquals(0, mask.alphaAt(10, 10))
        assertTrue(mask.undo())
        assertEquals(255, mask.alphaAt(10, 10))
        mask.lasso(listOf(0f to 0f, 20f to 0f, 20f to 10f, 0f to 10f))
        assertEquals(255, mask.alphaAt(6, 6))
        assertEquals(0, mask.alphaAt(6, 18))
        val out = mask.resultBitmap()
        assertEquals(0, Color.alpha(out.getPixel(6, 18)))
        assertEquals(255, Color.alpha(out.getPixel(6, 6)))
        out.recycle(); rgb.recycle(); cut.recycle()
    }

    @Test fun motionPhotoPacksXmpAndVideo() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0x00, 0x04, 0x00, 0x00, 0xFF.toByte(), 0xD9.toByte())
        val mp4 = java.io.File.createTempFile("poster-test", ".mp4").apply { writeBytes(byteArrayOf(1, 2, 3, 4, 5)) }
        val out = java.io.File.createTempFile("poster-test", ".jpg")
        packMotionPhoto(jpeg, mp4, out)
        val packed = out.readBytes()
        assertTrue(packed.size > jpeg.size + mp4.length())
        assertTrue(String(packed, Charsets.ISO_8859_1).contains("MotionPhoto"))
        assertTrue(packed.takeLast(5).toByteArray().contentEquals(mp4.readBytes()))
        out.delete(); mp4.delete()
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
