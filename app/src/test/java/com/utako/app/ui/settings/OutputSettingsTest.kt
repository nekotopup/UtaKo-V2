package com.utako.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.utako.app.player.OutputMode
import com.utako.app.player.PlaybackOutput
import com.utako.app.ui.theme.MusicTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class OutputSettingsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun dropdownKeepsExclusiveOutputBehindConfirmation() {
        val output = PlaybackOutput()
        compose.setContent { MusicTheme { Column { OutputSettings(output) } } }
        compose.onNodeWithText("Oboe Exclusive").assertDoesNotExist()
        compose.onNodeWithText("Android AudioTrack").performClick()
        compose.onNode(hasText("Android AudioTrack") and hasAnyAncestor(isPopup())).assertIsSelected()
        compose.onNodeWithText("Oboe Exclusive").performClick()
        compose.onNode(isPopup()).assertDoesNotExist()
        assertEquals(OutputMode.System, output.request.value.mode)
        compose.onNodeWithText("Use for this session").performClick()
        assertEquals(OutputMode.Oboe, output.request.value.mode)
        compose.onNodeWithText("Oboe Exclusive").performClick()
        compose.onNodeWithText("Android AudioTrack").performClick()
        assertEquals(OutputMode.System, output.request.value.mode)
    }
}
