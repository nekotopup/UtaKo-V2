package com.utako.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import com.utako.app.R
import com.utako.app.ui.theme.AlwaysDark
import kotlinx.coroutines.delay

@Composable
internal fun StartupScreen(ready: Boolean, onFinished: () -> Unit) {
    val finished = rememberUpdatedState(onFinished)
    LaunchedEffect(ready) {
        if (ready) {
            // Keep the mark readable without waiting for any network requests.
            delay(700)
            finished.value()
        }
    }
    val background = Color(0xFF0C0D10)
    AlwaysDark(background) {
        Box(
            Modifier.fillMaxSize().background(background)
                .clearAndSetSemantics { contentDescription = "Loading Utako" },
        ) {
            Image(
                painterResource(R.drawable.ic_launcher_preview), contentDescription = null,
                modifier = Modifier.align(Alignment.Center).size(88.dp).clip(RoundedCornerShape(22.dp)),
            )
            Column(
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
                Text("Loading Utako…", Modifier.padding(top = 16.dp), color = Color.White,
                    style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
