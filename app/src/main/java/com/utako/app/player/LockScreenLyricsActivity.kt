package com.utako.app.player

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalDensity
import com.utako.app.ui.nowplaying.PlayerSlider
import com.utako.app.ui.nowplaying.seekPosition
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.utako.app.MusicApp
import com.utako.app.data.ThemeMode
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.Cover
import com.utako.app.ui.components.CoverArt
import com.utako.app.ui.components.LocalImageClient
import com.utako.app.ui.nowplaying.LyricsLines
import com.utako.app.ui.nowplaying.formatTime
import com.utako.app.ui.theme.MusicTheme
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Displays music over the keyguard; never dismisses or replaces device authentication. */
@UnstableApi
class LockScreenLyricsActivity : ComponentActivity() {
    private var registered = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT -> finish()
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!canShow()) { finish(); return }
        if (android.os.Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        // No KEEP_SCREEN_ON or TURN_SCREEN_ON: normal timeout and power button keep working.
        enableEdgeToEdge()
        LockScreenLyricsHost.show(this)
        ContextCompat.registerReceiver(this, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
        lifecycleScope.launch { LockScreenLyricsHost.state.collect { if (!it.active) finish() } }
        val c = (application as MusicApp).container
        lifecycleScope.launch { c.settings.lockScreenLyrics.collect { if (!it) finish() } }
        lifecycleScope.launch { c.settings.lockLyricsFullScreen.collect { if (!it) finish() } }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                LockScreenLyricsHost.dismiss(this@LockScreenLyricsActivity)
                finish()
            }
        })
        setContent {
            val snapshot by LockScreenLyricsHost.state.collectAsStateWithLifecycle()
            val size by c.settings.lockLyricsSize.collectAsStateWithLifecycle()
            val spacing by c.settings.lockLyricsSpacing.collectAsStateWithLifecycle()
            val centered by c.settings.lockLyricsCentered.collectAsStateWithLifecycle()
            val motion by c.settings.lockLyricsMotion.collectAsStateWithLifecycle()
            val blur by c.settings.lockLyricsBlur.collectAsStateWithLifecycle()
            val accent by c.settings.accent.collectAsStateWithLifecycle()
            val accentColor by c.settings.accentColor.collectAsStateWithLifecycle()
            val black by c.settings.pureBlack.collectAsStateWithLifecycle()
            val font by c.settings.appFont.collectAsStateWithLifecycle()
            val fontWeight by c.settings.fontWeight.collectAsStateWithLifecycle()
            MusicTheme(
                mode = ThemeMode.DARK,
                accent = com.utako.app.ui.theme.accentFor(
                    com.utako.app.ui.theme.AccentChoice.of(accent), accentColor, this,
                ),
                black = black,
                font = font,
                fontWeight = fontWeight,
            ) {
                CompositionLocalProvider(LocalImageClient provides c.imageClient, LocalContentColor provides Color.White) {
                    Screen(snapshot, size, spacing, centered, motion, blur)
                }
            }
        }
    }
    private fun canShow(): Boolean {
        val settings = (application as MusicApp).container.settings
        return settings.lockScreenLyrics.value && settings.lockLyricsFullScreen.value &&
            AndroidSettings.canDrawOverlays(this) && getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
            getSystemService(PowerManager::class.java).isInteractive && LockScreenLyricsHost.state.value.active
    }
    override fun onResume() {
        super.onResume()
        if (!canShow()) finish()
    }
    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            LockScreenLyricsHost.hide(this)
            finish()
        }
    }

    override fun onDestroy() {
        if (registered) unregisterReceiver(receiver)
        if (!isChangingConfigurations) LockScreenLyricsHost.hide(this)
        super.onDestroy()
    }

    private fun command(songId: String, command: Int, action: (Player) -> Unit) {
        if (!canShow() || isFinishing) return
        LockScreenLyricsHost.player?.takeIf {
            it.currentMediaItem?.mediaId == songId && it.isCommandAvailable(command)
        }?.let(action)
    }

    private fun seek(songId: String, positionMs: Long) = command(songId, Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) {
        it.seekTo(positionMs.coerceIn(0, it.duration.coerceAtLeast(0)))
    }

    @Composable
    private fun Screen(snapshot: LockLyricsSnapshot, size: Int, spacing: Int, centered: Boolean, motion: Boolean, blur: Boolean) {
        val song = snapshot.song ?: return
        val lyrics = snapshot.lyrics
        val latest = rememberUpdatedState(snapshot)
        Box(Modifier.fillMaxSize().background(Color(0xFF101014))) {
            if (blur) CoverArt(song.id, song.thumbnailUrl, song.localThumbPath, Modifier.fillMaxSize().blur(48.dp))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = .65f), Color.Black.copy(alpha = .9f)))))
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
            // Short windows and large text scroll instead of clipping playback controls.
            val contentHeight = maxOf(maxHeight, (480 * LocalDensity.current.fontScale).dp)
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).height(contentHeight)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Utako · Lock screen lyrics", Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    IconButton(onClick = {
                        LockScreenLyricsHost.dismiss(this@LockScreenLyricsActivity)
                        finish()
                    }) { Icon(Icons.Close, "Return to system lock screen") }
                }
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Cover(song.id, song.thumbnailUrl, song.localThumbPath, 64.dp, radius = 12.dp)
                    Column(Modifier.weight(1f)) {
                        Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(song.artist, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (lyrics != null) key(song.id) {
                    LyricsLines(
                        PlayerUiState(current = song, isPlaying = snapshot.playing, trim = Trim(snapshot.trimStartMs, null)),
                        position = { latest.value.positionMs }, lyrics = lyrics,
                        onSeek = { seek(song.id, it) }, modifier = Modifier.weight(1f),
                        speed = snapshot.speed, shift = snapshot.shiftMs, textSize = size, lineSpacing = spacing,
                        centered = centered, motion = motion, blur = blur, seekEnabled = snapshot.canSeek,
                    )
                } else Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (snapshot.loading) CircularProgressIndicator()
                    else Text("No timed lyrics for this song")
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                    val duration = snapshot.durationMs
                    var seeking by remember(song.id, duration) { mutableStateOf<Float?>(null) }
                    val fraction = seeking ?: if (duration > 0) (snapshot.positionMs.toDouble() / duration).toFloat() else 0f
                    PlayerSlider(
                        fraction = fraction, durationMs = duration,
                        activeColor = Color.White, inactiveColor = Color.White.copy(alpha = .25f),
                        onValueChange = { seeking = it },
                        onValueChangeFinished = { seeking?.let { seek(song.id, seekPosition(it, duration)) }; seeking = null },
                        onDragCancel = { seeking = null }, songId = song.id, enabled = snapshot.canSeek,
                    )
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(formatTime(snapshot.positionMs), style = MaterialTheme.typography.labelSmall)
                        Text(formatTime(duration), style = MaterialTheme.typography.labelSmall)
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            command(song.id, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) { if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem() }
                        }, enabled = snapshot.canPrevious, modifier = Modifier.size(56.dp)) { Icon(Icons.Prev, "Previous song") }
                        FilledIconButton(onClick = {
                            command(song.id, Player.COMMAND_PLAY_PAUSE, ::toggleLockLyricsPlayback)
                        }, enabled = snapshot.canPlay, modifier = Modifier.size(64.dp), shape = RoundedCornerShape(24.dp)) {
                            Icon(if (snapshot.wantsPlay) Icons.Pause else Icons.Play, if (snapshot.wantsPlay) "Pause" else "Play")
                        }
                        IconButton(onClick = {
                            command(song.id, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }
                        }, enabled = snapshot.canNext, modifier = Modifier.size(56.dp)) { Icon(Icons.Next, "Next song") }
                    }
                }
            }
            }
        }
    }
}

@UnstableApi
internal fun toggleLockLyricsPlayback(player: Player) {
    if (player.playWhenReady) player.pause()
    else {
        if (needsPrepare(player.playbackState) && player.isCommandAvailable(Player.COMMAND_PREPARE)) player.prepare()
        player.play()
    }
}
