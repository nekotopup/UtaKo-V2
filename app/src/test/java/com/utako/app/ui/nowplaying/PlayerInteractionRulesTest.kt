package com.utako.app.ui.nowplaying

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerInteractionRulesTest {
    @Test fun leftSkipsNextAndRightSkipsPreviousAtTheThreshold() {
        val swipe = CoverSwipeGesture(64f)
        swipe.start(); swipe.drag(-64f)
        assertEquals(CoverSwipeAction.NEXT, swipe.finish())
        swipe.start(); swipe.drag(64f)
        assertEquals(CoverSwipeAction.PREVIOUS, swipe.finish())
    }

    @Test fun shortSwipesDoNothingAndMotionAccumulates() {
        val swipe = CoverSwipeGesture(64f)
        swipe.start(); swipe.drag(-63f)
        assertNull(swipe.finish())
        swipe.start(); repeat(100) { swipe.drag(-2f) }
        assertEquals(CoverSwipeAction.NEXT, swipe.finish())
        assertNull(swipe.finish()) // only one action for the whole swipe
    }

    @Test fun cancelledAndUnstartedSwipesNeverSkip() {
        val swipe = CoverSwipeGesture(64f)
        swipe.drag(-200f)
        assertNull(swipe.finish())
        swipe.start(); swipe.drag(-200f); swipe.cancel()
        assertNull(swipe.finish())
        swipe.start(); swipe.drag(1f)
        assertNull(swipe.finish())
    }

    @Test fun directionUsesFinalDisplacementNotFarthestPoint() {
        val swipe = CoverSwipeGesture(64f)
        swipe.start(); swipe.drag(-200f); swipe.drag(180f)
        assertNull(swipe.finish())
        swipe.start(); swipe.drag(-200f); swipe.drag(300f)
        assertEquals(CoverSwipeAction.PREVIOUS, swipe.finish())
    }

    @Test fun thresholdUsesPixelsConvertedFromDpByTheCaller() {
        val swipe = CoverSwipeGesture(64f * 3f)
        swipe.start(); swipe.drag(100f)
        assertNull(swipe.finish())
        swipe.start(); swipe.drag(192f)
        assertEquals(CoverSwipeAction.PREVIOUS, swipe.finish())
    }

    @Test fun seekStaysInsideDurationAndHandlesUnknownDuration() {
        assertEquals(0L, seekPosition(-1f, 200_000))
        assertEquals(50_000L, seekPosition(.25f, 200_000))
        assertEquals(200_000L, seekPosition(1f, 200_000))
        assertEquals(200_000L, seekPosition(2f, 200_000))
        assertEquals(0L, seekPosition(.5f, 0))
        assertEquals(0L, seekPosition(.5f, -1))
        assertEquals(0L, seekPosition(Float.NaN, 200_000))
        assertEquals(0L, seekPosition(Float.POSITIVE_INFINITY, 200_000))
        assertEquals(Long.MAX_VALUE, seekPosition(1f, Long.MAX_VALUE))
    }
}
