package com.utako.app.ui.share.poster.support

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.utako.app.MusicApp
import com.utako.app.data.ThemeMode
import com.utako.app.ui.Icons
import com.utako.app.ui.share.poster.PosterUi
import com.utako.app.ui.theme.MusicTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** UtaKo app container, reached the same way the app's activities do. */
val Context.posterApp: com.utako.app.AppContainer get() = (applicationContext as MusicApp).container

data class Palette(
    val background: Color = Color(0xFF0B0C0F),
    val surface: Color = Color(0xFF15171C),
    val surfaceHigh: Color = Color(0xFF1E2128),
    val text: Color = Color(0xFFF2F4F7),
    val muted: Color = Color(0xFFB4BAC6),
    val faint: Color = Color(0xFF8B92A0),
    val accent: Color = Color(0xFFF2F4F7),
    val onAccent: Color = Color(0xFF0B0C0F),
    val dark: Boolean = true,
)

data class AuType(
    val display: TextStyle = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
    val title: TextStyle = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    val item: TextStyle = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    val body: TextStyle = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Normal),
    val small: TextStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    val label: TextStyle = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
    val pageTitle: TextStyle = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    val playerHeadline: TextStyle = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    val itemSmall: TextStyle = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    val caption: TextStyle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    val button: TextStyle = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    val chip: TextStyle = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
    val hero: TextStyle = TextStyle(fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold),
    val headline: TextStyle = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
)

object Au {
    val colors = Palette()
    val type = AuType()
}

object IosPop {
    fun controlFill(dark: Boolean): Color = if (dark) Color(0x5C787880) else Color(0x29787880)
    fun solid(dark: Boolean): Color = if (dark) Color(0xFF29292B) else Color(0xFFF0F0F2)
}

