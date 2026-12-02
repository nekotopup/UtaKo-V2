package com.utako.desktop

import androidx.compose.foundation.interaction.DragInteraction
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PlayerInteractionTest {
    @Test fun seekClampsInvalidAndOutOfRangeInput() {
        assertEquals(0L, seekPosition(Float.NaN, 1000))
        assertEquals(0L, seekPosition(Float.POSITIVE_INFINITY, 1000))
        assertEquals(0L, seekPosition(.5f, 0))
        assertEquals(0L, seekPosition(.5f, -1000))
        assertEquals(0L, seekPosition(-1f, 1000))
        assertEquals(500L, seekPosition(.5f, 1000))
        assertEquals(1000L, seekPosition(2f, 1000))
    }

    @Test fun cancelledDragDoesNotBecomeACompletedSeek() = runBlocking {
        val source = SeekSliderInteractions()
        val drag = DragInteraction.Start()
        source.emit(drag)
        source.emit(DragInteraction.Cancel(drag))
        assertTrue(source.takeCancelled())
        assertFalse(source.takeCancelled())
        source.tryEmit(DragInteraction.Cancel(drag))
        source.tryEmit(DragInteraction.Start())
        assertFalse(source.takeCancelled())
        source.tryEmit(DragInteraction.Stop(drag))
        assertFalse(source.takeCancelled())
    }

    @Test fun coverSwipeNeedsNetThresholdDistance() {
        assertEquals(0, coverSwipeAction(63f, 64f))
        assertEquals(0, coverSwipeAction(-63f, 64f))
        assertEquals(1, coverSwipeAction(-64f, 64f))
        assertEquals(-1, coverSwipeAction(64f, 64f))
        assertEquals(0, coverSwipeAction(Float.NaN, 64f))
        assertEquals(0, coverSwipeAction(-100f + 90f, 64f))
    }
}
