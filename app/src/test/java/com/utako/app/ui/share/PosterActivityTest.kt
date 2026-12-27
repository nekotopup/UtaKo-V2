package com.utako.app.ui.share.poster

import com.utako.app.data.source.Song
import com.utako.app.ui.share.ShareTarget
import com.utako.app.ui.share.poster.cutout.CutQuality
import com.utako.app.ui.share.poster.cutout.VideoCutMeta
import com.utako.app.ui.share.poster.enhance.EnhanceLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PosterActivityTest {
    @Test fun intentTargetsPosterActivityAndCarriesTheSongs() {
        val context = RuntimeEnvironment.getApplication()
        val target = ShareTarget.of(Song("id1", "Judul", "Artis", 123_000, null))
        val intent = PosterActivity.intent(context, target, listOf(Song("id2", "Lain", "Band", 99_000, null)))
        assertEquals(PosterActivity::class.java.name, intent.component?.className)
        assertNotNull(intent.getStringExtra("poster_payload"))
    }

    @Test fun thePosterDocumentSurvivesItsSessionJson() {
        val doc = PosterDoc(
            shape = PosterShape.R4x5,
            songs = listOf(PosterSong("s1", "Judul", "Artis", "https://example.test/c.jpg", 201)),
            cards = listOf(CardState(300f, 500f, 0.9f, 3f, -12f, 4f, 0.7f, true)),
            arrangement = Arrangement.COLLAGE,
            glass = GlassStyle(frost = 0.3f, shadowTone = ShadowTone.WARM, directionTouched = true),
            background = Background.BLURRED_COVER,
            vignette = 0.3f,
            photo = PhotoState(zoom = 1.4f, panX = 12f, panY = -8f, rotation = 90, mirror = true, lightColor = LightColor.GOLD, moves = false, enhance = EnhanceLevel.HD),
            look = Look(grade = Grade.FILM, glow = 0.4f, grain = 0.3f),
            stickers = listOf(StickerItem("k1", StickerKind.USER, "lib1", 100f, 200f, 1.5f, 15f, true)),
            texts = listOf(TextItem("t1", "Halo\nDunia", TextStyle.HIGHLIGHT, 2, 400f, 900f, 1.2f, -8f)),
            format = ExportFormat.JPEG,
            jpegQuality = 85,
            video = PosterVideo("content://video/1", 12_000, 1080, 1920, true, 400),
            motion = MotionChoice(MotionOutput.MOTION_PHOTO, 8, PosterSound.VIDEO, 0, 1_200),
        )
        assertEquals(doc, PosterJson.docFromJson(PosterJson.docToJson(doc)))
    }

    @Test fun theVideoCutOutDescriptionSurvivesItsDiskJson() {
        val meta = VideoCutMeta(uri = "content://v/1", startMs = 4_000, lengthMs = 10_000, fadeMs = 400, frames = 312, maskW = 256, maskH = 448, previewW = 406, previewH = 720, videoW = 1080, videoH = 1920, quality = CutQuality.FINE)
        assertEquals(meta, PosterJson.metaFromJson(PosterJson.metaToJson(meta)))
    }
}
