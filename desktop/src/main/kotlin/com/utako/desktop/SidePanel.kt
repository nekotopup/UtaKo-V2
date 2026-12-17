package com.utako.desktop

import com.utako.app.data.source.isLocal
import com.utako.app.data.source.isRadio
import com.utako.app.data.source.toStation
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utako.app.data.Lyrics
import kotlinx.coroutines.launch
import com.utako.app.data.indexAt
import com.utako.app.player.PlayerUiState
import com.utako.app.player.RepeatMode
import com.utako.app.player.SoundStyle

/** What plays, on the right: cover, name, a few lines of lyrics and what comes next. The controls are in the bar below. */
@Composable
fun SidePanel(services: Services, state: PlayerUiState, width: Dp, height: Dp, modifier: Modifier = Modifier) {
    val player = services.player
    val song = state.current
    Column(modifier.width(width).fillMaxHeight().edgeLine().liquidSurface(if (Palette.dark) Color.Black.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.45f)).padding(top = 30.dp, bottom = 112.dp, start = if (width < 380.dp) 24.dp else 32.dp, end = if (width < 380.dp) 24.dp else 32.dp)) {
        if (song == null) {
            Spacer(Modifier.weight(1f))
            Text("Nothing playing", fontFamily = Heading, fontSize = 24.sp, color = Palette.ink)
            Text("Pick a song and it shows up here.", color = Palette.ink2, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.weight(1f))
            return@Column
        }
        // the cover gives way when the window is short, so the controls and what is up next always fit
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val side = (height - 340.dp).coerceIn(150.dp, maxWidth)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SongCover(song, side, RoundedCornerShape(12.dp), large = true, modifier = Modifier.songSwipeGestures(song.id, !song.isRadio, player::next, player::previous)) }
        }
        Text(song.title, fontFamily = Display, fontSize = 26.sp, lineHeight = 28.sp, maxLines = 1, color = Palette.ink, modifier = Modifier.padding(top = 20.dp))
        Text(song.artist, color = Palette.accent, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
        state.quality?.let { QualityPill(it, Modifier.padding(top = 12.dp)) }
        if (song.isRadio) {
            OnAirLine(state.onAir, Modifier.padding(top = 12.dp), 16.sp)
            Spacer(Modifier.weight(1f))
        } else {
            MiniLyrics(services, song, Modifier.padding(top = 12.dp).fillMaxWidth().weight(1f))
            UpNext(services, state, Modifier.padding(bottom = 16.dp))
        }
    }
}

/** The line before, the line being sung and the line after. */
@Composable
private fun MiniLyrics(services: Services, song: com.utako.app.data.source.Song, modifier: Modifier) {
    val lyrics = lyricsFor(services, song)
    val position by services.player.position.collectAsState()
    val shift by services.library.settings.lyricsShift.collectAsState()
    val timed = ((lyrics as? LyricsState.Found)?.lyrics as? Lyrics.Timed)?.lines
    BoxWithConstraints(modifier) {
        // three lines when the panel is short, five when there is room
        val reach = if (maxHeight > 190.dp) 2 else 1
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            if (timed == null) {
                Text(when (lyrics) { LyricsState.Loading -> "Looking for lyrics…"; is LyricsState.Found -> "Lyrics without timing"; else -> "No lyrics for this song" }, fontFamily = Display, fontSize = 15.sp, color = Palette.ink.copy(alpha = 0.4f))
                return@Column
            }
            val i = timed.indexAt(position + (shift[song.id] ?: 0))
            fun line(k: Int) = timed.getOrNull(k)?.text?.ifBlank { "♪" } ?: ""
            for (k in -reach..reach) {
                if (k == 0) Text(line(i), fontFamily = Display, fontSize = 19.sp, color = Palette.ink, maxLines = 3, modifier = Modifier.padding(vertical = 4.dp))
                else Text(line(i + k), fontFamily = Display, fontSize = 15.sp, color = Palette.ink.copy(alpha = if (k == -1 || k == 1) 0.45f else 0.25f), maxLines = 1)
            }
        }
    }
}

