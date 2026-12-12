package com.utako.app.ui.nowplaying

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.utako.app.data.testSong
import com.utako.app.player.PlayerUiState
import com.utako.app.ui.components.MiniPlayer
import com.utako.app.ui.theme.MusicTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class PlayerGestureTest {
    @get:Rule val compose = createComposeRule()
    private var next = 0
    private var previous = 0
    private var opened = 0

    private fun showMini(radio: Boolean = false) = compose.setContent {
        val song = if (radio) testSong.copy(id = "radio:station") else testSong
        MusicTheme {
            MiniPlayer(
                state = PlayerUiState(current = song, durationMs = 200_000), position = { 50_000L },
                onToggle = {}, onNext = { next++ }, onOpen = { opened++ }, onPrev = { previous++ },
                modifier = Modifier.testTag("Mini player"),
            )
        }
    }

    @Test fun discTurnsOnlyWhilePlayingAndResumesWithoutJumping() {
        var playing by androidx.compose.runtime.mutableStateOf(true)
        lateinit var angle: androidx.compose.runtime.State<Float>
        compose.mainClock.autoAdvance = false
        compose.setContent { angle = com.utako.app.ui.components.rememberDiscRotation(playing, "disc") }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { org.junit.Assert.assertTrue(angle.value > 0f); playing = false }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        var paused = 0f
        compose.runOnIdle { paused = angle.value }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle {
            assertEquals(paused, angle.value, 0.001f)
            playing = true
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        repeat(3) { compose.mainClock.advanceTimeByFrame() }
        compose.mainClock.advanceTimeBy(1_000)
        compose.runOnIdle { org.junit.Assert.assertTrue("resumed angle=${angle.value}, paused=$paused", angle.value > paused) }
    }

    @Test fun miniSwipesChangeTracksWithoutOpeningPlayer() {
        showMini()
        compose.onNodeWithTag("Mini player").performTouchInput {
            swipe(Offset(width * .85f, centerY), Offset(width * .15f, centerY))
        }
        compose.runOnIdle { assertEquals(1, next); assertEquals(0, previous); assertEquals(0, opened) }
        compose.onNodeWithTag("Mini player").performTouchInput {
            swipe(Offset(width * .15f, centerY), Offset(width * .85f, centerY))
        }
        compose.runOnIdle { assertEquals(1, next); assertEquals(1, previous); assertEquals(0, opened) }
    }

    @Test fun shortOrCancelledMiniSwipeDoesNotSkip() {
        showMini()
        compose.onNodeWithTag("Mini player").performTouchInput {
            swipe(Offset(width * .5f, centerY), Offset(width * .43f, centerY))
        }
        compose.onNodeWithTag("Mini player").performTouchInput {
            down(Offset(width * .85f, centerY))
            moveTo(Offset(width * .15f, centerY), delayMillis = 200)
            cancel()
        }
        compose.runOnIdle { assertEquals(0, next); assertEquals(0, previous); assertEquals(0, opened) }
        compose.onNodeWithTag("Mini player").performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test fun pullingMiniDownDismissesItAndAllowsAnotherSong() {
        var state by androidx.compose.runtime.mutableStateOf(PlayerUiState(current = testSong))
        var closed = 0
        compose.setContent {
            MusicTheme {
                MiniPlayer(
                    state, { 0L }, {}, {}, { opened++ }, Modifier.testTag("Mini player"),
                    onClose = { closed++; state = PlayerUiState() },
                )
            }
        }
        compose.onNodeWithTag("Mini player").performTouchInput {
            swipe(Offset(centerX, height * .1f), Offset(centerX, height * 2f))
        }
        compose.waitForIdle()
        compose.onNodeWithTag("Mini player").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, closed)
            assertEquals(0, opened)
            state = PlayerUiState(current = testSong)
        }
        compose.onNodeWithTag("Mini player").performClick()
        compose.runOnIdle { assertEquals(1, opened) }
    }

    @Test fun radioMiniHasNoTrackSwipe() {
        showMini(radio = true)
        compose.onNodeWithTag("Mini player").performTouchInput {
            swipe(Offset(width * .85f, centerY), Offset(width * .15f, centerY))
        }
        compose.runOnIdle { assertEquals(0, next); assertEquals(0, previous) }
    }
}
