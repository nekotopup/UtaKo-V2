package com.utako.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class ScrollPaneTest {
    @Test fun weightedPaneKeepsListStateAndContentPadding() {
        val list = LazyListState()
        var height = 0
        val scene = ImageComposeScene(320, 200, Density(1f)) {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.height(40.dp))
                ScrollPane(rememberScrollbarAdapter(list), Modifier.weight(1f).onSizeChanged { height = it.height }, bottomInset = 0.dp) { modifier ->
                    LazyColumn(modifier, list, contentPadding = PaddingValues(bottom = 30.dp)) {
                        items(50) { Box(Modifier.height(20.dp)) }
                    }
                }
            }
        }
        try {
            scene.render(0L)
            scene.render(16_000_000L)
            assertEquals(160, height)
            assertEquals(50, list.layoutInfo.totalItemsCount)
            assertEquals(30, list.layoutInfo.afterContentPadding)
            assertEquals(160, list.layoutInfo.viewportSize.height)
        } finally {
            scene.close()
        }
    }

    @Test fun scrollbarDoesNotStretchShortWrapContentPane() {
        val list = LazyListState()
        var height = 0
        val scene = ImageComposeScene(320, 200, Density(1f)) {
            Column(Modifier.fillMaxSize()) {
                ScrollPane(rememberScrollbarAdapter(list), Modifier.weight(1f, fill = false).heightIn(max = 120.dp).onSizeChanged { height = it.height }, bottomInset = 0.dp) { modifier ->
                    LazyColumn(modifier, list) { item { Box(Modifier.height(20.dp)) } }
                }
            }
        }
        try {
            scene.render(0L)
            scene.render(16_000_000L)
            assertEquals(20, height)
        } finally {
            scene.close()
        }
    }
}
