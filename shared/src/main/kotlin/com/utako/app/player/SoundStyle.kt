package com.utako.app.player

import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Player shortcuts, separate from the listener's equalizer, headphone correction and tuning. */
enum class SoundStyle(
    val label: String, val description: String, val speed: Float = 1f,
    val linkedPitch: Boolean = false,
    val tune: FineTuneSetting = FineTuneSetting(),
    val reverbWet: Float = 0f, val reverbFeedback: Float = 0f,
) {
    NORMAL("Normal", "Original speed and pitch. No style effects."),
    SPED_UP("Sped up", "1.25× speed with a higher pitch.", 1.25f, true),
    SLOWED_REVERB("Slowed + reverb", "0.85× speed, lower pitch and a soft room tail.", .85f, true, reverbWet = .22f, reverbFeedback = .68f),
    NIGHTCORE("Nightcore (1.4×)", "1.4× speed and pitch, linked like a faster record.", 1.4f, true),
    LO_FI("Lo-fi", "Warm, narrow stereo with rolled-off bass and treble.", tune = FineTuneSetting(width = 65, highPassHz = 120, lowPassHz = 4500)),
    ROTATING("8D rotating stereo", "Sound moves left and right every eight seconds. Use headphones."),
    CONCERT("Concert", "A wider room sound with a longer, diffuse reverb tail.", reverbWet = .3f, reverbFeedback = .8f);

    /** Exact ratios, not rounded semitones: Nightcore at its default is precisely 1.4× pitch. */
    fun pitchRatio(speed: Float, semitones: Int): Float =
        ((if (linkedPitch) speed.toDouble() else 1.0) * 2.0.pow(semitones / 12.0)).toFloat()

    companion object {
        fun decode(name: String?): SoundStyle = entries.firstOrNull { it.name == name } ?: NORMAL
    }
}

/** Stateful stereo DSP, shared and testable without an audio backend. No allocation per sample. */
class SoundStyleDsp {
    var style = SoundStyle.NORMAL
        set(value) {
            if (field == value) return
            field = value
            clear()
            tone.setting = value.tune
        }
    var outL = 0f; private set
    var outR = 0f; private set
    private var rate = 44_100
    private var frame = 0L
    private val tone = FineTune()
    private var left = room(0)
    private var right = room(23)

    fun configure(sampleRate: Int) {
        require(sampleRate > 0)
        rate = sampleRate
        left = room(0); right = room(23)
        tone.configure(rate)
        clear()
    }

    private fun room(offset: Int) = Room(rate, offset)
    private fun clear() { frame = 0L; left.clear(); right.clear(); tone.configure(rate) }

    fun process(l: Float, r: Float) {
        var a = l; var b = r
        if (style == SoundStyle.LO_FI) { tone.process(a, b); a = tone.outL; b = tone.outR }
        if (style.reverbWet > 0f) {
            val wet = style.reverbWet
            // Cross-channel excitation makes even a hard-panned source fill the room.
            val x = left.process((a + b * .3f) / 1.3f, style.reverbFeedback)
            val y = right.process((b + a * .3f) / 1.3f, style.reverbFeedback)
            a = a * (1 - wet) + x * wet
            b = b * (1 - wet) + y * wet
        }
        if (style == SoundStyle.ROTATING) {
            val pan = .9 * sin(2 * PI * frame / (rate * 8.0))
            // Pan the complete source, so even a hard-left recording travels to both ears.
            val mid = (a + b) * .5f
            a = mid * (.7 * sqrt(1 - pan)).toFloat()
            b = mid * (.7 * sqrt(1 + pan)).toFloat()
            frame = (frame + 1) % (rate * 8L)
        }
        outL = a; outR = b
    }

    /** Four damped feedback combs into two all-pass diffusers: a room tail rather than a single echo. */
    private class Room(rate: Int, offset: Int) {
        private val combs = intArrayOf(1116, 1277, 1422, 1557).map { Delay(((it + offset) * rate / 44100).coerceAtLeast(1)) }.toTypedArray()
        private val diffusers = intArrayOf(225, 556).map { Delay(((it + offset) * rate / 44100).coerceAtLeast(1)) }.toTypedArray()
        private val damp = FloatArray(combs.size)
        fun clear() { combs.forEach { it.clear() }; diffusers.forEach { it.clear() }; damp.fill(0f) }
        fun process(x: Float, feedback: Float): Float {
            var y = 0f
            for (i in combs.indices) {
                val delayed = combs[i].read()
                damp[i] += .35f * (delayed - damp[i])
                combs[i].write(x * (1 - feedback) + damp[i] * feedback)
                y += delayed / combs.size
            }
            for (d in diffusers) {
                val delayed = d.read()
                val input = y + delayed * .5f
                d.write(input)
                y = delayed - input * .5f
            }
            return y
        }
    }
    private class Delay(size: Int) {
        private val data = FloatArray(size)
        private var at = 0
        fun read() = data[at]
        fun write(x: Float) { data[at] = x; at = (at + 1) % data.size }
        fun clear() { data.fill(0f); at = 0 }
    }
}
