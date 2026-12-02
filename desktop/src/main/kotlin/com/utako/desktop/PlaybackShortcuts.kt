package com.utako.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType

internal enum class PlaybackShortcut { Toggle, Next, Previous, Mute, VolumeUp, VolumeDown }

/** Focused-window shortcuts only. Release/focus loss rearms toggles and track changes. */
internal class PlaybackShortcuts {
    private val held = mutableSetOf<Key>()

    fun reset() = held.clear()

    fun action(key: Key, type: KeyEventType, ctrl: Boolean = false, alt: Boolean = false,
               shift: Boolean = false, meta: Boolean = false): PlaybackShortcut? {
        if (type == KeyEventType.KeyUp) { held.remove(key); return null }
        if (type != KeyEventType.KeyDown || alt || shift || meta) return null
        val action = when {
            ctrl && key == Key.DirectionRight -> PlaybackShortcut.Next
            ctrl && key == Key.DirectionLeft -> PlaybackShortcut.Previous
            ctrl && key == Key.DirectionUp -> PlaybackShortcut.VolumeUp
            ctrl && key == Key.DirectionDown -> PlaybackShortcut.VolumeDown
            !ctrl && key == Key.Spacebar -> PlaybackShortcut.Toggle
            !ctrl && key == Key.M -> PlaybackShortcut.Mute
            else -> return null
        }
        val first = held.add(key)
        return action.takeIf { first || it == PlaybackShortcut.VolumeUp || it == PlaybackShortcut.VolumeDown }
    }
}

/** Shared by slider, shortcuts and other volume callers; mute restores the last audible level. */
internal class PlaybackVolume(initial: Int, private val apply: (Int) -> Unit) {
    var percent by mutableStateOf(initial.coerceIn(0, 100))
        private set
    private var audible = percent.takeIf { it > 0 } ?: 100

    fun set(value: Int) {
        val next = value.coerceIn(0, 100)
        apply(next)
        percent = next
        if (next > 0) audible = next
    }

    fun adjust(delta: Int) = set(percent + delta)
    fun toggleMute() = set(if (percent == 0) audible else 0)
}
