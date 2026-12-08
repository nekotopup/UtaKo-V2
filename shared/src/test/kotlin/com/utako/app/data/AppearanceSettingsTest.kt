package com.utako.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceSettingsTest {
    @Test fun paperStyleDefaultsOffAndPersistsWithoutReplacingAppearance() {
        val prefs = MemoryPrefs()
        val settings = Settings(prefs)
        assertFalse(settings.paperStyle.value)
        settings.setTheme(ThemeMode.DARK)
        settings.setLiquidGlass(true)
        settings.setAppFont(AppFont.ROUNDED)
        settings.setPaperStyle(true)
        assertTrue(settings.paperStyle.value)
        assertEquals(true, prefs.all[Settings.PAPER_STYLE])
        assertEquals("boolean", SETTING_TYPES[Settings.PAPER_STYLE])
        val restored = Settings(prefs)
        assertTrue(restored.paperStyle.value)
        assertEquals(ThemeMode.DARK, restored.theme.value)
        assertTrue(restored.liquidGlass.value)
        assertEquals(AppFont.ROUNDED, restored.appFont.value)
        restored.setPaperStyle(false)
        assertFalse(restored.paperStyle.value)
        assertFalse(Settings(prefs).paperStyle.value)
    }

    @Test fun defaultsAndUnknownChoicesStaySafe() {
        val prefs = MemoryPrefs()
        val defaults = Settings(prefs)
        assertEquals(PlayerSliderStyle.CLASSIC, defaults.playerSliderStyle.value)
        assertFalse(defaults.lockScreenLyrics.value)
        assertEquals(AppFont.DEFAULT, defaults.appFont.value)
        prefs.edit().putString(Settings.PLAYER_SLIDER_STYLE, "FUTURE")
            .putString(Settings.APP_FONT, "FUTURE").putString(Settings.ICON_STYLE, "FUTURE")
            .putString(Settings.GLASS_BLUR, "FUTURE").apply()
        val unknown = Settings(prefs)
        assertEquals(PlayerSliderStyle.CLASSIC, unknown.playerSliderStyle.value)
        assertEquals(AppFont.DEFAULT, unknown.appFont.value)
        assertEquals(IconStyle.IOS, unknown.iconStyle.value)
        assertEquals(EffectLevel.SOFT, unknown.glassBlur.value)
        assertTrue(unknown.ambient.value)
    }

    @Test fun lockLyricsOptionsPersistAndClampUnsafeSizes() {
        val prefs = MemoryPrefs()
        val settings = Settings(prefs)
        assertFalse(settings.lockLyricsCentered.value)
        assertTrue(settings.lockLyricsMotion.value)
        assertTrue(settings.lockLyricsBlur.value)
        assertEquals(26, settings.lockLyricsSize.value)
        assertEquals(14, settings.lockLyricsSpacing.value)
        settings.setLockLyricsCentered(true)
        settings.setLockLyricsMotion(false)
        settings.setLockLyricsBlur(false)
        settings.setLockLyricsSize(100)
        settings.setLockLyricsSpacing(-1)
        val restored = Settings(prefs)
        assertTrue(restored.lockLyricsCentered.value)
        assertFalse(restored.lockLyricsMotion.value)
        assertFalse(restored.lockLyricsBlur.value)
        assertEquals(36, restored.lockLyricsSize.value)
        assertEquals(4, restored.lockLyricsSpacing.value)
        settings.setLockLyricsSize(-1)
        settings.setLockLyricsSpacing(100)
        assertEquals(18, Settings(prefs).lockLyricsSize.value)
        assertEquals(32, Settings(prefs).lockLyricsSpacing.value)
        prefs.edit().putInt(Settings.LOCK_LYRICS_SIZE, 100).putInt(Settings.LOCK_LYRICS_SPACING, -1).apply()
        assertEquals(36, Settings(prefs).lockLyricsSize.value)
        assertEquals(4, Settings(prefs).lockLyricsSpacing.value)
        listOf(Settings.LOCK_LYRICS_CENTERED, Settings.LOCK_LYRICS_MOTION, Settings.LOCK_LYRICS_BLUR)
            .forEach { assertEquals("boolean", SETTING_TYPES[it]) }
        listOf(Settings.LOCK_LYRICS_SIZE, Settings.LOCK_LYRICS_SPACING)
            .forEach { assertEquals("int", SETTING_TYPES[it]) }
    }

    @Test fun appearanceAndLockScreenChoicesPersist() {
        val prefs = MemoryPrefs()
        val settings = Settings(prefs)
        PlayerSliderStyle.entries.forEach { style ->
            settings.setPlayerSliderStyle(style)
            assertEquals(style, settings.playerSliderStyle.value)
            assertEquals(style, Settings(prefs).playerSliderStyle.value)
            assertEquals(style.name, prefs.all[Settings.PLAYER_SLIDER_STYLE])
        }
        settings.setLockScreenLyrics(true)
        settings.setAppFont(AppFont.SYSTEM)
        settings.setFontWeight(500)
        settings.setGlassBlur(EffectLevel.STRONG)
        settings.setAmbient(false)
        settings.setIconStyle(IconStyle.ROUND)
        val again = Settings(prefs)
        assertTrue(again.lockScreenLyrics.value)
        assertEquals(AppFont.SYSTEM, again.appFont.value)
        assertEquals(200, again.fontWeight.value)
        assertEquals(EffectLevel.STRONG, again.glassBlur.value)
        assertFalse(again.ambient.value)
        assertEquals(IconStyle.ROUND, again.iconStyle.value)
        settings.setLockScreenLyrics(false)
        assertFalse(Settings(prefs).lockScreenLyrics.value)
        assertEquals("string", SETTING_TYPES[Settings.PLAYER_SLIDER_STYLE])
        assertEquals("boolean", SETTING_TYPES[Settings.LOCK_SCREEN_LYRICS])
    }
}
