package com.utako.desktop

import com.utako.app.data.MemoryPrefs
import org.junit.Assert.*
import org.junit.Test

class DesktopAudioTest {
    @Test fun sharedEnginesUseDifferentOpenAlDriversAndPreserveTheSelectedDevice() {
        val prefs = MemoryPrefs()
        val extra = listOf("--ao=wasapi", "--audio-exclusive=yes", "--audio-device=old")
        val dac = "Headphones (External USB Audio DAC)"
        for (engine in listOf(WindowsEngine.DirectSound, WindowsEngine.WinMM)) {
            val output = DesktopAudio(engine, dac)
            DesktopAudioPrefs(prefs).set(output)
            assertEquals(output, DesktopAudioPrefs(prefs).value.value)
            assertEquals(extra, output.args(extra, false))
            assertEquals(listOf("--ao=null"), output.args(listOf("--ao=null"), true))
            val args = output.args(extra, true)
            assertTrue("--ao=openal" in args)
            assertFalse(args.any { it in extra })
            assertTrue("--audio-device=openal/${if (engine == WindowsEngine.WinMM) dac.take(31) else dac}" in args)
        }
        assertEquals(listOf("dsound", "winmm", null, null), WindowsEngine.entries.map { it.driver })
    }

    @Test fun offUsesSystemOutputWithoutMutingOrCustomDevice() {
        val prefs = MemoryPrefs()
        val output = DesktopAudio(WindowsEngine.Off)
        DesktopAudioPrefs(prefs).set(output)
        assertEquals(output, DesktopAudioPrefs(prefs).value.value)
        val args = output.args(listOf("--ao=openal", "--audio-device=old", "--audio-exclusive=yes", "--volume=70"), true)
        assertEquals(listOf("--volume=70", "--audio-fallback-to-null=no", "--audio-device=auto"), args)
        assertNull(output.engine.driver)
        assertTrue(output.engine.devices().isEmpty())
        val sound = MpvSound(ao = "wasapi", sent = AudioFormat(48000, "float", 2), output = output)
        assertTrue(sound.windowsStatus.startsWith("System default · wasapi"))
        assertFalse(sound.direct)
    }

    @Test fun directOutputNeedsADriverConfirmationAndDisablesOverlap() {
        val output = DesktopAudio(WindowsEngine.KernelStreaming, "USB DAC")
        assertTrue(runCatching { output.args(emptyList(), true) }.isFailure)
        val args = output.args(emptyList(), true, "pipe")
        assertTrue(args.containsAll(listOf("--ao=pcm", "--ao-pcm-file=pipe", "--audio-format=float", "--volume=5")))
        val pending = MpvSound(ao = "pcm", sent = AudioFormat(96000, "float", 2), output = output)
        assertFalse(pending.windowsStatus.contains("active"))
        val active = pending.copy(kernelRate = 96000)
        assertTrue(active.windowsStatus.contains("96 kHz"))
        assertFalse(soundPathGroups(active, PathSettings(fadeSeconds = 5), null)[1].rows.any { it.title == "Fade between songs" })
        assertTrue(soundPathVerdict(active, PathSettings(), null).contains("Not guaranteed"))
        assertEquals("No, software volume is changed", soundPathVerdict(active.copy(volumePercent = 5f), PathSettings(), null))
    }
}
