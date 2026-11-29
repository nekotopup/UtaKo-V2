package com.utako.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource

object Logo {
    @Composable
    fun painter(): Painter = painterResource("utako.png")
}
