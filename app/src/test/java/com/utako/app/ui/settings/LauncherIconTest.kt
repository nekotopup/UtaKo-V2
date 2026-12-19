package com.utako.app.ui.settings

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class LauncherIconTest {
    @Test
    @Config(sdk = [32], qualifiers = "mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun defaultAndGlassPreviewsRenderFullIcon() {
        val context = RuntimeEnvironment.getApplication()
        for (style in listOf(LauncherIcon.DEFAULT, LauncherIcon.GLASS)) {
            val bitmap = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
            val icon = context.getDrawable(style.preview)!!
            icon.setBounds(0, 0, 108, 108); icon.draw(Canvas(bitmap))
            val opaque = (0 until 108).sumOf { x -> (0 until 108).count { y -> Color.alpha(bitmap.getPixel(x, y)) > 180 } }
            assertTrue("${style.label} preview is not full-bleed: $opaque", opaque > 108 * 108 / 2)
            bitmap.recycle()
        }
    }
    @Test
    @Config(sdk = [24])
    fun everyLauncherKeepsItsLegacyFallbackAndPreview() {
        val context = RuntimeEnvironment.getApplication()
        for (style in LauncherIcon.entries) {
            val info = context.packageManager.getActivityInfo(style.component(context), android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS)
            assertNotNull(style.label, context.getDrawable(info.icon))
            assertNotNull(style.label, context.getDrawable(style.preview))
        }
    }

    @Test
    @Config(sdk = [26, 33], qualifiers = "mdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun everyLauncherUsesAdaptiveLayersWithFullBleedBackground() {
        val context = RuntimeEnvironment.getApplication()
        for (style in LauncherIcon.entries) {
            val info = context.packageManager.getActivityInfo(style.component(context), android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS)
            val icon = context.getDrawable(info.icon)!!
            assertEquals(style.label, "mipmap", context.resources.getResourceTypeName(info.icon))
            assertNotNull(style.label, context.getDrawable(style.preview))
            assertTrue(style.label, icon is AdaptiveIconDrawable)
            icon as AdaptiveIconDrawable
            assertNotNull(style.label, icon.background)
            assertFullBleed(style.label, icon.background)
            assertNotNull(style.label, icon.foreground)
            if (Build.VERSION.SDK_INT >= 33) {
                assertNotNull(style.label, icon.monochrome)
                assertInsideSafeCircle("${style.label} monochrome", icon.monochrome!!)
            }
        }
    }

    private fun assertFullBleed(label: String, drawable: Drawable) {
        val bitmap = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, 108, 108)
        drawable.draw(Canvas(bitmap))
        val opaque = (0 until 108).sumOf { x -> (0 until 108).count { y -> Color.alpha(bitmap.getPixel(x, y)) > 180 } }
        assertTrue("$label background must cover the icon: $opaque", opaque > 108 * 108 / 2)
        bitmap.recycle()
    }

    @Test fun everyAliasUsesTheSameNormalAndRoundIcon() {
        // ActivityInfo does not expose roundIcon; read the source manifest instead.
        val file = listOf(File("src/main/AndroidManifest.xml"), File("app/src/main/AndroidManifest.xml")).first { it.isFile }
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        val aliases = factory.newDocumentBuilder().parse(file).getElementsByTagName("activity-alias")
        assertEquals(LauncherIcon.entries.size, aliases.length)
        for (i in 0 until aliases.length) {
            val alias = aliases.item(i) as org.w3c.dom.Element
            val namespace = "http://schemas.android.com/apk/res/android"
            val icon = alias.getAttributeNS(namespace, "icon")
            assertTrue(icon, icon.startsWith("@mipmap/ic_launcher"))
            assertEquals(alias.getAttributeNS(namespace, "name"), icon, alias.getAttributeNS(namespace, "roundIcon"))
        }
    }

    private fun assertInsideSafeCircle(label: String, drawable: Drawable) {
        val bitmap = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, 108, 108)
        drawable.draw(Canvas(bitmap))
        var pixels = 0
        for (y in 0 until 108) for (x in 0 until 108) {
            if (Color.alpha(bitmap.getPixel(x, y)) <= 8) continue
            pixels++
            // Leave breathing room inside Android's 66dp safe circle, including rasterization.
            val dx = x + 0.5 - 54
            val dy = y + 0.5 - 54
            assertTrue("$label outside padded safe circle at $x,$y", dx * dx + dy * dy <= 30 * 30)
        }
        assertTrue("$label must draw a mark", pixels > 100)
        bitmap.recycle()
    }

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
