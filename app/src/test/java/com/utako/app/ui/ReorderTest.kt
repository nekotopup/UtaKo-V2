package com.utako.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderTest {
    @Test fun movesOnePlaceEitherWay() {
        assertEquals(listOf("b", "a", "c"), listOf("a", "b", "c").moved(0, 1))
        assertEquals(listOf("a", "c", "b"), listOf("a", "b", "c").moved(2, 1))
    }

    @Test fun movesAcrossTheList() {
        assertEquals(listOf("b", "c", "a"), listOf("a", "b", "c").moved(0, 2))
    }

    @Test fun stalePositionsLeaveListUnchanged() {
        val list = listOf("a", "b")
        assertEquals(list, list.moved(-1, 0))
        assertEquals(list, list.moved(0, -1))
        assertEquals(list, list.moved(2, 0))
        assertEquals(list, list.moved(0, 2))
        assertEquals(list, list.moved(1, 1))
        assertEquals(emptyList<String>(), emptyList<String>().moved(0, 0))
    }
}
