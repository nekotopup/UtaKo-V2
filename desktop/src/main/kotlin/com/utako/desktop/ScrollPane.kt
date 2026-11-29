package com.utako.desktop

import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.v2.ScrollbarAdapter
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Keeps the scrollbar out of the content and lets the scrollable, not the bar, size the pane. */
@Composable
internal fun ScrollPane(
    adapter: ScrollbarAdapter,
    modifier: Modifier = Modifier,
    bottomInset: Dp = LocalBottomInset.current,
    content: @Composable (Modifier) -> Unit,
) {
    Box(modifier, propagateMinConstraints = true) {
        content(Modifier.padding(end = 12.dp))
        // A match-parent overlay cannot make a wrap-content or weighted pane grow.
        Box(Modifier.matchParentSize().padding(bottom = bottomInset)) {
            VerticalScrollbar(
                adapter = adapter,
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                style = LocalScrollbarStyle.current.copy(
                    thickness = 8.dp,
                    unhoverColor = Palette.ink.copy(alpha = .35f),
                    hoverColor = Palette.ink.copy(alpha = .65f),
                ),
            )
        }
    }
}
