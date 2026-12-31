package com.utako.app.ui.temu

import android.os.Build
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon as M3Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.utako.app.AppContainer
import com.utako.app.R
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** Auvalys icon names used by Titik Temu, resolved from UtaKo's icon set plus a few Material glyphs. */
object AuIcons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        pathData = addPathNodes(path), fill = SolidColor(Color.Black),
    ).build()

    val Play: ImageVector get() = Icons.Play
    val Pause: ImageVector get() = Icons.Pause
    val Shuffle: ImageVector get() = Icons.Shuffle
    val MoreHoriz: ImageVector get() = Icons.Dots
    val More: ImageVector get() = Icons.More
    val Add: ImageVector get() = Icons.Plus
    val Share: ImageVector get() = Icons.Share
    val User: ImageVector get() = Icons.Profile
    val Close: ImageVector get() = Icons.Close
    val ChevronRight: ImageVector get() = Icons.Chevron
    val Back: ImageVector get() = Icons.Back
    val Check: ImageVector get() = Icons.Check
    val Edit: ImageVector get() = Icons.Edit
    val PlaylistAdd: ImageVector = icon("playlist_add", "M14 10H3v2h11v-2zm0-4H3v2h11V6zm4 8v-4h-2v4h-4v2h4v4h2v-4h4v-2h-4zM3 16h7v-2H3v2z")
    val Logout: ImageVector = icon("logout", "M17 7l-1.41 1.41L18.17 11H8v2h10.17l-2.58 2.58L17 17l5-5zM4 5h8V3H4c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h8v-2H4V5z")
    val Qr: ImageVector = icon("qr", "M3 3h8v8H3V3zm2 2v4h4V5H5zm8-2h8v8h-8V3zm2 2v4h4V5h-4zM3 13h8v8H3v-8zm2 2v4h4v-4H5zm13-2h3v2h-3v-2zm-5 0h3v2h-3v-2zm5 4h3v4h-3v-4zm-5 2h3v2h-3v-2z")
    val Copy: ImageVector = icon("copy", "M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z")
    val Warning: ImageVector = icon("warning", "M1 21h22L12 2 1 21zm12-3h-2v-2h2v2zm0-4h-2v-4h2v4z")
}

// ---------------------------------------------------------------------------------------------------------------------
// Motion / press helpers
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun Modifier.pressScale(interactions: InteractionSource, normal: Float = 0.97f, ios: Float = normal - 0.05f): Modifier {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(interactions) {
        interactions.interactions.collect { i ->
            when (i) {
                is PressInteraction.Press -> launch { scale.animateTo(normal, spring(dampingRatio = 0.6f, stiffness = 900f)) }
                is PressInteraction.Release, is PressInteraction.Cancel ->
                    launch { scale.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 500f)) }
            }
        }
    }
    return this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

@Composable
fun Modifier.popPress(interactions: InteractionSource, color: Color = IosPop.pressed(Au.colors.dark)): Modifier {
    val level = remember { Animatable(0f) }
    LaunchedEffect(interactions) {
        interactions.interactions.collect { i ->
            when (i) {
                is PressInteraction.Press -> launch { level.animateTo(1f, tween(40)) }
                is PressInteraction.Release, is PressInteraction.Cancel -> launch { level.animateTo(0f, tween(200)) }
            }
        }
    }
    return this.drawBehind {
        val a = level.value
        if (a > 0f) drawRect(color, alpha = a)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.specClick(
    interactions: MutableInteractionSource,
    scale: Float? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
): Modifier {
    val haptic = LocalHapticFeedback.current
    val base = if (scale != null) this.pressScale(interactions, normal = scale) else this
    return base.combinedClickable(
        interactionSource = interactions,
        indication = null,
        enabled = enabled,
        onClick = onClick,
        onLongClick = onLongClick?.let { l -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); l() } },
    )
}

// ---------------------------------------------------------------------------------------------------------------------
// Top bars & page metrics
// ---------------------------------------------------------------------------------------------------------------------

val TopBarHeight: Dp = 64.dp

