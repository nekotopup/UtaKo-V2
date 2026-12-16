package com.utako.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.utako.app.data.supabase.MemorySessionStore
import com.utako.app.data.supabase.Supabase
import com.utako.app.data.youtube.YouTubeAccount
import com.utako.app.ui.theme.MusicTheme
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GoogleAccountUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun continueNeedsNoAccountConfigurationOrEmail() {
        compose.setContent { MusicTheme { Column { YouTubeBrowser() } } }
        compose.onNode(hasSetTextAction()).assertDoesNotExist()
        compose.onNodeWithText("Sign in to YouTube").assertIsEnabled().performClick()
        compose.onNodeWithText("Install or enable Chromium", substring = true).assertExists()
    }

    @Test fun emailRequiredForOptionalSync() {
        val store = MemorySessionStore()
        val api = Supabase(OkHttpClient(), "https://example.supabase.co", "test", store)
        compose.setContent { MusicTheme { Column { GoogleEmailSignIn(api) } } }
        val button = compose.onNodeWithText("Authorize sync")
        button.assertIsNotEnabled()
        val input = compose.onNode(hasSetTextAction())
        input.performTextInput("listener")
        button.performClick()
        compose.onNodeWithText("Enter a valid email address.").assertExists()
        assertNull(store.read())
        input.performTextInput("@example.com")
        compose.onNodeWithText("Enter a valid email address.").assertDoesNotExist()
        button.assertIsEnabled()
    }

    @Test fun profileShowsTheYouTubeChannelAndSignedInEmail() {
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"items":[{"id":"UC1","snippet":{"title":"Friday Music","customUrl":"@friday","thumbnails":{"high":{"url":"https://example.com/channel.jpg"}}}}]}""".toResponseBody()).build()
        }.build()
        val youtube = YouTubeAccount(client) { "test-provider-token" }
        compose.setContent { MusicTheme { Column { YouTubeProfile(youtube, "listener@example.com") } } }
        compose.waitUntil(5000) { compose.onAllNodesWithText("Friday Music").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("@friday").assertExists()
        compose.onNodeWithText("listener@example.com").assertExists()
        compose.onNodeWithContentDescription("YouTube channel profile photo").assertExists()
    }
}
