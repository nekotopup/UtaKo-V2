package com.utako.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.utako.app.data.ThemeMode
import com.utako.app.ui.home.SearchField
import com.utako.app.ui.theme.LocalLiquidGlass
import com.utako.app.ui.theme.MusicTheme
import com.utako.app.ui.theme.liquidSurface
import androidx.compose.material3.Text
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LiquidGlassUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun switchingGlassAndColourModeKeepsControlsUsableWithoutABlurSource() {
        var glass by mutableStateOf(false)
        var mode by mutableStateOf(ThemeMode.LIGHT)
        var query by mutableStateOf("")
        compose.setContent {
            MusicTheme(mode = mode, liquidGlass = glass) {
                Column {
                    Text(if (LocalLiquidGlass.current) "Glass on" else "Glass off")
                    Box(Modifier.liquidSurface(RoundedCornerShape(18.dp))) { Text("Readable card") }
                    SearchField(query, { query = it }, {}, hint = "Find music")
                }
            }
        }
        compose.onNodeWithText("Glass off").assertIsDisplayed()
        compose.runOnIdle { glass = true }
        compose.onNodeWithText("Glass on").assertIsDisplayed()
        compose.onNodeWithText("Readable card").assertIsDisplayed()
        compose.onNode(hasSetTextAction()).performTextInput("Song")
        compose.runOnIdle { assertEquals("Song", query); mode = ThemeMode.DARK }
        compose.onNodeWithText("Song").assertIsDisplayed()
        compose.runOnIdle { glass = false }
        compose.onNodeWithText("Glass off").assertIsDisplayed()
        compose.onNodeWithText("Song").assertIsDisplayed()
    }
}
