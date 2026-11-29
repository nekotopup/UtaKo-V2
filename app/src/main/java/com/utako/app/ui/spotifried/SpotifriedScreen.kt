package com.utako.app.ui.spotifried

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import com.utako.app.ui.listening.rememberNoMotion
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.utako.app.ui.share.sharePictures
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.utako.app.data.db.ListenRow
import com.utako.app.data.db.SongYearEntity
import com.utako.app.data.spotifried.CardId
import com.utako.app.data.spotifried.SpotifriedStats
import com.utako.app.data.spotifried.WrappedPeriod
import com.utako.app.data.spotifried.calendarYear
import com.utako.app.data.spotifried.morePlaysNeeded
import com.utako.app.data.spotifried.periodChoices
import com.utako.app.data.spotifried.shownCards
import com.utako.app.data.spotifried.spotifriedStats
import com.utako.app.ui.Icons
import com.utako.app.ui.theme.AlwaysDark
import com.utako.app.ui.theme.StoryBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class SpotifriedState(
    val stats: SpotifriedStats, val cards: List<CardId>, val choices: List<WrappedPeriod>,
    /** Songs of the period with / without a year lookup done yet. */
    val checked: Int, val unchecked: Int,
    /** Plays missing for a story; null when the period is over and nothing can be added to it. */
    val morePlays: Int? = null,
    /** The listener's name for the type card; empty when none. */
    val name: String = "",
)

class SpotifriedViewModel(listens: Flow<List<ListenRow>>, years: Flow<List<SongYearEntity>>, private val today: () -> LocalDate = LocalDate::now, name: Flow<String> = flowOf("")) : ViewModel() {
    private val picked = MutableStateFlow<WrappedPeriod?>(null)
    private val zone = ZoneId.systemDefault()

    private fun build(rows: List<ListenRow>, rowsWithYear: List<SongYearEntity>, pick: WrappedPeriod?, name: String): SpotifriedState {
        val now = today()
        val first = rows.minOfOrNull { it.startedAt }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: now
        val choices = periodChoices(first, now)
        val yearMap = rowsWithYear.mapNotNull { r -> r.year?.let { r.songId to it } }.toMap()
        val checkedIds = rowsWithYear.map { it.songId }.toSet()
        fun statsOf(p: WrappedPeriod) = spotifriedStats(rows, yearMap, p, zone, checkedIds)
        // without a pick: the newest period that has a story (January starts with a nearly empty new year)
        val stats = if (pick != null) statsOf(pick) else choices.asSequence().map(::statsOf).firstOrNull { shownCards(it).isNotEmpty() }
            ?: statsOf(calendarYear(now.year, now))
        return SpotifriedState(
            stats, shownCards(stats), choices, stats.age.songsTotal - stats.age.unchecked, stats.age.unchecked,
            if (stats.period.to < now) null else morePlaysNeeded(stats), name,
        )
    }

    /** Null until the log and the years have both been read. */
    val state: StateFlow<SpotifriedState?> = combine(listens, years, picked, name, ::build).flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun pick(p: WrappedPeriod) { picked.value = p }
}

@Composable
fun SpotifriedScreen(
    vm: SpotifriedViewModel, onBack: () -> Unit, bottomInset: Dp,
    capture: suspend (Activity, CardId, SpotifriedState) -> Bitmap = { a, id, s -> captureStoryCard(a, id, s) },
) {
    val loaded by vm.state.collectAsStateWithLifecycle()
    val state = loaded ?: return
    // a new period starts again from the first card
    var index by rememberSaveable(state.stats.period) { mutableIntStateOf(0) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val share = {
        if (!working) {
            working = true; failed = false
            // tied to the screen: leaving it cancels the work and nothing is shared
            scope.launch {
                try {
                    val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().first()
                    sharePictures(context, state.cards.size) { capture(activity, state.cards[it], state) }
                } catch (e: TimeoutCancellationException) { failed = true } // a stalled capture, not the screen going away
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { failed = true }
                finally { working = false }
            }
        }
    }
    StoryTheme { Column(Modifier.fillMaxSize().padding(bottom = bottomInset)) {
        IconButton(onBack, Modifier.padding(start = 8.dp, top = 4.dp)) { Icon(Icons.Back, "Back") }
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(state.choices, key = { it.label }) { p ->
                FilterChip(p == state.stats.period, { vm.pick(p) }, { Text(p.label) })
            }
        }
        if (state.cards.isEmpty()) NotEnough(state.morePlays)
        else StoryShell(state.cards, index, { index = it }) { StoryCard(it, state, onShare = share, working = working, failed = failed) }
    } }
}

