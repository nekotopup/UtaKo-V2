package com.utako.app.ui.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import com.utako.app.ui.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utako.app.ui.Icons

/** Home's Radio entrance card, like Spotifry: broadcast tile above the title and line. */
@Composable
fun RadioRow(onOpen: () -> Unit, modifier: Modifier = Modifier, live: String? = null) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxSize().clickable(onClickLabel = "Open Radio", onClick = onOpen).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Box(Modifier.size(58.dp).clip(RoundedCornerShape(17.dp)).background(scheme.primary.copy(alpha = .16f)), Alignment.Center) {
                Icon(Icons.Radio, null, Modifier.size(32.dp), tint = scheme.primary)
            }
        }
        Column {
            Text("Radio", style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold), maxLines = 1)
            val subtitle = if (live != null) buildAnnotatedString {
                append(live); append("  ")
                withStyle(SpanStyle(color = scheme.primary, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = .8.sp)) { append("LIVE") }
            } else buildAnnotatedString { append("Live stations and nonstop music") }
            Text(
                subtitle,
                Modifier.padding(top = 2.dp),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.sp),
                color = scheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