@Composable
fun AuvalysTheme(content: @Composable () -> Unit) {
    MusicTheme(mode = ThemeMode.DARK) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF15171C),
        contentColor = Color(0xFFF2F4F7),
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
    ) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> AuSegmented(
    options: List<T>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    dark: Boolean = true,
    label: @Composable (T) -> String,
) {
    if (options.isEmpty()) return
    val index = options.indexOf(selected)
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(9.dp)).background(IosPop.controlFill(dark)).padding(2.dp)) {
        options.forEachIndexed { i, o ->
            val chosen = i == index
            Box(
                Modifier.weight(1f).heightIn(min = 30.dp).clip(RoundedCornerShape(7.dp))
                    .background(if (chosen) (if (dark) Color(0xFF636366) else Color.White) else Color.Transparent)
                    .clickable { onSelect(o) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), style = Au.type.small.copy(fontSize = 13.sp, lineHeight = 16.sp), color = if (dark) Color.White else Color(0xFF0E1116), maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    activeColor: Color = Color.Unspecified,
    inactiveColor: Color = Color.Unspecified,
) {
    val active = if (activeColor == Color.Unspecified) Color.White else activeColor
    val rest = if (inactiveColor == Color.Unspecified) PosterUi.Track else inactiveColor
    Slider(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = active,
            inactiveTrackColor = rest,
            activeTickColor = active.copy(alpha = 0.4f),
            inactiveTickColor = rest,
        ),
    )
}

@Composable
fun <T> AuMenuButton(
    options: List<T>,
    selected: T,
    onSelect: (T) -> Unit,
    label: @Composable (T) -> String,
    modifier: Modifier = Modifier,
    icon: (T) -> ImageVector? = { null },
    dark: Boolean = true,
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    val ink = if (dark) Color.White else Color(0xFF0E1116)
    Box(modifier) {
        Row(
            Modifier.heightIn(min = 34.dp).clip(RoundedCornerShape(50)).background(IosPop.controlFill(dark))
                .clickable(enabled = enabled) { open = true }
                .padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon(selected)?.let {
                Icon(it, null, tint = ink, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label(selected), style = Au.type.item.copy(fontSize = 15.sp), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(4.dp))
            Text("▾", color = ink.copy(alpha = 0.6f), style = Au.type.small)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Color(0xFF1E2128)) {
            options.forEach { o ->
                Row(
                    Modifier.fillMaxWidth().clickable { open = false; onSelect(o) }.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (o == selected) Text("✓", color = ink, modifier = Modifier.padding(end = 8.dp)) else Spacer(Modifier.width(20.dp))
                    icon(o)?.let { Icon(it, null, tint = ink, modifier = Modifier.size(17.dp).padding(end = 2.dp)); Spacer(Modifier.width(6.dp)) }
                    Text(label(o), style = Au.type.item, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

class PopAction(
    val label: String,
    val preferred: Boolean = false,
    val destructive: Boolean = false,
    val cancel: Boolean = false,
    val enabled: Boolean = true,
    val closes: Boolean = true,
    val onClick: () -> Unit,
)

@Composable
fun IosAlert(
    title: String?,
    message: String?,
    actions: List<PopAction>,
    onDismiss: () -> Unit,
    body: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxWidth(0.84f).clip(RoundedCornerShape(16.dp)).background(Color(0xFF25262A)).padding(top = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (title != null) Text(title, style = Au.type.item.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold), color = Color.White)
            if (message != null) Text(message, style = Au.type.small.copy(fontSize = 13.sp), color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(top = 4.dp, start = 16.dp, end = 16.dp))
            if (body != null) Column(Modifier.padding(top = 8.dp)) { body() }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                actions.forEach { a ->
                    TextButton(
                        onClick = { a.onClick(); if (a.closes) onDismiss() },
                        enabled = a.enabled,
                        modifier = Modifier.weight(1f).height(46.dp),
                    ) {
                        Text(a.label, color = if (a.destructive) Color(0xFFFF453A) else Color(0xFF64A8FF), fontWeight = if (a.preferred) FontWeight.Bold else FontWeight.Normal, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun Chip(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        style = Au.type.chip.copy(fontSize = 14.sp),
        color = if (selected) PosterUi.Ink else PosterUi.Text.copy(alpha = 0.86f),
        maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (selected) Color.White else PosterUi.Pill).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 9.dp),
    )
}

@Composable
fun PillButton(text: String, icon: ImageVector? = null, filled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(50)).background(if (filled) Color.White else PosterUi.Pill).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (filled) PosterUi.Ink else PosterUi.Text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = Au.type.button, color = if (filled) PosterUi.Ink else PosterUi.Text)
    }
}

@Composable
fun RemoteImage(model: Any?, contentDescription: String?, contentScale: ContentScale, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bmp by produceState<android.graphics.Bitmap?>(null, model) {
        value = withContext(Dispatchers.IO) { Gfx.loadBitmap(context, model as? String, 512) }
    }
    bmp?.let { Image(it.asImageBitmap(), contentDescription, modifier, contentScale = contentScale) }
}

object AuIcons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(path), fill = SolidColor(Color.Black),
    ).build()
    val Image: ImageVector get() = Icons.Picture
    val Back: ImageVector get() = Icons.Back
    val Trash: ImageVector get() = Icons.Trash
    val Check: ImageVector get() = Icons.Check
    val Shuffle: ImageVector get() = Icons.Shuffle
    val Download: ImageVector get() = Icons.Download
    val Play: ImageVector get() = Icons.Play
    val Pause: ImageVector get() = Icons.Pause
    val Add = icon("add", "M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6v2z")
    val Copy = icon("copy", "M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z")
    val User = icon("person", "M12 12c2.21 0 4-1.79 4-4s-1.79-4-4-4-4 1.79-4 4 1.79 4 4 4zm0 2c-2.67 0-8 1.34-8 4v2h16v-2c0-2.66-5.33-4-8-4z")
    val Hand = icon("hand", "M13 1c-.55 0-1 .45-1 1v8h-1V3c0-.55-.45-1-1-1s-1 .45-1 1v10l-2.5-2.5c-.39-.39-1.02-.39-1.41 0s-.39 1.02 0 1.41l4.2 4.2C10.1 18.7 11.5 20 13.5 20H16c2.2 0 4-1.8 4-4V8c0-.55-.45-1-1-1s-1 .45-1 1v3h-1V6c0-.55-.45-1-1-1s-1 .45-1 1v4h-1V2c0-.55-.45-1-1-1z")
    val Sparkles = icon("sparkles", "M12 2l1.9 5.7L19.6 9l-5.7 1.9L12 16.6l-1.9-5.7L4.4 9l5.7-1.3L12 2zm6 12l.9 2.6 2.6.9-2.6.9L18 21l-.9-2.6-2.6-.9 2.6-.9L18 14zM5 15l.7 2 2 .7-2 .7L5 20.4l-.7-2-2-.7 2-.7L5 15z")
    val Replay = icon("replay", "M12 5V1L7 6l5 5V7c3.31 0 6 2.69 6 6s-2.69 6-6 6-6-2.69-6-6H4c0 4.42 3.58 8 8 8s8-3.58 8-8-3.58-8-8-8z")
}
