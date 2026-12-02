package com.utako.desktop

import com.utako.app.data.AppFont
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FontAppearanceTest {
    @Test fun defaultUsesOnlyBundledStaticWeights() {
        for (shift in -200..200) for (requested in 100..900 step 100) {
            for (family in listOf(Albert, Display)) {
                assertTrue(appearanceWeight(AppFont.DEFAULT, family, requested, shift) in 400..800 step 100)
            }
            for (family in listOf(Manrope, Heading)) {
                assertTrue(appearanceWeight(AppFont.DEFAULT, family, requested, shift) in 700..800 step 100)
            }
        }
        assertEquals(500, appearanceWeight(AppFont.DEFAULT, Albert, 400, 100))
        assertEquals(600, appearanceWeight(AppFont.DEFAULT, Display, 400, 0))
        assertEquals(700, appearanceWeight(AppFont.DEFAULT, Heading, 400, -200))
        assertEquals(400, appearanceWeight(AppFont.DEFAULT, Albert, 400, 50))
        assertEquals(500, appearanceWeight(AppFont.DEFAULT, Albert, 400, 51))
    }

    @Test fun systemAppliesExactShiftAndClamps() {
        assertEquals(473, appearanceWeight(AppFont.SYSTEM, Albert, 400, 73))
        assertEquals(100, appearanceWeight(AppFont.SYSTEM, Albert, 100, -200))
        assertEquals(900, appearanceWeight(AppFont.SYSTEM, Albert, 900, 200))
        assertEquals(600, appearanceWeight(AppFont.SYSTEM, Heading, 400, -200))
        assertEquals(600, appearanceWeight(AppFont.SYSTEM, Albert, 400, Int.MAX_VALUE))
    }

    @Test fun roundedAlwaysUsesFixedNormalWeight() {
        for (family in listOf(null, Albert, Display, Manrope, Heading)) {
            for (shift in -200..200) for (requested in 100..900 step 100) {
                assertEquals(400, appearanceWeight(AppFont.ROUNDED, family, requested, shift))
            }
        }
    }
}
