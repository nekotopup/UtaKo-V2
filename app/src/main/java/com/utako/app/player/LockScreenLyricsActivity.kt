package com.utako.app.player

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.provider.Settings as AndroidSettings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.utako.app.MusicApp
import com.utako.app.R
import com.utako.app.data.PlayerSliderStyle
import com.utako.app.data.ThemeMode
import com.utako.app.ui.components.Cover
import com.utako.app.ui.components.LocalImageClient
import com.utako.app.ui.nowplaying.PlayerSlider
import com.utako.app.ui.nowplaying.formatTime
import com.utako.app.ui.nowplaying.seekPosition
import com.utako.app.ui.theme.MusicTheme
import com.utako.app.ui.theme.GlassBackdrop
import com.utako.app.ui.theme.GlassSurface
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** Displays music over the keyguard; a tap asks Android for the PIN/password, it never unlocks anything itself. */
@UnstableApi
class LockScreenLyricsActivity : ComponentActivity() {
    private var registered = false
    private var leaving = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_USER_PRESENT -> finish()
                Intent.ACTION_SCREEN_ON -> if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) finish()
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
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        registered = true
        lifecycleScope.launch { LockScreenLyricsHost.state.collect { if (!it.active) finish() } }
        val c = (application as MusicApp).container
        lifecycleScope.launch { c.settings.lockScreenLyrics.collect { if (!it) finish() } }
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
                black = black, font = font, fontWeight = fontWeight, liquidGlass = true, glassLens = true,
                glassBlur = if (blur) com.utako.app.data.EffectLevel.SOFT else com.utako.app.data.EffectLevel.OFF,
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
            LockScreenLyricsHost.state.value.active
    }
    override fun onResume() {
        super.onResume()
        if (leaving && canShow()) leaving = false
        if (!canShow()) finish()
    }
    override fun onDestroy() {
        if (registered) unregisterReceiver(receiver)
        if (!isChangingConfigurations) LockScreenLyricsHost.hide(this)
        super.onDestroy()
    }
    @get:androidx.annotation.RequiresApi(26)
    internal val unlockCallback: KeyguardManager.KeyguardDismissCallback
        get() = object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() = finish()
            override fun onDismissCancelled() {
                leaving = false
                if (!canShow()) finish()
            }
            override fun onDismissError() {
                leaving = false
                if (!canShow()) finish()
            }
        }
    /** Keep this activity under Android's credential UI so cancelling it reveals the lyrics again. */
    private fun leave() {
        if (leaving || isFinishing) return
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (android.os.Build.VERSION.SDK_INT < 26 || !keyguard.isKeyguardLocked) { finish(); return }
        leaving = true
        keyguard.requestDismissKeyguard(this, unlockCallback)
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
        GlassBackdrop(Modifier.fillMaxSize().clickable(onClick = ::leave), background = { LockLyricsBackground(song, motion, blur) }) {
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
                    GlassSurface(shape, Modifier.padding(horizontal = 22.dp).fillMaxWidth(), alpha = .45f) {
                    Column(
                        Modifier.fillMaxWidth()
                            .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = .6f), Color.White.copy(alpha = .08f), Color.White.copy(alpha = .35f))), shape)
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
                                command(song.id, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) { p ->
                                    val i = p.currentMediaItemIndex
                                    val repeat = if (p.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else p.repeatMode
                                    val n = p.currentTimeline.getPreviousWindowIndex(i, repeat, p.shuffleModeEnabled)
                                    p.seekTo(if (n != C.INDEX_UNSET) n else i, 0)
                                }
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
                                command(song.id, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) { p ->
                                    val i = p.currentMediaItemIndex
                                    val repeat = if (p.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else p.repeatMode
                                    val n = p.currentTimeline.getNextWindowIndex(i, repeat, p.shuffleModeEnabled)
                                    if (n != C.INDEX_UNSET) p.seekTo(n, 0)
                                }
                            }, enabled = snapshot.canNext, modifier = Modifier.size(56.dp)) {
                                LockScreenGlyph(LockGlyph.NEXT, stringResource(R.string.lock_lyrics_next), Modifier.size(28.dp))
                            }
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

/** Cover-derived wash; prepared while screen is off, with no full-resolution blur on the UI thread. */
@Composable
private fun LockLyricsBackground(song: com.utako.app.data.source.Song, motion: Boolean, blur: Boolean) {
    val context = LocalContext.current
    val client = LocalImageClient.current
    val cover by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, song.id, song.thumbnailUrl, song.localThumbPath, blur) {
        value = null
        if (blur) value = com.utako.app.ui.components.coverBlur(client, song.thumbnailUrl, song.localThumbPath, context.contentResolver)
    }
    val colors = remember(cover) {
        cover?.let { com.utako.app.ui.nowplaying.ambientPalette(it) }
            ?: listOf(Color(0xFF514952), Color(0xFF635362), Color(0xFF302D38))
    }
    val reduced = remember(context) { AndroidSettings.Global.getFloat(context.contentResolver, AndroidSettings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val blend = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(motion, reduced) {
        if (!motion || reduced) blend.snapTo(.5f)
        else while (true) {
            blend.animateTo(1f, androidx.compose.animation.core.tween(20_000))
            blend.animateTo(0f, androidx.compose.animation.core.tween(20_000))
        }
    }
    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
        val phase = blend.value
        drawRect(Brush.verticalGradient(listOf(
            androidx.compose.ui.graphics.lerp(colors[0], colors[1], phase),
            colors[1], colors[2],
        )))
        drawRect(Color.Black.copy(alpha = .55f))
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
            // Albert Sans matches the lock-screen reference; bold clock, medium date.
            val albert = ResourcesCompat.getFont(context, R.font.albertsans)
            val bold = android.graphics.Typeface.BOLD
            typeface = if (albert == null) android.graphics.Typeface.create("sans-serif", if (date) android.graphics.Typeface.NORMAL else bold)
                else if (android.os.Build.VERSION.SDK_INT >= 28) android.graphics.Typeface.create(albert, if (date) 500 else 700, false)
                else android.graphics.Typeface.create(albert, if (date) android.graphics.Typeface.NORMAL else bold)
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