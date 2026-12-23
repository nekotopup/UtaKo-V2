package com.utako.app.ui.share.cutout

import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * A file of numbered frames (video cut-out): each entry is a time (µs) and a blob (a packed matte or a JPEG).
 * Entries are appended in time order; the index sits at the end of the file, so a file whose writer did not finish
 * has no footer and is refused. Plain JVM code, ported from Auvalys.
 */
internal object FramePack {
    private val HEAD = byteArrayOf('A'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte(), 'P'.code.toByte(), 1)
    private val TAIL = byteArrayOf('A'.code.toByte(), 'U'.code.toByte(), 'F'.code.toByte(), 'X'.code.toByte())
    private const val ENTRY = 8 + 8 + 4
    private const val FOOTER = 8 + 4 + 4

    class Writer(private val file: File) : Closeable {
        private val out = DataOutputStream(BufferedOutputStream(FileOutputStream(file), 1 shl 16))
        private var position = 0L
        private val times = ArrayList<Long>()
        private val offsets = ArrayList<Long>()
        private val lengths = ArrayList<Int>()
        private var closed = false

        init {
            out.write(HEAD)
            position = HEAD.size.toLong()
        }

        val count: Int get() = times.size

        fun append(timeUs: Long, data: ByteArray, length: Int = data.size) {
            check(!closed) { "closed" }
            require(times.isEmpty() || timeUs >= times.last()) { "times must not go backwards" }
            out.write(data, 0, length)
            times += timeUs
            offsets += position
            lengths += length
            position += length
        }

        override fun close() {
            if (closed) return
            closed = true
            val index = position
            val buf = ByteBuffer.allocate(times.size * ENTRY + FOOTER).order(ByteOrder.LITTLE_ENDIAN)
            for (i in times.indices) {
                buf.putLong(times[i])
                buf.putLong(offsets[i])
                buf.putInt(lengths[i])
            }
            buf.putLong(index)
            buf.putInt(times.size)
            buf.put(TAIL)
            out.write(buf.array(), 0, buf.position())
            out.close()
        }

        fun abandon() {
            if (closed) return
            closed = true
            runCatching { out.close() }
        }
    }

    class Reader(file: File) : Closeable {
        private val raf = RandomAccessFile(file, "r")
        private val channel: FileChannel = raf.channel
        val times: LongArray
        private val offsets: LongArray
        private val lengths: IntArray

        init {
            try {
                val size = channel.size()
                if (size < HEAD.size + FOOTER) throw IOException("too short")
                val head = ByteArray(HEAD.size)
                readFully(ByteBuffer.wrap(head), 0)
                if (!head.contentEquals(HEAD)) throw IOException("not a frame pack")
                val foot = ByteBuffer.allocate(FOOTER).order(ByteOrder.LITTLE_ENDIAN)
                readFully(foot, size - FOOTER)
                foot.flip()
                val indexAt = foot.long
                val count = foot.int
                val tail = ByteArray(4).also { foot.get(it) }
                if (!tail.contentEquals(TAIL) || count < 0 || indexAt + count.toLong() * ENTRY + FOOTER != size) throw IOException("no index")
                val index = ByteBuffer.allocate(count * ENTRY).order(ByteOrder.LITTLE_ENDIAN)
                readFully(index, indexAt)
                index.flip()
                times = LongArray(count)
                offsets = LongArray(count)
                lengths = IntArray(count)
                for (i in 0 until count) {
                    times[i] = index.long
                    offsets[i] = index.long
                    lengths[i] = index.int
                    if (offsets[i] < HEAD.size || lengths[i] < 0 || offsets[i] + lengths[i] > indexAt) throw IOException("bad entry $i")
                }
            } catch (e: Throwable) {
                runCatching { raf.close() }
                throw e
            }
        }

        val count: Int get() = times.size

        fun length(i: Int): Int = lengths[i]

        fun read(i: Int, into: ByteArray): Int {
            val n = lengths[i]
            readFully(ByteBuffer.wrap(into, 0, n), offsets[i])
            return n
        }

        fun read(i: Int): ByteArray = ByteArray(lengths[i]).also { read(i, it) }

        fun nearest(timeUs: Long): Int = nearest(times, timeUs)

        private fun readFully(buf: ByteBuffer, at: Long) {
            var pos = at
            while (buf.hasRemaining()) {
                val n = channel.read(buf, pos)
                if (n < 0) throw IOException("unexpected end")
                pos += n
            }
        }

        override fun close() {
            runCatching { raf.close() }
        }
    }

    fun nearest(times: LongArray, t: Long): Int {
        if (times.isEmpty()) return -1
        var lo = 0
        var hi = times.size - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (times[mid] < t) lo = mid + 1 else hi = mid
        }
        if (times[lo] < t) return lo
        if (lo > 0 && t - times[lo - 1] <= times[lo] - t) return lo - 1
        return lo
    }
}
