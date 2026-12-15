package com.utako.app.player

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import java.io.Closeable

internal fun UsbDevice.audioInterfaces() = (0 until interfaceCount).map(::getInterface).filter {
    it.interfaceClass == 1 && it.interfaceSubclass == 2 && it.alternateSetting > 0 &&
        (0 until it.endpointCount).any { i -> it.getEndpoint(i).let { ep -> ep.direction == 0 && ep.type == 1 } }
}

internal data class UsbFormat(
    val id: Int, val alternate: Int, val address: Int, val maxBytes: Int, val packetsPerSecond: Int,
    val feedback: Int, val feedbackBytes: Int, val setRate: Boolean, val clock: Int?,
)

/** Walk descriptors within a single configuration, keeping each alternate setting separate. */
internal fun usbFormat(raw: ByteArray, speed: Int, rate: Int, channels: Int): UsbFormat? {
    if (channels !in 1..2 || rate !in 8000..384000) return null
    val descriptors = mutableListOf<List<Int>>()
    var offset = 0
    while (offset < raw.size) {
        val size = raw[offset].toInt() and 255
        if (size < 2 || size > raw.size - offset) return null
        descriptors += List(size) { raw[offset + it].toInt() and 255 }
        offset += size
    }
    if (descriptors.count { it[1] == 2 } != 1) return null
    val ticks = when (speed) {
        2 -> 1000 // full speed
        3, 5, 6 -> 8000 // high speed or faster
        // Older kernels lack USBDEVFS_GET_SPEED. USB 1.x audio can only be full speed.
        else -> if (descriptors.firstOrNull { it[1] == 1 }?.getOrNull(3) == 1) 1000 else return null
    }
    fun List<Int>.number(start: Int, size: Int) = (0 until size).sumOf { this[start + it] shl (it * 8) }
    val clocks = mutableMapOf<Int, Int>()
    for ((index, intf) in descriptors.withIndex()) {
        if (intf[1] != 4 || intf.size < 9 || intf[5] != 1) continue
        val parts = descriptors.subList(index + 1, descriptors.size).takeWhile { it[1] != 4 }
        val uac2 = intf[7] == 0x20
        if (intf[6] == 1) clocks.clear() // Terminal IDs are local to one audio function.
        if (uac2 && intf[6] == 1 && intf[3] == 0) {
            for (d in parts) if (d[1] == 0x24 && d.size >= 17 && d[2] == 2 && d.number(4, 2) == 0x0101 && d[7] != 0) {
                clocks[d[3]] = (d[7] shl 8) or intf[2]
            }
        }
        if (intf[6] != 2 || intf[3] == 0 || (!uac2 && intf[7] != 0)) continue
        val general = parts.firstOrNull { it[1] == 0x24 && it.getOrNull(2) == 1 } ?: continue
        val format = parts.firstOrNull { it[1] == 0x24 && it.getOrNull(2) == 2 } ?: continue
        if (format.getOrNull(3) != 1) continue // Type I PCM
        val clock = if (uac2) {
            if (general.size < 16 || general[5] != 1 || general.number(6, 4) != 1 || general[10] != channels ||
                format.size < 6 || format[4] != 2 || format[5] != 16) continue
            clocks[general[3]] ?: continue
        } else {
            if (general.size < 7 || general.number(5, 2) != 1 || format.size < 8 ||
                format[4] != channels || format[5] != 2 || format[6] != 16) continue
            val count = format[7]
            if (count == 0) {
                if (format.size < 14 || rate !in format.number(8, 3)..format.number(11, 3)) continue
            } else if (format.size < 8 + count * 3 || (0 until count).none { format.number(8 + 3 * it, 3) == rate }) continue
            null
        }
        val endpoints = parts.filter { it[1] == 5 && it.size >= 7 && it[3] and 3 == 1 }
        val out = endpoints.singleOrNull { it[2] in 1..15 && it[3] and 0x30 == 0 } ?: continue
        if (out[6] !in 1..4) continue
        val frequency = ticks shr (out[6] - 1)
        val maxBytes = out.number(4, 2)
        if (frequency < 1000 || maxBytes !in ((rate + frequency - 1) / frequency * channels * 2)..1024) continue
        val feedback = when (out[3] and 12) {
            8, 12 -> null // adaptive or synchronous
            4 -> endpoints.singleOrNull { ep -> ep[2] in 129..143 && ep.number(4, 2) in 3..4 &&
                (ep[3] and 0x30 == 0x10 || out.getOrNull(8) == ep[2]) } ?: continue
            else -> continue
        }
        val controls = parts.getOrNull(parts.indexOf(out) + 1)?.takeIf { it[1] == 0x25 && it.getOrNull(2) == 1 }
        val setRate = !uac2 && (controls?.getOrNull(3) ?: 0) and 1 != 0
        if (!uac2 && !setRate && format[7] != 1) continue
        return UsbFormat(intf[2], intf[3], out[2], maxBytes, frequency, feedback?.get(2) ?: 0,
            feedback?.number(4, 2) ?: 0, setRate, clock)
    }
    return null
}

