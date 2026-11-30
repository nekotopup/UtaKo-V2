package com.utako.app.listentogether

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WireTest {
    @Test fun literalClientFramesMatchProtobufFixture() {
        val capabilities = Wire.Writer().bool(1, true).string(3, "utako-v2").result()
        assertArrayEquals(byteArrayOf(0x08, 0x01, 0x1a, 0x08, 0x75, 0x74, 0x61, 0x6b, 0x6f, 0x2d, 0x76, 0x32), capabilities)
        val capFrame = Wire.encodeEnvelope("client_capabilities", capabilities)
        val (capType, capPayload, compressed) = Wire.envelope(capFrame)
        assertEquals("client_capabilities", capType)
        assertArrayEquals(capabilities, capPayload)
        assertEquals(false, compressed)

        val create = Wire.Writer().string(1, "A").result()
        assertArrayEquals(byteArrayOf(0x0a, 0x01, 0x41), create)
        val join = Wire.Writer().string(1, "ABCDEFGH").string(2, "A").result()
        assertArrayEquals(byteArrayOf(0x0a, 0x08, 0x41, 0x42, 0x43, 0x44, 0x45, 0x46, 0x47, 0x48, 0x12, 0x01, 0x41), join)
    }

    @Test fun nestedMessagesAndWireTypesRoundTrip() {
        val payload = Wire.Writer().string(1, "create_room").message(2) { string(1, "name"); varintField(2, 4) }.float(3, .5f).result()
        val decoded = Wire.parse(payload)
        assertEquals("create_room", Wire.str(decoded, 1))
        val nested = Wire.nested(decoded, 2)!!
        assertEquals("name", Wire.str(nested, 1))
        assertEquals(4L, Wire.num(nested, 2))
        assertEquals(.5f, Wire.float(decoded, 3), 0f)
    }

    @Test fun rejectsOversizedMalformedAndWrongWireFields() {
        assertThrows(IllegalArgumentException::class.java) { Wire.envelope(ByteArray(256 * 1024 + 1)) }
        assertThrows(IllegalArgumentException::class.java) { Wire.parse(byteArrayOf(0x0A, 0x7F)) }
        assertThrows(IllegalStateException::class.java) { Wire.parse(byteArrayOf(0x0B)) }
        assertThrows(IllegalArgumentException::class.java) { Wire.parse(byteArrayOf(0x08, 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x02)) }
        assertEquals("", Wire.str(emptyList(), 1))
        assertThrows(IllegalArgumentException::class.java) { Wire.str(Wire.parse(byteArrayOf(0x08, 0x01)), 1) }
        assertThrows(IllegalArgumentException::class.java) { Wire.float(Wire.parse(byteArrayOf(0x08, 0x01)), 1) }
        assertThrows(IllegalArgumentException::class.java) { Wire.repeated(Wire.parse(byteArrayOf(0x08, 0x01)), 1) }
    }
}
