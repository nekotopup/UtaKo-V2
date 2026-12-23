package com.utako.app.ui.radio

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.utako.app.ui.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.data.source.RadioStation
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import com.utako.app.ui.components.ErrorRow
import com.utako.app.ui.components.LoadingRow
import com.utako.app.ui.components.LoadingShapes
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.components.SectionTitle
import com.utako.app.ui.home.ALL_DAY
import com.utako.app.ui.home.MOODS
import com.utako.app.ui.home.MoodTile
import com.utako.app.ui.home.NIGHT_DRIVE
import com.utako.app.ui.home.moodArt
import com.utako.app.ui.home.you

/** Live radio: the stations you starred, then a searchable list of the most listened ones. [nowId] is the song id playing now. */
@Composable
fun RadioScreen(vm: RadioViewModel, nowId: String?, onBack: () -> Unit, bottomInset: Dp) {
    val ui by vm.stations.collectAsStateWithLifecycle()
    val mine by vm.favourites.stations.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val country by vm.country.collectAsStateWithLifecycle()
    val genre by vm.genre.collectAsStateWithLifecycle()
    val madeForYou by vm.hasMadeForYou.collectAsStateWithLifecycle()
    val starting by vm.starting.collectAsStateWithLifecycle()
    val failedMix by vm.startFailed.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(scheme.primary.copy(alpha = .16f), scheme.background.copy(alpha = .96f), scheme.background), endY = 620f))) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = bottomInset + 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 20.dp, top = 8.dp, bottom = 2.dp)) {
                    IconButton({ onBack() }, Modifier.size(44.dp)) { Icon(Icons.Back, "Back", Modifier.size(24.dp)) }
                    Text("Radio", Modifier.padding(start = 8.dp, top = 6.dp), style = MaterialTheme.typography.displaySmall.copy(fontSize = 31.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.45).sp))
                    Text("Live stations and nonstop music", Modifier.padding(start = 8.dp, top = 2.dp), style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp), color = scheme.onBackground.copy(alpha = .56f))
                }
            }
            item { RadioSection("Endless songs, no ads", "Nonstop music") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (madeForYou) item { MadeForYouCard(vm::startMadeForYou) }
                    items(NONSTOP) { m -> MoodTile(m, vm::startMix, Modifier.width(164.dp).height(112.dp)) }
                }
            }
            starting?.let { item { Text("Finding songs for $it…", Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant) } }
            failedMix?.let { item { Text("Couldn't start $it. Check your connection and try again.", Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.error) } }
            if (mine.isNotEmpty()) {
                item { RadioSection("Starred by you", "Your stations") }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(mine, key = { it.uuid }) { s -> StationCard(s, nowId == "radio:${s.uuid}") { vm.play(s) } }
                    }
                }
            }
            item { RadioSection("Stations from around the world", "Live radio") }
            item {
                TextField(
                    query, { vm.query.value = it },
                    Modifier.fillMaxWidth().padding(horizontal = 20.dp), singleLine = true, shape = RoundedCornerShape(16.dp),
                    placeholder = { Text("Search stations", color = scheme.onSurfaceVariant) }, leadingIcon = { Icon(Icons.Search, null, tint = scheme.onSurfaceVariant) },
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                        focusedContainerColor = scheme.surfaceContainerHigh, unfocusedContainerColor = scheme.surfaceContainerHigh,
                        focusedTextColor = scheme.onSurface, unfocusedTextColor = scheme.onSurface,
                    ),
                )
            }
            item {
                LazyRow(Modifier.padding(top = 12.dp), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { CountryPill(country) { vm.country.value = it } }
                    items(RADIO_GENRES) { g -> Pill(g.replaceFirstChar { it.uppercase() }, genre == g) { vm.pickGenre(g) } }
                }
            }
            item {
                Text(
                    if (query.isBlank() && genre == null) "Popular" else "Results",
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp, fontWeight = FontWeight.Bold),
                )
            }
            when (val u = ui) {
                StationsUi.Loading -> item { LoadingShapes(Modifier.padding(start = 20.dp, end = 8.dp, top = 8.dp)) { repeat(6) { LoadingRow() } } }
                StationsUi.Failed -> item { ErrorRow("The station list", vm::retry, Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)) }
                is StationsUi.Ready ->
                    if (u.stations.isEmpty()) item {
                        Text("No stations found. Try another word, genre or country.", Modifier.padding(20.dp), style = MaterialTheme.typography.bodyLarge, color = scheme.onSurfaceVariant)
                    } else items(u.stations, key = { it.uuid }) { s ->
                        StationRow(s, nowId == "radio:${s.uuid}", mine.any { it.uuid == s.uuid }, { vm.play(s) }, { vm.favourites.toggle(s) })
                    }
            }
        }
    }
}

