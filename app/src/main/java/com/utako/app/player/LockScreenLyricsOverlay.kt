package com.utako.app.player

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.utako.app.data.Lyrics
import com.utako.app.data.Settings
import com.utako.app.data.source.Song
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

/** Feeds full-screen lyrics and owns their one launch per screen cycle; never a second foreground service. */
@UnstableApi
internal class LockScreenLyricsOverlay(
    private val context: Context,
    private val player: Player,
    private val settings: Settings,
    private val lyrics: suspend (Song, String?, (Lyrics.Timed) -> Unit) -> Lyrics?,
    parentScope: CoroutineScope,
) {
    private val scope = CoroutineScope(parentScope.coroutineContext + SupervisorJob(parentScope.coroutineContext[Job]))
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    private val power = context.getSystemService(PowerManager::class.java)
    private var request: Triple<String, String?, Set<String>>? = null
    private var loading: Job? = null
    private var fetching = false
    private var timedLyrics: Lyrics.Timed? = null
    private var ticking: Job? = null
    private var waking: Job? = null
    private var interactive = power.isInteractive
    private var preparingScreen = false
    private var unlockedSinceScreenOff = false
    private var closed = false
    private var fullScreenAttempted = false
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
                    preparingScreen = true
                    LockScreenLyricsHost.allowNextScreen()
                    // Prepare behind keyguard now; waking needs no new activity or lyrics lookup.
                }
                Intent.ACTION_SCREEN_ON -> {
                    interactive = true
                    preparingScreen = false
                    LockScreenLyricsHost.allowNextScreen()
                    // Render immediately below, then check each frame while Android's keyguard settles.
                    waking = scope.launch { repeat(64) { delay(16); refresh() } }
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
            combine(settings.lockScreenLyrics, settings.lyricsPick, settings.lyricsOff, settings.lyricsShift) { _, _, _, _ -> Unit }
                .collect { refresh() }
        }
        scope.launch { LockScreenLyricsHost.visibility.collect { refresh() } }
    }

    private fun refresh() {
        if (closed) return
        load()
        render()
        if (interactive && LockScreenLyricsHost.showing && LockScreenLyricsHost.state.value.active) startClock() else stopClock()
    }

    private fun startClock() {
        if (ticking == null) ticking = scope.launch { while (true) { delay(100); refresh() } }
    }

    private fun stopClock() {
        ticking?.cancel()
        ticking = null
    }

    private fun permitted(): Boolean = AndroidSettings.canDrawOverlays(context)

    private fun load() {
        val song = player.currentMediaItem?.toSong()?.takeUnless { it.isRadio }
        if (!settings.lockScreenLyrics.value || !permitted() || song == null) {
            loading?.cancel(); loading = null; fetching = false; timedLyrics = null; request = null
            return
        }
        val next = Triple(song.id, settings.lyricsPick.value[song.id], settings.lyricsOff.value)
        if (next == request) return
        loading?.cancel()
        request = next
        fetching = true
        timedLyrics = null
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
    }

    private fun render() {
        val permission = permitted()
        if (!permission && settings.lockScreenLyrics.value) {
            settings.setLockScreenLyrics(false)
            loading?.cancel(); request = null; timedLyrics = null; fetching = false
        }
        // Keep paused controls on a lit screen; prepare playing music behind keyguard before wake.
        val audioMode = context.getSystemService(android.media.AudioManager::class.java).mode
        val inCall = audioMode == android.media.AudioManager.MODE_RINGTONE ||
            audioMode == android.media.AudioManager.MODE_IN_CALL || audioMode == android.media.AudioManager.MODE_IN_COMMUNICATION
        val active = settings.lockScreenLyrics.value && permission && (interactive || preparingScreen) && keyguard.isKeyguardLocked && !inCall &&
            !unlockedSinceScreenOff && !LockScreenLyricsHost.dismissed &&
            player.currentMediaItem?.toSong()?.isRadio == false &&
            (interactive || player.playWhenReady) &&
            (player.isPlaying || LockScreenLyricsHost.showing || fullScreenAttempted && LockScreenLyricsHost.state.value.active)
        if (active) {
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
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS or Intent.FLAG_ACTIVITY_NO_ANIMATION))
                } catch (_: android.content.ActivityNotFoundException) {
                    android.util.Log.w("LockLyrics", "Lock screen activity unavailable")
                } catch (_: SecurityException) {
                    android.util.Log.w("LockLyrics", "Android blocked lock screen activity")
                }
            }
            return
        }
        LockScreenLyricsHost.publish(player, LockLyricsSnapshot())
    }

    fun close() {
        if (closed) return
        closed = true
        LockScreenLyricsHost.detach(player)
        scope.cancel()
        player.removeListener(listener)
        context.unregisterReceiver(receiver)
        request = null
    }
}