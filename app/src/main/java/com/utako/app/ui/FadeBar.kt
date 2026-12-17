package com.utako.app.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import com.utako.app.ui.theme.GlassSurface
import com.utako.app.ui.theme.GlassTint
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import com.utako.app.ui.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.utako.app.Routes
import com.utako.app.ui.components.rememberStill
import com.utako.app.ui.theme.LocalLiquidGlass
import com.utako.app.ui.theme.neoPanel
import androidx.compose.foundation.shape.CircleShape
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class BarTab(val route: String, val label: String, val icon: ImageVector)

/** How far the tabs' pages have scrolled, 0 (whole bar) to 1 (shrunk to the Home button). */
val LocalBarScrollProgress = staticCompositionLocalOf { 0f }

/**
 * Follows a page's scroll for [LocalBarScrollProgress]: the bar shrinks on the way down and comes back on the way
 * up, instead of waiting for the end of the list the way Settings does. Back at the very top it is always whole.
 */
private suspend fun followBarScroll(points: kotlinx.coroutines.flow.Flow<Pair<Int, Int>>, onProgress: (Float) -> Unit) {
    var last = 0 to 0
    var shown = 0f
    points.collect { now ->
        val down = now.first > last.first || (now.first == last.first && now.second > last.second)
        val up = now.first < last.first || (now.first == last.first && now.second < last.second)
        when {
            now.first == 0 && now.second == 0 -> shown = 0f
            down -> shown = 1f
            up -> shown = 0f
        }
        last = now
        onProgress(shown)
    }
}

suspend fun androidx.compose.foundation.lazy.LazyListState.reportBarScroll(onProgress: (Float) -> Unit) =
    followBarScroll(androidx.compose.runtime.snapshotFlow { firstVisibleItemIndex to firstVisibleItemScrollOffset }, onProgress)

suspend fun androidx.compose.foundation.lazy.grid.LazyGridState.reportBarScroll(onProgress: (Float) -> Unit) =
    followBarScroll(androidx.compose.runtime.snapshotFlow { firstVisibleItemIndex to firstVisibleItemScrollOffset }, onProgress)

/**
 * The bottom bar's measurements (design/look-refresh-2.html, direction 4, without the labels). Measured up from the screen's bottom:
 * the gesture area, then the 52 dp tab row (icons only, a 56 x 40 dp pill behind the selected one), then, while a song is loaded,
 * the 56 dp mini player and a 4 dp gap, then the fade. The page scrolls under all of it; [reserve] is how far up a list must keep
 * its last row clear.
 */
object FadeBarSpec {
    val TAB_ROW = 52.dp
    val MINI = 56.dp
    val MINI_GAP = 4.dp
    /** Never shorter than 32 dp: a shorter fade brings back a hard edge. */
    val FADE = 36.dp
    /** Opacity of the page colour at the top of the tab row. Never below 0.88, and not above about 0.98 or the see-through is lost: at 0.96 a big heading behind the tabs still showed as a faint shape. */
    const val TAB_ROW_ALPHA = 0.98f
    val PILL_W = 56.dp
    val PILL_H = 40.dp

    fun miniBlock(playing: Boolean): Dp = if (playing) MINI + MINI_GAP else 0.dp
    /** Solid part: gesture area, tab row and the mini player. Snackbars sit on top of this. */
    fun solid(playing: Boolean, navInset: Dp): Dp = navInset + TAB_ROW + miniBlock(playing)
    /** Solid part plus the fade: the end padding of every list, so its last row rests clear of the fade. 164 dp playing and 104 dp not, on a 16 dp gesture area. */
    fun reserve(playing: Boolean, navInset: Dp): Dp = solid(playing, navInset) + FADE

    /**
     * The page colour's opacity at a height above the screen's bottom: solid down in the gesture area, [TAB_ROW_ALPHA] over the tab
     * row, then clear at [reserve]. With the capsule in it the fade is held 28 dp longer, so it clears 96 dp above the tabs.
     */
    fun stops(playing: Boolean, navInset: Dp): List<Pair<Dp, Float>> {
        val tabTop = navInset + TAB_ROW
        return listOf(
            0.dp to 1f,
            navInset.coerceAtLeast(12.dp) to 1f,
            tabTop to TAB_ROW_ALPHA,
            (tabTop + if (playing) 28.dp else 0.dp) to TAB_ROW_ALPHA,
            reserve(playing, navInset) to 0f,
        )
    }
}