/** The story is always the dark screen, whatever the app's theme; the accent stays the user's. */
@Composable
internal fun StoryTheme(content: @Composable () -> Unit) = AlwaysDark(StoryBlack) {
    // a Surface, so plain text takes the light ink rather than the app's dark one
    Surface(Modifier.fillMaxSize(), color = StoryBlack) { content() }
}

@Composable
internal fun NotEnough(more: Int?) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), Arrangement.Center) {
        Text("Not enough listening yet", style = MaterialTheme.typography.headlineMedium)
        if (more != null) Text("$more more ${if (more == 1) "play" else "plays"} to go", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun StoryCard(id: CardId, state: SpotifriedState, still: Boolean = false, onShare: (() -> Unit)?, working: Boolean = false, failed: Boolean = false) {
    when (id) {
        CardId.INTRO -> IntroCard(state.stats, still)
        CardId.TOP_SONG -> TopSongCard(state.stats, still)
        CardId.HOURS -> HoursCard(state.stats, still)
        CardId.AGE -> AgeCard(state.stats, state.checked, state.unchecked, still)
        CardId.DAY -> DayCard(state.stats, still)
        CardId.MONTHS -> MonthsCard(state.stats, still)
        CardId.SUN -> SunCard(state.stats, still)
        CardId.TYPE -> TypeCard(state.stats, onShare, still, working, failed, state.name)
    }
}

@Composable
internal fun StoryShell(cards: List<CardId>, index: Int, onIndex: (Int) -> Unit, card: @Composable (CardId) -> Unit) {
    val calm = rememberNoMotion()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(4.dp)) {
            cards.indices.forEach { i ->
                // a segment fills as its card comes in, not before: the last one is never full over a card still appearing
                val fill by animateFloatAsState(if (i <= index) 1f else .18f, if (calm) snap() else tween(SWAP_MS, SWAP_MS / 2), label = "segment")
                Box(
                    Modifier.weight(1f).height(3.dp).testTag("segment").clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = fill)),
                )
            }
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().testTag("tap").semantics {
                // taps are no use to TalkBack, so the same moves are offered as actions
                stateDescription = "Card ${index + 1} of ${cards.size}"
                customActions = listOfNotNull(
                    if (index + 1 in cards.indices) CustomAccessibilityAction("Next card") { onIndex(index + 1); true } else null,
                    if (index - 1 in cards.indices) CustomAccessibilityAction("Previous card") { onIndex(index - 1); true } else null,
                )
            }.pointerInput(cards, index) {
                detectTapGestures { at ->
                    val next = if (at.x > size.width / 2) index + 1 else index - 1
                    if (next in cards.indices) onIndex(next)
                }
            },
            Alignment.Center,
        ) {
            // the card going out stays and fades while the next one draws its first lines, so there is never an empty
            // screen between two cards; the new one comes in on its own timing, on top
            AnimatedContent(
                cards[index.coerceIn(cards.indices)], Modifier.fillMaxSize(),
                transitionSpec = { EnterTransition.None togetherWith (if (calm) ExitTransition.None else fadeOut(tween(SWAP_MS))) },
                contentAlignment = Alignment.Center, label = "card",
            ) { card(it) }
        }
    }
}

/** How long a card takes to hand over to the next one. */
private const val SWAP_MS = 300
