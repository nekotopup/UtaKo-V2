package com.utako.app.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UsbDacTest {
    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    private val config = bytes(9, 2, 0, 0, 1, 1, 0, 128, 50)
    private val uac1 = config + bytes(
        9, 4, 1, 0, 0, 1, 2, 0, 0,
        9, 4, 1, 1, 1, 1, 2, 0, 0,
        7, 36, 1, 1, 1, 1, 0,
        14, 36, 2, 1, 2, 2, 16, 2, 68, 172, 0, 128, 187, 0,
    )
    private val adaptive = bytes(9, 5, 1, 9, 192, 0, 1, 0, 0, 7, 37, 1, 1, 0, 0, 0)

    @Test fun `select a complete alternate setting matching PCM, rate and packet size`() {
        val expected = UsbFormat(1, 1, 1, 192, 1000, 0, 0, true, null)
        assertEquals(expected, usbFormat(uac1 + adaptive, 2, 44100, 2))
        assertEquals(expected, usbFormat(uac1 + adaptive, 2, 48000, 2))
        assertNull(usbFormat(uac1 + adaptive, 2, 96000, 2))
        assertNull(usbFormat(uac1 + adaptive, 2, 48000, 1))
        assertNull(usbFormat(uac1 + adaptive.clone().apply { this[4] = 100 }, 2, 48000, 2))
        assertNull(usbFormat(uac1 + adaptive.clone().apply { this[3] = 2 }, 2, 48000, 2))
        assertNull(usbFormat(uac1 + adaptive + config, 2, 48000, 2))
    }

    @Test fun `reject partial USB descriptors and asynchronous output without feedback`() {
        val full = uac1 + adaptive
        for (length in full.indices) assertNull(usbFormat(full.copyOf(length), 2, 48000, 2))
        assertNull(usbFormat(full + bytes(0, 4), 2, 48000, 2))
        assertNull(usbFormat(uac1 + adaptive.clone().apply { this[3] = 5 }, 2, 48000, 2))
    }

    @Test fun `UAC2 resolves the streaming terminal clock and explicit high speed feedback`() {
        val raw = config + bytes(
            9, 4, 1, 0, 0, 1, 1, 32, 0,
            17, 36, 2, 5, 1, 1, 0, 7, 2, 3, 0, 0, 0, 0, 0, 0, 0,
            9, 4, 2, 1, 2, 1, 2, 32, 0,
            16, 36, 1, 5, 0, 1, 1, 0, 0, 0, 2, 3, 0, 0, 0, 0,
            6, 36, 2, 1, 2, 16,
            7, 5, 2, 5, 28, 0, 1,
            7, 5, 129, 17, 4, 0, 4,
        )
        assertEquals(UsbFormat(2, 1, 2, 28, 8000, 129, 4, false, 0x0701), usbFormat(raw, 3, 48000, 2))
        assertNull(usbFormat(raw.clone().apply { this[config.size + 9 + 7] = 0 }, 3, 48000, 2))
        assertNull(usbFormat(raw, 2, 48000, 2))
    }
}