@Composable
private fun UpNext(services: Services, state: PlayerUiState, modifier: Modifier) {
    val upcoming = state.upNextIndices().filter { it != state.currentIndex }.take(2)
    Column(modifier) {
        Kicker("Up next", Modifier.padding(bottom = 4.dp))
        if (upcoming.isEmpty()) Text("Nothing after this song.", color = Palette.ink2, fontSize = 13.sp)
        upcoming.forEach { i ->
            val s = state.queue.getOrNull(i) ?: return@forEach
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { services.player.skipTo(i) }.padding(vertical = 5.dp, horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Cover(s.thumbnailUrl ?: s.localThumbPath, 32.dp, RoundedCornerShape(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(s.title, fontFamily = Display, fontSize = 14.sp, maxLines = 1, color = Palette.ink)
                    Artist(s, 11.5.sp)
                }
            }
        }
    }
}

/** One round icon button in the bar, with its name shown on hover. */
@Composable
private fun BarIcon(icon: ImageVector, name: String, tint: Color, pad: Dp = 6.dp, onClick: () -> Unit) =
    Tip(name) {
        val source = remember { MutableInteractionSource() }
        Icon(icon, name, Modifier.size(34.dp).then(if (Palette.neoStyle) Modifier.neoPanel(Palette.surface, CircleShape) else Modifier.sakugaPress(source)).clip(CircleShape)
            .clickable(source, LocalIndication.current, role = Role.Button, onClick = onClick).padding(pad), tint = tint)
    }

/** The player along the bottom: song on the left, controls and seek in the middle, save, more, queue and volume on the right. */
@Composable
fun PlayerBar(services: Services, state: PlayerUiState, haze: dev.chrisbanes.haze.HazeState, queueOpen: Boolean, onQueue: () -> Unit, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val player = services.player
    val song = state.current ?: return
    val settings = services.library.settings
    val soundStyle by settings.soundStyle.collectAsState()
    var showSoundStyle by remember { mutableStateOf(false) }
    var showAdvancedSound by remember { mutableStateOf(false) }
    if (showSoundStyle) SoundStyleDialog(settings, { showSoundStyle = false }) { showSoundStyle = false; showAdvancedSound = true }
    if (showAdvancedSound) SpeedPitchDialog(settings) { showAdvancedSound = false }
    val page = Palette.bg
    val neo = Palette.neoStyle
    Row(
        modifier.fillMaxWidth().height(84.dp)
            .then(
                when {
                    Palette.sakugaStyle -> Modifier.sakugaPanel()
                    neo -> Modifier.neoPanel(Palette.surface, uiShape(18.dp))
                    Palette.liquidGlass -> Modifier.liquidChrome(haze, RoundedCornerShape(18.dp))
                    else -> Modifier.hazeEffect(haze) {
                        style = HazeStyle(backgroundColor = Palette.bg, tint = HazeTint((if (Palette.dark) Color.Black else Color.White).copy(alpha = if (Palette.dark) 0.4f else 0.5f)), blurRadius = 28.dp)
                    }.border(1.dp, Palette.ink.copy(alpha = 0.1f), RoundedCornerShape(18.dp))
                },
            ).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(Modifier.weight(1f).songSwipeGestures(song.id, !song.isRadio, player::next, player::previous), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            SongCover(song, 56.dp, RoundedCornerShape(8.dp))
            Column {
                Text(song.title, fontFamily = Display, fontSize = 17.sp, maxLines = 1, color = Palette.ink)
                Text(if (rememberSlow(state.loading)) SLOW_TEXT else if (song.isRadio) state.onAir ?: song.artist else song.artist, fontSize = 13.sp, maxLines = 1, color = Palette.ink2)
            }
        }
        Column(Modifier.weight(1.6f), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                // steps through off, Shuffle, Smart shuffle, as on the phone
                if (!song.isRadio) BarIcon(if (state.smart) Icons.SmartShuffle else Icons.Shuffle, when { state.smart -> "Smart shuffle on"; state.shuffle -> "Shuffle on"; else -> "Shuffle off" }, if (state.shuffle) Palette.accent else Palette.ink2) { player.cycleShuffle() }
                if (!song.isRadio) BarIcon(Icons.Prev, "Previous", Palette.ink, 4.dp) { player.previous() }
                Tip(if (state.wantsPlay) "Pause" else "Play") {
                    val source = remember { MutableInteractionSource() }
                    Box(Modifier.size(42.dp).then(if (neo) Modifier.neoPanel(Palette.accent, CircleShape) else Modifier.sakugaPress(source, primary = true).clip(CircleShape).background(Palette.ink))
                        .clickable(source, LocalIndication.current, role = Role.Button, onClick = onToggle), contentAlignment = Alignment.Center) {
                        PlayGlyph(state, 26.dp, if (neo) Palette.onAccent else Palette.bg)
                    }
                }
                if (!song.isRadio) BarIcon(Icons.Next, "Next", Palette.ink, 4.dp) { player.next() }
                if (!song.isRadio) BarIcon(if (state.repeatMode == RepeatMode.ONE) Icons.RepeatOne else Icons.Repeat, when (state.repeatMode) { RepeatMode.ALL -> "Repeat all"; RepeatMode.ONE -> "Repeat this song"; else -> "Repeat off" }, if (state.repeatMode != RepeatMode.OFF) Palette.accent else Palette.ink2) { player.cycleRepeat() }
            }
            if (song.isRadio) Box(Modifier.fillMaxWidth().height(20.dp), Alignment.Center) { Text("LIVE", color = Palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp) } else BarSeek(services, state)
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            val lib = services.library
            val scope = rememberCoroutineScope()
            val savedSongs by lib.db.songs().observeSaved().collectAsState(emptyList())
            val saved = savedSongs.any { it.id == song.id }
            if (song.isRadio) {
                val stars by lib.radioFavourites.stations.collectAsState()
                StarButton(stars.any { "radio:${it.uuid}" == song.id }, song.title) { lib.radioFavourites.toggle(song.toStation()) }
            } else if (!song.isLocal) BarIcon(if (saved) Icons.Check else Icons.Download, if (saved) "Saved on this computer" else "Save on this computer", if (saved) Palette.accent else Palette.ink2, 7.dp) {
                scope.launch { if (saved) lib.downloads.remove(song.id) else lib.downloads.save(song) }
            }
            var menu by remember { mutableStateOf(false) }
            if (!song.isRadio) Box {
                BarIcon(Icons.More, "More", Palette.ink2) { menu = true }
                if (menu) SongMenu(services, song, { menu = false }) {}
            }
            BarIcon(Icons.Tune, "Sound style · ${soundStyle.label}", if (soundStyle != SoundStyle.NORMAL) Palette.accent else Palette.ink2) { showSoundStyle = true }
            BarIcon(Icons.Queue, "Queue", if (queueOpen) Palette.accent else Palette.ink2, 6.dp, onQueue)
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Volume, "Volume", Modifier.size(20.dp), tint = Palette.ink2)
            Track(services.volume.percent.toFloat(), 100f, Palette.ink2, { services.setVolume(it.toInt()) }, {}, Modifier.padding(start = 8.dp).width(110.dp))
        }
    }
}