@Composable
fun topRoom(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + TopBarHeight

fun scrolledPx(list: androidx.compose.foundation.lazy.LazyListState, cap: Float = 100_000f): Float =
    if (list.firstVisibleItemIndex > 0) cap else list.firstVisibleItemScrollOffset.toFloat()

fun pushedScrim(scrolledPx: Float, density: Float): Float = ((scrolledPx - 8f * density) / (44f * density)).coerceIn(0f, 1f)

@Composable
fun BoxScope.PushedTopBar(
    title: String?,
    onBack: () -> Unit,
    scrim: () -> Float,
    modifier: Modifier = Modifier,
    titleAlpha: () -> Float = { 1f },
    close: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val c = Au.colors
    val page = c.background
    Box(
        modifier
            .align(Alignment.TopStart)
            .fillMaxWidth()
            .drawBehind {
                val a = scrim()
                if (a > 0f) drawRect(page.copy(alpha = a))
            }
            .statusBarsPadding()
            .height(TopBarHeight),
    ) {
        Row(Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            val interactions = remember { MutableInteractionSource() }
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(interactions, null, role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                M3Icon(if (close) AuIcons.Close else AuIcons.Back, stringResource(if (close) R.string.spec_close else R.string.spec_back), tint = c.text, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(4.dp))
            Box(Modifier.weight(1f).graphicsLayer { alpha = titleAlpha() }, contentAlignment = Alignment.CenterStart) {
                if (title != null) Text(title, style = Ts.section, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            actions()
        }
    }
}

@Composable
fun BarAction(icon: ImageVector, contentDescription: String?, enabled: Boolean = true, tint: Color = Au.colors.muted, onClick: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(interactions, null, enabled = enabled, role = Role.Button, onClick = onClick).alpha(if (enabled) 1f else 0.38f),
        contentAlignment = Alignment.Center,
    ) { M3Icon(icon, contentDescription, tint = tint, modifier = Modifier.size(24.dp)) }
}

// ---------------------------------------------------------------------------------------------------------------------
// Buttons & rows
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun InkPillButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, height: Dp = 52.dp, onClick: () -> Unit) {
    val c = Au.colors
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier
            .height(height)
            .pressScale(interactions)
            .clip(AuShape.Pill)
            .background(if (enabled) c.accent else c.accent.copy(alpha = 0.45f))
            .clickable(interactions, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            M3Icon(icon, null, tint = c.onAccent, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = Au.type.button, color = c.onAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun GlassPillButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, trailingIcon: ImageVector? = null, height: Dp = 44.dp, onClick: () -> Unit) {
    val c = Au.colors
    val interactions = remember { MutableInteractionSource() }
    Row(
        modifier
            .height(height)
            .pressScale(interactions)
            .clip(AuShape.Pill)
            .background(c.surfaceHigh)
            .border(1.dp, c.line, AuShape.Pill)
            .clickable(interactions, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            M3Icon(icon, null, tint = c.text, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = Au.type.button, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (trailingIcon != null) {
            Spacer(Modifier.width(6.dp))
            M3Icon(trailingIcon, null, tint = c.text, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun InkTextButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Au.colors.text) {
    Box(
        modifier.heightIn(min = 32.dp).clip(AuShape.Pill).clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Ts.button, color = color, maxLines = 1) }
}

@Composable
fun GlassCircle(icon: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, size: Dp = 48.dp, iconSize: Dp = 22.dp, enabled: Boolean = true, onClick: () -> Unit) {
    val c = Au.colors
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(size)
            .pressScale(interactions)
            .clip(CircleShape)
            .background(c.surfaceHigh)
            .border(1.dp, c.line, CircleShape)
            .clickable(interactions, null, enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.38f),
        contentAlignment = Alignment.Center,
    ) { M3Icon(icon, contentDescription, tint = c.text, modifier = Modifier.size(iconSize)) }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupRow(
    title: String,
    icon: ImageVector? = null,
    subtitle: String? = null,
    chevron: Boolean = true,
    enabled: Boolean = true,
    onClick: (() -> Unit)?,
) {
    val c = Au.colors
    val interactions = remember { MutableInteractionSource() }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(if (onClick != null && enabled) Modifier.specClick(interactions, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            M3Icon(icon, null, tint = c.text, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Ts.rowTitle, color = if (enabled) c.text else c.text.copy(alpha = 0.38f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, style = Ts.secondary, color = if (enabled) c.muted else c.text.copy(alpha = 0.38f), maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
        if (chevron && onClick != null) {
            Spacer(Modifier.width(8.dp))
            M3Icon(AuIcons.ChevronRight, null, tint = c.faint, modifier = Modifier.size(20.dp))
        }
    }
}

enum class RowState { NORMAL, ACTIVE, SELECTED }

@Composable
fun SpecRow(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    state: RowState = RowState.NORMAL,
    enabled: Boolean = true,
    badges: @Composable RowScope.() -> Unit = {},
    leading: (@Composable BoxScope.() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val c = Au.colors
    val interactions = remember { MutableInteractionSource() }
    val bg = when (state) {
        RowState.NORMAL -> Color.Transparent
        RowState.ACTIVE -> c.surfaceHigh
        RowState.SELECTED -> c.surfaceHigher
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(bg)
            .specClick(interactions, scale = 0.985f, enabled = enabled, onLongClick = onLongClick, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) Box(Modifier.padding(6.dp).size(48.dp), contentAlignment = Alignment.Center, content = leading)
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(title, style = Ts.rowTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                badges()
                if (!subtitle.isNullOrEmpty()) Text(subtitle, style = Ts.secondary, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun BoxScope.RowCover(url: String?, active: Boolean = false, playing: Boolean = false) {
    Cover(seed = url.orEmpty(), thumbnailUrl = url, localPath = null, size = 48.dp, modifier = Modifier.matchParentSize(), shape = AuShape.Cover)
    if (active) {
        Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.38f)), contentAlignment = Alignment.Center) {
            M3Icon(if (playing) AuIcons.Pause else AuIcons.Play, null, tint = Color.White, modifier = Modifier.size(22.dp))
        }
    }
}

@Composable
fun RowMoreButton(onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { M3Icon(AuIcons.More, stringResource(R.string.spec_more_options), tint = Au.colors.text.copy(alpha = if (enabled) 1f else 0.38f), modifier = Modifier.size(24.dp)) }
}

fun formatDuration(sec: Int?): String {
    if (sec == null || sec <= 0) return ""
    val d = sec / 86400
    val h = (sec % 86400) / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return when {
        d > 0 -> "%d:%02d:%02d:%02d".format(d, h, m, s)
        h > 0 -> "%d:%02d:%02d".format(h, m, s)
        else -> "%d:%02d".format(m, s)
    }
}

fun joinArtists(names: List<String>): String = names.filter { it.isNotBlank() }.joinToString(", ")

// ---------------------------------------------------------------------------------------------------------------------
// Loaders & toasts
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun BrandLoader(modifier: Modifier = Modifier, size: Dp = 40.dp, accent: Color = Color.Unspecified) {
    val phase = rememberInfiniteTransition(label = "brand").animateFloat(0f, 1f, infiniteRepeatable(tween(1300, easing = LinearEasing)), label = "bars")
    val ink = Au.colors.text
    val bars = if (accent.isSpecifiedColor()) accent else Au.colors.accent
    Canvas(modifier.size(size)) {
        val w = this.size.width
        val barW = w * 0.2f
        val gap = w * 0.14f
        val totalW = barW * 3 + gap * 2
        val left = (w - totalW) / 2f
        for (i in 0 until 3) {
            val p = (phase.value + i / 3f) % 1f
            val level = 0.55f + 0.45f * (0.5f + 0.5f * kotlin.math.sin(p * 2f * Math.PI).toFloat())
            val h = this.size.height * level
            drawRoundRect(
                color = if (i == 1) bars else ink,
                topLeft = Offset(left + i * (barW + gap), this.size.height - h),
                size = androidx.compose.ui.geometry.Size(barW, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2f),
            )
        }
    }
}

private fun Color.isSpecifiedColor(): Boolean = this != Color.Unspecified

@Composable
fun ContainedLoader(modifier: Modifier = Modifier) {
    Box(modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(Au.colors.surface), contentAlignment = Alignment.Center) {
        BrandLoader(size = 36.dp)
    }
}

object Toasts {
    class Message(val id: Long, val text: String, val failure: Boolean)

    var current by mutableStateOf<Message?>(null)
        private set

    private var counter = 0L
    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    fun show(text: String, failure: Boolean? = null) {
        val f = failure ?: looksLikeFailure(text)
        main.post { current = Message(++counter, text, f) }
    }

    fun dismiss() { main.post { current = null } }

    private val failureWords = listOf(
        "gagal", "tidak ada koneksi", "tidak ditemukan", "tidak bisa", "error", "failed", "not found", "cannot", "offline",
        "kesalahan", "tidak valid", "penuh", "tidak boleh", "wrong", "isn't valid", "full",
    )

    private fun looksLikeFailure(text: String): Boolean {
        val t = text.lowercase()
        return failureWords.any { it in t }
    }
}

@Composable
fun ToastHost() {
    val m = Toasts.current
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = m != null,
            enter = fadeIn(tween(140)),
            exit = fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.Center),
        ) {
            val shown = remember { mutableStateOf(m) }
            if (m != null) shown.value = m
            shown.value?.let { msg ->
                Column(
                    Modifier.widthIn(min = 140.dp, max = 240.dp).clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C1E).copy(alpha = 0.92f))
                        .border(0.5.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp)).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    M3Icon(if (msg.failure) AuIcons.Warning else AuIcons.Check, null, tint = Color.White, modifier = Modifier.size(40.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(msg.text, style = Au.type.itemSmall.copy(fontSize = 15.sp, lineHeight = 20.sp), color = Color.White, textAlign = TextAlign.Center, maxLines = 3)
                }
            }
        }
    }
    LaunchedEffect(m?.id) {
        val msg = m ?: return@LaunchedEffect
        delay((2400L).coerceAtMost(3200L))
        if (Toasts.current?.id == msg.id) Toasts.dismiss()
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Sheets, menus, dialogs
// ---------------------------------------------------------------------------------------------------------------------

@Composable
fun AuMenuSheet(
    onDismiss: () -> Unit,
    grabberOverContent: Boolean = false,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Au.colors
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).clickable(remember { MutableInteractionSource() }, null, onClick = onDismiss))
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .clip(RoundedCornerShape(topStart = 38.dp, topEnd = 38.dp))
                    .background(c.sheet)
                    .clickable(remember { MutableInteractionSource() }, null, onClick = {}),
            ) {
                if (!grabberOverContent) {
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(36.dp, 5.dp).clip(RoundedCornerShape(50)).background(c.muted.copy(alpha = 0.45f)))
                    }
                }
                Column(
                    Modifier.fillMaxWidth().weight(1f, fill = false)
                        .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .navigationBarsPadding(),
                ) { content() }
            }
        }
    }
}

@Composable
fun MenuSectionBreak() {
    HorizontalDivider(color = IosPop.hairline(Au.colors.dark), thickness = 6.dp)
}

@Composable
fun ColumnScope.AuMenuItem(
    text: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val c = Au.colors
    val ink = if (destructive) IosPop.red(c.dark) else c.text
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = IosPop.MenuRow)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.35f)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = Au.type.body.copy(fontSize = 16.sp, lineHeight = 21.sp), color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (icon != null) {
            Spacer(Modifier.width(12.dp))
            M3Icon(icon, null, tint = ink, modifier = Modifier.size(21.dp))
        }
    }
}

@Composable
fun AuPullDown(expanded: Boolean, onDismiss: () -> Unit, width: Dp = IosPop.MenuWidth, content: @Composable ColumnScope.() -> Unit) {
    val c = Au.colors
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        modifier = Modifier.width(width).clip(RoundedCornerShape(IosPop.MenuRadius)).background(IosPop.solid(c.dark)),
        containerColor = IosPop.solid(c.dark),
        content = content,
    )
}

