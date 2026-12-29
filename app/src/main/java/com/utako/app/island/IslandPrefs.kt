package com.utako.app.island

import android.content.SharedPreferences

enum class IslandStyle { CLASSIC, GLASS, COVER, LIGHT, LIQUID, CUSTOM }
enum class PillContent { COVER_EQ, COVER, EQ, COVER_TITLE, COVER_LYRIC, LYRIC }
enum class EqStyle { BARS, DOTS, WAVE }
enum class EqColor { COVER, WHITE }
enum class GlowColor { COVER, ACCENT, WHITE }
enum class CardLayout { CARD, ROW }
enum class ButtonStyle { FILLED, OUTLINE }
enum class TapAction { EXPAND, OPEN_APP, PLAY_PAUSE }
enum class LongPressAction { DRAG, HIDE }
enum class PositionMode { FLOATING, ATTACHED }
enum class CoverShape { ROUNDED, CIRCLE }

/** Every Dynamic Island setting. Kept in the app's shared preferences under island_* keys. */
data class IslandConfig(
    val enabled: Boolean = false,
    val style: IslandStyle = IslandStyle.CLASSIC,
    val roundness: Float = 100f,
    val opacity: Float = 100f,
    val coverBlur: Float = 60f,
    val shine: Float = 70f,
    val customTop: Int = 0xFF2A3042.toInt(),
    val customBottom: Int = 0xFF0B0D13.toInt(),
    val textColor: Int = 0,
    val accentColor: Int = 0,
    val borderWidth: Float = -1f,
    val borderColor: Int = 0,
    val glow: Boolean = true,
    val glowIntensity: Float = 60f,
    val glowTint: GlowColor = GlowColor.COVER,
    val shape: CoverShape = CoverShape.ROUNDED,
    val spin: Boolean = false,
    val pillWidth: Float = 190f,
    val pillHeight: Float = 38f,
    val mode: PositionMode = PositionMode.FLOATING,
    val content: PillContent = PillContent.COVER_EQ,
    val fitCamera: Boolean = false,
    val cameraGap: Float = 36f,
    val equalizer: EqStyle = EqStyle.BARS,
    val eqTint: EqColor = EqColor.COVER,
    val layout: CardLayout = CardLayout.CARD,
    val cardWidth: Float = 360f,
    val sameRoundness: Boolean = true,
    val cardRoundness: Float = 100f,
    val coverSize: Float = 100f,
    val textSize: Float = 100f,
    val showArtist: Boolean = true,
    val showProgress: Boolean = true,
    val showLyrics: Boolean = true,
    val showButtons: Boolean = true,
    val buttons: ButtonStyle = ButtonStyle.FILLED,
    val autoClose: Float = 4f,
    val tap: TapAction = TapAction.EXPAND,
    val longPress: LongPressAction = LongPressAction.DRAG,
    val haptics: Boolean = true,
    val x: Float = 0f,
    val shift: Float = 0f,
    val distance: Float = 6f,
    val landX: Float = Float.NaN,
    val landDistance: Float = Float.NaN,
    val size: Float = 1f,
) {
    val showsLyricLine: Boolean get() = content == PillContent.COVER_LYRIC || content == PillContent.LYRIC
    val attached: Boolean get() = mode == PositionMode.ATTACHED
}