/** Which tab a screen belongs to: Moods and a Page open from Search, a Playlist from Playlists, Settings, the equalizer and Your listening from Home. */
fun tabSelected(tab: String, route: String?): Boolean = route == tab ||
    (tab == Routes.PLAYLISTS && route == Routes.PLAYLIST) ||
    (tab == Routes.SEARCH && (route == Routes.PAGE || route == Routes.MOOD)) ||
    (tab == Routes.LISTEN && (route == Routes.SETTINGS || route == Routes.EQUALIZER || route == Routes.LISTENING || route == Routes.SPOTIFRIED))

/** The mini player shows while a song is loaded, except over the Spotifried story, which is full screen (the song keeps playing). */
fun miniPlayerShown(route: String?, loaded: Boolean): Boolean = loaded && route != Routes.SPOTIFRIED

/**
 * Where the selection pill is, as its two edges in pixels. They move on their own springs, the edge the pill is travelling
 * towards the stiffer one, so it stretches across the tabs in between and then settles with a small bounce.
 */
class PillState {
    val left = Animatable(0f)
    val right = Animatable(0f)
    var width by mutableIntStateOf(0)
    internal var placedAt = -1f
    internal var placedWidth = 0
}

@Composable
fun rememberPillState() = remember { PillState() }

private suspend fun PillState.moveTo(l: Float, r: Float, width: Int, still: Boolean) {
    if (still || placedWidth != width) {
        left.snapTo(l); right.snapTo(r)
    } else {
        val right_ = l > left.value
        val leading = spring<Float>(0.7f, 600f)
        val trailing = spring<Float>(0.7f, 230f)
        coroutineScope {
            launch { left.animateTo(l, if (right_) trailing else leading) }
            launch { right.animateTo(r, if (right_) leading else trailing) }
        }
    }
    placedWidth = width
}

/**
 * No block and no blur: a gradient of the page colour, solid at the bottom, clear at the top, so the page shows through
 * faintly and has no hard edge. [mini] (the glass capsule) sits inside it above the tabs. The fade lets touches through to
 * the page; everything below it (capsule, tabs, the gaps and the gesture area) swallows them.
 */
