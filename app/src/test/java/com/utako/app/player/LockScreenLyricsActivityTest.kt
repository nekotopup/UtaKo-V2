package com.utako.app.player

import android.app.KeyguardManager
import android.content.Context
import android.os.Looper
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import com.utako.app.MusicApp
import java.lang.reflect.Proxy
import java.time.Duration
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSettings

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LockScreenLyricsActivityTest {
    private val app = ApplicationProvider.getApplicationContext<MusicApp>()
    private val player = Proxy.newProxyInstance(Player::class.java.classLoader, arrayOf(Player::class.java)) { _, _, _ -> null } as Player
    private var activity: org.robolectric.android.controller.ActivityController<LockScreenLyricsActivity>? = null

    @Before fun setUp() {
        shadowOf(app).grantPermissions("${app.packageName}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION")
        app.container.settings.setLockScreenLyrics(true)
        ShadowSettings.setCanDrawOverlays(true)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        LockScreenLyricsHost.attach(player)
        LockScreenLyricsHost.publish(player, LockLyricsSnapshot(active = true))
        activity = Robolectric.buildActivity(LockScreenLyricsActivity::class.java).create()
    }

    @After fun tearDown() {
        activity?.destroy()
        LockScreenLyricsHost.detach(player)
        app.container.settings.setLockScreenLyrics(false)
        ShadowSettings.setCanDrawOverlays(false)
    }

    @Test fun credentialCancellationKeepsLyricsAndHasNoDelayedFinish() {
        val screen = activity!!.get()
        LockScreenLyricsActivity::class.java.getDeclaredMethod("leave").apply { isAccessible = true }.invoke(screen)
        screen.unlockCallback.onDismissCancelled()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertFalse(screen.isFinishing)
        assertTrue(LockScreenLyricsHost.showing)
        assertFalse(LockScreenLyricsHost.dismissed)
    }

    @Test fun successfulUnlockFinishesLyrics() {
        val screen = activity!!.get()
        screen.unlockCallback.onDismissSucceeded()
        assertTrue(screen.isFinishing)
    }

    @Test fun cancellationDoesNotRetainLyricsAfterPermissionRevoked() {
        ShadowSettings.setCanDrawOverlays(false)
        val screen = activity!!.get()
        screen.unlockCallback.onDismissCancelled()
        assertTrue(screen.isFinishing)
    }
}