object IslandPrefs {
    const val Enabled = "island_enabled"
    const val Style = "island_style"
    const val Roundness = "island_roundness"
    const val Opacity = "island_opacity"
    const val CoverBlur = "island_cover_blur"
    const val Shine = "island_glass_shine"
    const val CustomTop = "island_custom_top"
    const val CustomBottom = "island_custom_bottom"
    const val TextColor = "island_text_color"
    const val AccentColor = "island_accent_color"
    const val BorderWidth = "island_border_width"
    const val BorderColor = "island_border_color"
    const val Glow = "island_glow"
    const val GlowIntensity = "island_glow_intensity"
    const val GlowTint = "island_glow_color"
    const val Shape = "island_cover_shape"
    const val Spin = "island_spin_cover"
    const val PillWidth = "island_pill_width"
    const val PillHeight = "island_pill_height"
    const val Mode = "island_position_mode"
    const val Content = "island_pill_content"
    const val FitCamera = "island_fit_camera"
    const val CameraGap = "island_camera_gap"
    const val Equalizer = "island_eq_style"
    const val EqTint = "island_eq_color"
    const val Layout = "island_card_layout"
    const val CardWidth = "island_card_width"
    const val SameRoundness = "island_card_same_roundness"
    const val CardRoundness = "island_card_roundness"
    const val CoverSize = "island_cover_size"
    const val TextSize = "island_text_size"
    const val ShowArtist = "island_show_artist"
    const val ShowProgress = "island_show_progress"
    const val ShowLyrics = "island_show_lyrics"
    const val ShowButtons = "island_show_buttons"
    const val Buttons = "island_button_style"
    const val AutoClose = "island_auto_close"
    const val Tap = "island_tap"
    const val LongPress = "island_long_press"
    const val Haptics = "island_haptics"
    const val X = "island_x"
    const val Shift = "island_shift"
    const val Distance = "island_distance"
    const val LandX = "island_land_x"
    const val LandDistance = "island_land_distance"
    const val Size = "island_size"

    private fun <T : Enum<T>> pick(value: String?, def: T, values: Array<T>): T = values.firstOrNull { it.name == value } ?: def

    fun read(prefs: SharedPreferences): IslandConfig {
        val d = IslandConfig()
        return IslandConfig(
            enabled = prefs.getBoolean(Enabled, d.enabled),
            style = pick(prefs.getString(Style, null), d.style, IslandStyle.entries.toTypedArray()),
            roundness = prefs.getFloat(Roundness, d.roundness),
            opacity = prefs.getFloat(Opacity, d.opacity),
            coverBlur = prefs.getFloat(CoverBlur, d.coverBlur),
            shine = prefs.getFloat(Shine, d.shine),
            customTop = prefs.getInt(CustomTop, d.customTop),
            customBottom = prefs.getInt(CustomBottom, d.customBottom),
            textColor = prefs.getInt(TextColor, d.textColor),
            accentColor = prefs.getInt(AccentColor, d.accentColor),
            borderWidth = prefs.getFloat(BorderWidth, d.borderWidth),
            borderColor = prefs.getInt(BorderColor, d.borderColor),
            glow = prefs.getBoolean(Glow, d.glow),
            glowIntensity = prefs.getFloat(GlowIntensity, d.glowIntensity),
            glowTint = pick(prefs.getString(GlowTint, null), d.glowTint, GlowColor.entries.toTypedArray()),
            shape = pick(prefs.getString(Shape, null), d.shape, CoverShape.entries.toTypedArray()),
            spin = prefs.getBoolean(Spin, d.spin),
            pillWidth = prefs.getFloat(PillWidth, d.pillWidth),
            pillHeight = prefs.getFloat(PillHeight, d.pillHeight),
            mode = pick(prefs.getString(Mode, null), d.mode, PositionMode.entries.toTypedArray()),
            content = pick(prefs.getString(Content, null), d.content, PillContent.entries.toTypedArray()),
            fitCamera = prefs.getBoolean(FitCamera, d.fitCamera),
            cameraGap = prefs.getFloat(CameraGap, d.cameraGap),
            equalizer = pick(prefs.getString(Equalizer, null), d.equalizer, EqStyle.entries.toTypedArray()),
            eqTint = pick(prefs.getString(EqTint, null), d.eqTint, EqColor.entries.toTypedArray()),
            layout = pick(prefs.getString(Layout, null), d.layout, CardLayout.entries.toTypedArray()),
            cardWidth = prefs.getFloat(CardWidth, d.cardWidth),
            sameRoundness = prefs.getBoolean(SameRoundness, d.sameRoundness),
            cardRoundness = prefs.getFloat(CardRoundness, d.cardRoundness),
            coverSize = prefs.getFloat(CoverSize, d.coverSize),
            textSize = prefs.getFloat(TextSize, d.textSize),
            showArtist = prefs.getBoolean(ShowArtist, d.showArtist),
            showProgress = prefs.getBoolean(ShowProgress, d.showProgress),
            showLyrics = prefs.getBoolean(ShowLyrics, d.showLyrics),
            showButtons = prefs.getBoolean(ShowButtons, d.showButtons),
            buttons = pick(prefs.getString(Buttons, null), d.buttons, ButtonStyle.entries.toTypedArray()),
            autoClose = prefs.getFloat(AutoClose, d.autoClose),
            tap = pick(prefs.getString(Tap, null), d.tap, TapAction.entries.toTypedArray()),
            longPress = pick(prefs.getString(LongPress, null), d.longPress, LongPressAction.entries.toTypedArray()),
            haptics = prefs.getBoolean(Haptics, d.haptics),
            x = prefs.getFloat(X, d.x),
            shift = prefs.getFloat(Shift, d.shift),
            distance = prefs.getFloat(Distance, d.distance),
            landX = prefs.getFloat(LandX, d.landX),
            landDistance = prefs.getFloat(LandDistance, d.landDistance),
            size = prefs.getFloat(Size, d.size),
        )
    }

