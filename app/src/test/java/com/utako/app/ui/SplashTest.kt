package com.utako.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SplashTest {
    @Test fun playsOnAColdStartOnly() {
        assertTrue(shouldPlaySplash(fresh = true, playedBefore = false, animationsOff = false))
        assertFalse(shouldPlaySplash(fresh = false, playedBefore = false, animationsOff = false))
        assertFalse(shouldPlaySplash(fresh = true, playedBefore = true, animationsOff = false))
        assertFalse(shouldPlaySplash(fresh = true, playedBefore = false, animationsOff = true))
    }

    @Test fun equalizerBarsMoveOutOfPhaseAndStayBounded() {
        for (bar in 0..4) for (frame in 0..100) {
            assertTrue(splashBarLevel(frame / 100f, bar) in 0f..1f)
        }
        assertTrue(kotlin.math.abs(splashBarLevel(0f, 0) - splashBarLevel(.125f, 0)) > .4f)
        assertTrue(kotlin.math.abs(splashBarLevel(0f, 0) - splashBarLevel(0f, 1)) > .3f)
    }

    @Test fun theLogoHasTimeToFadeBeforeTheSafetyTimeout() {
        assertTrue(SplashTime.HOLD > 0)
        assertTrue(SplashTime.FADE > 0)
        assertTrue(SplashTime.END < SplashTime.CAP_MS)
    }
}
