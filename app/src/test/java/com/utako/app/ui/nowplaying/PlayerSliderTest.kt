package com.utako.app.ui.nowplaying

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.utako.app.data.PlayerSliderStyle
import com.utako.app.ui.theme.MusicTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlayerSliderTest {
    @get:Rule val compose = createComposeRule()
    private val slider get() = compose.onNodeWithContentDescription("Song position")
    private val seeks = mutableListOf<Long>()
    private var cancelled = 0

    private fun show(style: PlayerSliderStyle, duration: Long = 200_000, initialFraction: Float = .25f, enabled: Boolean = true) = compose.setContent {
        var value by remember { mutableStateOf(initialFraction) }
        MusicTheme {
            PlayerSlider(
                value, duration, Color.Black, Color.Gray,
                onValueChange = { value = it },
                onValueChangeFinished = { seeks += seekPosition(value, duration) },
                onDragCancel = { cancelled++ }, songId = "song", style = style, enabled = enabled,
            )
        }
    }

    private fun adjustable(style: PlayerSliderStyle) {
        show(style)
        assertEquals(.25f, slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(.75f) }
        compose.runOnIdle { assertEquals(listOf(150_000L), seeks) }
        assertEquals("2:30 of 3:20", slider.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    }

    @Test fun classicKeepsAdjustableSemantics() = adjustable(PlayerSliderStyle.CLASSIC)
    @Test fun slimKeepsAdjustableSemantics() = adjustable(PlayerSliderStyle.SLIM)
    @Test fun waveKeepsAdjustableSemantics() = adjustable(PlayerSliderStyle.WAVE)

    @Test fun dragCommitsOnceOnRelease() {
        show(PlayerSliderStyle.WAVE)
        slider.performTouchInput {
            swipe(Offset(width * .25f, centerY), Offset(width * .8f, centerY))
        }
        compose.runOnIdle {
            assertEquals(1, seeks.size)
            assertTrue(seeks.single() in 140_000L..180_000L)
            assertEquals(0, cancelled)
        }
    }

    @Test fun cancellingDragDoesNotSeek() {
        show(PlayerSliderStyle.SLIM)
        slider.performTouchInput {
            down(Offset(width * .25f, centerY))
            moveTo(Offset(width * .8f, centerY), delayMillis = 200)
            cancel()
        }
        compose.runOnIdle {
            assertTrue(seeks.isEmpty())
            assertEquals(1, cancelled)
        }
    }

    @OptIn(androidx.compose.ui.test.ExperimentalTestApi::class)
    @Test fun keyboardStillAdjustsPosition() {
        show(PlayerSliderStyle.SLIM)
        slider.performSemanticsAction(SemanticsActions.RequestFocus) { assertTrue(it()) }
        slider.performKeyInput { pressKey(Key.DirectionRight) }
        compose.runOnIdle {
            assertEquals(1, seeks.size)
            assertTrue(seeks.single() > 50_000L)
            assertEquals(0, cancelled)
        }
    }

    @Test fun anotherSeekWorksAfterCancelledDrag() {
        show(PlayerSliderStyle.CLASSIC)
        slider.performTouchInput {
            down(Offset(width * .25f, centerY))
            moveTo(Offset(width * .8f, centerY), delayMillis = 200)
            cancel()
        }
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(.5f) }
        compose.runOnIdle {
            assertEquals(listOf(100_000L), seeks)
            assertEquals(1, cancelled)
        }
    }

    @Test fun invalidProgressHasSafeAdjustableSemantics() {
        show(PlayerSliderStyle.WAVE, initialFraction = Float.NaN)
        assertEquals(0f, slider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current)
        assertEquals("0:00 of 3:20", slider.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
    }

    @Test fun unavailableSeekCommandDisablesSlider() {
        show(PlayerSliderStyle.CLASSIC, enabled = false)
        slider.assertIsNotEnabled()
        compose.runOnIdle { assertTrue(seeks.isEmpty()) }
    }

    @Test fun trackChangeCancelsMaterialGesture() {
        val song = mutableStateOf("first")
        compose.setContent {
            var value by remember(song.value) { mutableStateOf(.25f) }
            PlayerSlider(value, 200_000, Color.Black, Color.Gray,
                onValueChange = { value = it },
                onValueChangeFinished = { seeks += seekPosition(value, 200_000) },
                onDragCancel = { cancelled++ }, songId = song.value, style = PlayerSliderStyle.CLASSIC)
        }
        slider.performTouchInput {
            down(Offset(width * .25f, centerY))
            moveTo(Offset(width * .8f, centerY), delayMillis = 200)
        }
        compose.runOnIdle { song.value = "second" }
        compose.waitForIdle()
        slider.performTouchInput { up() }
        compose.runOnIdle { assertTrue(seeks.isEmpty()) }
    }

    @Test fun unknownDurationDisablesSeeking() {
        show(PlayerSliderStyle.CLASSIC, duration = 0)
        slider.assertIsNotEnabled()
        compose.runOnIdle { assertTrue(seeks.isEmpty()) }
    }
}

class CoverSwipeGestureTest {
    @Test fun releaseUsesNetDistanceAndPhysicalDirection() {
        val swipe = CoverSwipeGesture(64f)
        swipe.start()
        swipe.drag(-63f)
        assertNull(swipe.finish())
        swipe.start()
        swipe.drag(-64f)
        assertEquals(CoverSwipeAction.NEXT, swipe.finish())
        swipe.start()
        swipe.drag(64f)
        assertEquals(CoverSwipeAction.PREVIOUS, swipe.finish())
        swipe.start()
        swipe.drag(-120f)
        swipe.drag(100f)
        assertNull(swipe.finish())
    }

    @Test fun cancelledOrFinishedGestureCannotSkipTwice() {
        val swipe = CoverSwipeGesture(64f)
        swipe.drag(-100f)
        assertNull(swipe.finish())
        swipe.start()
        swipe.drag(-100f)
        swipe.cancel()
        assertNull(swipe.finish())
        swipe.start()
        swipe.drag(-100f)
        assertEquals(CoverSwipeAction.NEXT, swipe.finish())
        assertNull(swipe.finish())
        swipe.start()
        assertNull(swipe.finish())
    }

    @Test fun seekPositionClampsInvalidAndOutOfRangeInput() {
        assertEquals(0L, seekPosition(Float.NaN, 200_000))
        assertEquals(0L, seekPosition(Float.POSITIVE_INFINITY, 200_000))
        assertEquals(0L, seekPosition(-1f, 200_000))
        assertEquals(200_000L, seekPosition(2f, 200_000))
        assertEquals(0L, seekPosition(.5f, -1))
    }
}
