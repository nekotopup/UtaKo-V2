package com.utako.desktop

import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowState
import org.junit.Assert.assertEquals
import org.junit.Test

class WindowChromeTest {
    @Test fun maximizeRestoresAndCanLeaveFullscreen() {
        val state = WindowState()
        toggleMaximized(state)
        assertEquals(WindowPlacement.Maximized, state.placement)
        toggleMaximized(state)
        assertEquals(WindowPlacement.Floating, state.placement)
        state.placement = WindowPlacement.Fullscreen
        toggleMaximized(state)
        assertEquals(WindowPlacement.Floating, state.placement)
    }
}
