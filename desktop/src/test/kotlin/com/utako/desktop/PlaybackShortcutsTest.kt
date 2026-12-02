package com.utako.desktop

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackShortcutsTest {
    @Test fun mapsWindowsAndMacTrackKeysToCtrlArrows() {
        val keys = PlaybackShortcuts()
        assertEquals(PlaybackShortcut.Next, keys.action(Key.DirectionRight, KeyEventType.KeyDown, ctrl = true))
        assertNull(keys.action(Key.DirectionRight, KeyEventType.KeyDown, ctrl = true))
        assertNull(keys.action(Key.DirectionRight, KeyEventType.KeyUp, ctrl = true))
        assertEquals(PlaybackShortcut.Next, keys.action(Key.DirectionRight, KeyEventType.KeyDown, ctrl = true))
        assertEquals(PlaybackShortcut.Previous, keys.action(Key.DirectionLeft, KeyEventType.KeyDown, ctrl = true))
    }

    @Test fun mapsPlaybackVolumeAndMuteWithoutStealingModifiedKeys() {
        val keys = PlaybackShortcuts()
        assertEquals(PlaybackShortcut.Toggle, keys.action(Key.Spacebar, KeyEventType.KeyDown))
        assertEquals(PlaybackShortcut.Mute, keys.action(Key.M, KeyEventType.KeyDown))
        assertEquals(PlaybackShortcut.VolumeUp, keys.action(Key.DirectionUp, KeyEventType.KeyDown, ctrl = true))
        assertEquals(PlaybackShortcut.VolumeDown, keys.action(Key.DirectionDown, KeyEventType.KeyDown, ctrl = true))
        assertNull(keys.action(Key.M, KeyEventType.KeyDown, alt = true))
        assertNull(keys.action(Key.DirectionRight, KeyEventType.KeyDown))
        assertNull(keys.action(Key.DirectionRight, KeyEventType.KeyDown, ctrl = true, shift = true))
        assertNull(keys.action(Key.DirectionRight, KeyEventType.KeyDown, ctrl = true, meta = true))
    }

    @Test fun resetRearmsKeyAfterFocusChanges() {
        val keys = PlaybackShortcuts()
        assertEquals(PlaybackShortcut.Toggle, keys.action(Key.Spacebar, KeyEventType.KeyDown))
        keys.reset()
        assertEquals(PlaybackShortcut.Toggle, keys.action(Key.Spacebar, KeyEventType.KeyDown))
    }

    @Test fun volumeClampsAndMuteRestoresLastAudibleLevel() {
        val applied = mutableListOf<Int>()
        val volume = PlaybackVolume(40, applied::add)
        volume.toggleMute()
        assertEquals(0, volume.percent)
        volume.toggleMute()
        assertEquals(40, volume.percent)
        volume.adjust(100)
        assertEquals(100, volume.percent)
        volume.adjust(-150)
        assertEquals(0, volume.percent)
        volume.toggleMute()
        assertEquals(100, volume.percent)
        assertEquals(listOf(0, 40, 100, 0, 100), applied)
    }
}