/** The framework owns the fd and the interface. Native code only borrows them for ISO transfers. */
internal class UsbDac(private val device: UsbDevice, manager: UsbManager) : Closeable {
    private val connection: UsbDeviceConnection = checkNotNull(manager.openDevice(device)) { "USB access denied" }
    private var control: UsbInterface? = null
    private var claimed: UsbInterface? = null

    fun open(rate: Int, channels: Int): Long {
        val fd = connection.fileDescriptor
        check(fd >= 0) { "USB disconnected" }
        val f = checkNotNull(usbFormat(connection.rawDescriptors, NativeAudio.usbSpeed(fd), rate, channels)) {
            "No compatible USB PCM format at $rate Hz"
        }
        val intf = device.audioInterfaces().single { it.id == f.id && it.alternateSetting == f.alternate }
        check((0 until intf.endpointCount).any { intf.getEndpoint(it).address == f.address })
        // ponytail: use an existing UAC2 clock rate. Changing clocks needs clock-selector and RANGE support.
        if (f.clock != null) {
            // GET_CUR targets the AudioControl interface, which Android's audio driver may own.
            val ac = (0 until device.interfaceCount).map(device::getInterface).single {
                it.id == (f.clock and 255) && it.alternateSetting == 0 && it.interfaceClass == 1 && it.interfaceSubclass == 1
            }
            check(connection.claimInterface(ac, true)) { "USB clock interface busy" }
            control = ac
            val current = ByteArray(4)
            check(connection.controlTransfer(0xa1, 1, 0x100, f.clock, current, 4, 500) == 4 &&
                current.indices.all { current[it] == (rate shr (8 * it)).toByte() }) { "USB clock does not report $rate Hz" }
        }
        check(connection.claimInterface(intf, true)) { "USB interface busy" }
        claimed = intf
        check(connection.setInterface(intf)) { "USB format refused" }
        if (f.setRate) {
            val bytes = ByteArray(3) { (rate shr (8 * it)).toByte() }
            check(connection.controlTransfer(0x22, 1, 0x100, f.address, bytes, 3, 500) == 3) { "USB rate refused" }
        }
        return NativeAudio.open(rate, channels, fd, f.address, f.maxBytes, f.packetsPerSecond, f.feedback, f.feedbackBytes)
    }

    override fun close() {
        try {
            claimed?.let { intf ->
                (0 until device.interfaceCount).map(device::getInterface).firstOrNull { it.id == intf.id && it.alternateSetting == 0 }
                    ?.let(connection::setInterface)
                connection.releaseInterface(intf)
            }
            control?.let(connection::releaseInterface)
        } finally {
            connection.close()
        }
    }
}
