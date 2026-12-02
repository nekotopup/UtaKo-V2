package com.utako.app.ui.settings

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class LauncherIconTest {
    @Test fun failedSwitchRestoresLauncherWhenRestorationCanSucceed() {
        val old = ComponentName("com.utako.app", "com.utako.app.LauncherOld")
        val next = ComponentName("com.utako.app", "com.utako.app.LauncherNext")
        val changes = listOf(
            LauncherChange(next, COMPONENT_ENABLED_STATE_DISABLED, COMPONENT_ENABLED_STATE_ENABLED),
            LauncherChange(old, COMPONENT_ENABLED_STATE_ENABLED, COMPONENT_ENABLED_STATE_DISABLED),
        )
        val states = mutableMapOf(old to COMPONENT_ENABLED_STATE_ENABLED, next to COMPONENT_ENABLED_STATE_DISABLED)
        var failed = false
        try {
            applyLauncherChanges(changes) { component, state ->
                if (component == old && state == COMPONENT_ENABLED_STATE_DISABLED && !failed) {
                    failed = true
                    throw IllegalStateException("simulated failure")
                }
                states[component] = state
            }
        } catch (_: IllegalStateException) { }
        assertTrue(failed)
        assertEquals(COMPONENT_ENABLED_STATE_ENABLED, states[old])
        assertEquals(COMPONENT_ENABLED_STATE_DISABLED, states[next])
    }

    @Test fun failedRestorationLeavesNewLauncherEnabled() {
        val old = ComponentName("com.utako.app", "com.utako.app.LauncherOld")
        val next = ComponentName("com.utako.app", "com.utako.app.LauncherNext")
        val changes = listOf(
            LauncherChange(next, COMPONENT_ENABLED_STATE_DISABLED, COMPONENT_ENABLED_STATE_ENABLED),
            LauncherChange(old, COMPONENT_ENABLED_STATE_ENABLED, COMPONENT_ENABLED_STATE_DISABLED),
        )
        val states = mutableMapOf(old to COMPONENT_ENABLED_STATE_ENABLED, next to COMPONENT_ENABLED_STATE_DISABLED)
        var failDisable = true
        try {
            applyLauncherChanges(changes) { component, state ->
                if (component == old && state == COMPONENT_ENABLED_STATE_DISABLED && failDisable) {
                    failDisable = false
                    throw IllegalStateException("change failure")
                }
                if (component == old && state == COMPONENT_ENABLED_STATE_ENABLED) throw IllegalStateException("rollback failure")
                states[component] = state
            }
        } catch (_: IllegalStateException) { }
        assertEquals(COMPONENT_ENABLED_STATE_ENABLED, states[next])
    }
}