/** Spotifry-style two-line section heading: muted overline and bold heading. */
@Composable
private fun RadioSection(overline: String, title: String) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 10.dp)) {
        Text(overline, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.5.sp, lineHeight = 18.sp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.headlineSmall.copy(fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp))
    }
}

/** The mixes on the page, in this order; "Made for you" comes first when there is one. */
private val NONSTOP = listOf(ALL_DAY) + MOODS.filter { it.name in setOf("Chill", "Focus", "Workout") } + NIGHT_DRIVE

@Composable
private fun MadeForYouCard(onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.width(164.dp).height(112.dp).clip(RoundedCornerShape(20.dp)).background(scheme.primary).drawBehind { moodArt { you() } }.clickable(role = Role.Button, onClick = onOpen).padding(14.dp),
        Alignment.BottomStart,
    ) { Text("Made for you", style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold), color = scheme.onPrimary, maxLines = 2) }
}

@Composable
private fun StationCard(s: RadioStation, playing: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(Modifier.width(126.dp).clickable(onClickLabel = "Play ${s.name}", onClick = onClick), Arrangement.spacedBy(8.dp)) {
        Box {
            Cover("radio:${s.uuid}", s.logo, null, 126.dp, radius = 22.dp, label = s.name)
            if (playing) Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(30.dp).clip(CircleShape).background(scheme.primary), Alignment.Center) {
                Icon(Icons.Play, "Playing", Modifier.size(16.dp), tint = scheme.onPrimary)
            }
        }
        Column {
            Text(s.name, style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (playing) scheme.primary else scheme.onSurface)
            if (s.country.isNotBlank()) Text(s.country, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StationRow(s: RadioStation, playing: Boolean, starred: Boolean, onPlay: () -> Unit, onStar: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceContainerHigh.copy(alpha = .62f))
            .border(1.dp, scheme.outlineVariant.copy(alpha = .18f), RoundedCornerShape(18.dp))
            .clickable(onClickLabel = "Play ${s.name}", onClick = onPlay)
            .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Cover("radio:${s.uuid}", s.logo, null, 54.dp, radius = 16.dp, label = s.name)
        Column(Modifier.weight(1f)) {
            Text(s.name, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (playing) scheme.primary else scheme.onSurface)
            Text(listOfNotNull(s.country.ifBlank { null }, s.tags.split(',').firstOrNull { it.isNotBlank() }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp), color = scheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onStar, Modifier.size(44.dp)) {
            Icon(if (starred) Icons.Star else Icons.StarOutline, if (starred) "Remove ${s.name} from Your stations" else "Add ${s.name} to Your stations", tint = if (starred) scheme.primary else scheme.onSurfaceVariant)
        }
    }
}

/** A flat filter button: a soft accent tint when chosen. */
@Composable
private fun Pill(text: String, on: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier.heightIn(min = 42.dp).clip(CircleShape).background(if (on) scheme.primary.copy(alpha = .2f) else scheme.surfaceContainerHigh)
            .border(1.dp, if (on) scheme.primary.copy(alpha = .45f) else scheme.outlineVariant.copy(alpha = .22f), CircleShape)
            .clickable(role = Role.Button, onClick = onClick).semantics { selected = on }.padding(horizontal = 15.dp),
        Alignment.Center,
    ) { Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp), color = if (on) scheme.primary else scheme.onSurface) }
}

@Composable
private fun CountryPill(code: String?, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val name = RADIO_COUNTRIES.firstOrNull { it.second == code }?.first ?: "All countries"
    Box {
        Pill(name, code != null) { open = true }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text("All countries") }, onClick = { onPick(null); open = false })
            RADIO_COUNTRIES.forEach { (n, c) -> DropdownMenuItem(text = { Text(n) }, onClick = { onPick(c); open = false }) }
        }
    }
}
