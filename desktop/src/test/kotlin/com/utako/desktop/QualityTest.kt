package com.utako.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QualityTest {
    @Test fun lossyShowsTheCodecAndRoundedBitrate() {
        assertEquals("Opus 160 kbps", qualityLabel("opus", 159_800.0, 48_000))
        assertEquals("AAC 128 kbps", qualityLabel("aac", 128_000.0, 44_100))
    }
    @Test fun aLossyFigureThatHighIsAnotherFilesSoOnlyTheNameShows() {
        assertEquals("Opus", qualityLabel("opus", 1_603_000.0, 48_000))
        assertEquals("Opus 512 kbps", qualityLabel("opus", 512_000.0, 48_000))
    }
    @Test fun lossyWithoutBitrateShowsJustTheName() = assertEquals("Opus", qualityLabel("opus", null, 48_000))
    @Test fun losslessIsHiResOnlyAboveCdRates() {
        assertEquals("Lossless", qualityLabel("flac", 900_000.0, 44_100))
        assertEquals("Hi-Res Lossless", qualityLabel("flac", 2_000_000.0, 96_000))
        // Only original source precision proves depth, not an s32 decoder container.
        assertEquals("Hi-Res Lossless", qualityLabel("flac", 1_600_000.0, 44_100, 24))
        assertEquals("Lossless", qualityLabel("flac", 900_000.0, 44_100, 16))
        assertEquals("Lossless", qualityLabel("alac", 4_000_000.0, 48_000))
        assertEquals("Hi-Res Lossless", qualityLabel("flac", 9_000_000.0, 384_000, 32))
    }
    @Test fun unknownIsNull() { assertNull(qualityLabel(null, null, null)); assertNull(qualityLabel("pcm_s16le", 1.0, 44_100)) }
}
