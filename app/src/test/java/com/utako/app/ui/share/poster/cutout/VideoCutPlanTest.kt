package com.utako.app.ui.share.poster.cutout

import com.utako.app.ui.share.poster.export.PosterClip
import com.utako.app.ui.share.poster.PosterJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VideoCutPlanTest {
    @Test fun theFramesCoverThePartAndTheLeadIn() {
        val p = VideoCutPlan(startMs = 5_000, lengthMs = 10_000, fadeMs = PosterClip.loopFadeMs(5_000))
        assertEquals(12, p.leadInFrames)
        assertEquals(300, p.mainFrames)
        assertEquals(312, p.totalFrames)
        assertEquals(0, VideoCutPlan(0, 8_000, PosterClip.loopFadeMs(0)).leadInFrames)
        assertEquals(5, VideoCutPlan(150, 8_000, PosterClip.loopFadeMs(150)).leadInFrames)
    }

    @Test fun leadInTimesComeJustBeforeThePart() {
        val p = VideoCutPlan(5_000, 10_000, 400)
        assertEquals(-400_000L, p.leadInTimeUs(0))
        assertEquals(-33_333L, p.leadInTimeUs(366_667))
        assertEquals(-400_000L, p.leadInFrameUs(0))
        assertTrue(kotlin.math.abs((-400_000L + 11 * 33_333L) - p.leadInFrameUs(11)) <= 5)
        val fade = PosterClip.loopFade(9_999f, 10_000, 400, p.leadInFrames)!!
        assertEquals(11, fade.index)
        assertTrue(p.leadInFrameUs(fade.index) in -40_000L..0L)
    }

    private val meta = VideoCutMeta(
        uri = "content://v/1", startMs = 4_000, lengthMs = 10_000, fadeMs = 400, frames = 312,
        maskW = 256, maskH = 448, previewW = 406, previewH = 720, videoW = 1080, videoH = 1920,
    )

    @Test fun aCutOutFitsOnlyItsOwnPart() {
        assertTrue(meta.covers("content://v/1", 4_000, 10_000))
        assertTrue(meta.covers("content://v/1", 4_000, 8_000))
        assertFalse(meta.covers("content://v/1", 4_000, 12_000))
        assertFalse(meta.covers("content://v/1", 4_100, 8_000))
        assertFalse(meta.covers("content://v/2", 4_000, 10_000))
        assertFalse(meta.copy(version = VideoCutMeta.VERSION + 1).covers("content://v/1", 4_000, 10_000))
        assertFalse(meta.copy(frames = 0).covers("content://v/1", 4_000, 10_000))
    }

    @Test fun theDescriptionSurvivesTheDisk() {
        val back = PosterJson.metaFromJson(PosterJson.metaToJson(meta))
        assertEquals(meta, back)
        assertEquals(null, PosterJson.metaFromJson("not json"))
    }

    @Test fun sizesAndLoopFade() {
        assertEquals(406 to 720, VideoCutPlan.previewSize(1080, 1920, 720))
        assertEquals(256 to 448, VideoCutPlan.netSize(406, 720, 256))
        assertEquals(448 to 256, VideoCutPlan.netSize(720, 406, 256))
        assertEquals(320 to 240, VideoCutPlan.previewSize(320, 240, 720))
        assertEquals(224 to 384, VideoCutPlan.netSize(304, 540, 224))
        assertNull(PosterClip.loopFade(9_500f, 10_000, 400, 12))
        assertNull(PosterClip.loopFade(9_900f, 10_000, 0, 12))
        assertNull(PosterClip.loopFade(9_900f, 10_000, 400, 0))
    }

    @Test fun videoClipLengthAndStartRules() {
        assertEquals(listOf(8, 10, 12), PosterClip.lengths(12_000))
        assertEquals(listOf(5), PosterClip.lengths(5_400))
        assertEquals(emptyList<Int>(), PosterClip.lengths(1_500))
        assertEquals(12, PosterClip.length(12, null))
        assertEquals(12, PosterClip.length(12, 12_000))
        assertEquals(8, PosterClip.length(9, 12_000))
        assertEquals(400L, PosterClip.defaultVideoStart(10_000, 20_000))
        assertEquals(0L, PosterClip.defaultVideoStart(10_000, 10_000))
        assertEquals(2_000L, PosterClip.videoStart(9_000, 10_000, 12_000))
        assertEquals(400L, PosterClip.loopFadeMs(400))
        assertEquals(0L, PosterClip.loopFadeMs(0))
    }
}
