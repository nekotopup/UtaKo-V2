package com.utako.app.ui.share.cutout

import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Pixel work on mattes (one byte of alpha per pixel, 0 = background, 255 = person). */
internal object MatteOps {
    fun fromNetwork(matte: FloatArray, out: ByteArray, n: Int = out.size): Int {
        var covered = 0
        for (i in 0 until n) {
            val a = matte[i]
            val v =
                when {
                    a < 0.08f -> 0
                    a > 0.96f -> 255
                    else -> ((a - 0.08f) / 0.88f * 255f).roundToInt().coerceIn(0, 255)
                }
            if (v > 127) covered++
            out[i] = v.toByte()
        }
        return covered
    }

    fun lerp(a: ByteArray, b: ByteArray, t: Float, out: ByteArray) {
        val k = (t.coerceIn(0f, 1f) * 256f).roundToInt()
        for (i in out.indices) {
            val x = a[i].toInt() and 0xFF
            val y = b[i].toInt() and 0xFF
            out[i] = (x + (((y - x) * k + 128) shr 8)).toByte()
        }
    }

    fun luma(px: IntArray, out: ByteArray, n: Int = out.size) {
        for (i in 0 until n) {
            val c = px[i]
            out[i] = ((((c shr 16) and 0xFF) * 77 + ((c shr 8) and 0xFF) * 150 + (c and 0xFF) * 29 + 128) shr 8).toByte()
        }
    }

    fun moved(a: ByteArray, b: ByteArray, w: Int, h: Int, threshold: Int = 24): Int {
        var n = 0
        var y = 0
        while (y + 1 < h) {
            var x = 0
            while (x + 1 < w) {
                val i = y * w + x
                val sa = (a[i].toInt() and 0xFF) + (a[i + 1].toInt() and 0xFF) + (a[i + w].toInt() and 0xFF) + (a[i + w + 1].toInt() and 0xFF)
                val sb = (b[i].toInt() and 0xFF) + (b[i + 1].toInt() and 0xFF) + (b[i + w].toInt() and 0xFF) + (b[i + w + 1].toInt() and 0xFF)
                if (abs(sa - sb) > threshold * 4) n += 4
                x += 2
            }
            y += 2
        }
        return n
    }

    fun edge(src: ByteArray, out: ByteArray) {
        for (i in out.indices) out[i] = EDGE[src[i].toInt() and 0xFF]
    }

    private val EDGE =
        ByteArray(256) { v ->
            val x = ((v / 255f - 0.16f) / 0.74f).coerceIn(0f, 1f)
            (x * x * (3f - 2f * x) * 255f).roundToInt().toByte()
        }

    fun erode(src: ByteArray, w: Int, h: Int, out: ByteArray) {
        for (y in 0 until h) {
            val y0 = max(0, y - 1)
            val y1 = min(h - 1, y + 1)
            for (x in 0 until w) {
                val x0 = max(0, x - 1)
                val x1 = min(w - 1, x + 1)
                var m = 255
                for (yy in y0..y1) {
                    val row = yy * w
                    for (xx in x0..x1) {
                        val v = src[row + xx].toInt() and 0xFF
                        if (v < m) m = v
                    }
                }
                out[y * w + x] = m.toByte()
            }
        }
    }

    fun blur(src: ByteArray, w: Int, h: Int, sigma: Float, out: ByteArray, a: IntArray, tmp: IntArray) {
        val r = boxRadius(sigma)
        val n = w * h
        if (r <= 0) {
            System.arraycopy(src, 0, out, 0, n)
            return
        }
        for (i in 0 until n) a[i] = src[i].toInt() and 0xFF
        repeat(3) {
            boxRows(a, tmp, w, h, r)
            boxCols(tmp, a, w, h, r)
        }
        for (i in 0 until n) out[i] = a[i].coerceIn(0, 255).toByte()
    }

    fun box(a: IntArray, w: Int, h: Int, r: Int, tmp: IntArray) {
        if (r <= 0) return
        boxRows(a, tmp, w, h, r)
        boxCols(tmp, a, w, h, r)
    }

    fun boxRadius(sigma: Float): Int = if (sigma <= 0.3f) 0 else (sqrt(sigma * sigma + 0.25f) - 0.5f).roundToInt().coerceAtLeast(1)

    internal fun boxRows(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val span = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var sum = 0
            for (k in -r..r) sum += src[row + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                dst[row + x] = (sum + span / 2) / span
                sum += src[row + min(w - 1, x + r + 1)] - src[row + max(0, x - r)]
            }
        }
    }

    internal fun boxCols(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val span = 2 * r + 1
        for (x in 0 until w) {
            var sum = 0
            for (k in -r..r) sum += src[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                dst[y * w + x] = (sum + span / 2) / span
                sum += src[min(h - 1, y + r + 1) * w + x] - src[max(0, y - r) * w + x]
            }
        }
    }

    fun pack(src: ByteArray, deflater: Deflater, out: java.io.ByteArrayOutputStream): ByteArray {
        deflater.reset()
        deflater.setInput(src)
        deflater.finish()
        out.reset()
        val buf = ByteArray(16 * 1024)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    fun unpack(packed: ByteArray, length: Int, inflater: Inflater, out: ByteArray): Boolean {
        inflater.reset()
        inflater.setInput(packed, 0, length)
        var n = 0
        while (n < out.size && !inflater.finished()) {
            val got = inflater.inflate(out, n, out.size - n)
            if (got == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
            n += got
        }
        return n == out.size
    }
}
