package com.utako.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.draw.clip
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import com.utako.app.ui.theme.SakugaSwitch as Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.Slider
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.utako.app.BuildConfig
import com.utako.app.data.Lyrics
import com.utako.app.data.LyricsStyle
import com.utako.app.data.UpdateState
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.ScreenHeader
import com.utako.app.ui.theme.Button
import com.utako.app.ui.theme.neoPanel

/** The frame every settings sub-page shares: a header with Back, then the cards. */
@Composable
private fun Page(title: String, onBack: () -> Unit, bottomInset: Dp, content: @Composable () -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 24.dp)) {
        item { ScreenHeader(title, onBack = onBack) }
        item { content() }
    }
}

@Composable
private fun Chevron() = Icon(Icons.Chevron, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun SwitchItem(title: String, subtitle: String, on: Boolean, set: (Boolean) -> Unit) =
    Item(title, subtitle, onClick = { set(!on) }, role = Role.Switch) { Switch(on, null, colors = switchColors()) }

@Composable
fun SoundSettings(vm: SettingsViewModel, output: com.utako.app.player.PlaybackOutput, onBack: () -> Unit, bottomInset: Dp, onOpenEqualizer: () -> Unit) {
    val s = vm.settings
    val dataSaver by s.dataSaver.collectAsStateWithLifecycle()
    val saveLow by s.saveLow.collectAsStateWithLifecycle()
    val sameLoudness by s.sameLoudness.collectAsStateWithLifecycle()
    val skipSilence by s.skipSilence.collectAsStateWithLifecycle()
    val smartTrim by s.smartTrim.collectAsStateWithLifecycle()
    val jioSaavn by s.jioSaavn.collectAsStateWithLifecycle()
    val monochrome by s.monochrome.collectAsStateWithLifecycle()
    val fade by s.fadeSeconds.collectAsStateWithLifecycle()
    val prefetch by s.prefetch.collectAsStateWithLifecycle()
    val plan by s.qualityPlan.collectAsStateWithLifecycle()
    val request by output.request.collectAsStateWithLifecycle()
    val transition by s.transition.collectAsStateWithLifecycle()
    val mono by s.mono.collectAsStateWithLifecycle()
    val spatialOn by s.spatialOn.collectAsStateWithLifecycle()
    val eqOn by s.eqOn.collectAsStateWithLifecycle()
    val eqPreset by s.eqPreset.collectAsStateWithLifecycle()
    val tune by s.tune.collectAsStateWithLifecycle()
    val queueEnd by s.queueEnd.collectAsStateWithLifecycle()
    val otherAudio by s.otherAudio.collectAsStateWithLifecycle()
    val onOpen by s.onOpen.collectAsStateWithLifecycle()
    val onBluetooth by s.onBluetooth.collectAsStateWithLifecycle()
    val onClose by s.onClose.collectAsStateWithLifecycle()
    val shuffleOrder by s.shuffleOrder.collectAsStateWithLifecycle()
    val hifiWifi by s.hifiWifi.collectAsStateWithLifecycle()
    val hifiMobile by s.hifiMobile.collectAsStateWithLifecycle()
    val loudnessLevel by s.loudnessLevel.collectAsStateWithLifecycle()
    val loudnessSpeaker by s.loudnessSpeaker.collectAsStateWithLifecycle()
    val preferUsb by s.preferUsb.collectAsStateWithLifecycle()
    val precision by s.precision.collectAsStateWithLifecycle()
    val fullscreenVolume by s.fullscreenVolume.collectAsStateWithLifecycle()
    Page("Sound & playback", onBack, bottomInset) {
        OutputSettings(output)
        Group("Quality") {
            Item("Quality", "Used for every song. Your own picks switch this to Custom.", below = true) {
                Segments(com.utako.app.data.QualityPlan.entries.map { it.label }, plan.ordinal, Modifier.fillMaxWidth(), fill = true) {
                    s.setQualityPlan(com.utako.app.data.QualityPlan.entries[it])
                }
            }
            Text(plan.note, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SwitchItem("Hi-Fi on Wi-Fi", "Highest quality when on Wi-Fi.", hifiWifi, s::setHifiWifi)
            SwitchItem("Hi-Fi on mobile data", "Highest quality on mobile data too.", hifiMobile, s::setHifiMobile)
            SwitchItem("Data saver", "Lower quality on mobile data. Wi-Fi stays high.", dataSaver, s::setDataSaver)
            SwitchItem("Lossless (Monochrome)", "FLAC, 5–10× the data. Unofficial, can stop working any day.", monochrome, vm::setMonochrome)
            SwitchItem("JioSaavn 320 kbps", "Unofficial, may not work outside India.", jioSaavn, vm::setJioSaavn)
            Item("Save quality", "Songs you save to the phone", below = true) {
                Segments(listOf("High", "Low"), if (saveLow) 1 else 0, Modifier.fillMaxWidth(), fill = true) { s.setSaveLow(it == 1) }
            }
        }
        Group("While it plays") {
            if (request.mode != com.utako.app.player.OutputMode.System) {
                Item("Crossfade", "Switch to Android AudioTrack to overlap songs. Your settings are saved.")
            } else Item("Crossfade", "Songs overlap, on the beat when they can.", below = true) {
                Segments(FADES.map { if (it == 0) "Off" else "$it s" }, FADES.indexOf(fade).coerceAtLeast(0), Modifier.fillMaxWidth(), fill = true) { s.setFadeSeconds(FADES[it]) }
            }
            if (fade > 0 && request.mode == com.utako.app.player.OutputMode.System) Item("Transition", "How one song runs into the next. Auto picks for each pair.", below = true) {
                Segments(com.utako.app.player.TransitionStyle.entries.map { it.label.substringBefore(' ') }, transition, Modifier.fillMaxWidth(), fill = true) { s.setTransition(it) }
            }
            SwitchItem("A song already waiting", "The next songs are prepared ahead so they start at once.", prefetch, s::setPrefetch)
            Item("Shuffle order", "How songs are picked when shuffling.", below = true) {
                Segments(com.utako.app.data.ShuffleOrder.entries.map { it.label }, shuffleOrder.ordinal, Modifier.fillMaxWidth(), fill = true) { s.setShuffleOrder(com.utako.app.data.ShuffleOrder.entries[it]) }
            }
        }
        Group("Sound out") {
            SwitchItem("Same loudness for every song", "Quiet songs up, loud ones down.", sameLoudness, s::setSameLoudness)
            Item("Song loudness", "How much loudness is levelled.", below = true) {
                Segments(listOf("Off", "Light", "Normal", "Strong"), loudnessLevel, Modifier.fillMaxWidth(), fill = true) { s.setLoudnessLevel(it) }
            }
            SwitchItem("Level on the phone speaker too", "Also level when playing through the speaker.", loudnessSpeaker, s::setLoudnessSpeaker)
            SwitchItem("Prefer a USB DAC", "Used as soon as it's plugged in.", preferUsb, s::setPreferUsb)
            SwitchItem("Precision", "Bit-perfect output when the DAC supports it.", precision, s::setPrecision)
            SwitchItem("Skip silence", "Jumps over long silences.", skipSilence, s::setSkipSilence)
            if (skipSilence) SilenceControls(s)
            SwitchItem("Smart trim", "Skips talking at the start and end of music videos.", smartTrim, s::setSmartTrim)
        }
        Group("Headphones") {
            SwitchItem("Mono audio", "Left and right mixed into one. For one earbud or hearing in one ear.", mono, s::setMono)
            SwitchItem("Spatial audio", "For headphones: a little of each side reaches the other ear, like speakers.", spatialOn, s::setSpatialOn)
            if (spatialOn) SpatialControls(s)
            Item("Equalizer & tuning", onClick = onOpenEqualizer) {
                androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                    Text(if (eqOn) eqPreset ?: "Custom" else if (!tune.neutral) "Tuning" else "Off", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Chevron()
                }
            }
        }
        Group("Music starts") {
            Item("When the app opens", "What the player does when you open Utako again.", below = true) {
                Segments(com.utako.app.data.OnOpenAction.entries.map { it.label }, onOpen.ordinal, Modifier.fillMaxWidth(), fill = true) { s.setOnOpen(com.utako.app.data.OnOpenAction.entries[it]) }
            }
            Item("When Bluetooth connects", "What happens when headphones connect.", below = true) {
                Segments(com.utako.app.data.OnBluetoothAction.entries.map { it.label }, onBluetooth.ordinal, Modifier.fillMaxWidth(), fill = true) { s.setOnBluetooth(com.utako.app.data.OnBluetoothAction.entries[it]) }
            }
        }
        Group("Music stops") {
            Item("When the queue ends", "What happens when all songs have finished.", below = true) {
                Segments(com.utako.app.data.QueueEndAction.entries.map { it.label }, queueEnd.ordinal, Modifier.fillMaxWidth(), fill = true) { s.setQueueEnd(com.utako.app.data.QueueEndAction.entries[it]) }
            }
            Item("When another app plays sound", "Headphones in, another app takes over.", below = true) {
                Segments(com.utako.app.data.OtherAudioAction.entries.map { it.label }, otherAudio.ordinal, Modifier.fillMaxWidth(), fill = true) { s.setOtherAudio(com.utako.app.data.OtherAudioAction.entries[it]) }
            }
            SwitchItem("In full screen", "Lower the volume in full screen.", fullscreenVolume, s::setFullscreenVolume)
            Item("When the app is closed", "What happens when you swipe Utako away.", below = true) {
                Segments(com.utako.app.data.OnCloseAction.entries.map { it.label }, onClose.ordinal, Modifier.fillMaxWidth(), fill = true) { s.setOnClose(com.utako.app.data.OnCloseAction.entries[it]) }
            }
        }
    }
}

@Composable
fun LookSettings(vm: SettingsViewModel, onBack: () -> Unit, bottomInset: Dp) {
    AppearancePage(vm.settings, onBack, bottomInset)
}

@Composable
fun PhoneSettings(vm: SettingsViewModel, onBack: () -> Unit, bottomInset: Dp) {
    val hideNonMusic by vm.settings.hideNonMusic.collectAsStateWithLifecycle()
    Page("Music on your phone", onBack, bottomInset) {
        Group("") { SwitchItem("Hide non-music audio", "Clips under 30 seconds, voice notes, recordings, system sounds.", hideNonMusic, vm.settings::setHideNonMusic) }
    }
}

@Composable
fun LyricsSettings(vm: SettingsViewModel, onBack: () -> Unit, bottomInset: Dp) {
    val lyricsOff by vm.settings.lyricsOff.collectAsStateWithLifecycle()
    val size by vm.settings.lyricsSize.collectAsStateWithLifecycle()
    val spacing by vm.settings.lyricsSpacing.collectAsStateWithLifecycle()
    val follow by vm.settings.lyricsFollow.collectAsStateWithLifecycle()
    val soften by vm.settings.lyricsSoften.collectAsStateWithLifecycle()
    val tapSeek by vm.settings.lyricsTapSeek.collectAsStateWithLifecycle()
    val style by vm.settings.lyricsStyle.collectAsStateWithLifecycle()
    Page("Lyrics", onBack, bottomInset) {
        LyricsPreview(size, spacing, follow, soften, style)
        Group("Tampilan lirik") {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                AppearanceDropdown("Gaya lirik", LyricsStyle.entries.map { it.label }, style.ordinal) {
                    vm.settings.setLyricsStyle(LyricsStyle.entries[it])
                }
            }
            Item("Ukuran huruf", "$size sp", below = true) {
                Slider(size.toFloat(), { vm.settings.setLyricsSize(it.toInt()) }, valueRange = 18f..36f, steps = 17,
                    modifier = Modifier.semantics { contentDescription = "Lyrics letter size" })
            }
            Item("Jarak baris", "$spacing dp", below = true) {
                Slider(spacing.toFloat(), { vm.settings.setLyricsSpacing(it.toInt()) }, valueRange = 4f..32f, steps = 27,
                    modifier = Modifier.semantics { contentDescription = "Lyrics line spacing" })
            }
            SwitchItem("Ikuti baris yang dinyanyikan", "Off: the lyrics stay where you scrolled them.", follow, vm.settings::setLyricsFollow)
            SwitchItem("Baris lain dibuat samar", "Soften the other lines while the song plays.", soften, vm.settings::setLyricsSoften)
            SwitchItem("Ketuk baris untuk putar dari situ", "Tap a timed line to play from there.", tapSeek, vm.settings::setLyricsTapSeek)
        }
        Group("Outside the lyrics screen") {
            LockScreenLyricsSettings(vm.settings)
        }
        Group("Sources") {
            Lyrics.SOURCES.forEach { name ->
                val on = name !in lyricsOff
                SwitchItem(
                    name, when (name) {
                        Lyrics.BETTER_LYRICS -> "Word by word."
                        Lyrics.LRC_RED -> "Word by word."
                        Lyrics.PORTATO -> "Word by word, a big catalogue."
                        Lyrics.SIMPMUSIC -> "Word by word, written by listeners. From SimpMusic Lyrics."
                        Lyrics.NETEASE -> "Word by word, from NetEase Cloud Music. Unofficial, may stop working."
                        Lyrics.DEEZER -> "Word by word, from Deezer. Unofficial, may stop working."
                        Lyrics.UNISON -> "Written by listeners."
                        Lyrics.KUGOU -> "Word by word, from KuGou. Unofficial, may stop working."
                        else -> "Line by line, the last choice."
                    }, on,
                ) { vm.settings.setLyricsSource(name, it) }
            }
        }
    }
}
@Composable
fun StreakSettings(vm: SettingsViewModel, onBack: () -> Unit, bottomInset: Dp) {
    val showOnHome by vm.settings.showStreakOnHome.collectAsStateWithLifecycle()
    Page("Streak", onBack, bottomInset) {
        Group("Streak") {
            Box(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                AppearanceDropdown("Tampilkan streak", listOf("Di Beranda", "Sembunyi"), if (showOnHome) 0 else 1) {
                    vm.settings.setShowStreakOnHome(it == 0)
                }
            }
            Text(
                "Streak menyala kalau kamu memutar musik setiap hari.",
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun PerfSettings(vm: SettingsViewModel, onBack: () -> Unit, bottomInset: Dp) {
    val s = vm.settings
    val mode by s.performanceMode.collectAsStateWithLifecycle()
    val glass by s.liquidGlass.collectAsStateWithLifecycle()
    val lens by s.glassLens.collectAsStateWithLifecycle()
    val blur by s.glassBlur.collectAsStateWithLifecycle()
    val lyricBlur by s.lockLyricsBlur.collectAsStateWithLifecycle()
    val covers by s.movingCovers.collectAsStateWithLifecycle()
    val refresh by s.highRefresh.collectAsStateWithLifecycle()
    val pictures by s.picturesHq.collectAsStateWithLifecycle()
    val prepare by s.prepareScreens.collectAsStateWithLifecycle()
    val video by s.videoQuality.collectAsStateWithLifecycle()
    Page("Performa", onBack, bottomInset) {
        Group("Mode") {
            Item("Performance mode", "Lighter effects on slower phones.", below = true) {
                Segments(com.utako.app.data.PerformanceMode.entries.map { it.label }, mode.ordinal, Modifier.fillMaxWidth(), fill = true) {
                    s.setPerformanceMode(com.utako.app.data.PerformanceMode.entries[it])
                }
            }
            Text(mode.note, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Group("Details") {
            SwitchItem("Frosted glass", "Softer blur behind glass surfaces. Off keeps tinted surfaces.", glass && blur != com.utako.app.data.EffectLevel.OFF,
                { s.setLiquidGlass(!glass); s.setGlassBlur(com.utako.app.data.EffectLevel.OFF) })
            SwitchItem("Glass lens", "Glossy rim and highlights on glass surfaces.", lens, s::setGlassLens)
            SwitchItem("Blur lyric lines", "Soft cover background and out-of-focus lines while reading.", lyricBlur, s::setLockLyricsBlur)
            SwitchItem("Moving covers", "Covers slide and animate while songs change.", covers, s::setMovingCovers)
            SwitchItem("High refresh rate", "90 or 120 Hz when the screen lets it.", refresh, s::setHighRefresh)
            SwitchItem("Picture quality", "Covers load sharper on slower connections.", pictures, s::setPicturesHq)
            SwitchItem("Load screens early", "The player and lyrics open faster.", prepare, s::setPrepareScreens)
            Item("Shared video quality", "Quality of shared video cards.", below = true) {
                Segments(listOf("720p", "1080p"), if (video >= 1080) 1 else 0, Modifier.fillMaxWidth(), fill = true) {
                    s.setVideoQuality(if (it == 0) 720 else 1080)
                }
            }
        }
    }
}

@Composable
fun HistorySettings(vm: SettingsViewModel, onBack: () -> Unit, bottomInset: Dp) {
    val searches by vm.recentSearches.list.collectAsStateWithLifecycle()
    var confirm by remember(vm) { mutableStateOf(false) }
    Page("History", onBack, bottomInset) {
        Group("") {
            Item("Clear recent searches", if (searches.isEmpty()) "Nothing to clear" else "${searches.size} saved", onClick = vm::clearSearches)
            Item("Clear listening history", "Empties Recently played, Most played and Taste", danger = true, onClick = { confirm = true })
        }
    }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Clear listening history?") },
        text = { Text("Recently played and Most played on this device start empty. While signed in, listening history, streak recoveries and recap are also cleared for this account on all synced devices. Saved songs and playlists stay.") },
        confirmButton = { TextButton({ vm.clearHistory(); confirm = false }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Clear") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Keep it") } },
    )
}

@Composable
fun AboutSettings(updates: com.utako.app.data.Updates, errorLog: com.utako.app.data.ErrorLog, onBack: () -> Unit, bottomInset: Dp) {
    val update by updates.state.collectAsStateWithLifecycle()
    val checking by updates.checking.collectAsStateWithLifecycle()
    val checked by updates.lastChecked.collectAsStateWithLifecycle()
    val newer = when (val u = update) {
        is UpdateState.Available -> u.release; is UpdateState.Failed -> u.release; is UpdateState.Ready -> u.release
        is UpdateState.Downloading -> u.release; UpdateState.None -> null
    }
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    Page("Tentang", onBack, bottomInset) {
        Group("") {
            androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(20.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(20.dp),
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.utako.app.R.drawable.utako_mark), null,
                    Modifier.size(64.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
                androidx.compose.foundation.layout.Column {
                    Text("Utako", style = MaterialTheme.typography.headlineLarge)
                    Text("${BuildConfig.VERSION_NAME} · Android", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Group("") {
            Item("Periksa pembaruan",
                when {
                    checking -> "Sedang memeriksa…"
                    checked == 0L -> "Belum pernah diperiksa"
                    update == UpdateState.None -> "Versi terbaru · diperiksa ${checkedText(checked)}"
                    else -> "Terakhir diperiksa ${checkedText(checked)}"
                },
                onClick = updates::check,
            )
        }
        AboutHero()
        Group("Media sosial") {
            SocialRow("Telegram", "@ryuzinetshh")
            SocialRow("TikTok", "@dappxml29")
        }
        Button(
            onClick = { runCatching { links.openUri("https://tako.id/nekosupply") } },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 20.dp).fillMaxWidth().heightIn(min = 56.dp),
        ) { Text("Traktir kopi") }
        ErrorLogGroup(errorLog)
    }
}

/** Big hero with the developer's name and a small avatar in the corner, like Auralys. */
@Composable
private fun AboutHero() {
    val scheme = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.Box(
        Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().heightIn(min = 340.dp)
            .then(
                if (com.utako.app.ui.theme.LocalNeoStyle.current) Modifier.neoPanel(scheme.surfaceContainerHigh, com.utako.app.ui.theme.uiShape(22.dp))
                else Modifier.clip(com.utako.app.ui.theme.uiShape(22.dp)).background(scheme.surfaceContainerHigh),
            ),
    ) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.utako.app.R.drawable.name_photo), null,
            Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        )
        androidx.compose.foundation.layout.Box(
            Modifier.matchParentSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Black.copy(alpha = .78f)),
                    startY = 220f,
                ),
            ),
        )
        androidx.compose.foundation.layout.Column(Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(20.dp)) {
            Text("DAPZ.DEV", style = MaterialTheme.typography.headlineLarge, color = androidx.compose.ui.graphics.Color.White)
            Text("Pembuat", style = MaterialTheme.typography.bodyMedium, color = androidx.compose.ui.graphics.Color.White.copy(alpha = .72f))
        }
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.utako.app.R.drawable.utako_mark), "Utako",
            Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(20.dp).size(72.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
    }
}

/** One social row: name and handle. Tapping opens the link. */
@Composable
private fun SocialRow(name: String, handle: String) {
    val links = androidx.compose.ui.platform.LocalUriHandler.current
    val url = when (name) {
        "Telegram" -> "https://t.me/${handle.removePrefix("@")}"
        "TikTok" -> "https://www.tiktok.com/${handle}"
        else -> return
    }
    Item(name, handle, onClick = { runCatching { links.openUri(url) } }) { Chevron() }
}

/** The maker card: a photo with the name on it, the way the reference About page has one. */
@Composable
private fun DeveloperHero() {
    val scheme = MaterialTheme.colorScheme
    val paper = com.utako.app.ui.theme.LocalPaperStyle.current
    val shape = if (paper) androidx.compose.foundation.shape.RoundedCornerShape(0.dp) else com.utako.app.ui.theme.uiShape(22.dp)
    androidx.compose.foundation.layout.Box(
        Modifier.padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().heightIn(min = 300.dp)
            .then(
                if (com.utako.app.ui.theme.LocalNeoStyle.current) Modifier.neoPanel(scheme.surfaceContainerHigh, shape)
                else Modifier.clip(shape).background(scheme.surfaceContainerHigh),
            ),
    ) {
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(com.utako.app.R.drawable.name_photo), null,
            Modifier.matchParentSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop,
        )
        androidx.compose.foundation.layout.Box(
            Modifier.matchParentSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(androidx.compose.ui.graphics.Color.Transparent, androidx.compose.ui.graphics.Color.Black.copy(alpha = .78f)),
                    startY = 200f,
                ),
            ),
        )
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.utako.app.R.drawable.utako_mark), "Utako",
            Modifier.align(androidx.compose.ui.Alignment.BottomEnd).padding(20.dp).size(72.dp), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        androidx.compose.foundation.layout.Column(Modifier.align(androidx.compose.ui.Alignment.BottomStart).padding(18.dp)) {
            Text("Nakooo. (Ako)", style = MaterialTheme.typography.headlineSmall, color = androidx.compose.ui.graphics.Color.White)
            Text("Developer", style = MaterialTheme.typography.bodyMedium, color = androidx.compose.ui.graphics.Color.White.copy(alpha = .72f))
        }
    }
}