@Composable
fun FadeBar(
    tabs: List<BarTab>, route: String?, onTab: (String) -> Unit, playing: Boolean, modifier: Modifier = Modifier,
    pill: PillState = rememberPillState(), compact: Boolean = false, mini: @Composable () -> Unit = {},
) {
    val page = MaterialTheme.colorScheme.background
    val liquid = LocalLiquidGlass.current && route != Routes.SPOTIFRIED
    val sakuga = com.utako.app.ui.theme.LocalSakugaStyle.current && route != Routes.SPOTIFRIED
    val neo = com.utako.app.ui.theme.LocalNeoStyle.current && route != Routes.SPOTIFRIED
    val still = rememberStill()
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // Settings switches at the list's end; the tabs' own pages follow the scroll itself.
    val scrollable = route == Routes.LISTEN || route == Routes.SEARCH || route == Routes.SAVED || route == Routes.PLAYLISTS
    val target = when {
        route == Routes.SETTINGS -> if (compact) 1f else 0f
        scrollable -> LocalBarScrollProgress.current
        else -> 0f
    }
    val progress by androidx.compose.animation.core.animateFloatAsState(
        target, if (still) androidx.compose.animation.core.tween(0) else androidx.compose.animation.core.tween(220), label = "bar shrink",
    )
    val collapsed = progress >= .5f
    Column(
        modifier.fillMaxWidth()
            .drawBehind {
                val h = size.height
                // Liquid Glass samples the actual page. Shade only the gesture area, not the floating controls.
                val stops = if (liquid) listOf(0.dp to 1f, navInset.coerceAtLeast(12.dp) to 0f) else FadeBarSpec.stops(playing, navInset)
                val colorStops = stops.reversed().map { (d, a) -> (1f - d.toPx() / h).coerceIn(0f, 1f) to page.copy(alpha = a) }.toTypedArray()
                drawRect(Brush.verticalGradient(colorStops = colorStops, startY = 0f, endY = h))
            }
            .then(if (still) Modifier else Modifier.animateContentSize())
            .padding(top = FadeBarSpec.FADE),
    ) {
        // an empty pointerInput: it is in the touch path, so the page under this part hears nothing, but it consumes nothing itself.
        // (Consuming every event here cancelled any tap whose finger moved a pixel between down and up.)
        Column(Modifier.fillMaxWidth().pointerInput(Unit) {}) barContent@{
            if (collapsed) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    val home = tabs.first { it.route == Routes.LISTEN }
                    val homeContent: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
                        Icon(home.icon, home.label, Modifier.align(Alignment.Center).size(26.dp), tint = MaterialTheme.colorScheme.onSurface)
                    }
                    val homeModifier = Modifier.size(FadeBarSpec.MINI).clickable(onClickLabel = home.label) { onTab(home.route) }
                    if (liquid) GlassSurface(CircleShape, homeModifier, alpha = GlassTint.NAV_ALPHA, content = homeContent)
                    else if (neo) Box(homeModifier.neoPanel(shape = RoundedCornerShape(com.utako.app.ui.theme.NeoRadius)), content = homeContent)
                    else Box(homeModifier, content = homeContent)
                    if (playing) Box(Modifier.weight(1f)) { mini() }
                }
                Box(Modifier.height(navInset))
                return@barContent
            }
            if (playing) Box(Modifier.padding(start = 8.dp, end = 8.dp, bottom = FadeBarSpec.MINI_GAP)) { mini() }
            val selected = tabs.indexOfFirst { tabSelected(it.route, route) }
            val density = LocalDensity.current
            val accent = MaterialTheme.colorScheme.primary
            LaunchedEffect(selected, pill.width, still) {
                if (selected < 0 || pill.width == 0) return@LaunchedEffect
                val half = with(density) { FadeBarSpec.PILL_W.toPx() / 2 }
                val centre = pill.width.toFloat() / tabs.size * (selected + 0.5f)
                pill.moveTo(centre - half, centre + half, pill.width, still)
            }
            val tabContent: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {
            Row(
                Modifier.fillMaxWidth().height(FadeBarSpec.TAB_ROW).selectableGroup()
                    .onSizeChanged { pill.width = it.width }
                    // the splash's last bar lands on the selected tab's pill
                    .onGloballyPositioned {
                        if (SplashTargets.active && selected >= 0) {
                            val w = FadeBarSpec.PILL_W.value * density.density
                            val h = FadeBarSpec.PILL_H.value * density.density
                            val x = it.size.width.toFloat() / tabs.size * (selected + .5f) - w / 2
                            SplashTargets.report("tab", Rect(it.localToRoot(Offset(x, (it.size.height - h) / 2)), Size(w, h)))
                        }
                    }
                    .drawBehind {
                        // read here, in the draw step, so a moving pill redraws only this row and an idle one draws nothing
                        val l = pill.left.value.coerceAtLeast(0f)
                        val r = pill.right.value.coerceAtMost(size.width)
                        if (selected >= 0 && pill.placedWidth > 0 && r > l) {
                            val ph = FadeBarSpec.PILL_H.toPx()
                            drawRoundRect(accent.copy(alpha = 0.18f), Offset(l, (size.height - ph) / 2), Size(r - l, ph), CornerRadius(if (sakuga) 8.dp.toPx() else ph / 2))
                        }
                    },
                Arrangement.SpaceEvenly,
            ) {
                tabs.forEachIndexed { i, t -> Tab(t, i == selected, still) { onTab(t.route) } }
            }
            }
            val tabModifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
            if (liquid || sakuga) GlassSurface(RoundedCornerShape(28.dp), tabModifier, alpha = GlassTint.NAV_ALPHA, content = tabContent)
            else if (neo) Box(tabModifier.neoPanel(shape = RoundedCornerShape(com.utako.app.ui.theme.NeoRadius)), content = tabContent)
            else Box(tabModifier, content = tabContent)
            Box(Modifier.height(navInset))
        }
    }
}

@Composable
private fun RowScope.Tab(tab: BarTab, selected: Boolean, still: Boolean, onClick: () -> Unit) {
    val target = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    val color by animateColorAsState(target, if (still) tween(0) else tween(180), label = "tab icon")
    // icons only: the name is for screen readers. The whole 52 dp column is the tap target and shows no press effect of its own:
    // the pill moving to the tab is the feedback
    Box(
        Modifier.weight(1f).height(FadeBarSpec.TAB_ROW)
            .semantics { contentDescription = tab.label }
            .selectable(selected, interactionSource = null, indication = null, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(tab.icon, contentDescription = null, tint = color, modifier = Modifier.size(26.dp)) }
}
