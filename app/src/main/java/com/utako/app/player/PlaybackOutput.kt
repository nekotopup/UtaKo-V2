package com.utako.app.player

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioOutputProvider.OutputConfig
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import kotlinx.coroutines.flow.MutableStateFlow

enum class OutputMode(val label: String) {
    System("Android AudioTrack"), Mixer("USB mixer"), Oboe("Oboe Exclusive"), Usb("USB direct")
}

// Each confirmed selection is a new attempt, even when retrying the same mode.
class OutputRequest(val mode: OutputMode, val device: UsbDevice? = null)
data class OutputStatus(val mode: OutputMode, val text: String, val dac: String? = null) {
    val usbOutput = dac?.let { OutputInfo(OutputKind.Usb, it, null, null, look = OutputLook.Headphones) }
}

/** A new app process always starts on Android volume, with no remembered USB permission or gain. */
class PlaybackOutput {
    val request = MutableStateFlow(OutputRequest(OutputMode.System))
    val status = MutableStateFlow<OutputStatus?>(null)
    val usbGain = MutableStateFlow(.05f)
}

@androidx.annotation.OptIn(UnstableApi::class)
internal class PlaybackOutputProvider(
    private val context: Context,
    private val output: PlaybackOutput,
    private val disconnected: (OutputRequest, String) -> Unit,
    private val system: AudioOutputProvider = AudioTrackAudioOutputProvider.Builder(context).build(),
) : AudioOutputProvider by system {
    override fun getAudioOutput(config: OutputConfig): AudioOutput {
        val request = output.request.value
        if (request.mode == OutputMode.System) return system.getAudioOutput(config)
        try {
            check(!config.isOffload && !config.isTunneling) { "PCM decoding required" }
            if (request.mode == OutputMode.Mixer && Build.VERSION.SDK_INT >= 34) return mixer(config)
            val channels = Integer.bitCount(config.channelMask)
            check(config.encoding == C.ENCODING_PCM_16BIT && channels in 1..2 && !config.usePlaybackParameters) {
                "Requires 16-bit mono or stereo PCM"
            }
            val usb: (() -> UsbDac)? = if (request.mode == OutputMode.Usb) {
                val device = checkNotNull(request.device)
                val manager = checkNotNull(context.getSystemService(UsbManager::class.java))
                check(manager.hasPermission(device)) { "USB permission lost" }
                ({ UsbDac(device, manager) })
            } else {
                check(request.mode == OutputMode.Oboe && Build.VERSION.SDK_INT >= 26) { "AAudio unavailable" }
                null
            }
            val native = NativeOutput(config.sampleRate, channels, usb, { if (usb == null) 1f else output.usbGain.value }) {
                disconnected(request, "${request.mode.label} disconnected or stopped responding")
            }
            return track(native, OutputStatus(request.mode, "${request.mode.label} · ${config.sampleRate} Hz",
                request.device?.let { it.productName ?: "USB DAC" }))
        } catch (_: LinkageError) {
            return fallback(request, config, "Native audio unavailable")
        } catch (e: Exception) {
            return fallback(request, config, e.message ?: "Output unavailable")
        }
    }

    private fun fallback(request: OutputRequest, config: OutputConfig, reason: String): AudioOutput {
        if (request.mode == OutputMode.Usb) {
            disconnected(request, reason)
            // Do not leak audio to the phone speaker while the main thread pauses and reopens the sink.
            return object : AudioOutput by system.getAudioOutput(config) {
                override fun play() = Unit
            }
        }
        return track(system.getAudioOutput(config), OutputStatus(OutputMode.System, "$reason · Android AudioTrack"))
    }

    @RequiresApi(34)
    private fun mixer(config: OutputConfig): AudioOutput {
        val audio = context.getSystemService(AudioManager::class.java)
        val attributes = config.audioAttributes.platformAudioAttributes
        val device = checkNotNull(audio.getAudioDevicesForAttributes(attributes).singleOrNull { isUsbAudioOutput(it.type) }) {
            "Select a USB DAC as Android's media output"
        }
        val supported = audio.getSupportedMixerAttributes(device).filter {
            it.format.sampleRate == config.sampleRate && it.format.encoding == config.encoding && it.format.channelMask == config.channelMask
        }
        val mixer = checkNotNull(supported.firstOrNull { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            ?: supported.firstOrNull()) { "No matching USB mixer format at ${config.sampleRate} Hz" }
        check(audio.setPreferredMixerAttributes(attributes, device, mixer)) { "Android refused the USB mixer preference" }
        val clear = { runCatching { audio.clearPreferredMixerAttributes(attributes, device) }; Unit }
        try {
            check(audio.getPreferredMixerAttributes(attributes, device) == mixer) { "USB mixer preference unconfirmed" }
            val kind = if (mixer.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT) "Bit-perfect" else "Default"
            return track(system.getAudioOutput(config), OutputStatus(OutputMode.Mixer,
                "$kind USB mixer preference accepted · ${config.sampleRate} Hz"), clear)
        } catch (e: Exception) {
            clear()
            throw e
        }
    }

    private fun track(delegate: AudioOutput, status: OutputStatus, clear: () -> Unit = {}): AudioOutput {
        output.status.value = status
        return object : AudioOutput by delegate {
            override fun release() {
                try { delegate.release() } finally {
                    clear()
                    output.status.compareAndSet(status, null)
                }
            }
        }
    }
}
