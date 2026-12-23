package com.utako.app.ui.share.cutout

import android.content.Context
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Rebuilds the float32 ONNX files from the packed AUMN assets (poster modnet and realesr) the first time they are needed.
 * Ported from Auvalys without adding dependencies; ONNX Runtime is already in the app.
 */
internal object ModelPack {
    private val lock = Any()

    fun unpack(context: Context, asset: String, name: String): File = synchronized(lock) {
        val dir = File(context.noBackupFilesDir, "poster").apply { mkdirs() }
        val file = File(dir, name)
        if (file.isFile && file.length() > 1_000_000) return file
        val tmp = File(dir, "$name.part")
        context.assets.open(asset).use { raw ->
            val input = DataInputStream(raw.buffered(1 shl 16))
            val header = ByteArray(4)
            input.readFully(header)
            require(String(header, Charsets.US_ASCII) == "AUMN") { "not a packed model" }
            require(u32(input) == 1L) { "unknown model version" }
            val total = u32(input)
            val count = u32(input).toInt()
            class Packed(val offset: Long, val values: Int, val channels: Int, val bits: Int, val palette: FloatArray, val scales: FloatArray, val indices: ByteArray)
            val tensors = ArrayList<Packed>(count)
            repeat(count) {
                val offset = u32(input)
                val values = u32(input).toInt()
                val channels = u32(input).toInt()
                val bits = input.readUnsignedByte()
                val k = u16(input)
                val palette = FloatArray(k) { f32(input) }
                val scales = FloatArray(channels) { f32(input) }
                val indices = ByteArray((values * bits + 7) / 8)
                input.readFully(indices)
                tensors += Packed(offset, values, channels, bits, palette, scales, indices)
            }
            val skeletonLen = u32(input)
            BufferedOutputStream(FileOutputStream(tmp), 1 shl 16).use { out ->
                val buf = ByteArray(1 shl 16)
                fun copy(n: Long) {
                    var left = n
                    while (left > 0) {
                        val chunk = min(left, buf.size.toLong()).toInt()
                        input.readFully(buf, 0, chunk)
                        out.write(buf, 0, chunk)
                        left -= chunk
                    }
                }
                var written = 0L
                var skeletonRead = 0L
                for (t in tensors) {
                    val gap = t.offset - written
                    copy(gap)
                    skeletonRead += gap
                    written += gap
                    val perChannel = (t.values / t.channels).coerceAtLeast(1)
                    val bb = ByteBuffer.allocate(4 * 4096).order(ByteOrder.LITTLE_ENDIAN)
                    val mask = (1 shl t.bits) - 1
                    var bitPos = 0L
                    for (i in 0 until t.values) {
                        val byte = (bitPos ushr 3).toInt()
                        val shift = (bitPos and 7).toInt()
                        var v = (t.indices[byte].toInt() and 0xFF) ushr shift
                        if (shift + t.bits > 8 && byte + 1 < t.indices.size) v = v or ((t.indices[byte + 1].toInt() and 0xFF) shl (8 - shift))
                        bitPos += t.bits
                        bb.putFloat(t.palette[min(v and mask, t.palette.size - 1)] * t.scales[min(i / perChannel, t.channels - 1)])
                        if (!bb.hasRemaining()) {
                            out.write(bb.array(), 0, bb.position())
                            bb.clear()
                        }
                    }
                    if (bb.position() > 0) out.write(bb.array(), 0, bb.position())
                    written += t.values * 4L
                }
                copy(skeletonLen - skeletonRead)
                written += skeletonLen - skeletonRead
                require(written == total) { "model size mismatch" }
            }
        }
        if (!tmp.renameTo(file)) {
            file.delete()
            tmp.renameTo(file)
        }
        file
    }

    private fun u32(i: DataInputStream): Long {
        val b = ByteArray(4)
        i.readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
    }

    private fun u16(i: DataInputStream): Int {
        val b = ByteArray(2)
        i.readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
    }

    private fun f32(i: DataInputStream): Float {
        val b = ByteArray(4)
        i.readFully(b)
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).float
    }
}
