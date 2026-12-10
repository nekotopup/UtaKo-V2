package com.utako.desktop

import com.utako.app.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray

/** Applied on restart: exclusive devices cannot be shared by the two crossfade voices. */
data class DesktopAudio(val exclusive: Boolean = false, val device: String = "auto") {
    fun exclusiveOn(windows: Boolean) = windows && exclusive
    fun args(extra: List<String>, windows: Boolean): List<String> {
        if (!windows) return extra
        if (!exclusive) return extra + if (device == "auto") emptyList() else listOf("--audio-device=$device")
        val managed = listOf("ao", "audio-device", "audio-exclusive", "audio-fallback-to-null", "audio-samplerate", "audio-format", "gapless-audio", "msg-level", "volume")
        return extra.filterNot { arg -> managed.any { arg == "--$it" || arg.startsWith("--$it=") } } + listOf(
            "--ao=wasapi", "--audio-device=$device", "--audio-exclusive=yes", "--audio-fallback-to-null=no", "--gapless-audio=no",
            "--msg-level=all=warn,ao/wasapi=debug", "--volume=20",
        )
    }
    companion object {
        fun read(prefs: Prefs) = DesktopAudio(prefs.getBoolean("desktop_wasapi_exclusive", false),
            prefs.getString("desktop_audio_device", "auto")?.takeIf { it == "auto" || it.startsWith("wasapi/") } ?: "auto")
    }
}

internal class DesktopAudioPrefs(private val prefs: Prefs) {
    val value = MutableStateFlow(DesktopAudio.read(prefs))
    fun set(audio: DesktopAudio) {
        require(audio.device == "auto" || audio.device.startsWith("wasapi/"))
        prefs.edit().putBoolean("desktop_wasapi_exclusive", audio.exclusive).putString("desktop_audio_device", audio.device).apply()
        value.value = audio
    }
}

internal data class MpvAudioDevice(val name: String, val description: String)
internal fun wasapiDevices(data: JSONArray?): List<MpvAudioDevice> = buildList {
    add(MpvAudioDevice("auto", "Windows default output"))
    if (data != null) for (i in 0 until data.length()) {
        val item = data.optJSONObject(i) ?: continue
        val name = item.optString("name").takeIf { it.startsWith("wasapi/") } ?: continue
        add(MpvAudioDevice(name, item.optString("description").ifBlank { name }))
    }
}.distinctBy { it.name }

/** A successful format probe alone does not prove the device opened exclusively. */
internal class WasapiEvidence {
    var exclusive: Boolean? = null; private set
    private var accepted: Boolean? = null
    fun clear() { exclusive = null; accepted = null }
    fun log(prefix: String, text: String) {
        if (prefix != "ao/wasapi") return
        val line = text.trim()
        when {
            line == "Init wasapi done" -> exclusive = accepted
            line.startsWith("Init wasapi") || line.startsWith("Uninit wasapi") -> clear()
            line.startsWith("Accepted as ") -> {
                exclusive = null
                accepted = when { line.endsWith("(exclusive)") -> true; line.endsWith("(shared)") -> false; else -> null }
            }
        }
    }
}
