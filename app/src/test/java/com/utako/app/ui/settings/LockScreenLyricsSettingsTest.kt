package com.utako.app.ui.settings

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.utako.app.data.Settings
import com.utako.app.ui.theme.MusicTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LockScreenLyricsSettingsTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var settings: Settings

    @Before fun setUp() {
        val prefs = ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("lockscreen-settings-test", 0)
        prefs.edit().clear().commit()
        settings = Settings(prefs)
        ShadowSettings.setCanDrawOverlays(false)
    }

    @After fun tearDown() { ShadowSettings.setCanDrawOverlays(false) }

    private fun show() = compose.setContent { MusicTheme { LockScreenLyricsSettings(settings) } }

    @Test fun offByDefaultAndCancelNeverRequestsOrEnablesAccess() {
        show()
        compose.runOnIdle { assertFalse(settings.lockScreenLyrics.value) }
        compose.onNodeWithText("Lock screen lyrics").performClick()
        compose.onNodeWithText("Open permission settings").assertIsDisplayed()
        compose.runOnIdle { assertFalse(settings.lockScreenLyrics.value) }
        compose.onNodeWithText("Cancel").performClick()
        compose.onNodeWithText("Show lyrics on the lock screen?").assertDoesNotExist()
        compose.runOnIdle { assertFalse(settings.lockScreenLyrics.value) }
    }

    @Test fun grantingSpecialAccessAloneDoesNotOptInAndExistingGrantStillNeedsConfirmation() {
        ShadowSettings.setCanDrawOverlays(true)
        show()
        compose.runOnIdle { assertFalse(settings.lockScreenLyrics.value) }
        compose.onNodeWithText("Lock screen lyrics").performClick()
        compose.runOnIdle { assertFalse(settings.lockScreenLyrics.value) }
        compose.onNodeWithText("Turn on").performClick()
        compose.runOnIdle { assertTrue(settings.lockScreenLyrics.value) }
        compose.onNodeWithText("Lock screen lyrics").performClick()
        compose.runOnIdle { assertFalse(settings.lockScreenLyrics.value) }
    }

    @Test fun fullScreenNeedsSeparateConsentAndDoesNotEnableLyricsOrPermission() {
        show()
        compose.onNodeWithText("Full screen").performClick()
        compose.onNodeWithText("Use full-screen lock lyrics?").assertIsDisplayed()
        compose.runOnIdle {
            assertFalse(settings.lockLyricsFullScreen.value)
            assertFalse(settings.lockScreenLyrics.value)
        }
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertFalse(settings.lockLyricsFullScreen.value) }
        compose.onNodeWithText("Full screen").performClick()
        compose.onNodeWithText("Use full screen").performClick()
        compose.runOnIdle {
            assertTrue(settings.lockLyricsFullScreen.value)
            assertFalse(settings.lockScreenLyrics.value)
            assertFalse(android.provider.Settings.canDrawOverlays(ApplicationProvider.getApplicationContext()))
        }
    }

    @Test fun staleEnabledPreferenceIsClearedWhenPermissionWasRevoked() {
        settings.setLockScreenLyrics(true)
        show()
        compose.runOnIdle { assertFalse(settings.lockScreenLyrics.value) }
    }
}