/** Copies what went wrong lately, for a bug report. Nothing leaves the phone unless the person pastes it somewhere. */
@Composable
internal fun ErrorLogGroup(errorLog: com.utako.app.data.ErrorLog) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var empty by remember { mutableStateOf(errorLog.text().isEmpty()) }
    Group("Problems") {
        Item(
            "Copy error log",
            if (empty) "Nothing went wrong lately." else "What went wrong lately, with your app and Android version, to paste into a bug report. It stays on this phone.",
            onClick = {
                val system = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}"
                val clip = android.content.ClipData.newPlainText("Utako error log", errorLog.report(BuildConfig.VERSION_NAME, BuildConfig.NEWPIPE_VERSION, system))
                context.getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(clip)
                // Android 13 and newer show their own note when something is copied
                if (android.os.Build.VERSION.SDK_INT < 33) android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
            },
        )
        if (!empty) Item("Clear error log", onClick = { errorLog.clear(); empty = true })
    }
}

@Composable
fun ChangeLogSettings(updates: com.utako.app.data.Updates, onBack: () -> Unit, bottomInset: Dp) {
    val log by updates.log.collectAsStateWithLifecycle()
    val failed by updates.logFailed.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(Unit) { updates.loadLog() }
    val scheme = MaterialTheme.colorScheme
    Page("Change log", onBack, bottomInset) {
        if (failed) Text(
            if (log.isEmpty()) "Couldn't load the change log. Try again when you're online." else "Couldn't load, showing the last list.",
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant,
        ) else if (log.isEmpty()) Text("Loading…", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        log.forEach { e ->
            val mine = e.version == BuildConfig.VERSION_NAME
            Group("") {
                androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
                    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                        Text("Version ${e.version}", style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
                        if (mine) Text("You have this", style = MaterialTheme.typography.labelMedium, color = scheme.primary)
                    }
                    logDate(e.date)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant) }
                    val notes = com.utako.app.data.plainNotes(e.notes)
                    if (notes.isNotEmpty()) Text(notes, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
                }
            }
        }
    }
}

