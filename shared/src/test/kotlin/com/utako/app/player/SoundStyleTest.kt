package com.utako.app.player

import com.utako.app.data.MemoryPrefs
import com.utako.app.data.Settings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class SoundStyleTest {
    @Test fun `style persists while normal restores speed without destroying user tuning`() {
        val prefs = MemoryPrefs()
        val settings = Settings(prefs)
        val curve = List(EQ_BANDS) { (it - 5) * 40 }
        val tuning = FineTuneSetting(balance = 12, lowPassHz = 12000, gainDb = -2)
        settings.setEq("My curve", curve)
        settings.setEqOn(true)
        settings.setTune(tuning)
        settings.setSpatialOn(true)
        settings.setSoundStyle(SoundStyle.NIGHTCORE)
        assertEquals(1.4f, settings.speed.value, 0f)
        assertEquals(1.4f, settings.soundStyle.value.pitchRatio(settings.speed.value, settings.pitch.value), 0f)
        assertEquals(SoundStyle.NIGHTCORE, Settings(prefs).soundStyle.value)
        settings.setSoundStyle(SoundStyle.NORMAL)
        val restored = Settings(prefs)
        assertEquals(1f, restored.speed.value, 0f)
        assertEquals(0, restored.pitch.value)
        assertEquals(SoundStyle.NORMAL, restored.soundStyle.value)
        assertEquals(curve, restored.eqLevels.value)
        assertTrue(restored.eqOn.value)
        assertEquals(tuning, restored.tune.value)
        assertTrue(restored.spatialOn.value)
        assertEquals(SoundStyle.NORMAL, SoundStyle.decode("unknown-future-style"))
    }

    @Test fun `linked presets use exact pitch ratios and keep advanced offset`() {
        for (style in listOf(SoundStyle.SPED_UP, SoundStyle.SLOWED_REVERB, SoundStyle.NIGHTCORE)) {
            assertEquals(style.speed, style.pitchRatio(style.speed, 0), 0f)
            assertEquals(style.speed * 2f, style.pitchRatio(style.speed, 12), 1e-6f)
        }
        assertEquals(1f, SoundStyle.NORMAL.pitchRatio(1.4f, 0), 0f)
    }

    @Test fun `reverb leaves a real bounded tail and normal clears it immediately`() {
        for (style in listOf(SoundStyle.SLOWED_REVERB, SoundStyle.CONCERT)) {
            val dsp = SoundStyleDsp().apply { configure(48000); this.style = style }
            var tail = 0f
            for (i in 0 until 48000) {
                dsp.process(if (i == 0) .8f else 0f, 0f)
                assertTrue(dsp.outL.isFinite() && dsp.outR.isFinite())
                assertTrue(abs(dsp.outL) <= 1f && abs(dsp.outR) <= 1f)
                if (i > 2400) tail += abs(dsp.outL) + abs(dsp.outR)
            }
            assertTrue("$style needs a tail, including in the opposite ear", tail > .01f)
            dsp.style = SoundStyle.NORMAL
            repeat(4800) { dsp.process(0f, 0f); assertEquals(0f, dsp.outL, 0f); assertEquals(0f, dsp.outR, 0f) }
            dsp.process(.2f, -.3f)
            assertEquals(.2f, dsp.outL, 0f); assertEquals(-.3f, dsp.outR, 0f)
        }
    }

    @Test fun `rotating stereo crosses both ears over an eight second cycle`() {
        val dsp = SoundStyleDsp().apply { configure(8000); style = SoundStyle.ROTATING }
        var first = 0f; var second = 0f
        for (frame in 0..48000) {
            dsp.process(.4f, .4f)
            if (frame == 16000) first = dsp.outR - dsp.outL
            if (frame == 48000) second = dsp.outL - dsp.outR
        }
        assertTrue(first > .2f && second > .2f)
        dsp.style = SoundStyle.NORMAL
        dsp.process(.4f, .4f)
        assertEquals(.4f, dsp.outL, 0f); assertEquals(.4f, dsp.outR, 0f)
    }

    @Test fun `format or track reset clears tails and restarts rotation`() {
        val dsp = SoundStyleDsp().apply { configure(44100); style = SoundStyle.CONCERT }
        repeat(4410) { dsp.process(.5f, -.2f) }
        dsp.configure(48000)
        repeat(4800) { dsp.process(0f, 0f); assertEquals(0f, dsp.outL, 0f); assertEquals(0f, dsp.outR, 0f) }
        dsp.style = SoundStyle.ROTATING
        dsp.process(.4f, 0f)
        val start = dsp.outL to dsp.outR
        repeat(96000) { dsp.process(.4f, 0f) }
        dsp.configure(44100)
        dsp.process(.4f, 0f)
        assertEquals(start.first, dsp.outL, 0f); assertEquals(start.second, dsp.outR, 0f)
        repeat(44100 * 8 - 1) { dsp.process(.4f, 0f) }
        dsp.process(.4f, 0f)
        assertEquals(start.first, dsp.outL, 0f); assertEquals(start.second, dsp.outR, 0f)
    }

    @Test fun `lo fi really removes high frequencies instead of changing a label`() {
        fun energy(hz: Int): Double {
            val dsp = SoundStyleDsp().apply { configure(48000); style = SoundStyle.LO_FI }
            var sum = 0.0
            for (i in 0 until 48000) {
                val sample = (.2 * sin(2 * PI * hz * i / 48000)).toFloat()
                dsp.process(sample, sample)
                if (i > 24000) sum += dsp.outL * dsp.outL
            }
            return sum
        }
        assertTrue(energy(12000) < energy(1000) * .05)
    }
}
