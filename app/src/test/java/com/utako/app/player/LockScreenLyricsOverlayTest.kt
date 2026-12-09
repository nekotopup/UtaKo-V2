package com.utako.app.player

import android.app.Application
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.PowerManager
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class LockScreenLyricsOverlayTest {
    private val scheduler = TestCoroutineScheduler()
    private val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(scheduler))
    private lateinit var context: Context
    private lateinit var settings: Settings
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

    /** Full screen always: the one launch per screen cycle is what the overlay shows. */
    private fun launched(): String? = shadowOf(context as Application).nextStartedActivity?.component?.className

    @Test fun screenOffPreparesOneLaunchWithoutWakingOrPolling() {
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        start()
        assertNull(launched())
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        shadowOf(context.getSystemService(PowerManager::class.java)).setIsInteractive(false)
        broadcast(Intent.ACTION_SCREEN_OFF)
        val intent = shadowOf(context as Application).nextStartedActivity!!
        assertEquals(LockScreenLyricsActivity::class.java.name, intent.component?.className)
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NO_ANIMATION != 0)
        assertTrue(LockScreenLyricsHost.state.value.active)
        val screen = Any()
        LockScreenLyricsHost.show(screen)
        scheduler.runCurrent()
        val reads = positionReads
        scheduler.advanceTimeBy(2_000)
        scheduler.runCurrent()
        assertEquals(reads, positionReads)
        assertFalse(context.getSystemService(PowerManager::class.java).isInteractive)
        broadcast(Intent.ACTION_SCREEN_ON)
        assertNull(launched())
        LockScreenLyricsHost.hide(screen)
    }

    @Test fun callsDoNotOpenLyricsOverTheCallScreen() {
        context.getSystemService(android.media.AudioManager::class.java).mode = android.media.AudioManager.MODE_IN_COMMUNICATION
        start()
        broadcast(Intent.ACTION_SCREEN_OFF)
        assertFalse(LockScreenLyricsHost.state.value.active)
        assertNull(launched())
    }

    @Test fun idlePlaybackIsPreparedBeforeRetry() {
        playing = false
        playbackState = Player.STATE_IDLE
        toggleLockLyricsPlayback(player)
        assertEquals(listOf("prepare", "play"), commands)
    }

    @Test fun bufferingPlaybackCanBePausedAndPublishesIntent() {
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
        start { song, _ ->
            if (song.id == "next-song") { delay(1_000); null } else timed
        }
        assertTrue(LockScreenLyricsHost.state.value.active)
        assertEquals(LockScreenLyricsActivity::class.java.name, launched())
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
        assertEquals(null, launched())
        broadcast(Intent.ACTION_USER_PRESENT)
        assertFalse(LockScreenLyricsHost.state.value.active)
        LockScreenLyricsHost.hide(screen)
    }

    @Test fun dismissingHoldsTheScreenAwayUntilTheNextScreenCycle() {
        start()
        val app = shadowOf(context as Application)
        assertEquals(LockScreenLyricsActivity::class.java.name, launched())
        val screen = Any()
        LockScreenLyricsHost.show(screen)
        scheduler.runCurrent()
        assertTrue(LockScreenLyricsHost.state.value.canPlay)
        assertTrue(LockScreenLyricsHost.state.value.canSeek)
        assertFalse(LockScreenLyricsHost.state.value.canNext)
        // Back on the lyrics dismisses this screen cycle; cancelling the system PIN does not call dismiss.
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

    @Test fun optOutAndPermissionRevocationClearSharedState() {
        start()
        val screen = Any()
        LockScreenLyricsHost.show(screen)
        scheduler.runCurrent()
        settings.setLockScreenLyrics(false)
        scheduler.runCurrent()
        assertFalse(LockScreenLyricsHost.state.value.active)
        assertEquals(null, LockScreenLyricsHost.state.value.song)
        LockScreenLyricsHost.hide(screen)
        settings.setLockScreenLyrics(true)
        scheduler.runCurrent()
        LockScreenLyricsHost.show(screen)
        scheduler.runCurrent()
        ShadowSettings.setCanDrawOverlays(false)
        scheduler.advanceTimeBy(200)
        scheduler.runCurrent()
        assertFalse(settings.lockScreenLyrics.value)
        assertFalse(LockScreenLyricsHost.state.value.active)
        assertEquals(null, LockScreenLyricsHost.state.value.lyrics)
    }

    @Test fun oldActivityCannotHideReplacementAndServiceCloseClearsHost() {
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

    @Test fun lockAndPlayLaunchOnceAndUnlockStopsImmediately() {
        start()
        assertEquals(LockScreenLyricsActivity::class.java.name, launched())
        // Even if KeyguardManager still reports locked, USER_PRESENT wins until the next screen-off.
        broadcast(Intent.ACTION_USER_PRESENT)
        assertFalse(LockScreenLyricsHost.state.value.active)
        event()
        assertNull(launched())
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        assertNull(launched())
        broadcast(Intent.ACTION_SCREEN_OFF)
        assertEquals(LockScreenLyricsActivity::class.java.name, launched())
        broadcast(Intent.ACTION_SCREEN_ON)
        // Already prepared before wake; no second launch.
        assertTrue(LockScreenLyricsHost.state.value.active)
        assertNull(launched())
        // The phone is unlocked: USER_PRESENT is what closes it, not a keyguard check that lags behind the wake.
        broadcast(Intent.ACTION_USER_PRESENT)
        assertFalse(LockScreenLyricsHost.state.value.active)
    }

    @Test fun screenOffPreparesWhileDisableAndPermissionRevokeStopIt() {
        start()
        broadcast(Intent.ACTION_SCREEN_OFF)
        event()
        assertTrue(LockScreenLyricsHost.state.value.active)
        broadcast(Intent.ACTION_SCREEN_ON)
        playing = false
        event()
        // Pause keeps lit controls usable; disable and permission loss still close them.
        assertTrue(LockScreenLyricsHost.state.value.active)
        assertFalse(LockScreenLyricsHost.state.value.playing)
        playing = true
        event()
        assertTrue(LockScreenLyricsHost.state.value.active)
        settings.setLockScreenLyrics(false)
        scheduler.runCurrent()
        assertFalse(LockScreenLyricsHost.state.value.active)
        settings.setLockScreenLyrics(true)
        scheduler.runCurrent()
        assertTrue(LockScreenLyricsHost.state.value.active)
        ShadowSettings.setCanDrawOverlays(false)
        scheduler.advanceTimeBy(200)
        scheduler.runCurrent()
        assertFalse(LockScreenLyricsHost.state.value.active)
        assertFalse(settings.lockScreenLyrics.value)
    }

    @Test fun clockRunsOnlyWhileTheScreenIsShown() {
        start()
        // Nothing is on screen before the activity reports itself shown, so nothing polls.
        val idleReads = positionReads
        scheduler.advanceTimeBy(400)
        scheduler.runCurrent()
        assertEquals(idleReads, positionReads)
        val screen = Any()
        LockScreenLyricsHost.show(screen)
        scheduler.runCurrent()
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
        scheduler.runCurrent()
        val screenOnReads = positionReads
        scheduler.advanceTimeBy(400)
        scheduler.runCurrent()
        assertTrue(positionReads > screenOnReads)
        playing = false
        event()
        LockScreenLyricsHost.dismiss(screen)
        val pausedReads = positionReads
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        assertEquals(pausedReads, positionReads)
    }

    @Test fun noPermissionNeverAsksForLyricsAndUnlockedHomeNeverShows() {
        ShadowSettings.setCanDrawOverlays(false)
        start()
        assertFalse(settings.lockScreenLyrics.value)
        assertEquals(0, lookups)
        ShadowSettings.setCanDrawOverlays(true)
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        settings.setLockScreenLyrics(true)
        scheduler.runCurrent()
        assertNull(launched())
    }

    @Test fun serviceCloseIsIdempotentAndCancelsInflightLyrics() {
        var cancelled = false
        start { _, _ ->
            try { delay(5_000); timed }
            finally { cancelled = true }
        }
        // Consume the activity launched by start; service close must not launch another.
        shadowOf(context as Application).nextStartedActivity
        overlay!!.close()
        overlay!!.close()
        scheduler.advanceTimeBy(5_000)
        scheduler.runCurrent()
        assertTrue(cancelled)
        assertTrue(listeners.isEmpty())
        // No follow-up screen event after the service unregisters its receiver.
        assertNull(launched())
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
        assertEquals(null, LockScreenLyricsHost.state.value.lyrics)
    }

    @Test fun wakeUsesCachedLyricsWithoutWaitingForAnotherLookup() {
        start()
        launched()
        val before = lookups
        broadcast(Intent.ACTION_SCREEN_OFF)
        broadcast(Intent.ACTION_SCREEN_ON)
        assertEquals(LockScreenLyricsActivity::class.java.name, launched())
        assertEquals(timed, LockScreenLyricsHost.state.value.lyrics)
        assertEquals(before, lookups)
    }

    @Test fun screenOnRechecksKeyguardAfterItsStateSettles() {
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(false)
        start()
        broadcast(Intent.ACTION_SCREEN_OFF)
        broadcast(Intent.ACTION_SCREEN_ON)
        assertNull(launched())
        shadowOf(context.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        scheduler.advanceTimeBy(200)
        scheduler.runCurrent()
        assertEquals(LockScreenLyricsActivity::class.java.name, launched())
        broadcast(Intent.ACTION_USER_PRESENT)
        scheduler.advanceTimeBy(1_000)
        scheduler.runCurrent()
        assertFalse(LockScreenLyricsHost.state.value.active)
    }

    @Test fun temporaryLyricsFailureRetriesWithoutChangingSongs() {
        start { _, _ ->
            lookups++
            if (lookups < 3) throw java.io.IOException("offline")
            timed
        }
        assertEquals(1, lookups)
        assertNull(LockScreenLyricsHost.state.value.lyrics)
        scheduler.advanceTimeBy(2_000)
        scheduler.runCurrent()
        assertEquals(2, lookups)
        scheduler.advanceTimeBy(4_000)
        scheduler.runCurrent()
        assertEquals(3, lookups)
        assertEquals(timed.lines, LockScreenLyricsHost.state.value.lyrics?.lines)
    }

    @Test fun persistentLyricsFailureHasBoundedRetriesAndDisableCancelsBackoff() {
        start { _, _ -> lookups++; throw java.io.IOException("offline") }
        scheduler.advanceTimeBy(10_000)
        scheduler.runCurrent()
        assertEquals(3, lookups)
        assertNull(LockScreenLyricsHost.state.value.lyrics)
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

    @Test fun radioPlainLyricsAndInstrumentalsNeverShowStaleState() {
        start()
        item = MediaItem.Builder().setMediaId("radio:station").build()
        event()
        assertEquals(null, LockScreenLyricsHost.state.value.song)
        assertEquals(1, lookups)
        overlay!!.close()
        item = MediaItem.Builder().setMediaId("plain-song").build()
        start { _, _ -> Lyrics.Plain(listOf("Not synchronized")) }
        assertEquals(null, LockScreenLyricsHost.state.value.lyrics)
        overlay!!.close()
        start { _, _ -> Lyrics.Timed(listOf(LyricLine(0, " "))) }
        assertEquals(null, LockScreenLyricsHost.state.value.lyrics)
    }
}
