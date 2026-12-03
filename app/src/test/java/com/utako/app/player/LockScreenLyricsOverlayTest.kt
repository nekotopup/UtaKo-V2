package com.utako.app.player

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.view.View
import android.view.WindowManager
import androidx.media3.common.FlagSet
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.utako.app.data.LyricLine
import com.utako.app.data.Lyrics
import com.utako.app.data.Settings
import com.utako.app.data.source.Song
import java.lang.reflect.Proxy
import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowSettings
import org.robolectric.shadows.ShadowWindowManagerImpl

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LockScreenLyricsOverlayTest {
    private val scheduler = TestCoroutineScheduler()
    private val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scheduler))
    private lateinit var context: Context
    private lateinit var settings: Settings
    private lateinit var windows: ShadowWindowManagerImpl
    private var overlay: LockScreenLyricsOverlay? = null
    private var playing = true
    private var wantsPlay: Boolean? = null
    private var playbackState = Player.STATE_READY
    private val commands = mutableListOf<String>()
    private var item: MediaItem? = MediaItem.Builder().setMediaId("song").build()
    private var positionReads = 0
    private val listeners = mutableListOf<Player.Listener>()
    private var lookups = 0
    private val timed = Lyrics.Timed(listOf(LyricLine(0, "Previous"), LyricLine(1_000, "Current"), LyricLine(2_000, "Next")))
    private val player: Player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, method, args ->
        when (method.name) {
            "addListener" -> { listeners += args!![0] as Player.Listener; null }
            "removeListener" -> { listeners -= args!![0] as Player.Listener; null }
            "isPlaying" -> playing
            "getPlayWhenReady" -> wantsPlay ?: playing
            "getPlaybackState" -> playbackState
            "prepare", "play", "pause" -> { commands += method.name; null }
            "getCurrentMediaItem" -> item
            "getCurrentPosition" -> { positionReads++; 1_000L }
            "getDuration" -> 180_000L
            "getPlaybackParameters" -> androidx.media3.common.PlaybackParameters.DEFAULT
            "isCommandAvailable", "hasPreviousMediaItem" -> true
            "hasNextMediaItem" -> false
            else -> error("Unexpected player call: ${method.name}")
        }
    } as Player

    @Before fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher(scheduler))
        context = ApplicationProvider.getApplicationContext()
        // AndroidX's merged-manifest signature permission is granted at install time on devices.
        shadowOf(context as Application).grantPermissions("${context.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        val prefs = context.getSharedPreferences("lockscreen-overlay-test", 0)
        prefs.edit().clear().commit()
        settings = Settings(prefs)
        settings.setLockScreenLyrics(true)
        ShadowSettings.setCanDrawOverlays(true)
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        shadowOf(context.getSystemService(PowerManager::class.java)).setIsInteractive(true)
        windows = Shadow.extract(context.getSystemService(WindowManager::class.java))
    }

    @After fun tearDown() {
        overlay?.close()
        scope.cancel()
        Dispatchers.resetMain()
        ShadowSettings.setCanDrawOverlays(false)
    }

    private fun start(lookup: suspend (Song, String?) -> Lyrics? = { _, _ -> lookups++; timed }) {
        overlay = LockScreenLyricsOverlay(context, player, settings, { song, pick, _ -> lookup(song, pick) }, scope)
        scheduler.runCurrent()
    }

    private fun event() {
        val events = Player.Events(FlagSet.Builder().add(Player.EVENT_IS_PLAYING_CHANGED).build())
        listeners.toList().forEach { it.onEvents(player, events) }
        scheduler.runCurrent()
    }

    private fun broadcast(action: String) {
        context.sendBroadcast(Intent(action).setPackage(context.packageName))
        shadowOf(android.os.Looper.getMainLooper()).idle()
        scheduler.runCurrent()
    }

    private fun views(): List<View> = windows.views

    @Test fun idlePlaybackIsPreparedBeforeRetry() {
        playing = false
        playbackState = Player.STATE_IDLE
        toggleLockLyricsPlayback(player)
        assertEquals(listOf("prepare", "play"), commands)
    }

    @Test fun bufferingPlaybackCanBePausedAndPublishesIntent() {
        settings.setLockLyricsFullScreen(true)
        start()
        playing = false
        wantsPlay = true
        playbackState = Player.STATE_BUFFERING
        event()
        assertFalse(LockScreenLyricsHost.state.value.playing)
        assertTrue(LockScreenLyricsHost.state.value.wantsPlay)
        toggleLockLyricsPlayback(player)
        assertEquals(listOf("pause"), commands)
    }

    @Test fun pauseBeforeActivityStartsDoesNotInvalidatePendingLaunch() {
        settings.setLockLyricsFullScreen(true)
        start()
        val app = shadowOf(context as Application)
        assertEquals(LockScreenLyricsActivity::class.java.name, app.nextStartedActivity?.component?.className)
        playing = false
        event()
        assertTrue(LockScreenLyricsHost.state.value.active)
        val screen = Any()
        LockScreenLyricsHost.show(screen)
        scheduler.runCurrent()
        assertTrue(LockScreenLyricsHost.state.value.active)
        assertFalse(LockScreenLyricsHost.state.value.wantsPlay)
        assertEquals(null, app.nextStartedActivity)
        broadcast(Intent.ACTION_USER_PRESENT)
        assertFalse(LockScreenLyricsHost.state.value.active)
        LockScreenLyricsHost.hide(screen)
    }

    @Test fun fullScreenOpensWhileFirstLookupIsPendingAndKeepsEmptyResult() {
        settings.setLockLyricsFullScreen(true)
        start { _, _ -> delay(1_000); null }
        val app = shadowOf(context as Application)
        assertEquals(LockScreenLyricsActivity::class.java.name, app.nextStartedActivity?.component?.className)
        assertTrue(LockScreenLyricsHost.state.value.active)
        assertTrue(LockScreenLyricsHost.state.value.loading)
        assertEquals(null, LockScreenLyricsHost.state.value.lyrics)
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        assertTrue(LockScreenLyricsHost.state.value.active)
        assertFalse(LockScreenLyricsHost.state.value.loading)
        assertEquals(null, LockScreenLyricsHost.state.value.lyrics)
        assertEquals(null, app.nextStartedActivity)
    }

    @Test fun fullScreenKeepsControlsWhileNextLyricsLoadAndClearsStaleLines() {
        settings.setLockLyricsFullScreen(true)
        start { song, _ ->
            if (song.id == "next-song") { delay(1_000); null } else timed
        }
        assertTrue(views().isEmpty())
        assertTrue(LockScreenLyricsHost.state.value.active)
        assertEquals(LockScreenLyricsActivity::class.java.name, shadowOf(context as Application).nextStartedActivity?.component?.className)
        val screen = Any()
        LockScreenLyricsHost.show(screen)
        scheduler.runCurrent()
        playing = false
        event()
        assertTrue(LockScreenLyricsHost.state.value.active)
        assertFalse(LockScreenLyricsHost.state.value.playing)
        item = MediaItem.Builder().setMediaId("next-song").build()
        event()
        val pending = LockScreenLyricsHost.state.value
        assertTrue(pending.active)
        assertTrue(pending.loading)
        assertEquals("next-song", pending.song?.id)
        assertEquals(null, pending.lyrics)
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        assertTrue(LockScreenLyricsHost.state.value.active)
        assertFalse(LockScreenLyricsHost.state.value.loading)
        assertEquals(null, LockScreenLyricsHost.state.value.lyrics)
        assertEquals(null, shadowOf(context as Application).nextStartedActivity)
        broadcast(Intent.ACTION_USER_PRESENT)
        assertFalse(LockScreenLyricsHost.state.value.active)
        LockScreenLyricsHost.hide(screen)
    }

    @Test fun fullScreenDismissStopsClockUntilNextScreenCycle() {
        settings.setLockLyricsFullScreen(true)
        start()
        val app = shadowOf(context as Application)
        assertEquals(LockScreenLyricsActivity::class.java.name, app.nextStartedActivity?.component?.className)
        val screen = Any()
        LockScreenLyricsHost.show(screen)
        scheduler.runCurrent()
        assertTrue(LockScreenLyricsHost.state.value.canPlay)
        assertTrue(LockScreenLyricsHost.state.value.canSeek)
        assertFalse(LockScreenLyricsHost.state.value.canNext)
        LockScreenLyricsHost.dismiss(screen)
        scheduler.runCurrent()
        assertFalse(LockScreenLyricsHost.state.value.active)
        val reads = positionReads
        scheduler.advanceTimeBy(2_000)
        scheduler.runCurrent()
        assertEquals(reads, positionReads)
        event()
        assertEquals(null, app.nextStartedActivity)
        broadcast(Intent.ACTION_SCREEN_OFF)
        broadcast(Intent.ACTION_SCREEN_ON)
        assertTrue(LockScreenLyricsHost.state.value.active)
        assertEquals(LockScreenLyricsActivity::class.java.name, app.nextStartedActivity?.component?.className)
    }

    @Test fun fullScreenOptOutAndPermissionRevocationClearSharedState() {
        settings.setLockLyricsFullScreen(true)
        start()
        val screen = Any()
        LockScreenLyricsHost.show(screen)
        scheduler.runCurrent()
        settings.setLockLyricsFullScreen(false)
        scheduler.runCurrent()
        assertFalse(LockScreenLyricsHost.state.value.active)
        assertEquals(null, LockScreenLyricsHost.state.value.song)
        LockScreenLyricsHost.hide(screen)
        settings.setLockLyricsFullScreen(true)
        scheduler.runCurrent()
        LockScreenLyricsHost.show(screen)
        scheduler.runCurrent()
        ShadowSettings.setCanDrawOverlays(false)
        scheduler.advanceTimeBy(200)
        scheduler.runCurrent()
        assertFalse(settings.lockScreenLyrics.value)
        assertFalse(LockScreenLyricsHost.state.value.active)
        assertEquals(null, LockScreenLyricsHost.state.value.lyrics)
        assertTrue(views().isEmpty())
    }

    @Test fun oldActivityCannotHideReplacementAndServiceCloseClearsHost() {
        settings.setLockLyricsFullScreen(true)
        start()
        val old = Any()
        val replacement = Any()
        LockScreenLyricsHost.show(old)
        LockScreenLyricsHost.show(replacement)
        LockScreenLyricsHost.hide(old)
        LockScreenLyricsHost.dismiss(old)
        assertTrue(LockScreenLyricsHost.showing)
        assertFalse(LockScreenLyricsHost.dismissed)
        overlay!!.close()
        assertFalse(LockScreenLyricsHost.showing)
        assertFalse(LockScreenLyricsHost.state.value.active)
        assertEquals(null, LockScreenLyricsHost.player)
    }

    @Test fun unopenedFullScreenNeverPollsOrLaunchesAgainWithoutScreenCycle() {
        settings.setLockLyricsFullScreen(true)
        start()
        val app = shadowOf(context as Application)
        assertEquals(LockScreenLyricsActivity::class.java.name, app.nextStartedActivity?.component?.className)
        val reads = positionReads
        scheduler.advanceTimeBy(2_000)
        scheduler.runCurrent()
        assertEquals(reads, positionReads)
        event()
        assertEquals(null, app.nextStartedActivity)
    }

    @Test fun onlyLockedPlayingScreenShowsAndUnlockRemovesImmediately() {
        start()
        assertEquals(1, views().size)
        val params = views().single().layoutParams as WindowManager.LayoutParams
        assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(params.alpha <= .8f)
        // Even if KeyguardManager still reports locked, USER_PRESENT wins until the next screen-off.
        broadcast(Intent.ACTION_USER_PRESENT)
        assertTrue(views().isEmpty())
        event()
        assertTrue(views().isEmpty())
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        assertTrue(views().isEmpty())
        broadcast(Intent.ACTION_SCREEN_OFF)
        assertTrue(views().isEmpty())
        broadcast(Intent.ACTION_SCREEN_ON)
        assertEquals(1, views().size)
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        scheduler.advanceTimeBy(200)
        scheduler.runCurrent()
        assertTrue(views().isEmpty())
    }

    @Test @Config(sdk = [25]) @Suppress("DEPRECATION")
    fun olderAndroidUsesLegacyWindowTypeWithoutFocusOrTouch() {
        start()
        val params = views().single().layoutParams as WindowManager.LayoutParams
        assertEquals(WindowManager.LayoutParams.TYPE_PHONE, params.type)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != 0)
    }

    @Test fun screenOffPauseDisableAndPermissionRevokeAllRemoveWindow() {
        start()
        broadcast(Intent.ACTION_SCREEN_OFF)
        event()
        assertTrue(views().isEmpty())
        broadcast(Intent.ACTION_SCREEN_ON)
        assertEquals(1, views().size)
        playing = false
        event()
        assertTrue(views().isEmpty())
        playing = true
        event()
        assertEquals(1, views().size)
        settings.setLockScreenLyrics(false)
        scheduler.runCurrent()
        assertTrue(views().isEmpty())
        settings.setLockScreenLyrics(true)
        scheduler.runCurrent()
        assertEquals(1, views().size)
        ShadowSettings.setCanDrawOverlays(false)
        scheduler.advanceTimeBy(200)
        scheduler.runCurrent()
        assertTrue(views().isEmpty())
        assertFalse(settings.lockScreenLyrics.value)
    }

    @Test fun clockStopsWhenScreenOffPausedOrUnlocked() {
        start()
        val showingReads = positionReads
        scheduler.advanceTimeBy(400)
        scheduler.runCurrent()
        assertTrue(positionReads > showingReads)
        broadcast(Intent.ACTION_SCREEN_OFF)
        val screenOffReads = positionReads
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        assertEquals(screenOffReads, positionReads)
        broadcast(Intent.ACTION_SCREEN_ON)
        playing = false
        event()
        val pausedReads = positionReads
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        assertEquals(pausedReads, positionReads)
        playing = true
        event()
        broadcast(Intent.ACTION_USER_PRESENT)
        val unlockedReads = positionReads
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        assertEquals(unlockedReads, positionReads)
    }

    @Test fun noPermissionNeverAsksForLyricsAndUnlockedHomeNeverShows() {
        ShadowSettings.setCanDrawOverlays(false)
        start()
        assertTrue(views().isEmpty())
        assertFalse(settings.lockScreenLyrics.value)
        assertEquals(0, lookups)
        ShadowSettings.setCanDrawOverlays(true)
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        settings.setLockScreenLyrics(true)
        scheduler.runCurrent()
        assertTrue(views().isEmpty())
    }

    @Test fun serviceCloseIsIdempotentAndCancelsInflightLyrics() {
        var cancelled = false
        start { _, _ ->
            try { delay(5_000); timed }
            finally { cancelled = true }
        }
        assertTrue(views().isEmpty())
        overlay!!.close()
        overlay!!.close()
        scheduler.advanceTimeBy(5_000)
        scheduler.runCurrent()
        assertTrue(cancelled)
        assertTrue(listeners.isEmpty())
        assertTrue(views().isEmpty())
        broadcast(Intent.ACTION_SCREEN_ON)
        assertTrue(views().isEmpty())
    }

    @Test fun staleLookupCannotShowPreviousSongEvenIfItSwallowsCancellation() {
        start { song, _ ->
            if (song.id == "song") {
                try { delay(5_000) } catch (_: CancellationException) { /* A source may not cooperate. */ }
                timed
            } else Lyrics.Plain(listOf("Not synchronized"))
        }
        item = MediaItem.Builder().setMediaId("next-song").build()
        event()
        scheduler.advanceTimeBy(5_000)
        scheduler.runCurrent()
        assertTrue(views().isEmpty())
    }

    @Test fun screenOnRechecksKeyguardAfterItsStateSettles() {
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        start()
        broadcast(Intent.ACTION_SCREEN_OFF)
        broadcast(Intent.ACTION_SCREEN_ON)
        assertTrue(views().isEmpty())
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        scheduler.advanceTimeBy(200)
        scheduler.runCurrent()
        assertEquals(1, views().size)
        broadcast(Intent.ACTION_USER_PRESENT)
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        assertTrue(views().isEmpty())
    }

    @Test fun temporaryLyricsFailureRetriesWithoutChangingSongs() {
        start { _, _ ->
            lookups++
            if (lookups < 3) throw java.io.IOException("offline")
            timed
        }
        assertEquals(1, lookups)
        assertTrue(views().isEmpty())
        scheduler.advanceTimeBy(2_000)
        scheduler.runCurrent()
        assertEquals(2, lookups)
        scheduler.advanceTimeBy(4_000)
        scheduler.runCurrent()
        assertEquals(3, lookups)
        assertEquals(1, views().size)
    }

    @Test fun persistentLyricsFailureHasBoundedRetriesAndDisableCancelsBackoff() {
        start { _, _ -> lookups++; throw java.io.IOException("offline") }
        scheduler.advanceTimeBy(10_000)
        scheduler.runCurrent()
        assertEquals(3, lookups)
        assertTrue(views().isEmpty())
        settings.setLockScreenLyrics(false)
        scheduler.runCurrent()
        settings.setLockScreenLyrics(true)
        scheduler.runCurrent()
        assertEquals(4, lookups)
        settings.setLockScreenLyrics(false)
        scheduler.runCurrent()
        scheduler.advanceTimeBy(10_000)
        scheduler.runCurrent()
        assertEquals(4, lookups)
    }

    @Test fun radioPlainLyricsAndInstrumentalsNeverShowStaleWindow() {
        start()
        item = MediaItem.Builder().setMediaId("radio:station").build()
        event()
        assertTrue(views().isEmpty())
        assertEquals(1, lookups)
        overlay!!.close()
        item = MediaItem.Builder().setMediaId("plain-song").build()
        start { _, _ -> Lyrics.Plain(listOf("Not synchronized")) }
        assertTrue(views().isEmpty())
        overlay!!.close()
        start { _, _ -> Lyrics.Timed(listOf(LyricLine(0, " "))) }
        assertTrue(views().isEmpty())
    }
}
