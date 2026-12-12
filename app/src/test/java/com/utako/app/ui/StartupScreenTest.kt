package com.utako.app.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.utako.app.ui.theme.MusicTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StartupScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun waitsForLocalDataThenOpensApp() {
        var ready by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MusicTheme {
                var starting by remember { mutableStateOf(true) }
                if (starting) StartupScreen(ready) { starting = false } else Text("Home ready")
            }
        }
        compose.mainClock.advanceTimeBy(2_000)
        compose.onNodeWithContentDescription("Loading Utako").assertIsDisplayed()
        compose.onNodeWithText("Home ready").assertDoesNotExist()
        compose.runOnUiThread { ready = true }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithContentDescription("Loading Utako").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithContentDescription("Loading Utako").assertDoesNotExist()
        compose.onNodeWithText("Home ready").assertIsDisplayed()
    }

    @Test fun alreadyReadyStillShowsLoadingBriefly() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MusicTheme {
                var starting by remember { mutableStateOf(true) }
                if (starting) StartupScreen(true) { starting = false } else Text("Home ready")
            }
        }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithContentDescription("Loading Utako").assertIsDisplayed()
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithText("Home ready").assertIsDisplayed()
    }
}
