package com.utako.app.data

import com.utako.app.player.EQ_BANDS
import com.utako.app.player.EqShape
import com.utako.app.player.EQ_PRESETS
import com.utako.app.player.AUTOEQ_PREFIX
import com.utako.app.player.eqFromOldBands
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

enum class ThemeMode { PHONE, LIGHT, DARK }
/** The look picked in Settings → Theme. [PAPER], [SAKUGA] and [NEO] override colours, shapes and fonts. */
enum class ThemeStyle(val label: String) { NORMAL("Normal"), PAPER("Paper"), SAKUGA("Sakuga VFX"), NEO("Neo Brutalism") }
enum class EffectLevel(val label: String) { OFF("Off"), SOFT("Soft"), STRONG("Strong") }
enum class IconStyle(val label: String) { LINE("Garis"), IOS("iOS"), ROUND("Bulat") }
enum class AppFont(val label: String) { DEFAULT("Albert Sans (default)"), SYSTEM("System sans-serif"), ROUNDED("Tilt Neon (rounded)") }
enum class PlayerSliderStyle(val label: String) { CLASSIC("Classic"), SLIM("Slim"), WAVE("Wave") }
/** Playback quality plan, like Auvalys: Saver / Balanced / Clear / Hi-Fi / Custom. */
enum class QualityPlan(val label: String, val note: String) {
    SAVER("Saver", "Least data, everywhere"),
    BALANCED("Balanced", "High on Wi-Fi, saver on mobile data"),
    CLEAR("Clear", "High on Wi-Fi and mobile data"),
    HIFI("Hi-Fi", "Highest quality from the source"),
    CUSTOM("Custom", "Your own data saver and lossless choices"),
}
/** What happens when the queue runs out, like Auvalys. */
enum class QueueEndAction(val label: String) { STOP("Stop"), REPEAT("Repeat queue"), RADIO("Play similar") }
/** What happens when another app starts playing sound. */
enum class OtherAudioAction(val label: String) { PAUSE("Pause"), LOWER("Lower volume"), KEEP("Keep playing") }
/** What happens when the app opens. */
enum class OnOpenAction(val label: String) { NOTHING("Do nothing"), RESUME("Continue where you stopped"), PLAY("Play") }
/** What happens when Bluetooth connects, like Auvalys. */
enum class OnBluetoothAction(val label: String) { NOTHING("Do nothing"), RESUME("Continue where you stopped"), PLAY("Play") }
/** What happens when the app is closed, like Auvalys. */
enum class OnCloseAction(val label: String) { NOTHING("Do nothing"), PAUSE("Pause"), STOP("Stop and forget position") }
/** Shuffle order, like Auvalys. */
enum class ShuffleOrder(val label: String) { RANDOM("Random"), SEQUENTIAL("In order"), SMART("Smart: avoid repeats") }
/** Performance mode, like Auvalys: lighter effects on slower phones. */
enum class PerformanceMode(val label: String, val note: String) {
    FULL("Full", "All effects: blur, glow and animations."),
    BALANCED("Balanced", "Smooth animations, lighter blur."),
    LITE("Lite", "No blur or heavy effects. For older phones."),
}
/** What the Dynamic Island's pill shows beside the cover. */
enum class IslandContent(val label: String) { COVER("Cover only"), TEXT("Text"), BARS("Equaliser") }
/** What the Dynamic Island's card shows. */
enum class IslandCardPart(val label: String) { ARTIST("Artist"), LYRICS("Lyrics"), PROGRESS("Progress"), BUTTONS("Buttons"), LIKE("Like") }
/** How the lyrics page draws its lines, like Auvalys' Gaya lirik. */
enum class LyricsStyle(val label: String) { LINES("Baris"), CHAT("Chat") }

private inline fun <reified T : Enum<T>> settingChoice(value: String?, fallback: T): T =
    enumValues<T>().firstOrNull { it.name == value } ?: fallback

const val FIRST_LAUNCH_SEEN = "first_launch_seen"

/** The few choices on the Settings page, kept on the phone. Each change is saved at once. */
class Settings(private val prefs: Prefs) {
    private val _dataSaver = MutableStateFlow(prefs.getBoolean(DATA_SAVER, false))
    private val _saveLow = MutableStateFlow(prefs.getBoolean(SAVE_LOW, false))
    private val _theme = MutableStateFlow(runCatching { ThemeMode.valueOf(prefs.getString(THEME, null)!!) }.getOrDefault(ThemeMode.PHONE))

    /** Lowest quality while on mobile data; Wi-Fi always plays high. */
    val dataSaver: StateFlow<Boolean> = _dataSaver
    /** Songs saved to the phone in low quality instead of high. */
    val saveLow: StateFlow<Boolean> = _saveLow
    val theme: StateFlow<ThemeMode> = _theme
    private val _keepScreenOn = MutableStateFlow(prefs.getBoolean(KEEP_SCREEN_ON, false))
    /** The screen stays on while Now playing is open and a song plays. Off until chosen in the song menu. */
    val keepScreenOn: StateFlow<Boolean> = _keepScreenOn
    private val _sameLoudness = MutableStateFlow(prefs.getBoolean(SAME_LOUDNESS, true))
    /** Quiet songs turned up, loud ones down. On unless turned off. */
    val sameLoudness: StateFlow<Boolean> = _sameLoudness
    private val _skipSilence = MutableStateFlow(prefs.getBoolean(SKIP_SILENCE, false))
    /** Silence inside songs is jumped over. */
    val skipSilence: StateFlow<Boolean> = _skipSilence
    fun setSkipSilence(on: Boolean) { _skipSilence.value = on; prefs.edit().putBoolean(SKIP_SILENCE, on).apply() }

    private val _smartTrim = MutableStateFlow(prefs.getBoolean(SMART_TRIM, true))
    /** Talking at the start and end of music videos is skipped, from SponsorBlock's shared list. On unless turned off. */
    val smartTrim: StateFlow<Boolean> = _smartTrim
    fun setSmartTrim(on: Boolean) { _smartTrim.value = on; prefs.edit().putBoolean(SMART_TRIM, on).apply() }

    private val _speed = MutableStateFlow(prefs.getFloat(SPEED, 1f))
    /** Playback speed, 0.5 to 2. Kept for every song until set back. */
    val speed: StateFlow<Float> = _speed
    fun setSpeed(x: Float) { _speed.value = x; prefs.edit().putFloat(SPEED, x).apply() }

    private val _pitch = MutableStateFlow(prefs.getInt(PITCH, 0))
    /** Pitch in semitones, -6 to +6, separate from speed. */
    val pitch: StateFlow<Int> = _pitch
    fun setPitch(steps: Int) { _pitch.value = steps; prefs.edit().putInt(PITCH, steps).apply() }

    private val _soundStyle = MutableStateFlow(com.utako.app.player.SoundStyle.decode(prefs.getString(SOUND_STYLE, null)))
    /** Player-only shortcuts. Kept separately so EQ, headphone corrections and manual tuning survive Normal. */
    val soundStyle: StateFlow<com.utako.app.player.SoundStyle> = _soundStyle
    fun setSoundStyle(style: com.utako.app.player.SoundStyle) {
        prefs.edit().putString(SOUND_STYLE, style.name).putFloat(SPEED, style.speed).putInt(PITCH, 0).apply()
        _speed.value = style.speed; _pitch.value = 0; _soundStyle.value = style
    }

    private val _fadeSeconds = MutableStateFlow(prefs.getInt(FADE, 0))
    /** Seconds the end of a song fades out and the next fades in, when one runs into the next. 0 is off. */
    val fadeSeconds: StateFlow<Int> = _fadeSeconds
    fun setFadeSeconds(s: Int) { _fadeSeconds.value = s; prefs.edit().putInt(FADE, s).apply() }


    private val _silenceDb = MutableStateFlow(prefs.getInt(SILENCE_DB, com.utako.app.player.SilenceRules.DEFAULT_DB))
    /** How quiet counts as silence for Skip silence, in dB (-70 to -30). */
    val silenceDb: StateFlow<Int> = _silenceDb
    private val _silenceCut = MutableStateFlow(prefs.getInt(SILENCE_CUT, com.utako.app.player.SilenceRules.DEFAULT_CUT_PERCENT))
    /** How much of a silence is cut, in percent (10 to 100). */
    val silenceCut: StateFlow<Int> = _silenceCut
    fun setSilence(db: Int, cut: Int, save: Boolean = true) {
        _silenceDb.value = db; _silenceCut.value = cut
        if (save) prefs.edit().putInt(SILENCE_DB, db).putInt(SILENCE_CUT, cut).apply()
    }
    fun resetSilence() = setSilence(com.utako.app.player.SilenceRules.DEFAULT_DB, com.utako.app.player.SilenceRules.DEFAULT_CUT_PERCENT)

