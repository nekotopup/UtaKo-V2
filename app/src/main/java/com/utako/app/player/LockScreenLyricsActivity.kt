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
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.utako.app.MusicApp
import com.utako.app.R
import com.utako.app.data.PlayerSliderStyle
import com.utako.app.data.ThemeMode
import com.utako.app.ui.components.Cover
import com.utako.app.ui.components.CoverArt
import com.utako.app.ui.components.LocalImageClient
import com.utako.app.ui.nowplaying.PlayerSlider
import com.utako.app.ui.nowplaying.formatTime
import com.utako.app.ui.nowplaying.seekPosition
import com.utako.app.ui.theme.MusicTheme
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Displays music over the keyguard; a tap asks Android for the PIN/password, it never unlocks anything itself. */
@UnstableApi
class LockScreenLyricsActivity : ComponentActivity() {
    private var registered = false
    private var leaving = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (leaving) return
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
        lifecycleScope.launch { LockScreenLyricsHost.state.collect { if (!it.active && !leaving) finish() } }
        val c = (application as MusicApp).container
        lifecycleScope.launch { c.settings.lockScreenLyrics.collect { if (!it && !leaving) finish() } }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = leave()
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
                black = black, font = font, fontWeight = fontWeight,
            ) {
                CompositionLocalProvider(LocalImageClient provides c.imageClient, LocalContentColor provides Color.White) {
                    Screen(snapshot, size, spacing, centered, motion, blur)
                }
            }
        }
    }
    private fun canShow(): Boolean {
        val settings = (application as MusicApp).container.settings
        return settings.lockScreenLyrics.value &&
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
            if (!leaving) finish()
        }
    }
    override fun onDestroy() {
        if (registered) unregisterReceiver(receiver)
        if (!isChangingConfigurations) LockScreenLyricsHost.hide(this)
        super.onDestroy()
    }
    /** Swipe up, a tap on the bottom strip, or Back: hand over to Android's PIN/password or the home screen. */
    private fun leave() {
        // Ignore the host's cleared snapshot while handing the screen to Android's PIN/password UI.
        leaving = true
        LockScreenLyricsHost.dismiss(this)
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (android.os.Build.VERSION.SDK_INT < 26 || !keyguard.isDeviceSecure) { finish(); return }
        // The bouncer is a system window, so this screen may go away while the listener types.
        lifecycleScope.launch { kotlinx.coroutines.delay(1_500); finish() }
        keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = finish()
            override fun onDismissCancelled() = finish()
            override fun onDismissError() = finish()
        })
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
        val swipeThreshold = with(LocalDensity.current) { 64.dp.toPx() }
        Box(Modifier.fillMaxSize().background(Color(0xFF93868D)).clickable(onClick = ::leave)) {
            if (blur) CoverArt(song.id, song.thumbnailUrl, song.localThumbPath, Modifier.fillMaxSize().blur(72.dp))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
                Color(0xFF9D9493).copy(alpha = .8f), Color(0xFFBC9EAD).copy(alpha = .78f), Color(0xFF443C45).copy(alpha = .84f),
            ))))
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding()) {
                // A short display or larger accessibility font scrolls without losing music controls.
                val contentHeight = maxOf(maxHeight, (680 * LocalDensity.current.fontScale).dp)
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).height(contentHeight)) {
                    Column(
                        Modifier.fillMaxWidth().height(contentHeight * .28f).padding(top = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        LockClock(date = true, modifier = Modifier.fillMaxWidth().height(30.dp))
                        LockClock(date = false, modifier = Modifier.fillMaxWidth().height(112.dp))
                    }
                    if (snapshot.lyrics != null) key(song.id) {
                        LockScreenLyricLines(snapshot, size, spacing, centered, motion, blur,
                            onSeek = { seek(song.id, it) }, modifier = Modifier.weight(1f))
                    } else Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        if (snapshot.loading) CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
                        else Text(stringResource(R.string.lock_lyrics_empty), color = Color.White.copy(alpha = .7f))
                    }
                    val shape = RoundedCornerShape(42.dp)
                    Column(
                        Modifier.padding(horizontal = 22.dp).fillMaxWidth()
                            .background(Color(0xFF5B424F).copy(alpha = .22f), shape)
                            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = .85f), Color.White.copy(alpha = .08f), Color.White.copy(alpha = .6f))), shape)
                            .padding(horizontal = 19.dp, vertical = 16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Cover(song.id, song.thumbnailUrl, song.localThumbPath, 54.dp, radius = 14.dp)
                            Column(Modifier.weight(1f)) {
                                Text(song.title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFamily = FontFamily.SansSerif,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(4.dp))
                                Text(song.artist, fontSize = 14.sp, fontFamily = FontFamily.SansSerif, color = Color.White.copy(alpha = .65f),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        val duration = snapshot.durationMs
                        var seeking by remember(song.id, duration) { mutableStateOf<Float?>(null) }
                        val displayedPosition = seeking?.let { seekPosition(it, duration) } ?: snapshot.positionMs
                        PlayerSlider(
                            fraction = seeking ?: if (duration > 0) (snapshot.positionMs.toDouble() / duration).toFloat() else 0f,
                            durationMs = duration, style = PlayerSliderStyle.CLASSIC,
                            activeColor = Color.White, inactiveColor = Color.White.copy(alpha = .25f),
                            onValueChange = { seeking = it },
                            onValueChangeFinished = { seeking?.let { seek(song.id, seekPosition(it, duration)) }; seeking = null },
                            onDragCancel = { seeking = null }, songId = song.id, enabled = snapshot.canSeek,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(formatTime(displayedPosition), fontSize = 12.sp, color = Color.White.copy(alpha = .65f))
                            Text("−${formatTime((duration - displayedPosition).coerceAtLeast(0))}", fontSize = 12.sp, color = Color.White.copy(alpha = .65f))
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                command(song.id, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) { if (it.hasPreviousMediaItem()) it.seekToPreviousMediaItem() }
                            }, enabled = snapshot.canPrevious, modifier = Modifier.size(56.dp)) {
                                LockScreenGlyph(LockGlyph.PREVIOUS, stringResource(R.string.lock_lyrics_previous), Modifier.size(28.dp))
                            }
                            IconButton(onClick = {
                                command(song.id, Player.COMMAND_PLAY_PAUSE, ::toggleLockLyricsPlayback)
                            }, enabled = snapshot.canPlay, modifier = Modifier.size(64.dp)) {
                                LockScreenGlyph(if (snapshot.wantsPlay) LockGlyph.PAUSE else LockGlyph.PLAY,
                                    stringResource(if (snapshot.wantsPlay) R.string.lock_lyrics_pause else R.string.lock_lyrics_play), Modifier.size(36.dp))
                            }
                            IconButton(onClick = {
                                command(song.id, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) { if (it.hasNextMediaItem()) it.seekToNextMediaItem() }
                            }, enabled = snapshot.canNext, modifier = Modifier.size(56.dp)) {
                                LockScreenGlyph(LockGlyph.NEXT, stringResource(R.string.lock_lyrics_next), Modifier.size(28.dp))
                            }
                        }
                    }
                    TextButton(onClick = ::leave, modifier = Modifier.fillMaxWidth().height(56.dp).pointerInput(swipeThreshold) {
                        var distance = 0f
                        detectVerticalDragGestures(
                            onDragStart = { distance = 0f }, onDragCancel = { distance = 0f },
                            onVerticalDrag = { change, amount -> change.consume(); distance += amount },
                            onDragEnd = { if (distance < -swipeThreshold) leave(); distance = 0f },
                        )
                    }) { Text(stringResource(R.string.lock_lyrics_return), color = Color.White.copy(alpha = .7f), fontSize = 13.sp) }
                }
            }
        }
    }
}

