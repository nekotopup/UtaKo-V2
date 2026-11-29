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

    @Test fun theLogoHasTimeToFadeBeforeTheSafetyTimeout() {
        assertTrue(SplashTime.HOLD > 0)
        assertTrue(SplashTime.FADE > 0)
        assertTrue(SplashTime.END < SplashTime.CAP_MS)
    }
}