/** "14 Nov 2026" from GitHub's "2026-11-14T09:12:00Z"; null when there is no date. */
private fun logDate(iso: String): String? = runCatching {
    java.time.LocalDate.parse(iso.take(10)).format(java.time.format.DateTimeFormatter.ofPattern("d MMM yyyy"))
}.getOrNull()

/** A small preview of the lyrics look, like Auvalys shows at the top of its lyrics page. */
@Composable
private fun LyricsPreview(size: Int, spacing: Int, follow: Boolean, soften: Boolean, style: LyricsStyle) {
    val scheme = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy((spacing / 2).dp),
    ) {
        val lines = listOf("And all my bones are filled with water", "And I can't swim, I can't fly", "But I can breathe underwater", "And I can swim in the sky")
        lines.forEachIndexed { i, line ->
            val alpha = when {
                i == 1 -> 1f
                soften -> .45f
                else -> .7f
            }
            if (style == LyricsStyle.CHAT) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (i % 2 == 0) Arrangement.Start else Arrangement.End) {
                    Text(
                        line, Modifier.clip(RoundedCornerShape(14.dp))
                            .background(scheme.surfaceContainerHigh.copy(alpha = if (i == 1) 1f else .6f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = (size * .55f).sp, color = scheme.onSurface.copy(alpha = alpha)),
                        maxLines = 1,
                    )
                }
            } else Text(
                line,
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = size.sp, color = scheme.onSurface.copy(alpha = alpha)),
                maxLines = 1,
            )
        }
        if (!follow) Text("Tidak mengikuti", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
    }
}