/** TextClock owns time/date/time-zone updates, without polling the whole screen every second. */
@Composable
private fun LockClock(date: Boolean, modifier: Modifier) {
    AndroidView(modifier = modifier, factory = { context ->
        android.widget.TextClock(context).apply {
            gravity = android.view.Gravity.CENTER
            setTextColor(android.graphics.Color.WHITE)
            includeFontPadding = false
            // Keep the date in Albert Sans; use the supplied P9 font only for the clock.
            val albert = ResourcesCompat.getFont(context, R.font.albertsans)
            val bold = android.graphics.Typeface.BOLD
            typeface = if (!date) ResourcesCompat.getFont(context, R.font.p9) ?: android.graphics.Typeface.create("sans-serif", bold)
                else if (albert == null) android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
                else if (android.os.Build.VERSION.SDK_INT >= 28) android.graphics.Typeface.create(albert, 500, false)
                else android.graphics.Typeface.create(albert, android.graphics.Typeface.NORMAL)
            textSize = if (date) 18f else 88f
            if (!date) androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this, 24, 88, 1, android.util.TypedValue.COMPLEX_UNIT_SP,
            )
            if (date) {
                val pattern = android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEE d MMMM")
                format12Hour = pattern
                format24Hour = pattern
            } else {
                format12Hour = "h.mm"
                format24Hour = "HH.mm"
            }
        }
    })
}

@UnstableApi
internal fun toggleLockLyricsPlayback(player: Player) {
    if (player.playWhenReady) player.pause()
    else {
        if (needsPrepare(player.playbackState) && player.isCommandAvailable(Player.COMMAND_PREPARE)) player.prepare()
        player.play()
    }
}