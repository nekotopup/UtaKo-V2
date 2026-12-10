package com.utako.desktop

import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test

class DesktopAudioTest {
    @Test fun exclusiveOptionsAreWindowsOnlyAndDoNotPinFormat() {
        val output = DesktopAudio(true, "wasapi/dac")
        val extra = listOf("--ao=null", "--audio-samplerate=48000", "--audio-format=s16", "--volume=100")
        assertEquals(extra, output.args(extra, false))
        val args = output.args(extra, true)
        assertTrue("--ao=wasapi" in args)
        assertTrue("--audio-device=wasapi/dac" in args)
        assertTrue("--audio-exclusive=yes" in args)
        assertTrue("--audio-fallback-to-null=no" in args)
        assertTrue("--gapless-audio=no" in args)
        assertTrue("--volume=20" in args)
        assertFalse(args.any { it.startsWith("--audio-samplerate=") || it.startsWith("--audio-format=") })
        assertFalse(DesktopAudio().exclusiveOn(true))
        assertFalse(output.exclusiveOn(false))
    }

    @Test fun onlyRealWasapiDevicesAreOffered() {
        val devices = wasapiDevices(JSONArray("""[{"name":"auto"},{"name":"wasapi/dac","description":"USB DAC"},{"name":"wasapi/dac"},{"name":"alsa/device"}]"""))
        assertEquals(listOf("auto", "wasapi/dac"), devices.map { it.name })
        assertEquals("USB DAC", devices.last().description)
    }

    @Test fun formatProbeIsNotProofOfExclusiveOutput() {
        val evidence = WasapiEvidence()
        evidence.log("ao/wasapi", "Accepted as s32 @ 96000hz (exclusive)")
        assertNull(evidence.exclusive)
        evidence.log("ao/wasapi", "Init wasapi done")
        assertEquals(true, evidence.exclusive)
        evidence.log("ao/wasapi", "Uninit wasapi")
        assertNull(evidence.exclusive)
        evidence.log("ao/wasapi", "Init wasapi done")
        assertNull(evidence.exclusive)
        evidence.log("ao/wasapi", "Accepted as float @ 48000hz (shared)")
        evidence.log("ao/wasapi", "Init wasapi done")
        assertEquals(false, evidence.exclusive)
    }

    @Test fun bypassAndBitPerfectAreDifferentClaims() {
        val sound = MpvSound(ao = "wasapi", sent = AudioFormat(96000, "s32", 2), exclusiveRequested = true, exclusiveActual = true)
        assertTrue(soundPathVerdict(sound, PathSettings(), null).contains("samples not verified"))
        assertEquals("No, software volume is changed", soundPathVerdict(sound.copy(volumePercent = 20f), PathSettings(), null))
        assertTrue(soundPathVerdict(sound.copy(exclusiveActual = null), PathSettings(), null).contains("not confirmed"))
        assertFalse(soundPathGroups(sound, PathSettings(fadeSeconds = 5), null)[1].rows.any { it.title == "Fade between songs" })
    }
}