    private val _transition = MutableStateFlow(prefs.getInt(TRANSITION, 0))
    /** [com.utako.app.player.TransitionStyle] by position: how a song runs into the next when Crossfade is on. */
    val transition: StateFlow<Int> = _transition
    fun setTransition(i: Int) { _transition.value = i; prefs.edit().putInt(TRANSITION, i).apply() }

    private val _mono = MutableStateFlow(readMono())
    /** Left and right mixed into one. */
    val mono: StateFlow<Boolean> = _mono
    fun setMono(on: Boolean) { _mono.value = on; prefs.edit().putBoolean(MONO, on).apply() }
    private fun readMono() = prefs.getBoolean(MONO, false)

    private val _tune = MutableStateFlow(readTune())
    private fun readTune() = com.utako.app.player.FineTuneSetting(
        prefs.getInt(TUNE_BALANCE, 0), prefs.getInt(TUNE_WIDTH, 100), prefs.getInt(TUNE_GAIN, 0), prefs.getBoolean(TUNE_LIMITER, false),
        prefs.getInt(TUNE_HIGH_PASS, 0), prefs.getInt(TUNE_LOW_PASS, 0), prefs.getInt(TUNE_NIGHT, 0),
    )
    /** Balance, width, bass/mid/treble, plain gain and the limiter; all neutral until moved. */
    val tune: StateFlow<com.utako.app.player.FineTuneSetting> = _tune
    /** [save] false while a slider is still being dragged. */
    fun setTune(t: com.utako.app.player.FineTuneSetting, save: Boolean = true) {
        _tune.value = t
        if (save) prefs.edit().putInt(TUNE_BALANCE, t.balance).putInt(TUNE_WIDTH, t.width).putInt(TUNE_GAIN, t.gainDb).putBoolean(TUNE_LIMITER, t.limiter)
            .putInt(TUNE_HIGH_PASS, t.highPassHz).putInt(TUNE_LOW_PASS, t.lowPassHz).putInt(TUNE_NIGHT, t.night).apply()
    }

    private val _compare = MutableStateFlow(false)
    /** Hears the music without the equalizer and the tuning. Not kept: it starts off every time the app does. */
    val compare: StateFlow<Boolean> = _compare
    fun setCompare(on: Boolean) { _compare.value = on }

