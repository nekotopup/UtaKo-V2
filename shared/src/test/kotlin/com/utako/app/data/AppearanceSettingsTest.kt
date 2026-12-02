package com.utako.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceSettingsTest {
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
        settings.setIconStyle(IconStyle.ROUND)
        val again = Settings(prefs)
        assertTrue(again.lockScreenLyrics.value)
        assertEquals(AppFont.SYSTEM, again.appFont.value)
        assertEquals(200, again.fontWeight.value)
        assertEquals(EffectLevel.STRONG, again.glassBlur.value)
        assertEquals(IconStyle.ROUND, again.iconStyle.value)
        settings.setLockScreenLyrics(false)
        assertFalse(Settings(prefs).lockScreenLyrics.value)
        assertEquals("string", SETTING_TYPES[Settings.PLAYER_SLIDER_STYLE])
        assertEquals("boolean", SETTING_TYPES[Settings.LOCK_SCREEN_LYRICS])
    }
}
