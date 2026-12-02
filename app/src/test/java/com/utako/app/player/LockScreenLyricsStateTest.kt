package com.utako.app.player

import com.utako.app.data.LyricLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockScreenLyricsStateTest {
    private val lines = listOf(LyricLine(1_000, "First"), LyricLine(2_000, "Second"), LyricLine(4_000, "Last"))

    @Test fun neverShowsUnlessEverySafetyConditionHolds() {
        assertTrue(showLockScreenLyrics(true, true, true, true, true))
        for (off in 0..4) {
            val flags = BooleanArray(5) { it != off }
            assertFalse(showLockScreenLyrics(flags[0], flags[1], flags[2], flags[3], flags[4]))
        }
        assertFalse(showLockScreenLyrics(false, false, false, false, false))
    }

    @Test fun userPresentWinsOverStaleKeyguardState() {
        assertFalse(showLockScreenLyrics(true, true, true, true, true, unlockedSinceScreenOff = true))
        assertTrue(showLockScreenLyrics(true, true, true, true, true, unlockedSinceScreenOff = false))
    }

    @Test fun followsBoundariesSeeksAndEnd() {
        assertEquals(-1, lockScreenLyricIndex(lines, 999, 0, 0))
        assertEquals(0, lockScreenLyricIndex(lines, 1_000, 0, 0))
        assertEquals(1, lockScreenLyricIndex(lines, 2_000, 0, 0))
        assertEquals(2, lockScreenLyricIndex(lines, 99_000, 0, 0))
        assertEquals(0, lockScreenLyricIndex(lines, 1_500, 0, 0))
    }

    @Test fun clippingAndPerSongShiftMatchNowPlayingClock() {
        assertEquals(1, lockScreenLyricIndex(lines, 500, 1_200, 300))
        assertEquals(0, lockScreenLyricIndex(lines, 500, 1_200, -300))
        assertEquals(-1, lockScreenLyricIndex(lines, 0, 0, -5_000))
    }

    @Test fun emptyAndSimultaneousLinesStaySafe() {
        assertEquals(-1, lockScreenLyricIndex(emptyList(), 50_000, 0, 0))
        assertEquals(1, lockScreenLyricIndex(listOf(LyricLine(0, "A"), LyricLine(0, "B")), 0, 0, 0))
    }
}