    fun save(prefs: SharedPreferences, c: IslandConfig) {
        prefs.edit()
            .putBoolean(Enabled, c.enabled).putString(Style, c.style.name)
            .putFloat(Roundness, c.roundness).putFloat(Opacity, c.opacity).putFloat(CoverBlur, c.coverBlur).putFloat(Shine, c.shine)
            .putInt(CustomTop, c.customTop).putInt(CustomBottom, c.customBottom).putInt(TextColor, c.textColor).putInt(AccentColor, c.accentColor)
            .putFloat(BorderWidth, c.borderWidth).putInt(BorderColor, c.borderColor).putBoolean(Glow, c.glow)
            .putFloat(GlowIntensity, c.glowIntensity).putString(GlowTint, c.glowTint.name).putString(Shape, c.shape.name).putBoolean(Spin, c.spin)
            .putFloat(PillWidth, c.pillWidth).putFloat(PillHeight, c.pillHeight).putString(Mode, c.mode.name).putString(Content, c.content.name)
            .putBoolean(FitCamera, c.fitCamera).putFloat(CameraGap, c.cameraGap).putString(Equalizer, c.equalizer.name).putString(EqTint, c.eqTint.name)
            .putString(Layout, c.layout.name).putFloat(CardWidth, c.cardWidth).putBoolean(SameRoundness, c.sameRoundness)
            .putFloat(CardRoundness, c.cardRoundness).putFloat(CoverSize, c.coverSize).putFloat(TextSize, c.textSize)
            .putBoolean(ShowArtist, c.showArtist).putBoolean(ShowProgress, c.showProgress).putBoolean(ShowLyrics, c.showLyrics)
            .putBoolean(ShowButtons, c.showButtons).putString(Buttons, c.buttons.name).putFloat(AutoClose, c.autoClose)
            .putString(Tap, c.tap.name).putString(LongPress, c.longPress.name).putBoolean(Haptics, c.haptics)
            .putFloat(X, c.x).putFloat(Shift, c.shift).putFloat(Distance, c.distance).putFloat(LandX, c.landX)
            .putFloat(LandDistance, c.landDistance).putFloat(Size, c.size)
            .apply()
    }

    fun savePosition(prefs: SharedPreferences, landscape: Boolean, fraction: Float, distance: Float) {
        prefs.edit().apply {
            if (landscape) { putFloat(LandX, fraction); putFloat(LandDistance, distance) }
            else { putFloat(X, fraction); putFloat(Distance, distance) }
        }.apply()
    }
}
