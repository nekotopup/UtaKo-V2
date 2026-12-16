package com.utako.desktop

import com.utako.app.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine

enum class WindowsEngine(val label: String, val driver: String?) {
    DirectSound("DirectSound", "dsound"), WinMM("WinMM", "winmm"), KernelStreaming("WDM-KS", null), Off("Off", null);

    fun devices(): List<String> = runCatching {
        if (this == Off) emptyList() else if (this == KernelStreaming) {
            val p = ProcessBuilder(Platform.tool("utako-ks")).redirectError(ProcessBuilder.Redirect.DISCARD).start()
            try {
                check(p.waitFor(5, TimeUnit.SECONDS) && p.exitValue() == 0)
                p.inputStream.bufferedReader().use { it.readLines() }.filter(String::isNotBlank).distinct()
            } finally { p.destroy() }
        } else {
            AudioSystem.getMixerInfo().filter { mixer ->
                mixer.name != "Primary Sound Driver" && AudioSystem.getMixer(mixer).sourceLineInfo.any { it.lineClass == SourceDataLine::class.java }
            }.map { it.name }.distinct()
        }
    }.getOrDefault(emptyList())
}

data class DesktopAudio(val engine: WindowsEngine = WindowsEngine.DirectSound, val device: String = "") {
    val deviceLabel get() = device.ifEmpty { "Windows default output" }

    internal fun args(extra: List<String>, windows: Boolean, pipe: String? = null): List<String> {
        if (!windows || "--ao=null" in extra) return extra
        val options = extra.filterNot { it.startsWith("--ao=") || it.startsWith("--audio-device=") || it.startsWith("--audio-exclusive") } +
            "--audio-fallback-to-null=no"
        if (engine == WindowsEngine.Off) return options + "--audio-device=auto"
        if (engine == WindowsEngine.KernelStreaming) {
            require(!pipe.isNullOrBlank() && device.isNotBlank())
            // mpv rounds the gain for integer PCM to 1/256 steps, silencing the 5% starting volume.
            return options + listOf("--ao=pcm", "--ao-pcm-file=$pipe", "--ao-pcm-waveheader=yes", "--audio-format=float",
                "--audio-channels=stereo", "--gapless-audio=no", "--volume=5")
        }
        // WinMM's WAVEOUTCAPS device name has a 32-character buffer including the terminator.
        val name = if (engine == WindowsEngine.WinMM) device.take(31) else device
        return options + listOf("--ao=openal", "--openal-num-samples=1024", "--audio-device=" + if (name.isEmpty()) "auto" else "openal/$name")
    }
}

internal class DesktopAudioPrefs(private val prefs: Prefs) {
    private val engine = WindowsEngine.entries.find { it.name == prefs.getString("desktop_audio_engine", null) }
    private val device = prefs.getString("desktop_output_name", null).orEmpty()
    val value = MutableStateFlow(if (engine == null || (engine == WindowsEngine.KernelStreaming && device.isBlank()) ||
        device.length > 256 || device.any(Char::isISOControl)) DesktopAudio() else DesktopAudio(engine, device))

    fun set(audio: DesktopAudio) {
        require(audio.engine != WindowsEngine.KernelStreaming || audio.device.isNotBlank())
        require(audio.device.length <= 256 && audio.device.none(Char::isISOControl))
        prefs.edit().putString("desktop_audio_engine", audio.engine.name).putString("desktop_output_name", audio.device).apply()
        value.value = audio
    }
}

/** The driver opens only when mpv writes a track's WAVE header. Each track can have its own rate. */
internal class KernelStream(device: String) : AutoCloseable {
    val pipe = "\\\\.\\pipe\\utako-audio-${UUID.randomUUID()}"
    private val process = ProcessBuilder(Platform.tool("utako-ks"), pipe, device).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    val events = process.inputStream.bufferedReader()
    val alive get() = process.isAlive

    init {
        try { check(CompletableFuture.supplyAsync { events.readLine() }.get(5, TimeUnit.SECONDS) == "ready") }
        catch (e: Exception) { close(); throw e }
    }

    override fun close() { process.destroy() }
}