    private val _spatialOn = MutableStateFlow(prefs.getBoolean(SPATIAL_ON, false))
    val spatialOn: StateFlow<Boolean> = _spatialOn
    private val _spatialTune = MutableStateFlow(readSpatial())
    private fun readSpatial() = com.utako.app.player.SpatialSetting(prefs.getInt(SPATIAL_HZ, 700), prefs.getInt(SPATIAL_DB, 6), prefs.getInt(SPATIAL_AMOUNT, 100))
    /** The three sliders, kept while the switch is off. */
    val spatialTune: StateFlow<com.utako.app.player.SpatialSetting> = _spatialTune
    /** What the sound chain uses: the sliders when the switch is on, else null. */
    val spatial: StateFlow<com.utako.app.player.SpatialSetting?> = kotlinx.coroutines.flow.combine(_spatialOn, _spatialTune) { on, t -> if (on) t else null }
        .stateIn(kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default), kotlinx.coroutines.flow.SharingStarted.Eagerly, null)
    fun setSpatialOn(on: Boolean) { _spatialOn.value = on; prefs.edit().putBoolean(SPATIAL_ON, on).apply() }
    fun setSpatialTune(t: com.utako.app.player.SpatialSetting, save: Boolean = true) {
        _spatialTune.value = t
        if (save) prefs.edit().putInt(SPATIAL_HZ, t.shadowHz).putInt(SPATIAL_DB, t.crossDb).putInt(SPATIAL_AMOUNT, t.amount).apply()
    }

    private val _eqOn = MutableStateFlow(prefs.getBoolean(EQ_ON, false))
    val eqOn: StateFlow<Boolean> = _eqOn
    // until something is set on the ten bands, what the phone's own equalizer left behind counts, converted
    private fun eqSavedOld() = !prefs.contains(EQ_BANDS_KEY)
    private fun readPreset() = prefs.getString(EQ_PRESET, null).takeIf { name -> !eqSavedOld() || EQ_PRESETS.any { it.first == name } }
    private fun readLevels() = if (eqSavedOld()) eqFromOldBands(eqNumbers(EQ_LEVELS)) else eqNumbers(EQ_BANDS_KEY).takeIf { it.size == EQ_BANDS } ?: List(EQ_BANDS) { 0 }
    private val _eqPreset = MutableStateFlow(readPreset())
    /** Name of the ready-made sound in use, or null for the user's own mix. */
    val eqPreset: StateFlow<String?> = _eqPreset
    private val _eqLevels = MutableStateFlow(readLevels())
    /** Level of each of the [EQ_BANDS] bands in millibels (100 = 1 dB), low to high. */
    val eqLevels: StateFlow<List<Int>> = _eqLevels
    private val _eqShape = MutableStateFlow(EqShape.decode(prefs.getString(EQ_SHAPE, null)))
    /** Where each band sits and how wide it is. Saved presets and older settings have none: the default spacing. */
    val eqShape: StateFlow<EqShape> = _eqShape
    private fun readBase() = prefs.getString(EQ_BASE, null) ?: _eqPreset.value
    private val _eqBase = MutableStateFlow(readBase())
    /** The last ready-made sound picked: what "Back to" returns to once bands were moved or dragged. */
    val eqBase: StateFlow<String?> = _eqBase
    fun setEqOn(on: Boolean) { _eqOn.value = on; prefs.edit().putBoolean(EQ_ON, on).apply() }
    /**
     * The one way to change the sound's shape: a name to show (null for the user's own mix) and all [EQ_BANDS] levels.
     * A finger still dragging passes [save] false, and [saveEq] once it lifts.
     */
    /**
     * A named sound (a preset or a headphone correction) is levels for the default spacing, so it puts the bands back
     * there unless [shape] says otherwise; the user's own mix (null) keeps them where they are.
     */
    fun setEq(preset: String?, levels: List<Int>, save: Boolean = true, shape: EqShape? = null) {
        require(levels.size == EQ_BANDS) { "the equalizer has $EQ_BANDS bands, got ${levels.size}" }
        _eqPreset.value = preset; _eqLevels.value = levels
        _eqShape.value = shape ?: if (preset != null) EqShape.DEFAULT else _eqShape.value
        if (preset != null) _eqBase.value = preset
        if (save) saveEq()
    }
    /** Moves or widens bands: the user's own mix from then on. [save] false while a slider is still being dragged. */
    fun setEqShape(shape: EqShape, save: Boolean = true) = setEq(null, _eqLevels.value, save, shape)
    fun saveEq() {
        prefs.edit().putString(EQ_PRESET, _eqPreset.value).putString(EQ_BANDS_KEY, _eqLevels.value.joinToString(","))
            .putString(EQ_SHAPE, _eqShape.value.takeUnless { it.isDefault }?.encode()).putString(EQ_BASE, _eqBase.value).apply()
    }
    private val _eqBefore = MutableStateFlow(prefs.contains(EQ_BEFORE))
    private val _eqOnRead get() = prefs.getBoolean(EQ_ON, false)
    /** Whether a setting is kept to [restoreEqBefore] to: the user's own, set aside when a headphone correction replaced it. */
    val eqBeforeSaved: StateFlow<Boolean> = _eqBefore
    /** Keeps the name, the levels and whether the equalizer is on. */
    fun saveEqBefore() {
        prefs.edit().putString(EQ_BEFORE, "${_eqPreset.value.orEmpty()}\n${_eqLevels.value.joinToString(",")}\n${_eqOn.value}\n${_eqShape.value.encode()}").apply()
        _eqBefore.value = true
    }
    /** Puts back what [saveEqBefore] kept, or a flat curve (on or off as it is) when nothing is kept. */
    fun restoreEqBefore() {
        // a fourth line, the band shape, since bands can move; kept from before that it is missing and means the default
        val lines = prefs.getString(EQ_BEFORE, null)?.split('\n')?.takeIf { it.size == 3 || it.size == 4 }
        val kept = lines?.let { (n, l, on) -> Triple(n.ifEmpty { null }, l.split(',').mapNotNull { it.toIntOrNull() }, on.toBooleanStrictOrNull()) }
            ?.takeIf { it.second.size == EQ_BANDS && it.third != null }
        if (kept == null) setEq("Flat", List(EQ_BANDS) { 0 })
        else { setEq(kept.first, kept.second, shape = EqShape.decode(lines.getOrNull(3))); setEqOn(kept.third == true) }
        prefs.edit().remove(EQ_BEFORE).apply()
        _eqBefore.value = false
    }
    /**
     * A headphone correction found while the equalizer looked like [seenPreset], [seenLevels] and [seenOn]. If anything
     * changed meanwhile (a preset, Reset, a drag, Back to my curve, the switch) the result is stale and nothing is applied.
     * The first correction keeps the user's own setting, so [restoreEqBefore] can bring it back after several tries.
     */
    fun applyEqCorrection(name: String, levels: List<Int>, seenPreset: String?, seenLevels: List<Int>, seenOn: Boolean): Boolean {
        if (_eqPreset.value != seenPreset || _eqLevels.value != seenLevels || _eqOn.value != seenOn) return false
        if (seenPreset?.startsWith(AUTOEQ_PREFIX) != true) saveEqBefore()
        setEq(name, levels)
        setEqOn(true)
        return true
    }
    private fun eqNumbers(key: String) = prefs.getString(key, "").orEmpty().split(',').mapNotNull { it.toIntOrNull() }

    private val _perDevice = MutableStateFlow(prefs.getBoolean(SOUND_PER_DEVICE, false))
    /** Headphones and the phone speaker each keep their own sound. Off until chosen: one sound for everything. */
    val perDevice: StateFlow<Boolean> = _perDevice
    private val _soundSet = MutableStateFlow(if (prefs.getString(SOUND_SET, null) == SPEAKER) SPEAKER else HEADPHONES)
    /** [HEADPHONES] or [SPEAKER]: whose sound the page and the player use now. Only means something while [perDevice] is on. */
    val soundSet: StateFlow<String> = _soundSet

    /** Turning it on gives both sets the sound in use now, so nothing changes until one of them is changed. */
    fun setPerDevice(on: Boolean, now: String) {
        saveEq()
        val e = prefs.edit()
        if (on) { keep(e, HEADPHONES); keep(e, SPEAKER); e.putString(SOUND_SET, now); _soundSet.value = now }
        e.putBoolean(SOUND_PER_DEVICE, on).apply()
        _perDevice.value = on
    }

    /** The sound went to [set] (headphones or the speaker): the sound in use is kept for the old one and the new one's comes back. */
    fun useSoundSet(set: String) {
        if (!_perDevice.value || set == _soundSet.value) return
        saveEq()
        val e = prefs.edit()
        keep(e, _soundSet.value)
        SOUND_KEYS.forEach { k -> copyPref(e, SET_PREFIX.getValue(set) + k, k) }
        e.putString(SOUND_SET, set).apply()
        _soundSet.value = set
        _eqOn.value = _eqOnRead; _eqPreset.value = readPreset(); _eqLevels.value = readLevels()
        _eqShape.value = EqShape.decode(prefs.getString(EQ_SHAPE, null)); _eqBase.value = readBase(); _eqBefore.value = prefs.contains(EQ_BEFORE)
        _sameLoudness.value = prefs.getBoolean(SAME_LOUDNESS, true); _mono.value = readMono()
        _spatialOn.value = prefs.getBoolean(SPATIAL_ON, false); _spatialTune.value = readSpatial(); _tune.value = readTune()
    }

    /** Copies the sound in use into [set]'s own keys. */
    private fun keep(e: Prefs.Editor, set: String) = SOUND_KEYS.forEach { k -> copyPref(e, k, SET_PREFIX.getValue(set) + k) }

    /** [to] gets [from]'s value, or goes when [from] has none. */
    @Suppress("UNCHECKED_CAST")
    private fun copyPref(e: Prefs.Editor, from: String, to: String) {
        when (val v = prefs.all[from]) {
            null -> e.remove(to)
            is Boolean -> e.putBoolean(to, v); is Int -> e.putInt(to, v); is Long -> e.putLong(to, v); is Float -> e.putFloat(to, v)
            is String -> e.putString(to, v); is Set<*> -> e.putStringSet(to, v as Set<String>)
        }
    }

    private val _accent = MutableStateFlow(prefs.getString(ACCENT, null) ?: "EMBER")
    /** Name of the accent choice: a ready colour, PHONE (from the wallpaper) or CUSTOM ([accentColor]). */
    val accent: StateFlow<String> = _accent
    private val _accentColor = MutableStateFlow(prefs.getInt(ACCENT_COLOR, 0xFFFF8A3D.toInt()))
    /** The colour picked by hand (ARGB), used when [accent] is CUSTOM. */
    val accentColor: StateFlow<Int> = _accentColor
    fun setAccent(choice: String, color: Int) {
        _accent.value = choice; _accentColor.value = color
        prefs.edit().putString(ACCENT, choice).putInt(ACCENT_COLOR, color).apply()
    }

    private val _themeStyle = MutableStateFlow(readThemeStyle())
    /** The one style picked in Theme: normal, paper, Sakuga or Neo Brutalism. */
    val themeStyle: StateFlow<ThemeStyle> = _themeStyle
    private val _sakugaStyle = MutableStateFlow(_themeStyle.value == ThemeStyle.SAKUGA)
    /** Sakuga preset overrides appearance without replacing the saved choices. */
    val sakugaStyle: StateFlow<Boolean> = _sakugaStyle
    private val _paperStyle = MutableStateFlow(_themeStyle.value == ThemeStyle.PAPER)
    /** Paper preset overrides appearance without replacing the saved choices. */
    val paperStyle: StateFlow<Boolean> = _paperStyle
    private val _neoStyle = MutableStateFlow(_themeStyle.value == ThemeStyle.NEO)
    /** Neo Brutalism preset: thick ink borders, hard offset shadows, DM Sans and a page tinted from the accent (Blue keeps the original). */
    val neoStyle: StateFlow<Boolean> = _neoStyle
    private fun readThemeStyle(): ThemeStyle {
        prefs.getString(THEME_STYLE, null)?.let { name -> ThemeStyle.entries.firstOrNull { it.name == name }?.let { return it } }
        return when {
            prefs.getBoolean(SAKUGA_STYLE, false) -> ThemeStyle.SAKUGA
            prefs.getBoolean(PAPER_STYLE, false) -> ThemeStyle.PAPER
            else -> ThemeStyle.NORMAL
        }
    }
    private fun saveThemeStyle(style: ThemeStyle) {
        _themeStyle.value = style
        _paperStyle.value = style == ThemeStyle.PAPER
        _sakugaStyle.value = style == ThemeStyle.SAKUGA
        _neoStyle.value = style == ThemeStyle.NEO
        prefs.edit().putString(THEME_STYLE, style.name)
            .putBoolean(PAPER_STYLE, style == ThemeStyle.PAPER)
            .putBoolean(SAKUGA_STYLE, style == ThemeStyle.SAKUGA).apply()
    }
    fun setThemeStyle(style: ThemeStyle) = saveThemeStyle(style)
    fun setPaperStyle(on: Boolean) {
        if (on) saveThemeStyle(ThemeStyle.PAPER) else if (_themeStyle.value == ThemeStyle.PAPER) saveThemeStyle(ThemeStyle.NORMAL)
    }
    fun setSakugaStyle(on: Boolean) {
        if (on) saveThemeStyle(ThemeStyle.SAKUGA) else if (_themeStyle.value == ThemeStyle.SAKUGA) saveThemeStyle(ThemeStyle.NORMAL)
    }
    fun setNeoStyle(on: Boolean) {
        if (on) saveThemeStyle(ThemeStyle.NEO) else if (_themeStyle.value == ThemeStyle.NEO) saveThemeStyle(ThemeStyle.NORMAL)
    }

    private val _liquidGlass = MutableStateFlow(prefs.getBoolean(LIQUID_GLASS, false))
    /** Optional glass materials; independent of light/dark mode and accent. */
    val liquidGlass: StateFlow<Boolean> = _liquidGlass
    fun setLiquidGlass(on: Boolean) { _liquidGlass.value = on; prefs.edit().putBoolean(LIQUID_GLASS, on).apply() }

    private val _glassLens = MutableStateFlow(prefs.getBoolean(GLASS_LENS, true))
    val glassLens: StateFlow<Boolean> = _glassLens
    fun setGlassLens(on: Boolean) { _glassLens.value = on; prefs.edit().putBoolean(GLASS_LENS, on).apply() }

    private val _glassBlur = MutableStateFlow(settingChoice(prefs.getString(GLASS_BLUR, null), EffectLevel.SOFT))
    val glassBlur: StateFlow<EffectLevel> = _glassBlur
    fun setGlassBlur(level: EffectLevel) { _glassBlur.value = level; prefs.edit().putString(GLASS_BLUR, level.name).apply() }

    private val _themeGlow = MutableStateFlow(settingChoice(prefs.getString(THEME_GLOW, null), EffectLevel.SOFT))
    val themeGlow: StateFlow<EffectLevel> = _themeGlow
    fun setThemeGlow(level: EffectLevel) { _themeGlow.value = level; prefs.edit().putString(THEME_GLOW, level.name).apply() }

    private val _ambient = MutableStateFlow(prefs.getBoolean(AMBIENT, true))
    /** The Now playing lyrics and queue background follows the cover's colours. */
    val ambient: StateFlow<Boolean> = _ambient
    fun setAmbient(on: Boolean) { _ambient.value = on; prefs.edit().putBoolean(AMBIENT, on).apply() }

    private val _iconStyle = MutableStateFlow(settingChoice(prefs.getString(ICON_STYLE, null), IconStyle.IOS))
    val iconStyle: StateFlow<IconStyle> = _iconStyle
    fun setIconStyle(style: IconStyle) { _iconStyle.value = style; prefs.edit().putString(ICON_STYLE, style.name).apply() }

    private val _playerSliderStyle = MutableStateFlow(settingChoice(prefs.getString(PLAYER_SLIDER_STYLE, null), PlayerSliderStyle.CLASSIC))
    val playerSliderStyle: StateFlow<PlayerSliderStyle> = _playerSliderStyle
    fun setPlayerSliderStyle(style: PlayerSliderStyle) { _playerSliderStyle.value = style; prefs.edit().putString(PLAYER_SLIDER_STYLE, style.name).apply() }

    private val _lockScreenLyrics = MutableStateFlow(prefs.getBoolean(LOCK_SCREEN_LYRICS, false))
    val lockScreenLyrics: StateFlow<Boolean> = _lockScreenLyrics
    fun setLockScreenLyrics(on: Boolean) { _lockScreenLyrics.value = on; prefs.edit().putBoolean(LOCK_SCREEN_LYRICS, on).apply() }

    private val _lockLyricsSize = MutableStateFlow(prefs.getInt(LOCK_LYRICS_SIZE, 26).coerceIn(18, 36))
    val lockLyricsSize: StateFlow<Int> = _lockLyricsSize
    fun setLockLyricsSize(sp: Int) { val safe = sp.coerceIn(18, 36); _lockLyricsSize.value = safe; prefs.edit().putInt(LOCK_LYRICS_SIZE, safe).apply() }
    private val _lockLyricsSpacing = MutableStateFlow(prefs.getInt(LOCK_LYRICS_SPACING, 14).coerceIn(4, 32))
    val lockLyricsSpacing: StateFlow<Int> = _lockLyricsSpacing
    fun setLockLyricsSpacing(dp: Int) { val safe = dp.coerceIn(4, 32); _lockLyricsSpacing.value = safe; prefs.edit().putInt(LOCK_LYRICS_SPACING, safe).apply() }
    private val _lockLyricsCentered = MutableStateFlow(prefs.getBoolean(LOCK_LYRICS_CENTERED, false))
    val lockLyricsCentered: StateFlow<Boolean> = _lockLyricsCentered
    fun setLockLyricsCentered(on: Boolean) { _lockLyricsCentered.value = on; prefs.edit().putBoolean(LOCK_LYRICS_CENTERED, on).apply() }
    private val _lockLyricsMotion = MutableStateFlow(prefs.getBoolean(LOCK_LYRICS_MOTION, true))
    val lockLyricsMotion: StateFlow<Boolean> = _lockLyricsMotion
    fun setLockLyricsMotion(on: Boolean) { _lockLyricsMotion.value = on; prefs.edit().putBoolean(LOCK_LYRICS_MOTION, on).apply() }
    private val _lockLyricsBlur = MutableStateFlow(prefs.getBoolean(LOCK_LYRICS_BLUR, true))
    val lockLyricsBlur: StateFlow<Boolean> = _lockLyricsBlur
    fun setLockLyricsBlur(on: Boolean) { _lockLyricsBlur.value = on; prefs.edit().putBoolean(LOCK_LYRICS_BLUR, on).apply() }

    private val _appFont = MutableStateFlow(settingChoice(prefs.getString(APP_FONT, null), AppFont.DEFAULT))
    val appFont: StateFlow<AppFont> = _appFont
    fun setAppFont(font: AppFont) { _appFont.value = font; prefs.edit().putString(APP_FONT, font.name).apply() }

    private val _fontWeight = MutableStateFlow(prefs.getInt(FONT_WEIGHT, 0).coerceIn(-200, 200))
    val fontWeight: StateFlow<Int> = _fontWeight
    fun setFontWeight(weight: Int) {
        val safe = weight.coerceIn(-200, 200)
        _fontWeight.value = safe; prefs.edit().putInt(FONT_WEIGHT, safe).apply()
    }

    private val _pureBlack = MutableStateFlow(prefs.getBoolean(PURE_BLACK, false))
    /** The dark theme in true black instead of dark grey. */
    val pureBlack: StateFlow<Boolean> = _pureBlack
    fun setPureBlack(on: Boolean) { _pureBlack.value = on; prefs.edit().putBoolean(PURE_BLACK, on).apply() }

    private val _displaySize = MutableStateFlow(prefs.getInt(DISPLAY_SIZE, 100).coerceIn(85, 115))
    /** Text scale in percent (85–115), like Auvalys' Display size. 100 is normal. */
    val displaySize: StateFlow<Int> = _displaySize
    fun setDisplaySize(percent: Int) { val safe = percent.coerceIn(85, 115); _displaySize.value = safe; prefs.edit().putInt(DISPLAY_SIZE, safe).apply() }

    private val _prefetch = MutableStateFlow(prefs.getBoolean(PREFETCH, true))
    /** The next songs are prepared ahead of time so they start at once, like Auvalys' "A song already waiting". */
    val prefetch: StateFlow<Boolean> = _prefetch
    fun setPrefetch(on: Boolean) { _prefetch.value = on; prefs.edit().putBoolean(PREFETCH, on).apply() }

    private val _lyricsSize = MutableStateFlow(prefs.getInt(LYRICS_SIZE, 26).coerceIn(18, 36))
    /** Letter size of the lyrics page, in sp. */
    val lyricsSize: StateFlow<Int> = _lyricsSize
    fun setLyricsSize(sp: Int) { val safe = sp.coerceIn(18, 36); _lyricsSize.value = safe; prefs.edit().putInt(LYRICS_SIZE, safe).apply() }

    private val _lyricsSpacing = MutableStateFlow(prefs.getInt(LYRICS_SPACING, 14).coerceIn(4, 32))
    /** Space between lyrics lines, in dp. */
    val lyricsSpacing: StateFlow<Int> = _lyricsSpacing
    fun setLyricsSpacing(dp: Int) { val safe = dp.coerceIn(4, 32); _lyricsSpacing.value = safe; prefs.edit().putInt(LYRICS_SPACING, safe).apply() }

    private val _lyricsFollow = MutableStateFlow(prefs.getBoolean(LYRICS_FOLLOW, true))
    /** The lyrics page scrolls to the line being sung. Off: it stays where the reader scrolled it. */
    val lyricsFollow: StateFlow<Boolean> = _lyricsFollow
    fun setLyricsFollow(on: Boolean) { _lyricsFollow.value = on; prefs.edit().putBoolean(LYRICS_FOLLOW, on).apply() }

    private val _lyricsSoften = MutableStateFlow(prefs.getBoolean(LYRICS_SOFTEN, true))
    /** Lines other than the sung one are softened (dim and blurred). */
    val lyricsSoften: StateFlow<Boolean> = _lyricsSoften
    fun setLyricsSoften(on: Boolean) { _lyricsSoften.value = on; prefs.edit().putBoolean(LYRICS_SOFTEN, on).apply() }

    private val _lyricsTapSeek = MutableStateFlow(prefs.getBoolean(LYRICS_TAP_SEEK, true))
    /** Tapping a timed lyric line plays the song from there. */
    val lyricsTapSeek: StateFlow<Boolean> = _lyricsTapSeek
    fun setLyricsTapSeek(on: Boolean) { _lyricsTapSeek.value = on; prefs.edit().putBoolean(LYRICS_TAP_SEEK, on).apply() }

    private val _lyricsStyle = MutableStateFlow(settingChoice(prefs.getString(LYRICS_STYLE, null), LyricsStyle.LINES))
    /** Lyrics drawn as plain lines or as chat bubbles. */
    val lyricsStyle: StateFlow<LyricsStyle> = _lyricsStyle
    fun setLyricsStyle(style: LyricsStyle) { _lyricsStyle.value = style; prefs.edit().putString(LYRICS_STYLE, style.name).apply() }

    private val _showStreakOnHome = MutableStateFlow(prefs.getBoolean(SHOW_STREAK_ON_HOME, true))
    /** The day streak pill shows on Home, like Auvalys' "Tampilkan streak di Beranda". */
    val showStreakOnHome: StateFlow<Boolean> = _showStreakOnHome
    fun setShowStreakOnHome(on: Boolean) { _showStreakOnHome.value = on; prefs.edit().putBoolean(SHOW_STREAK_ON_HOME, on).apply() }

    private val _queueEnd = MutableStateFlow(settingChoice(prefs.getString(QUEUE_END, null), QueueEndAction.STOP))
    /** What happens when the queue ends: stop, repeat, or play similar songs. */
    val queueEnd: StateFlow<QueueEndAction> = _queueEnd
    fun setQueueEnd(action: QueueEndAction) { _queueEnd.value = action; prefs.edit().putString(QUEUE_END, action.name).apply() }

    private val _otherAudio = MutableStateFlow(settingChoice(prefs.getString(OTHER_AUDIO, null), OtherAudioAction.PAUSE))
    /** What happens when another app starts playing: pause, lower volume, or keep playing. */
    val otherAudio: StateFlow<OtherAudioAction> = _otherAudio
    fun setOtherAudio(action: OtherAudioAction) { _otherAudio.value = action; prefs.edit().putString(OTHER_AUDIO, action.name).apply() }

    private val _onOpen = MutableStateFlow(settingChoice(prefs.getString(ON_OPEN, null), OnOpenAction.NOTHING))
    /** What happens when the app opens: do nothing, continue where you stopped, or play. */
    val onOpen: StateFlow<OnOpenAction> = _onOpen
    fun setOnOpen(action: OnOpenAction) { _onOpen.value = action; prefs.edit().putString(ON_OPEN, action.name).apply() }

    private val _onBluetooth = MutableStateFlow(settingChoice(prefs.getString(ON_BLUETOOTH, null), OnBluetoothAction.NOTHING))
    /** What happens when Bluetooth connects. */
    val onBluetooth: StateFlow<OnBluetoothAction> = _onBluetooth
    fun setOnBluetooth(action: OnBluetoothAction) { _onBluetooth.value = action; prefs.edit().putString(ON_BLUETOOTH, action.name).apply() }

    private val _onClose = MutableStateFlow(settingChoice(prefs.getString(ON_CLOSE, null), OnCloseAction.NOTHING))
    /** What happens when the app is closed. */
    val onClose: StateFlow<OnCloseAction> = _onClose
    fun setOnClose(action: OnCloseAction) { _onClose.value = action; prefs.edit().putString(ON_CLOSE, action.name).apply() }

    private val _shuffleOrder = MutableStateFlow(settingChoice(prefs.getString(SHUFFLE_ORDER, null), ShuffleOrder.RANDOM))
    /** Shuffle order for the queue. */
    val shuffleOrder: StateFlow<ShuffleOrder> = _shuffleOrder
    fun setShuffleOrder(order: ShuffleOrder) { _shuffleOrder.value = order; prefs.edit().putString(SHUFFLE_ORDER, order.name).apply() }

    private val _hifiWifi = MutableStateFlow(prefs.getBoolean(HIFI_WIFI, true))
    /** Hi-Fi quality on Wi-Fi. */
    val hifiWifi: StateFlow<Boolean> = _hifiWifi
    fun setHifiWifi(on: Boolean) { _hifiWifi.value = on; prefs.edit().putBoolean(HIFI_WIFI, on).apply() }

    private val _hifiMobile = MutableStateFlow(prefs.getBoolean(HIFI_MOBILE, false))
    /** Hi-Fi quality on mobile data. */
    val hifiMobile: StateFlow<Boolean> = _hifiMobile
    fun setHifiMobile(on: Boolean) { _hifiMobile.value = on; prefs.edit().putBoolean(HIFI_MOBILE, on).apply() }

    private val _loudnessLevel = MutableStateFlow(prefs.getInt(LOUDNESS_LEVEL, 0))
    /** Song loudness level: 0 = off, 1 = light, 2 = normal, 3 = strong. */
    val loudnessLevel: StateFlow<Int> = _loudnessLevel
    fun setLoudnessLevel(level: Int) { _loudnessLevel.value = level; prefs.edit().putInt(LOUDNESS_LEVEL, level).apply() }

    private val _loudnessSpeaker = MutableStateFlow(prefs.getBoolean(LOUDNESS_SPEAKER, false))
    /** Level loudness on the phone speaker too. */
    val loudnessSpeaker: StateFlow<Boolean> = _loudnessSpeaker
    fun setLoudnessSpeaker(on: Boolean) { _loudnessSpeaker.value = on; prefs.edit().putBoolean(LOUDNESS_SPEAKER, on).apply() }

    private val _preferUsb = MutableStateFlow(prefs.getBoolean(PREFER_USB, false))
    /** Prefer a USB DAC when plugged in. */
    val preferUsb: StateFlow<Boolean> = _preferUsb
    fun setPreferUsb(on: Boolean) { _preferUsb.value = on; prefs.edit().putBoolean(PREFER_USB, on).apply() }

    private val _precision = MutableStateFlow(prefs.getBoolean(PRECISION, false))
    /** Precision: bit-perfect output when the DAC supports it. */
    val precision: StateFlow<Boolean> = _precision
    fun setPrecision(on: Boolean) { _precision.value = on; prefs.edit().putBoolean(PRECISION, on).apply() }

    private val _fullscreenVolume = MutableStateFlow(prefs.getBoolean(FULLSCREEN_VOLUME, false))
    /** Lower the volume in full screen. */
    val fullscreenVolume: StateFlow<Boolean> = _fullscreenVolume
    fun setFullscreenVolume(on: Boolean) { _fullscreenVolume.value = on; prefs.edit().putBoolean(FULLSCREEN_VOLUME, on).apply() }

    private val _performanceMode = MutableStateFlow(settingChoice(prefs.getString(PERF_MODE, null), PerformanceMode.BALANCED))
    /** Performance mode: how much effect the app draws. Lite turns off blur and heavy animation. */
    val performanceMode: StateFlow<PerformanceMode> = _performanceMode
    fun setPerformanceMode(mode: PerformanceMode) { _performanceMode.value = mode; prefs.edit().putString(PERF_MODE, mode.name).apply() }

    private val _movingCovers = MutableStateFlow(prefs.getBoolean(MOVING_COVERS, true))
    /** Covers slide and animate while songs change. */
    val movingCovers: StateFlow<Boolean> = _movingCovers
    fun setMovingCovers(on: Boolean) { _movingCovers.value = on; prefs.edit().putBoolean(MOVING_COVERS, on).apply() }

    private val _highRefresh = MutableStateFlow(prefs.getBoolean(HIGH_REFRESH, false))
    /** Ask for 90 or 120 Hz when the screen lets it. */
    val highRefresh: StateFlow<Boolean> = _highRefresh
    fun setHighRefresh(on: Boolean) { _highRefresh.value = on; prefs.edit().putBoolean(HIGH_REFRESH, on).apply() }

    private val _picturesHq = MutableStateFlow(prefs.getBoolean(PICTURES_HQ, false))
    /** Covers load sharper on slower connections. */
    val picturesHq: StateFlow<Boolean> = _picturesHq
    fun setPicturesHq(on: Boolean) { _picturesHq.value = on; prefs.edit().putBoolean(PICTURES_HQ, on).apply() }

    private val _prepareScreens = MutableStateFlow(prefs.getBoolean(PREPARE_SCREENS, false))
    /** The player and lyrics open faster when screens are prepared ahead. */
    val prepareScreens: StateFlow<Boolean> = _prepareScreens
    fun setPrepareScreens(on: Boolean) { _prepareScreens.value = on; prefs.edit().putBoolean(PREPARE_SCREENS, on).apply() }

    private val _videoQuality = MutableStateFlow(prefs.getInt(VIDEO_QUALITY, 1080))
    /** Quality of shared video cards, in pixels of height. */
    val videoQuality: StateFlow<Int> = _videoQuality
    fun setVideoQuality(pixels: Int) { _videoQuality.value = pixels; prefs.edit().putInt(VIDEO_QUALITY, pixels).apply() }

    private val _island = MutableStateFlow(prefs.getBoolean(ISLAND, false))
    /** The Dynamic Island: the song shown over other apps. Off until turned on in Settings. */
    val island: StateFlow<Boolean> = _island
    fun setIsland(on: Boolean) { _island.value = on; prefs.edit().putBoolean(ISLAND, on).apply() }

    private val _islandContent = MutableStateFlow(settingChoice(prefs.getString(ISLAND_CONTENT, null), IslandContent.TEXT))
    /** What the island's pill shows beside the cover: cover only, text, or equaliser bars. */
    val islandContent: StateFlow<IslandContent> = _islandContent
    fun setIslandContent(content: IslandContent) { _islandContent.value = content; prefs.edit().putString(ISLAND_CONTENT, content.name).apply() }

    private val _islandCardParts = MutableStateFlow(prefs.getStringSet(ISLAND_CARD_PARTS, null)?.toSet() ?: emptySet())
    /** Which parts the island's expanded card shows. */
    val islandCardParts: StateFlow<Set<String>> = _islandCardParts
    fun setIslandCardPart(part: String, on: Boolean) {
        val next = _islandCardParts.value.toMutableSet().apply { if (on) add(part) else remove(part) }
        _islandCardParts.value = next
        prefs.edit().putStringSet(ISLAND_CARD_PARTS, next).apply()
    }

    private val _islandPillWidth = MutableStateFlow(prefs.getInt(ISLAND_PILL_WIDTH, 240))
    /** Pill width in dp. */
    val islandPillWidth: StateFlow<Int> = _islandPillWidth
    fun setIslandPillWidth(dp: Int) { _islandPillWidth.value = dp; prefs.edit().putInt(ISLAND_PILL_WIDTH, dp).apply() }

    private val _islandPillHeight = MutableStateFlow(prefs.getInt(ISLAND_PILL_HEIGHT, 36))
    /** Pill height in dp. */
    val islandPillHeight: StateFlow<Int> = _islandPillHeight
    fun setIslandPillHeight(dp: Int) { _islandPillHeight.value = dp; prefs.edit().putInt(ISLAND_PILL_HEIGHT, dp).apply() }

    private val _islandPillCorner = MutableStateFlow(prefs.getInt(ISLAND_PILL_CORNER, 18))
    /** Pill corner radius in dp. */
    val islandPillCorner: StateFlow<Int> = _islandPillCorner
    fun setIslandPillCorner(dp: Int) { _islandPillCorner.value = dp; prefs.edit().putInt(ISLAND_PILL_CORNER, dp).apply() }

    private val _islandDocked = MutableStateFlow(prefs.getBoolean(ISLAND_DOCKED, false))
    /** Pill joined to the top edge, wrapping around the front camera. */
    val islandDocked: StateFlow<Boolean> = _islandDocked
    fun setIslandDocked(on: Boolean) { _islandDocked.value = on; prefs.edit().putBoolean(ISLAND_DOCKED, on).apply() }

    private val _islandCardWidth = MutableStateFlow(prefs.getInt(ISLAND_CARD_WIDTH, 320))
    /** Card width in dp. */
    val islandCardWidth: StateFlow<Int> = _islandCardWidth
    fun setIslandCardWidth(dp: Int) { _islandCardWidth.value = dp; prefs.edit().putInt(ISLAND_CARD_WIDTH, dp).apply() }

    private val _islandCardCorner = MutableStateFlow(prefs.getInt(ISLAND_CARD_CORNER, 24))
    /** Card corner radius in dp. */
    val islandCardCorner: StateFlow<Int> = _islandCardCorner
    fun setIslandCardCorner(dp: Int) { _islandCardCorner.value = dp; prefs.edit().putInt(ISLAND_CARD_CORNER, dp).apply() }

    private val _islandDrop = MutableStateFlow(prefs.getInt(ISLAND_DROP, 12))
    /** Distance from the top in dp. */
    val islandDrop: StateFlow<Int> = _islandDrop
    fun setIslandDrop(dp: Int) { _islandDrop.value = dp; prefs.edit().putInt(ISLAND_DROP, dp).apply() }

    private val _islandScale = MutableStateFlow(prefs.getFloat(ISLAND_SCALE, 1f))
    /** Island size multiplier. */
    val islandScale: StateFlow<Float> = _islandScale
    fun setIslandScale(scale: Float) { _islandScale.value = scale; prefs.edit().putFloat(ISLAND_SCALE, scale).apply() }

    private val _islandTap = MutableStateFlow(prefs.getString(ISLAND_TAP, "expand") ?: "expand")
    /** What a tap does: expand, play/pause, next. */
    val islandTap: StateFlow<String> = _islandTap
    fun setIslandTap(action: String) { _islandTap.value = action; prefs.edit().putString(ISLAND_TAP, action).apply() }

    private val _islandHold = MutableStateFlow(prefs.getString(ISLAND_HOLD, "close") ?: "close")
    /** What a hold does: close, like, dislike. */
    val islandHold: StateFlow<String> = _islandHold
    fun setIslandHold(action: String) { _islandHold.value = action; prefs.edit().putString(ISLAND_HOLD, action).apply() }

    private val _islandStay = MutableStateFlow(prefs.getInt(ISLAND_STAY, 5))
    /** Seconds before the card closes automatically. 0 = never. */
    val islandStay: StateFlow<Int> = _islandStay
    fun setIslandStay(seconds: Int) { _islandStay.value = seconds; prefs.edit().putInt(ISLAND_STAY, seconds).apply() }

    private val _islandHaptics = MutableStateFlow(prefs.getBoolean(ISLAND_HAPTICS, true))
    /** Vibrate on touch. */
    val islandHaptics: StateFlow<Boolean> = _islandHaptics
    fun setIslandHaptics(on: Boolean) { _islandHaptics.value = on; prefs.edit().putBoolean(ISLAND_HAPTICS, on).apply() }

    private val _islandShowLandscape = MutableStateFlow(prefs.getBoolean(ISLAND_SHOW_LANDSCAPE, true))
    /** Show the island in landscape. */
    val islandShowLandscape: StateFlow<Boolean> = _islandShowLandscape
    fun setIslandShowLandscape(on: Boolean) { _islandShowLandscape.value = on; prefs.edit().putBoolean(ISLAND_SHOW_LANDSCAPE, on).apply() }

    private val _islandShowFullscreen = MutableStateFlow(prefs.getBoolean(ISLAND_SHOW_FULLSCREEN, true))
    /** Show the island in full screen. */
    val islandShowFullscreen: StateFlow<Boolean> = _islandShowFullscreen
    fun setIslandShowFullscreen(on: Boolean) { _islandShowFullscreen.value = on; prefs.edit().putBoolean(ISLAND_SHOW_FULLSCREEN, on).apply() }

    private val _qualityPlan = MutableStateFlow(settingChoice(prefs.getString(QUALITY_PLAN, null), QualityPlan.CUSTOM))
    /** The playback quality plan: Saver, Balanced, Clear or Hi-Fi. Picking one sets Data saver, Lossless and JioSaavn. */
    val qualityPlan: StateFlow<QualityPlan> = _qualityPlan
    fun setQualityPlan(plan: QualityPlan) {
        _qualityPlan.value = plan
        val e = prefs.edit().putString(QUALITY_PLAN, plan.name)
        when (plan) {
            QualityPlan.SAVER -> { _dataSaver.value = true; _monochrome.value = false; _jioSaavn.value = false; e.putBoolean(DATA_SAVER, true).putBoolean(MONOCHROME, false).putBoolean(JIOSAAVN, false) }
            QualityPlan.BALANCED -> { _dataSaver.value = true; _monochrome.value = false; _jioSaavn.value = false; e.putBoolean(DATA_SAVER, true).putBoolean(MONOCHROME, false).putBoolean(JIOSAAVN, false) }
            QualityPlan.CLEAR -> { _dataSaver.value = false; _monochrome.value = false; _jioSaavn.value = false; e.putBoolean(DATA_SAVER, false).putBoolean(MONOCHROME, false).putBoolean(JIOSAAVN, false) }
            QualityPlan.HIFI -> { _dataSaver.value = false; _monochrome.value = true; _jioSaavn.value = true; e.putBoolean(DATA_SAVER, false).putBoolean(MONOCHROME, true).putBoolean(JIOSAAVN, true) }
            QualityPlan.CUSTOM -> Unit
        }
        e.apply()
    }
    /** Back to the default look: theme, accent, black, glow, ambient, font and display size. */
    fun resetLook() {
        saveThemeStyle(ThemeStyle.NORMAL)
        setTheme(ThemeMode.PHONE); setPureBlack(false); setAccent("EMBER", 0xFFFF8A3D.toInt()); setThemeGlow(EffectLevel.SOFT)
        setAmbient(true); setAppFont(AppFont.DEFAULT); setFontWeight(0); setDisplaySize(100); setIconStyle(IconStyle.IOS)
    }

    fun setSameLoudness(on: Boolean) { _sameLoudness.value = on; prefs.edit().putBoolean(SAME_LOUDNESS, on).apply() }

    fun setDataSaver(on: Boolean) { _dataSaver.value = on; prefs.edit().putBoolean(DATA_SAVER, on).apply(); if (!matchesPlan(_dataSaver.value, _monochrome.value, _jioSaavn.value)) setQualityPlan(QualityPlan.CUSTOM) }
    fun setSaveLow(on: Boolean) { _saveLow.value = on; prefs.edit().putBoolean(SAVE_LOW, on).apply() }
    fun setKeepScreenOn(on: Boolean) { _keepScreenOn.value = on; prefs.edit().putBoolean(KEEP_SCREEN_ON, on).apply() }
    fun setTheme(mode: ThemeMode) { _theme.value = mode; prefs.edit().putString(THEME, mode.name).apply() }

    private val _monochrome = MutableStateFlow(prefs.getBoolean(MONOCHROME, false))
    /** Songs play as lossless FLAC from Monochrome when it surely has the same one. Off until chosen. */
    val monochrome: StateFlow<Boolean> = _monochrome
    fun setMonochrome(on: Boolean) { _monochrome.value = on; prefs.edit().putBoolean(MONOCHROME, on).apply(); if (!matchesPlan(_dataSaver.value, _monochrome.value, _jioSaavn.value)) setQualityPlan(QualityPlan.CUSTOM) }

    private val _jioSaavn = MutableStateFlow(prefs.getBoolean(JIOSAAVN, false))
    /** Songs play from JioSaavn at 320 kbps when it surely has the same one. Off until chosen. */
    val jioSaavn: StateFlow<Boolean> = _jioSaavn
    fun setJioSaavn(on: Boolean) { _jioSaavn.value = on; prefs.edit().putBoolean(JIOSAAVN, on).apply(); if (!matchesPlan(_dataSaver.value, _monochrome.value, _jioSaavn.value)) setQualityPlan(QualityPlan.CUSTOM) }

    /** True when the three flags are exactly a plan's settings. */
    private fun matchesPlan(saver: Boolean, mono: Boolean, jio: Boolean) = when {
        saver && !mono && !jio -> true
        !saver && !mono && !jio -> true
        !saver && mono && jio -> true
        else -> false
    }

    private val _cacheMb = MutableStateFlow(prefs.getInt(CACHE_MB, 1024))
    /** Most megabytes of played songs kept for replay. Read when the app starts, so a change counts from the next start. */
    val cacheMb: StateFlow<Int> = _cacheMb
    fun setCacheMb(mb: Int) { _cacheMb.value = mb; prefs.edit().putInt(CACHE_MB, mb).apply() }

    private val _hideNonMusic = MutableStateFlow(prefs.getBoolean(HIDE_NON_MUSIC, true))
    /** Short clips, WAV files, recordings and system sounds are left out of the music on the phone. On unless turned off. */
    val hideNonMusic: StateFlow<Boolean> = _hideNonMusic
    fun setHideNonMusic(on: Boolean) { _hideNonMusic.value = on; prefs.edit().putBoolean(HIDE_NON_MUSIC, on).apply() }

    private val _lyricsOff = MutableStateFlow(prefs.getString(LYRICS_OFF, "").orEmpty().split(',').filter { it.isNotEmpty() }.toSet())
    /** Lyrics sources the listener turned off (names from [Lyrics.SOURCES]). All on unless turned off. */
    val lyricsOff: StateFlow<Set<String>> = _lyricsOff
    fun setLyricsSource(name: String, on: Boolean) {
        _lyricsOff.value = if (on) _lyricsOff.value - name else _lyricsOff.value + name
        prefs.edit().putString(LYRICS_OFF, _lyricsOff.value.joinToString(",")).apply()
    }

    private val _lyricsShift = MutableStateFlow(
        prefs.all.mapNotNull { (k, v) -> if (k.startsWith(LYRICS_SHIFT) && v is Int) k.removePrefix(LYRICS_SHIFT) to v else null }.toMap(),
    )
    /** By song id: milliseconds its lyrics run earlier (negative: later) to meet the singing. Songs on time aren't kept. */
    val lyricsShift: StateFlow<Map<String, Int>> = _lyricsShift
    /** Kept within [LYRICS_SHIFT_MAX] either way; 0 forgets the song. */
    fun setLyricsShift(songId: String, ms: Int) {
        val v = ms.coerceIn(-LYRICS_SHIFT_MAX, LYRICS_SHIFT_MAX)
        _lyricsShift.value = if (v == 0) _lyricsShift.value - songId else _lyricsShift.value + (songId to v)
        prefs.edit().apply { if (v == 0) remove(LYRICS_SHIFT + songId) else putInt(LYRICS_SHIFT + songId, v) }.apply()
    }

    private val _lyricsPick = MutableStateFlow(
        prefs.all.mapNotNull { (k, v) -> if (k.startsWith(LYRICS_PICK) && v is String) k.removePrefix(LYRICS_PICK) to v else null }.toMap(),
    )
    /** By song id: the lyrics source the listener chose for it in the Lyrics source sheet. Songs left on Automatic aren't kept. */
    val lyricsPick: StateFlow<Map<String, String>> = _lyricsPick
    /** A null [source] puts the song back on Automatic. */
    fun setLyricsPick(songId: String, source: String?) {
        _lyricsPick.value = if (source == null) _lyricsPick.value - songId else _lyricsPick.value + (songId to source)
        prefs.edit().apply { if (source == null) remove(LYRICS_PICK + songId) else putString(LYRICS_PICK + songId, source) }.apply()
    }

    private val _firstLaunchSeen =MutableStateFlow(prefs.getBoolean(FIRST_LAUNCH_SEEN, false))
    /** The first-launch screens were finished, skipped, or never needed (the app was updated, not installed). */
    val firstLaunchSeen: StateFlow<Boolean> = _firstLaunchSeen
    fun markFirstLaunchSeen() { _firstLaunchSeen.value = true; prefs.edit().putBoolean(FIRST_LAUNCH_SEEN, true).apply() }

    private val _name = MutableStateFlow(cleanName(prefs.getString(NAME, "").orEmpty()))
    /** What to call the listener (a name or nickname); empty when none was given. Only the Spotifried listener card uses it. */
    val name: StateFlow<String> = _name
    /** Saves [raw] as the name, cleaned and cut to [NAME_MAX] characters ([cleanName]); empty removes it. */
    fun setName(raw: String) { val n = cleanName(raw); _name.value = n; prefs.edit().putString(NAME, n).apply() }

    private val _artists = MutableStateFlow(readArtists())
    /** Artists picked for Home, in the order picked. */
    val artists: StateFlow<List<PickedArtist>> = _artists
    fun setArtists(list: List<PickedArtist>) {
        _artists.value = list
        prefs.edit().putString(ARTISTS, list.joinToString("\n") { listOf(it.name, it.url, it.thumbnailUrl.orEmpty()).joinToString("\t") { f -> f.replace(Regex("[\\t\\n]"), " ") } }).apply()
    }
    private fun readArtists() = prefs.getString(ARTISTS, "").orEmpty().lines().mapNotNull { line ->
        line.split('\t').takeIf { it.size == 3 && it[0].isNotBlank() }?.let { PickedArtist(it[0], it[1], it[2].ifEmpty { null }) }
    }

    private val _artistNames = MutableStateFlow(decodeArtistNames(prefs.getString(ARTIST_NAMES, null)))
    /** The name look of each favourite artist, by [PickedArtist.key]. Kept when an artist is unpicked, so picking it again brings the look back. */
    val artistNames: StateFlow<Map<String, NameLook>> = _artistNames
    fun setArtistName(key: String, look: NameLook) {
        val m = _artistNames.value + (key to look)
        _artistNames.value = m
        prefs.edit().putString(ARTIST_NAMES, encodeArtistNames(m)).apply()
    }

    private val _fanartKey = MutableStateFlow(prefs.getString(FANART_KEY, "").orEmpty())
    /** The listener's own fanart.tv key for official artist logos; empty turns them off. */
    val fanartKey: StateFlow<String> = _fanartKey
    fun setFanartKey(k: String) { val v = k.trim(); _fanartKey.value = v; prefs.edit().putString(FANART_KEY, v).apply() }

    companion object {
        const val CACHE_MB = "cache_mb"
        const val JIOSAAVN = "jiosaavn"
        const val MONOCHROME = "monochrome"
        const val HIDE_NON_MUSIC = "hide_non_music"
        const val LYRICS_OFF = "lyrics_off"
        /** Followed by a song id. */
        const val LYRICS_SHIFT = "lyrics_shift_"
        const val LYRICS_PICK = "lyrics_pick_"
        const val LYRICS_SHIFT_MAX = 5_000
        const val ARTISTS = "picked_artists"
        /** The For you list last built on this device; not in backups. */
        const val FOR_YOU = "for_you"
        /** The radio stations the listener starred (a JSON list). */
        const val RADIO_FAVOURITES = "radio_favourites"
        const val ARTIST_NAMES = "artist_names"
        /** The listener's fanart.tv account key: never in backups. */
        const val FANART_KEY = "fanart_key"
        const val NAME = "user_name"
        const val DATA_SAVER = "data_saver"
        const val SAVE_LOW = "save_low"
        const val KEEP_SCREEN_ON = "keep_screen_on"
        const val THEME = "theme"
        const val SAME_LOUDNESS = "same_loudness"
        const val SKIP_SILENCE = "skip_silence"
        const val SMART_TRIM = "smart_trim"
        const val SPEED = "speed"
        const val PITCH = "pitch"
        const val SOUND_STYLE = "sound_style"
        const val FADE = "fade_seconds"
        const val EQ_ON = "eq_on"
        const val MONO = "mono"
        const val SILENCE_DB = "silence_db"
        const val SILENCE_CUT = "silence_cut"
        const val TRANSITION = "transition"
        const val TUNE_BALANCE = "tune_balance"
        const val TUNE_WIDTH = "tune_width"
        const val TUNE_HIGH_PASS = "tune_high_pass"
        const val TUNE_LOW_PASS = "tune_low_pass"
        const val TUNE_NIGHT = "tune_night"
        const val TUNE_GAIN = "tune_gain"
        const val TUNE_LIMITER = "tune_limiter"
        const val SPATIAL_ON = "spatial_on"
        const val SPATIAL_HZ = "spatial_hz"
        const val SPATIAL_DB = "spatial_db"
        const val SPATIAL_AMOUNT = "spatial_amount"
        const val EQ_PRESET = "eq_preset"
        /** The bars of the phone's own equalizer, read only to carry them over. */
        const val EQ_LEVELS = "eq_levels"
        const val EQ_BANDS_KEY = "eq_bands"
        const val EQ_BEFORE = "eq_before"
        const val EQ_SHAPE = "eq_shape"
        const val EQ_BASE = "eq_base"
        const val SOUND_PER_DEVICE = "sound_per_device"
        /** Which set's sound the plain keys hold now. */
        const val SOUND_SET = "sound_set"
        const val HEADPHONES = "headphones"
        const val SPEAKER = "speaker"
        /** Each set keeps its own copy of these under its prefix. Speed and pitch stay the same everywhere. */
        val SOUND_KEYS = listOf(
            EQ_ON, EQ_PRESET, EQ_BANDS_KEY, EQ_LEVELS, EQ_SHAPE, EQ_BASE, EQ_BEFORE, SAME_LOUDNESS, MONO,
            SPATIAL_ON, SPATIAL_HZ, SPATIAL_DB, SPATIAL_AMOUNT,
            TUNE_BALANCE, TUNE_WIDTH, TUNE_GAIN, TUNE_LIMITER, TUNE_HIGH_PASS, TUNE_LOW_PASS, TUNE_NIGHT,
        )
        val SET_PREFIX = mapOf(HEADPHONES to "set_headphones_", SPEAKER to "set_speaker_")
        const val ACCENT = "accent"
        const val PAPER_STYLE = "paper_style"
        const val SAKUGA_STYLE = "sakuga_style"
        /** The picked ThemeStyle name; old backups without it fall back to the Paper and Sakuga booleans. */
        const val THEME_STYLE = "theme_style"
        const val LIQUID_GLASS = "liquid_glass"
        const val GLASS_LENS = "glass_lens"
        const val GLASS_BLUR = "glass_blur"
        const val THEME_GLOW = "theme_glow"
        const val AMBIENT = "ambient"
        const val ICON_STYLE = "icon_style"
        const val PLAYER_SLIDER_STYLE = "player_slider_style"
        const val LOCK_SCREEN_LYRICS = "lock_screen_lyrics"
        const val LOCK_LYRICS_SIZE = "lock_lyrics_size"
        const val LOCK_LYRICS_SPACING = "lock_lyrics_spacing"
        const val LOCK_LYRICS_CENTERED = "lock_lyrics_centered"
        const val LOCK_LYRICS_MOTION = "lock_lyrics_motion"
        const val LOCK_LYRICS_BLUR = "lock_lyrics_blur"
        const val APP_FONT = "app_font"
        const val FONT_WEIGHT = "font_weight"
        const val PURE_BLACK = "pure_black"
        const val ACCENT_COLOR = "accent_color"
        const val DISPLAY_SIZE = "display_size"
        const val PREFETCH = "prefetch"
        const val LYRICS_SIZE = "lyrics_size"
        const val LYRICS_SPACING = "lyrics_spacing"
        const val LYRICS_FOLLOW = "lyrics_follow"
        const val LYRICS_SOFTEN = "lyrics_soften"
        const val LYRICS_TAP_SEEK = "lyrics_tap_seek"
        const val LYRICS_STYLE = "lyrics_style"
        const val SHOW_STREAK_ON_HOME = "show_streak_on_home"
        const val QUALITY_PLAN = "quality_plan"
        const val QUEUE_END = "queue_end"
        const val OTHER_AUDIO = "other_audio"
        const val ON_OPEN = "on_open"
        const val ON_BLUETOOTH = "on_bluetooth"
        const val ON_CLOSE = "on_close"
        const val SHUFFLE_ORDER = "shuffle_order"
        const val HIFI_WIFI = "hifi_wifi"
        const val HIFI_MOBILE = "hifi_mobile"
        const val LOUDNESS_LEVEL = "loudness_level"
        const val LOUDNESS_SPEAKER = "loudness_speaker"
        const val PREFER_USB = "prefer_usb"
        const val PRECISION = "precision"
        const val FULLSCREEN_VOLUME = "fullscreen_volume"
        const val PERF_MODE = "perf_mode"
        const val MOVING_COVERS = "moving_covers"
        const val HIGH_REFRESH = "high_refresh"
        const val PICTURES_HQ = "pictures_hq"
        const val PREPARE_SCREENS = "prepare_screens"
        const val VIDEO_QUALITY = "video_quality"
        const val ISLAND = "island"
        const val ISLAND_CONTENT = "island_content"
        const val ISLAND_CARD_PARTS = "island_card_parts"
        const val ISLAND_PILL_WIDTH = "island_pill_width"
        const val ISLAND_PILL_HEIGHT = "island_pill_height"
        const val ISLAND_PILL_CORNER = "island_pill_corner"
        const val ISLAND_DOCKED = "island_docked"
        const val ISLAND_CARD_WIDTH = "island_card_width"
        const val ISLAND_CARD_CORNER = "island_card_corner"
        const val ISLAND_DROP = "island_drop"
        const val ISLAND_SCALE = "island_scale"
        const val ISLAND_TAP = "island_tap"
        const val ISLAND_HOLD = "island_hold"
        const val ISLAND_STAY = "island_stay"
        const val ISLAND_HAPTICS = "island_haptics"
        const val ISLAND_SHOW_LANDSCAPE = "island_show_landscape"
        const val ISLAND_SHOW_FULLSCREEN = "island_show_fullscreen"
    }
}

/** What the pill and menu show, or null when speed and pitch are both normal: "1.25×", "+2", "0.75× · −1". */
fun speedPitchLabel(speed: Float, pitch: Int): String? {
    val parts = buildList {
        if (kotlin.math.abs(speed - 1f) > .001f) add("%.2f".format(java.util.Locale.US, speed).trimEnd('0').trimEnd('.') + "×")
        if (pitch != 0) add(if (pitch > 0) "+$pitch" else "−${-pitch}")
    }
    return parts.joinToString(" · ").ifEmpty { null }
}