/** Auvalys-style iOS confirm dialog: title, message, Cancel + confirm. */
@Composable
fun ConfirmDialog(
    title: String?,
    message: String?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirm: String = stringResource(R.string.look_ok),
    dismiss: String = stringResource(R.string.look_cancel),
    destructive: Boolean = false,
) {
    val c = Au.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IosPop.solid(c.dark),
        titleContentColor = c.text,
        textContentColor = c.text,
        title = title?.let { { Text(it, style = Au.type.item.copy(fontSize = 17.sp), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) } },
        text = message?.let { { Text(it, style = Au.type.small.copy(fontSize = 13.sp), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) } },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirm, color = if (destructive) IosPop.red(c.dark) else c.accent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss, color = c.accent) } },
    )
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
    hint: String? = null,
    canSave: (String) -> Boolean = { true },
) {
    val c = Au.colors
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = IosPop.solid(c.dark),
        title = { Text(title, style = Au.type.item.copy(fontSize = 17.sp), color = c.text) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                placeholder = hint?.let { { Text(it) } },
                keyboardOptions = KeyboardOptions.Default,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(text); onDismiss() }, enabled = canSave(text)) { Text(stringResource(R.string.look_ok), color = c.accent, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.look_cancel), color = c.accent) } },
    )
}

