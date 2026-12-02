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
    private val lyrics: suspend (Song, String?) -> Lyrics?,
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
    private var ticking: Job? = null
    private var waking: Job? = null
    private var interactive = power.isInteractive
    private var unlockedSinceScreenOff = false
    private var closed = false
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            // Broadcast state wins over a lagging PowerManager/KeyguardManager during screen transitions.
            waking?.cancel()
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> { interactive = false; unlockedSinceScreenOff = false }
                Intent.ACTION_SCREEN_ON -> {
                    interactive = true
                    // Keyguard can still report unlocked during SCREEN_ON; recheck after it settles.
                    waking = scope.launch { repeat(5) { delay(200); refresh() } }
                }
                Intent.ACTION_USER_PRESENT -> unlockedSinceScreenOff = true
            }
            refresh()
        }
    }

    init {
        player.addListener(listener)
        ContextCompat.registerReceiver(context, receiver, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            combine(settings.lockScreenLyrics, settings.lyricsPick, settings.lyricsOff) { _, _, _ -> Unit }
                .collect { refresh() }
        }
    }

    private fun visible(): Boolean = showLockScreenLyrics(
        settings.lockScreenLyrics.value, permitted(), player.isPlaying,
        interactive, keyguard.isKeyguardLocked, unlockedSinceScreenOff,
    )

    private fun refresh() {
        if (closed) return
        load()
        render()
        if (visible() && lines.isNotEmpty()) {
            // Only the visible lock screen needs a song clock; broadcasts/player callbacks restart it.
            if (ticking == null) ticking = scope.launch { while (true) { delay(200); refresh() } }
        } else {
            ticking?.cancel()
            ticking = null
        }
    }

    private fun permitted(): Boolean = AndroidSettings.canDrawOverlays(context)

    @Suppress("DEPRECATION")
    private fun overlayType(): Int = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE

    private fun load() {
        val song = player.currentMediaItem?.toSong()?.takeUnless { it.isRadio }
        if (!settings.lockScreenLyrics.value || !permitted() || song == null) {
            loading?.cancel(); loading = null; request = null; lines = emptyList(); hide()
            return
        }
        val next = Triple(song.id, settings.lyricsPick.value[song.id], settings.lyricsOff.value)
        if (next == request) return
        loading?.cancel()
        request = next
        lines = emptyList()
        hide()
        loading = scope.launch {
            val found = run {
                // Retry transient lookup failures, not plain/missing lyrics; cancellation still stops immediately.
                for (attempt in 0..2) {
                    try { return@run lyrics(song, next.second) as? Lyrics.Timed }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { if (attempt < 2) delay(2_000L * (attempt + 1)) }
                }
                null
            }
            // An old lookup must never repaint after a skip, disable, or service shutdown.
            if (!isActive || closed || request != next) return@launch
            lines = found?.lines.orEmpty().sortedBy { it.atMs }.takeIf { it.any { line -> line.text.isNotBlank() } }.orEmpty()
            refresh()
        }
    }

    private fun render() {
        val permission = permitted()
        if (!permission && settings.lockScreenLyrics.value) {
            settings.setLockScreenLyrics(false)
            loading?.cancel(); request = null; lines = emptyList()
        }
        if (!visible() || lines.isEmpty()) {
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
