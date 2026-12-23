package com.utako.app.ui.share.stickers

import android.graphics.Bitmap
import android.graphics.Color
import com.utako.app.data.source.Song
import com.utako.app.ui.share.FrameMatte
import com.utako.app.ui.share.PosterDraft
import com.utako.app.ui.share.PosterVideo
import com.utako.app.ui.share.VideoFrame
import com.utako.app.ui.share.maskFramePerson
import com.utako.app.ui.share.enhance.EnhanceLevel
import com.utako.app.ui.share.PosterFormat
import com.utako.app.ui.share.PosterLayout
import com.utako.app.ui.share.PosterPhoto
import com.utako.app.ui.share.PosterSession
import com.utako.app.ui.share.PosterSticker
import com.utako.app.ui.share.PosterStyle
import com.utako.app.ui.share.PosterText
import com.utako.app.ui.share.PosterTextStyle
import com.utako.app.ui.share.ShareTarget
import com.utako.app.ui.share.cutout.MatteOps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.zip.Deflater
import java.util.zip.Inflater

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PosterModulesTest {
    private fun solid(w: Int, h: Int, c: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(c) }

    @Test fun stickerColourCutRemovesPlainBorderAndKeepsSubject() {
        val w = 24
        val h = 24
        val px = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            if (x in 6 until 18 && y in 6 until 18) Color.rgb(220, 40, 30) else Color.rgb(20, 60, 200)
        }
        val cut = StickerCut.byColour(px, w, h, tolerance = 0.5f, smooth = 0f)
        assertEquals(0, cut[0].toInt() and 0xFF)
        assertEquals(255, cut[10 * w + 10].toInt() and 0xFF)
        val bmp = StickerCut.compose(px, cut, w, h)
        assertNotNull(bmp)
        assertTrue(bmp!!.width in 8..16 && bmp.height in 8..16)
        bmp.recycle()
    }

    @Test fun stickerLibrarySavesLoadsEditsAndRemoves() {
        val context = RuntimeEnvironment.getApplication()
        val sticker = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val mask = StickerMask(4, 4, ByteArray(16) { 255.toByte() })
        val id = StickerLibrary.save(context, sticker, sticker, mask, originalHasAlpha = true, replaceId = null)
        assertNotNull(id)
        assertEquals(1, StickerLibrary.list(context).size)
        assertNotNull(StickerLibrary.load(context, id!!))
        assertNotNull(StickerLibrary.original(context, id))
        assertNotNull(StickerLibrary.mask(context, id))
        // editing an existing sticker keeps its id and position in the library
        val id2 = StickerLibrary.save(context, sticker, sticker, mask, true, id)
        assertEquals(id, id2)
        assertEquals(1, StickerLibrary.list(context).size)
        StickerLibrary.remove(context, id)
        assertTrue(StickerLibrary.list(context).isEmpty())
        assertNull(StickerLibrary.load(context, id))
        sticker.recycle()
    }

    @Test fun posterSessionSurvivesAndRestoresTheDraft() {
        val context = RuntimeEnvironment.getApplication()
        val song = Song("abc123", "Lagu Uji", "Artis Uji", 201_000, "https://example.test/cover.jpg")
        val target = ShareTarget.of(song)
        val session = PosterSession.create(context, listOf(song.id))
        val style = PosterStyle(
            format = PosterFormat.SQUARE,
            layout = PosterLayout.PILE,
            photo = PosterPhoto(key = 3, cutoutKey = 4, cutout = true, zoom = 1.4f),
            texts = listOf(PosterText(5, "Halo", PosterTextStyle.BOLD, x = .3f, y = .7f, size = 64f, angle = 4f)),
            stickers = listOf(PosterSticker(6, imageId = 7, libraryId = "lib123", x = .2f, y = .3f, scale = 1.5f)),
        )
        session.saveDoc(PosterDraft(target, style, nextId = 8))
        assertTrue(session.savePhoto(solid(8, 8, Color.BLUE)))
        assertTrue(session.saveCutout(solid(8, 8, Color.TRANSPARENT)))
        val opened = PosterSession.open(context, session.id)
        assertNotNull(opened)
        val draft = opened!!.loadDoc()
        assertNotNull(draft)
        assertEquals(song.id, draft!!.target.songs.single().id)
        assertEquals(PosterFormat.SQUARE, draft.style.format)
        assertEquals(PosterLayout.PILE, draft.style.layout)
        assertEquals(1.4f, draft.style.photo!!.zoom)
        assertEquals("Halo", draft.style.texts.single().text)
        assertEquals("lib123", draft.style.stickers.single().libraryId)
        assertEquals(8, draft.nextId)
        assertNotNull(opened.loadPhoto())
        assertNotNull(opened.loadCutout())
        opened.clearPhoto()
        assertNull(opened.loadPhoto())
        opened.delete()
        assertNull(PosterSession.open(context, session.id))
    }

    @Test fun videoBackgroundSurvivesSessionAndMatteMasksTheFrame() {
        val context = RuntimeEnvironment.getApplication()
        val session = PosterSession.create(context, listOf("s1"))
        val video = PosterVideo("content://video/1", 12_000, 1080, 1920, hasAudio = true, startMs = 400)
        val style = PosterStyle(video = video, videoEnhance = EnhanceLevel.SHARP, photo = PosterPhoto(key = 1))
        session.saveDoc(PosterDraft(ShareTarget.of(Song("s1", "A", "B", 1_000, null)), style, nextId = 2))
        val opened = PosterSession.open(context, session.id)!!
        val draft = opened.loadDoc()!!
        assertEquals(video, draft.style.video)
        assertEquals(EnhanceLevel.SHARP, draft.style.videoEnhance)
        opened.delete()

        val frame = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val matte = FrameMatte(byteArrayOf(255.toByte(), 0, 0, 255.toByte()), 2, 2)
        val person = maskFramePerson(VideoFrame(frame, 2, 2, matte))!!
        assertEquals(255, Color.alpha(person.getPixel(0, 0)))
        assertEquals(0, Color.alpha(person.getPixel(1, 0)))
        assertEquals(255, Color.alpha(person.getPixel(1, 1)))
        assertEquals(Color.RED, person.getPixel(0, 0))
        person.recycle(); frame.recycle()
    }

    @Test fun mattePackRoundTripsThroughInflater() {
        val raw = ByteArray(64) { if (it % 7 == 0) 255.toByte() else 0 }
        val out = java.io.ByteArrayOutputStream()
        val packed = MatteOps.pack(raw, Deflater(), out)
        val back = ByteArray(raw.size)
        assertTrue(MatteOps.unpack(packed, packed.size, Inflater(), back))
        assertTrue(raw.contentEquals(back))
    }
}
