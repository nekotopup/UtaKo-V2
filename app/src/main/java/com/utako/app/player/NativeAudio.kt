package com.utako.app.player

import android.media.AudioDeviceInfo
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.audio.AudioOutput
import java.nio.ByteBuffer

internal object NativeAudio {
    init { System.loadLibrary("utako_audio") }

    external fun usbSpeed(fd: Int): Int
    external fun open(rate: Int, channels: Int, fd: Int = -1, endpoint: Int = 0, maxBytes: Int = 0,
                      packetsPerSecond: Int = 0, feedback: Int = 0, feedbackBytes: Int = 0): Long
    external fun play(handle: Long, playing: Boolean)
    external fun write(handle: Long, data: ByteBuffer, offset: Int, bytes: Int): Int
    external fun position(handle: Long, drain: Boolean): Long
    external fun volume(handle: Long, gain: Float)
    external fun close(handle: Long)
}

/** All native calls run on Media3's playback thread. Only completed audio counts towards the clock. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class NativeOutput(
    private val rate: Int,
    private val channels: Int,
    private val usb: (() -> UsbDac)?,
    private val gain: () -> Float,
    private val disconnected: () -> Unit,
) : AudioOutput {
    private val listeners = mutableSetOf<AudioOutput.Listener>()
    private var dac: UsbDac? = null
    private var handle = open()
    private var playing = false
    private var draining = false
    private var failed = false
    private var volume = 1f
    private var written = 0L
    private var played = 0L
    private var lastProgress = 0L

    private fun open(): Long {
        val device = usb?.invoke()
        try {
            val pointer = device?.open(rate, channels) ?: NativeAudio.open(rate, channels)
            check(pointer != 0L) { if (device == null) "Exclusive stream unavailable at $rate Hz" else "USB stream unavailable" }
            dac = device
            return pointer
        } finally {
            if (dac == null) device?.close()
        }
    }

    override fun play() {
        if (failed || playing) return
        playing = true
        lastProgress = SystemClock.elapsedRealtime()
        setVolume(volume)
        NativeAudio.play(handle, true)
    }

    override fun pause() {
        if (!playing) return
        playing = false
        NativeAudio.play(handle, false)
    }

    override fun stop() { draining = true }

    override fun write(buffer: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean {
        if (failed) return false
        if (usb != null) setVolume(volume)
        val bytes = NativeAudio.write(handle, buffer, buffer.position(), buffer.remaining())
        if (bytes < 0) { fail(); return false }
        if (written == played) lastProgress = SystemClock.elapsedRealtime()
        written += bytes / (channels * 2)
        buffer.position(buffer.position() + bytes)
        return !buffer.hasRemaining()
    }

    override fun getPositionUs(): Long {
        if (!failed) {
            if (usb != null) setVolume(volume)
            val frames = NativeAudio.position(handle, draining)
            val now = SystemClock.elapsedRealtime()
            if (frames > played) {
                if (played == 0L) listeners.forEach { it.onPositionAdvancing(System.currentTimeMillis()) }
                played = frames
                lastProgress = now
            }
            if (frames < 0 || (playing && written > played && now - lastProgress > 1500)) fail()
        }
        // Round up so the sink's conversion back to frames includes the last frame at EOS.
        return (played * 1_000_000L + rate - 1) / rate
    }

    private fun fail() {
        if (!failed) { failed = true; disconnected() }
    }

    private fun close() {
        NativeAudio.close(handle)
        handle = 0
        dac?.close()
        dac = null
    }

    override fun flush() {
        close()
        written = 0
        played = 0
        draining = false
        try {
            handle = open()
            setVolume(volume)
            if (playing) NativeAudio.play(handle, true)
        } catch (_: Exception) { playing = false; fail() }
    }

    override fun release() {
        close()
        listeners.forEach { it.onReleased() }
        listeners.clear()
    }

    override fun setVolume(volume: Float) {
        this.volume = volume
        if (handle != 0L) NativeAudio.volume(handle, volume * gain())
    }

    override fun addListener(listener: AudioOutput.Listener) { listeners += listener }
    override fun removeListener(listener: AudioOutput.Listener) { listeners -= listener }
    override fun getSampleRate() = rate
    override fun getBufferSizeInFrames() = rate / 10L
    override fun getAudioSessionId() = C.AUDIO_SESSION_ID_UNSET
    override fun isOffloadedPlayback() = false
    override fun isStalled() = failed
    // Speed and pitch are applied by the sink's SonicAudioProcessor before PCM reaches this output.
    override fun getPlaybackParameters() = PlaybackParameters.DEFAULT
    override fun setPlaybackParameters(playbackParams: PlaybackParameters) = Unit
    override fun setOffloadDelayPadding(delayInFrames: Int, paddingInFrames: Int) = Unit
    override fun setOffloadEndOfStream() = Unit
    override fun attachAuxEffect(effectId: Int) = Unit
    override fun setAuxEffectSendLevel(level: Float) = Unit
    override fun setPreferredDevice(preferredDevice: AudioDeviceInfo?) = Unit
}
