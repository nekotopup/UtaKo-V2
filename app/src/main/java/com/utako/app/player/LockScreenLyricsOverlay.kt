package com.utako.app.player

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.utako.app.data.LyricLine
import com.utako.app.data.Lyrics
import com.utako.app.data.source.Song
import com.utako.app.data.Settings
import com.utako.app.data.source.isRadio
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Optional window owned by the existing playback service, never a second foreground service. */
@UnstableApi
internal class LockScreenLyricsOverlay(
    private val context: Context,
    private val player: Player,
    private val settings: Settings,
    private val lyrics: suspend (Song, String?, (Lyrics.Timed) -> Unit) -> Lyrics?,
    parentScope: CoroutineScope,
) {
    private val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
    private val windows = context.getSystemService(WindowManager::class.java)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private var view: LyricWindow? = null
    private var lines = emptyList<LyricLine>()
    private var request: Triple<String, String?, Set<String>>? = null
    private var loading: Job? = null
    private var fetching = false
    private var timedLyrics: Lyrics.Timed? = null
    private var ticking: Job? = null
    private var waking: Job? = null
    private var interactive = power.isInteractive
    private var unlockedSinceScreenOff = false
    private var closed = false
    private var fullScreenAttempted = false
    private var fullScreenMode = settings.lockLyricsFullScreen.value
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Broadcast state wins over a lagging PowerManager/KeyguardManager during screen transitions.
            waking?.cancel()
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    interactive = false; unlockedSinceScreenOff = false; fullScreenAttempted = false
                }
                Intent.ACTION_SCREEN_ON -> {
                    interactive = true
                    LockScreenLyricsHost.allowNextScreen()
                    // Keyguard can still report unlocked during SCREEN_ON; recheck after it settles.
                    waking = scope.launch { repeat(20) { delay(50); refresh() } }
                }
                Intent.ACTION_USER_PRESENT -> unlockedSinceScreenOff = true
            }
            refresh()
        }
    }

    init {
        LockScreenLyricsHost.attach(player)
        player.addListener(listener)
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            combine(settings.lockScreenLyrics, settings.lyricsPick, settings.lyricsOff, settings.lockLyricsFullScreen, settings.lyricsShift) { _, _, _, _, _ -> Unit }
                .collect { refresh() }
        }
        scope.launch { LockScreenLyricsHost.visibility.collect { refresh() } }
    }

    private fun visible(): Boolean = showLockScreenLyrics(
        settings.lockScreenLyrics.value, permitted(), player.isPlaying,
        interactive, keyguard.isKeyguardLocked, unlockedSinceScreenOff,
    )

    private fun refresh() {
        if (closed) return
        if (fullScreenMode != settings.lockLyricsFullScreen.value) {
            fullScreenMode = settings.lockLyricsFullScreen.value
            fullScreenAttempted = false
        }
        load()
        render()
        if (settings.lockLyricsFullScreen.value) {
            // No polling after Close or a blocked launch; Activity visibility starts/stops its clock.
            if (LockScreenLyricsHost.showing && LockScreenLyricsHost.state.value.active) startClock() else stopClock()
        } else if (visible() && lines.isNotEmpty()) startClock() else stopClock()
    }

    private fun startClock() {
        if (ticking == null) ticking = scope.launch { while (true) { delay(100); refresh() } }
    }

    private fun stopClock() {
        ticking?.cancel()
        ticking = null
    }

    private fun permitted(): Boolean = AndroidSettings.canDrawOverlays(context)

    @Suppress("DEPRECATION")
    private fun overlayType(): Int = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE

    private fun load() {
        val song = player.currentMediaItem?.toSong()?.takeUnless { it.isRadio }
        if (!settings.lockScreenLyrics.value || !permitted() || song == null) {
            loading?.cancel(); loading = null; fetching = false; timedLyrics = null; request = null; lines = emptyList(); hide()
            return
        }
        val next = Triple(song.id, settings.lyricsPick.value[song.id], settings.lyricsOff.value)
        if (next == request) return
        loading?.cancel()
        request = next
        fetching = true
        timedLyrics = null
        lines = emptyList()
        hide()
        loading = scope.launch {
            val lookup = coroutineContext[Job]!!
            val found = run {
                // Paint the first timed answer; a slow source must not hold the lock screen blank.
                for (attempt in 0..2) {
                    try {
                        return@run lyrics(song, next.second) { partial ->
                            if (lookup.isActive && !closed && request == next) {
                                updateLyrics(partial)
                                refresh()
                            }
                        } as? Lyrics.Timed
                    }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { if (attempt < 2) delay(2_000L * (attempt + 1)) }
                }
                null
            }
            // An old lookup must never repaint after a skip, disable, or service shutdown.
            if (!isActive || closed || request != next) return@launch
            fetching = false
            updateLyrics(found ?: timedLyrics)
            refresh()
        }
    }

    private fun updateLyrics(found: Lyrics.Timed?) {
        val clean = found?.lines.orEmpty().sortedBy { it.atMs }.takeIf { it.any { line -> line.text.isNotBlank() } }.orEmpty()
        timedLyrics = found?.copy(lines = clean)?.takeIf { clean.isNotEmpty() }
        lines = timedLyrics?.lines.orEmpty()
    }

    private fun render() {
        val permission = permitted()
        if (!permission && settings.lockScreenLyrics.value) {
            settings.setLockScreenLyrics(false)
            loading?.cancel(); request = null; timedLyrics = null; fetching = false; lines = emptyList()
        }
        val fullScreen = settings.lockLyricsFullScreen.value
        // Once open, keep paused controls usable. Unlock, screen-off and opt-out always close it.
        val active = fullScreen && settings.lockScreenLyrics.value && permission && interactive &&
            keyguard.isKeyguardLocked && !unlockedSinceScreenOff && !LockScreenLyricsHost.dismissed &&
            player.currentMediaItem?.toSong()?.isRadio == false &&
            (player.isPlaying || LockScreenLyricsHost.showing || fullScreenAttempted && LockScreenLyricsHost.state.value.active)
        if (active) {
            hide()
            val item = player.currentMediaItem
            val song = item?.toSong()
            LockScreenLyricsHost.publish(player, LockLyricsSnapshot(
                active = true, song = song, lyrics = timedLyrics, loading = fetching, playing = player.isPlaying,
                wantsPlay = player.playWhenReady,
                positionMs = player.currentPosition.coerceAtLeast(0), durationMs = player.duration.coerceAtLeast(0),
                trimStartMs = item?.clippingConfiguration?.startPositionMs ?: 0,
                shiftMs = settings.lyricsShift.value[item?.mediaId] ?: 0, speed = player.playbackParameters.speed,
                canPrevious = player.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM) && player.hasPreviousMediaItem(),
                canNext = player.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM) && player.hasNextMediaItem(),
                canSeek = player.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM),
                canPlay = player.isCommandAvailable(Player.COMMAND_PLAY_PAUSE),
            ))
            if (!LockScreenLyricsHost.showing && song != null && !fullScreenAttempted) {
                // ponytail: one launch per screen cycle; OEM blocks need device testing, not repeated launches.
                fullScreenAttempted = true
                try {
                    context.startActivity(Intent(context, LockScreenLyricsActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION))
                } catch (_: android.content.ActivityNotFoundException) {
                    android.util.Log.w("LockLyrics", "Lock screen activity unavailable")
                } catch (_: SecurityException) {
                    android.util.Log.w("LockLyrics", "Android blocked lock screen activity")
                }
            }
            return
        }
        LockScreenLyricsHost.publish(player, LockLyricsSnapshot())
        if (fullScreen || !visible() || lines.isEmpty()) {
            hide()
            return
        }
        val index = lockScreenLyricIndex(lines, player.currentPosition, player.currentMediaItem?.clippingConfiguration?.startPositionMs ?: 0L, settings.lyricsShift.value[player.currentMediaItem?.mediaId] ?: 0)
        if (index < 0) { hide(); return }
        if (view == null) {
            // OEM keyguards can hide application overlays; no accessibility or keyguard bypass fallback.
            val metrics = context.resources.displayMetrics
            val window = LyricWindow(context)
            val params = WindowManager.LayoutParams(
                (metrics.widthPixels * .9f).toInt(), (metrics.heightPixels * .36f).toInt(),
                overlayType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.CENTER
                // Android 12+ blocks touches through opaque untrusted windows. Stay below its 0.8 limit.
                alpha = .8f
                setTitle("Utako lock screen lyrics")
            }
            try { windows.addView(window, params); view = window }
            catch (_: SecurityException) { settings.setLockScreenLyrics(false); return }
            catch (_: WindowManager.BadTokenException) { return }
        }
        view?.update(lines, index)
    }

    private fun hide() {
        view?.let { window ->
            try { windows.removeViewImmediate(window) } catch (_: IllegalArgumentException) { /* Already removed by Android. */ }
        }
        view = null
    }

    fun close() {
        if (closed) return
        closed = true
        LockScreenLyricsHost.detach(player)
        scope.cancel()
        player.removeListener(listener)
        context.unregisterReceiver(receiver)
        lines = emptyList()
        request = null
        hide()
    }

    /** Transparent strip between the usual clock and media card; OEM positions cannot be queried. */
    private class LyricWindow(context: Context) : View(context) {
        private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            setShadowLayer(4f * resources.displayMetrics.density, 0f, 1f, Color.BLACK)
        }
        private var lines: List<LyricLine> = emptyList()
        private var active = -1
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        fun update(next: List<LyricLine>, index: Int) {
            if (lines === next && active == index) return
            lines = next; active = index; invalidate()
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val row = height / 4f
            val firstCenter = row / 2f
            // Match the reference: one previous line, the current line, then two upcoming lines.
            for (offset in -1..2) {
                val line = lines.getOrNull(active + offset) ?: continue
                paint.alpha = when (offset) { 0 -> 255; -1, 1 -> 110; else -> 55 }
                paint.isFakeBoldText = offset == 0
                // Keep two wrapped rows inside each slot even with a large system font setting.
                paint.textSize = minOf(26f * resources.displayMetrics.scaledDensity, row / 2.6f)
                val layout = StaticLayout.Builder.obtain(line.text, 0, line.text.length, paint, width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false)
                    .setMaxLines(2).setEllipsize(TextUtils.TruncateAt.END).build()
                canvas.save()
                canvas.translate(0f, firstCenter + (offset + 1) * row - layout.height / 2f)
                layout.draw(canvas)
                canvas.restore()
            }
        }
    }
}
