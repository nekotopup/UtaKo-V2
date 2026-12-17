package com.utako.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.utako.app.data.EffectLevel
import com.utako.app.data.MemoryPrefs
import com.utako.app.data.Settings
import com.utako.app.data.ThemeMode
import com.utako.app.ui.home.SearchField
import com.utako.app.ui.settings.AppearancePage
import com.utako.app.ui.theme.LocalLiquidGlass
import com.utako.app.ui.theme.MusicTheme
import com.utako.app.ui.theme.GlassSurface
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

    @Test fun appearanceTextFollowsDarkLightBlackAndPaperThemes() {
        var mode by mutableStateOf(ThemeMode.DARK)
        var black by mutableStateOf(false)
        var expected = Color.Unspecified
        val settings = Settings(MemoryPrefs())
        compose.setContent {
            MusicTheme(mode = mode, black = black, paperStyle = settings.paperStyle.collectAsState().value) {
                expected = androidx.compose.material3.MaterialTheme.colorScheme.onBackground
                AppearancePage(settings, {}, 0.dp)
            }
        }
        listOf(
            Triple(ThemeMode.DARK, false, false), Triple(ThemeMode.LIGHT, false, false),
            Triple(ThemeMode.DARK, true, false), Triple(ThemeMode.DARK, false, true),
        ).forEach { (theme, pureBlack, paperStyle) ->
            compose.runOnIdle { mode = theme; black = pureBlack; settings.setPaperStyle(paperStyle) }
            val option = if (paperStyle) "App icon" else "Theme mode"
            listOf("Theme & colours" to 0, "Style" to 1, "Theme" to 1, option to 2).forEach { (label, index) ->
                compose.onNode(hasScrollToIndexAction()).performScrollToIndex(index)
                val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
                compose.onNodeWithText(label, useUnmergedTree = true).performSemanticsAction(
                    androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult,
                ) { it(layouts) }
                compose.runOnIdle { assertEquals("$theme / paper=$paperStyle / $label", expected, layouts.single().layoutInput.style.color) }
            }
        }
    }

    @Test fun themeDropdownPicksSakugaNeoAndPaperAndHidesTheirColourCards() {
        val prefs = MemoryPrefs()
        val settings = Settings(prefs)
        compose.setContent {
            val sakuga by settings.sakugaStyle.collectAsState()
            val paper by settings.paperStyle.collectAsState()
            val neo by settings.neoStyle.collectAsState()
            MusicTheme(mode = ThemeMode.LIGHT, sakugaStyle = sakuga, paperStyle = paper, neoStyle = neo) { AppearancePage(settings, {}, 0.dp) }
        }
        val list = compose.onNode(hasScrollToIndexAction())
        fun pick(current: String, next: String) {
            list.performScrollToIndex(1)
            compose.onNodeWithText(current).performScrollTo().performClick()
            compose.onNodeWithText(next).performClick()
        }
        fun checkPreset(paper: Boolean, neo: Boolean = false) {
            list.performScrollToIndex(2)
            if (paper) compose.onNodeWithText("Colours").assertDoesNotExist()
            else compose.onNodeWithText("Theme mode").assertIsDisplayed()
            if (paper || neo) {
                for (label in listOf("Liquid Glass", "Ambient colours", "Glass lens effect", "Glass blur effect")) compose.onNodeWithText(label).assertDoesNotExist()
            }
            list.performScrollToIndex(2)
            compose.onNodeWithText("App icon").assertIsDisplayed()
            compose.onNodeWithText("Shading effect").assertDoesNotExist()
            list.performScrollToIndex(1)
        }
        pick("Normal", "Sakuga VFX")
        compose.runOnIdle {
            assertEquals(true, Settings(prefs).sakugaStyle.value)
            assertEquals(false, Settings(prefs).paperStyle.value)
            assertEquals(false, Settings(prefs).neoStyle.value)
        }
        checkPreset(paper = false)
        pick("Sakuga VFX", "Neo Brutalism")
        compose.runOnIdle {
            assertEquals(false, Settings(prefs).sakugaStyle.value)
            assertEquals(false, Settings(prefs).paperStyle.value)
            assertEquals(true, Settings(prefs).neoStyle.value)
            assertEquals(com.utako.app.data.ThemeStyle.NEO, Settings(prefs).themeStyle.value)
        }
        checkPreset(paper = false, neo = true)
        pick("Neo Brutalism", "Paper")
        compose.runOnIdle {
            assertEquals(false, Settings(prefs).sakugaStyle.value)
            assertEquals(true, Settings(prefs).paperStyle.value)
            assertEquals(false, Settings(prefs).neoStyle.value)
        }
        checkPreset(paper = true)
        pick("Paper", "Normal")
        list.performScrollToIndex(2)
        compose.onNodeWithText("Liquid Glass").performScrollTo().assertIsDisplayed()
        list.performScrollToIndex(4)
        compose.onNodeWithText("Shading effect").assertIsDisplayed()
    }

    @Test fun appearanceControlsPersistGlassAndThemeChoices() {
        val prefs = MemoryPrefs()
        val settings = Settings(prefs)
        compose.setContent {
            MusicTheme(mode = ThemeMode.LIGHT) { AppearancePage(settings, {}, 0.dp) }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        compose.onNodeWithContentDescription("Liquid Glass").performScrollTo().performClick()
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        compose.onNodeWithContentDescription("Glass lens effect").performScrollTo().performClick()
        compose.onNodeWithText("Soft").performScrollTo().performClick()
        compose.onNodeWithText("Strong").performClick()
        compose.onNodeWithContentDescription("Pure black").performScrollTo().performClick().assertIsSelected()
        compose.runOnIdle {
            val restored = Settings(prefs)
            assertEquals(true, restored.liquidGlass.value)
            assertEquals(false, restored.glassLens.value)
            assertEquals(EffectLevel.STRONG, restored.glassBlur.value)
            assertEquals(ThemeMode.DARK, restored.theme.value)
            assertEquals(true, restored.pureBlack.value)
        }
    }

    @Test fun appearanceChooserShowsSelectedOptionWithoutCloseButton() {
        val settings = Settings(MemoryPrefs()).apply { setLiquidGlass(true) }
        compose.setContent { MusicTheme { AppearancePage(settings, {}, 0.dp) } }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        compose.onNodeWithText("Soft").performScrollTo().performClick()
        compose.onNodeWithText("Gentle blur behind glass surfaces.").assertIsDisplayed().assertIsSelected()
        compose.onNodeWithText("Close").assertDoesNotExist()
        compose.onNodeWithText("Strong").performClick()
        compose.runOnIdle { assertEquals(EffectLevel.STRONG, settings.glassBlur.value) }
    }

    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w411dp-h891dp-xhdpi")
    @Test fun appIconPickerReplacesIconStyleAndThemeChoicePersists() {
        val prefs = MemoryPrefs()
        val settings = Settings(prefs)
        compose.setContent {
            MusicTheme(mode = ThemeMode.DARK) { AppearancePage(settings, {}, 0.dp) }
        }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
        compose.onNodeWithText("Normal").performScrollTo().performClick()
        compose.onNodeWithText("Paper").performClick()
        compose.runOnIdle { assertEquals(true, Settings(prefs).paperStyle.value) }
        compose.onNode(hasScrollToIndexAction()).performScrollToIndex(2)
        compose.onNodeWithText("App icon").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Icon style").assertDoesNotExist()
        compose.onNode(hasText("Default") and hasClickAction()).performScrollTo().performClick()
        compose.runOnIdle {
            val view = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!.decorView
            val shot = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(shot))
            java.io.File("build/utako-picker-check.png").outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        com.utako.app.ui.settings.LauncherIcon.entries.drop(1).forEach { icon ->
            compose.onNodeWithText(icon.label).performScrollTo().assertIsDisplayed()
        }
        compose.onNodeWithText("Mono").performClick()
        compose.onNodeWithText("Mono").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [28, 31, 35])
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun backdropControlsStayClickableWhenLensBlurAndGlassChange() {
        var glass by mutableStateOf(true)
        var lens by mutableStateOf(true)
        var blur by mutableStateOf(EffectLevel.SOFT)
        var clicks = 0
        compose.setContent {
            MusicTheme(mode = ThemeMode.DARK, liquidGlass = glass, glassLens = lens, glassBlur = blur) {
                Box {
                    Box(Modifier.size(240.dp).background(Color.Blue))
                    Column {
                        GlassSurface(RoundedCornerShape(20.dp), Modifier.size(120.dp, 56.dp)
                            .clickable { clicks++ }) { Text("Rounded control") }
                        GlassSurface(RectangleShape, Modifier.size(120.dp, 56.dp)
                            .clickable { clicks++ }) { Text("Square control") }
                    }
                }
            }
        }
        compose.onNodeWithText("Rounded control").performClick()
        compose.onNodeWithText("Square control").performClick()
        compose.runOnIdle { blur = EffectLevel.OFF }
        compose.onNodeWithText("Rounded control").performClick()
        compose.runOnIdle { lens = false; blur = EffectLevel.STRONG }
        compose.onNodeWithText("Rounded control").performClick()
        compose.runOnIdle { glass = false }
        compose.onNodeWithText("Rounded control").performClick()
        compose.runOnIdle { assertEquals(5, clicks) }
    }

    @Test fun switchingGlassAndColourModeKeepsControlsUsableWithoutABlurSource() {
        var glass by mutableStateOf(false)
        var mode by mutableStateOf(ThemeMode.LIGHT)
        var query by mutableStateOf("")
        compose.setContent {
            MusicTheme(mode = mode, liquidGlass = glass) {
                Column {
                    Text(if (LocalLiquidGlass.current) "Glass on" else "Glass off")
                    GlassSurface(RoundedCornerShape(18.dp)) { Text("Readable card") }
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