// ---------------------------------------------------------------------------------------------------------------------
// Avatars & public profile
// ---------------------------------------------------------------------------------------------------------------------

object Avatars {
    private const val MAX = 500

    /** Only https links (Supabase storage avatars or other remote profile photos), no whitespace/control characters. */
    fun clean(raw: String?): String? {
        val t = raw?.trim().orEmpty()
        if (t.isEmpty() || t.length > MAX) return null
        if (!t.startsWith("https://") && !t.startsWith("http://")) return null
        if (t.any { it.isWhitespace() || it.isISOControl() || it == '\\' || it == '@' || it == '#' }) return null
        return t
    }
}

@Composable
fun UserAvatar(name: String, url: String?, size: Dp, modifier: Modifier = Modifier, color: Color = Color(0xFF4C7DFF)) {
    val clean = remember(url) { Avatars.clean(url) }
    val letter = remember(name) { TemuNames.initial(name) }
    val fontScale = LocalDensity.current.fontScale
    Box(modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        Text(
            letter,
            style = androidx.compose.ui.text.TextStyle(fontSize = (size.value * 0.42f / fontScale).sp, lineHeight = (size.value * 0.5f / fontScale).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
            color = TemuLook.ink(color),
            maxLines = 1,
        )
        if (clean != null) {
            Cover(seed = name, thumbnailUrl = clean, localPath = null, size = size, modifier = Modifier.fillMaxSize(), shape = CircleShape)
        }
    }
}

/** A compact public profile read from UtaKo's `utako_public_profile` RPC, shown in the Auvalys members sheet. */
@Composable
fun PublicProfileSheet(app: AppContainer, userId: String, onDismiss: () -> Unit) {
    val c = Au.colors
    val context = androidx.compose.ui.platform.LocalContext.current
    val data by produceState<JSONObject?>(null, userId) {
        value = runCatching {
            JSONObject(app.supabase.socialRpc("utako_public_profile", JSONObject().put("p_user", userId)))
        }.getOrNull()
    }
    val user = data?.optJSONObject("user")
    val stats = data?.optJSONObject("stats")
    AuMenuSheet(onDismiss = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (data == null) {
                Spacer(Modifier.height(24.dp))
                ContainedLoader()
                Spacer(Modifier.height(16.dp))
            } else if (user == null) {
                Spacer(Modifier.height(12.dp))
                Text("Profil tidak tersedia", style = Ts.rowTitle, color = c.text)
                Spacer(Modifier.height(12.dp))
            } else {
                val name = user.optString("name").ifBlank { user.optString("username").ifBlank { "?" } }
                Spacer(Modifier.height(8.dp))
                UserAvatar(name, user.optString("avatar").takeIf { it.isNotBlank() }, 96.dp, color = TemuLook.colorAt(0))
                Spacer(Modifier.height(10.dp))
                Text(name, style = Au.type.title.copy(fontSize = 24.sp), color = c.text, textAlign = TextAlign.Center)
                val uname = user.optString("username")
                if (uname.isNotBlank()) Text("@$uname", style = Ts.secondary, color = c.muted)
                if (stats != null && stats.length() > 0) {
                    Spacer(Modifier.height(14.dp))
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surfaceHigh).padding(horizontal = 16.dp, vertical = 8.dp)) {
                        ProfileStatRow("Menit bulan ini", stats.optInt("minutesMonth").toString())
                        ProfileStatRow("Total menit", stats.optInt("minutesTotal").toString())
                        ProfileStatRow("Putaran", stats.optInt("plays").toString())
                        ProfileStatRow("Rentetan", "${stats.optInt("streak")} hari")
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileStatRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Ts.body, color = Au.colors.text, modifier = Modifier.weight(1f))
        Text(value, style = Ts.rowTitle, color = Au.colors.muted)
    }
}

@Suppress("unused")
private fun unusedBuildGuard() = Build.VERSION.SDK_INT