/** Seek bar with the time on each side, in one line. */
@Composable
private fun BarSeek(services: Services, s: PlayerUiState) {
    val player = services.player
    val position by player.position.collectAsState()
    val style by services.library.settings.playerSliderStyle.collectAsState()
    var dragging by remember(s.current?.id, s.durationMs) { mutableStateOf<Float?>(null) }
    val fraction = dragging ?: if (s.durationMs > 0) (position.toDouble() / s.durationMs).toFloat().coerceIn(0f, 1f) else 0f
    val shown = seekPosition(fraction, s.durationMs)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TimeText(clock(shown), Palette.ink.copy(alpha = 0.5f), 12.sp)
        PlayerSlider(fraction, s.durationMs, s.current?.id, style, { dragging = it },
            { dragging?.let { if (s.durationMs > 0) player.seekTo(seekPosition(it, s.durationMs)) }; dragging = null },
            { dragging = null }, Modifier.weight(1f))
        // the only sign a song is trimmed: scissors before its length
        if (s.trim?.isWhole == false) Tip("Trimmed") { Icon(Icons.Cut, "Trimmed", Modifier.size(13.dp), tint = Palette.ink.copy(alpha = 0.5f)) }
        TimeText(clock(s.durationMs), Palette.ink.copy(alpha = 0.5f), 12.sp)
    }
}
