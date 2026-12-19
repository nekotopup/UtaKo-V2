package com.utako.app.ui.share

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.Collections
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The two on-device poster networks Auvalys uses, packed as 6/8-bit palettes in the poster assets:
 * MODNet for removing the background around a person, and Real-ESRGAN x4 for the HD enhance.
 */
internal object PosterModels {
    private val lock = Any()

    internal fun unpackForTest(context: Context, asset: String, name: String) = unpack(context, asset, name)

    /** Rebuilds the float32 ONNX file from the packed asset, like Auvalys's AUMN reader. */
    private fun unpack(context: Context, asset: String, name: String): File = synchronized(lock) {
        val dir = File(context.noBackupFilesDir, "poster").apply { mkdirs() }
        val out = File(dir, name)
        if (out.isFile && out.length() > 1_000_000) return out
        val part = File(dir, "$name.part")
        DataInputStream(BufferedInputStream(context.assets.open(asset), 65536)).use { dis ->
            val magic = ByteArray(4); dis.readFully(magic)
            require(String(magic, Charsets.US_ASCII) == "AUMN") { "not a packed model" }
            fun u32(): Long { val b = ByteArray(4); dis.readFully(b); return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL }
            require(u32() == 1L) { "unknown model version" }
            val total = u32()
            val n = u32().toInt()
            data class Tensor(val offset: Long, val count: Int, val groups: Int, val bits: Int, val palette: FloatArray, val scales: FloatArray, val packed: ByteArray)
            val tensors = ArrayList<Tensor>(n)
            repeat(n) {
                val offset = u32()
                val count = u32().toInt()
                val groups = u32().toInt()
                val bits = dis.readUnsignedByte()
                val pb = ByteArray(2); dis.readFully(pb)
                val pn = ByteBuffer.wrap(pb).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                val fb = ByteArray(4)
                val palette = FloatArray(pn) { dis.readFully(fb); ByteBuffer.wrap(fb).order(ByteOrder.LITTLE_ENDIAN).float }
                val scales = FloatArray(groups) { dis.readFully(fb); ByteBuffer.wrap(fb).order(ByteOrder.LITTLE_ENDIAN).float }
                val packed = ByteArray((count * bits + 7) / 8); dis.readFully(packed)
                tensors += Tensor(offset, count, groups, bits, palette, scales, packed)
            }
            u32() // packed model length; the output size is the authority
            val buf = ByteArray(65536)
            var pos = 0L
            val fb = ByteBuffer.allocate(16384).order(ByteOrder.LITTLE_ENDIAN)
            BufferedOutputStream(FileOutputStream(part), 65536).use { os ->
                for (t in tensors) {
                    val gap = t.offset - pos
                    if (gap > 0) { var left = gap; while (left > 0) { val k = min(left, buf.size.toLong()).toInt(); dis.readFully(buf, 0, k); os.write(buf, 0, k); left -= k } }
                    val per = (t.count / t.groups).coerceAtLeast(1)
                    val mask = (1 shl t.bits) - 1
                    var bit = 0L
                    for (i in 0 until t.count) {
                        val byteIndex = (bit ushr 3).toInt(); val off = (bit and 7L).toInt()
                        var v = (t.packed[byteIndex].toInt() and 0xFF) ushr off
                        if (off + t.bits > 8 && byteIndex + 1 < t.packed.size) v = v or ((t.packed[byteIndex + 1].toInt() and 0xFF) shl (8 - off))
                        bit += t.bits
                        val idx = v and mask
                        val scale = t.scales[min(i / per, t.groups - 1)]
                        val pal = t.palette[min(idx, t.palette.size - 1)]
                        fb.putFloat(scale * pal)
                        if (!fb.hasRemaining()) { os.write(fb.array(), 0, fb.position()); fb.clear() }
                    }
                    if (fb.position() > 0) { os.write(fb.array(), 0, fb.position()); fb.clear() }
                    pos = t.offset + t.count * 4L
                }
                val tail = (total - pos).coerceAtLeast(0)
                var left = tail
                while (left > 0) { val k = min(left, buf.size.toLong()).toInt(); dis.readFully(buf, 0, k); os.write(buf, 0, k); left -= k }
            }
        }
        if (!part.renameTo(out)) { out.delete(); part.renameTo(out) }
        out
    }

    private fun session(context: Context, asset: String, name: String): OrtSession {
        val file = unpack(context, asset, name)
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(1, 4))
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        return OrtEnvironment.getEnvironment().createSession(file.absolutePath, opts)
    }

    private fun runModel(session: OrtSession, inputName: String, data: FloatArray, shape: LongArray): FloatArray? {
        val env = OrtEnvironment.getEnvironment()
        val tensor = OnnxTensor.createTensor(env, FloatBuffer.wrap(data), shape)
        return tensor.use { t ->
            session.run(Collections.singletonMap(inputName, t)).use { result ->
                val v = result.get(0)
                if (v is OnnxTensor) {
                    val fb = v.floatBuffer
                    val out = FloatArray(fb.remaining())
                    fb.get(out)
                    out
                } else null
            }
        }
    }

    /** Removes the background around the person in [src]; null when no person was found. */
    fun cutout(context: Context, src: Bitmap, fast: Boolean = false, progress: ((Float) -> Unit)? = null): Bitmap? {
        progress?.invoke(0.05f)
        val sess = session(context, "poster/modnet.aumn", "modnet-v1.onnx")
        sess.use { s ->
            val w = src.width; val h = src.height
            var maxPixels = if (fast) 65536 else 131072
            var dims: Pair<Int, Int>? = null
            while (dims == null) {
                val scale = sqrt(maxPixels.toDouble() / (w.toDouble() * h.toDouble())).toFloat()
                val nw = max(32, ((w * scale) / 32f).roundToInt() * 32)
                val nh = max(32, ((h * scale) / 32f).roundToInt() * 32)
                val bytes = nw.toLong() * nh * 3 * 4
                if (bytes < 180L * 1024 * 1024 || maxPixels <= 32768) dims = nw to nh else maxPixels /= 2
            }
            val (nw, nh) = dims!!
            val inputName = s.inputNames.firstOrNull() ?: "input"
            fun infer(flip: Boolean): FloatArray? {
                val scaled = Bitmap.createScaledBitmap(src, nw, nh, true)
                val pixels = IntArray(nw * nh)
                scaled.getPixels(pixels, 0, nw, 0, 0, nw, nh)
                if (scaled != src) scaled.recycle()
                val n = nw * nh
                val data = FloatArray(3 * n)
                for (y in 0 until nh) for (x in 0 until nw) {
                    val p = pixels[y * nw + (if (flip) nw - 1 - x else x)]
                    val i = y * nw + x
                    data[i] = (((p shr 16) and 255) / 255f - 0.5f) / 0.5f
                    data[n + i] = (((p shr 8) and 255) / 255f - 0.5f) / 0.5f
                    data[2 * n + i] = (((p and 255) / 255f) - 0.5f) / 0.5f
                }
                return runModel(s, inputName, data, longArrayOf(1, 3, nh.toLong(), nw.toLong()))
            }
            val normal = infer(false) ?: return null
            progress?.invoke(0.5f)
            val mirrored = infer(true) ?: return null
            progress?.invoke(0.85f)
            val n = nw * nh
            val mask = ByteArray(n)
            var opaque = 0
            for (y in 0 until nh) for (x in 0 until nw) {
                val i = y * nw + x
                val f1 = ((normal[i] - 0.1f) / 0.8f).coerceIn(0f, 1f)
                val f2 = ((mirrored[y * nw + (nw - 1 - x)] - 0.1f) / 0.8f).coerceIn(0f, 1f)
                val a = (sqrt(f1 * f2) * 255f + 0.5f).toInt().coerceIn(0, 255)
                mask[i] = a.toByte()
                if (a > 127) opaque++
            }
            if (opaque < n * 0.015625f) return null
            cleanMask(nw, nh, mask)
            // soft mask: scale up to the original, then apply as alpha
            val alpha = Bitmap.createBitmap(nw, nh, Bitmap.Config.ARGB_8888)
            val mp = IntArray(n)
            for (i in 0 until n) { val a = mask[i].toInt() and 255; mp[i] = (a shl 24) or 0xFFFFFF }
            alpha.setPixels(mp, 0, nw, 0, 0, nw, nh)
            val scaledMask = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(scaledMask).drawBitmap(alpha, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            alpha.recycle()
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val sp = IntArray(w * h); val ap = IntArray(w * h)
            src.getPixels(sp, 0, w, 0, 0, w, h)
            scaledMask.getPixels(ap, 0, w, 0, 0, w, h)
            scaledMask.recycle()
            for (i in sp.indices) sp[i] = (sp[i] and 0x00FFFFFF) or (ap[i] and 0xFF000000.toInt())
            out.setPixels(sp, 0, w, 0, 0, w, h)
            progress?.invoke(1f)
            return out
        }
    }

    /** Removes tiny islands and softens the edge of a MODNet mask, like Auvalys's cleanup pass. */
    internal fun cleanMask(w: Int, h: Int, mask: ByteArray) {
        val n = w * h
        val seen = BooleanArray(n)
        val queue = IntArray(n)
        val minArea = max(16, n / 1500)
        for (i in 0 until n) {
            if (seen[i] || (mask[i].toInt() and 255) < 128) continue
            var head = 0; var tail = 0
            queue[tail++] = i; seen[i] = true
            while (head < tail) {
                val p = queue[head++]
                val x = p % w; val y = p / w
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx; val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (!seen[q] && (mask[q].toInt() and 255) >= 128) { seen[q] = true; queue[tail++] = q }
                }
            }
            if (tail < minArea) for (k in 0 until tail) mask[queue[k]] = 0
        }
        val src = mask.copyOf()
        for (y in 0 until h) for (x in 0 until w) {
            var sum = 0
            for (dy in -1..1) {
                val ny = (y + dy).coerceIn(0, h - 1)
                for (dx in -1..1) {
                    val nx = (x + dx).coerceIn(0, w - 1)
                    sum += src[ny * w + nx].toInt() and 255
                }
            }
            mask[y * w + x] = (sum / 9).toByte()
        }
    }

    /** Fallback when MODNet sees no person: flood-clear the background from the photo's border by colour. */
    fun removeBackgroundByColour(src: Bitmap): Bitmap? {
        val w = src.width; val h = src.height
        if (w < 2 || h < 2) return null
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val seen = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0; var tail = 0
        fun seed(i: Int) { if (!seen[i]) { seen[i] = true; queue[tail++] = i } }
        for (x in 0 until w) { seed(x); seed((h - 1) * w + x) }
        for (y in 1 until h - 1) { seed(y * w); seed(y * w + w - 1) }
        fun dist(a: Int, b: Int): Int {
            val dr = ((a shr 16) and 255) - ((b shr 16) and 255)
            val dg = ((a shr 8) and 255) - ((b shr 8) and 255)
            val db = (a and 255) - (b and 255)
            return dr * dr + dg * dg + db * db
        }
        val tol = 48 * 48
        while (head < tail) {
            val p = queue[head++]
            val x = p % w; val y = p / w
            val c = px[p]
            for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                val nx = x + dx; val ny = y + dy
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val q = ny * w + nx
                if (!seen[q] && dist(c, px[q]) <= tol) { seen[q] = true; queue[tail++] = q }
            }
        }
        if (tail < w * h * 0.03f || tail > w * h * 0.98f) return null
        val out = IntArray(w * h)
        for (i in out.indices) out[i] = if (seen[i]) px[i] and 0x00FFFFFF else px[i]
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bmp.setPixels(out, 0, w, 0, 0, w, h)
        return bmp
    }

    /** Real-ESRGAN x4 tiled enhance; returns a bitmap scaled to at most [maxSide] on its long side. */
    fun enhance(context: Context, src: Bitmap, maxSide: Int = 1440, progress: ((Float) -> Unit)? = null): Bitmap? {
        progress?.invoke(0.05f)
        val sess = session(context, "poster/realesr.aumn", "realesr-general-x4v3-v1.onnx")
        sess.use { s ->
            val w = src.width; val h = src.height
            val outW = w * 4; val outH = h * 4
            val big = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val inputName = s.inputNames.firstOrNull() ?: "input"
            val buf = FloatBuffer.allocate(3 * 128 * 128)
            val tilesX = (w + 107) / 108; val tilesY = (h + 107) / 108
            val srcPx = IntArray(w * h)
            src.getPixels(srcPx, 0, w, 0, 0, w, h)
            var done = 0
            for (ty in 0 until tilesY) {
                val iy = ty * 108 - 10
                for (tx in 0 until tilesX) {
                    val ix = tx * 108 - 10
                    buf.clear()
                    for (py in 0 until 128) {
                        val sy = (iy + py).coerceIn(0, h - 1) * w
                        for (px in 0 until 128) {
                            val p = srcPx[sy + (ix + px).coerceIn(0, w - 1)]
                            val o = py * 128 + px
                            buf.put(o, ((p shr 16) and 255) / 255f)
                            buf.put(16384 + o, ((p shr 8) and 255) / 255f)
                            buf.put(32768 + o, (p and 255) / 255f)
                        }
                    }
                    buf.rewind()
                    val env = OrtEnvironment.getEnvironment()
                    val tensor = OnnxTensor.createTensor(env, buf, longArrayOf(1, 3, 128, 128))
                    tensor.use { t ->
                        s.run(Collections.singletonMap(inputName, t)).use { res ->
                            val v = res.get(0) as? OnnxTensor ?: return@use
                            val fb = v.floatBuffer
                            val outF = FloatArray(3 * 512 * 512)
                            fb.get(outF, 0, min(outF.size, fb.remaining()))
                            val tileW = min(108, w - tx * 108) * 4
                            val tileH = min(108, h - ty * 108) * 4
                            val px = IntArray(tileW * tileH)
                            for (y in 0 until tileH) {
                                val srcRow = ((y + 40) * 512)
                                for (x in 0 until tileW) {
                                    val k = srcRow + x + 40
                                    val r = (outF[k] * 255f + 0.5f).toInt().coerceIn(0, 255)
                                    val g = (outF[k + 262144] * 255f + 0.5f).toInt().coerceIn(0, 255)
                                    val b = (outF[k + 524288] * 255f + 0.5f).toInt().coerceIn(0, 255)
                                    px[y * tileW + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                                }
                            }
                            big.setPixels(px, 0, tileW, tx * 432, ty * 432, tileW, tileH)
                        }
                    }
                    done++
                    progress?.invoke(done.toFloat() / (tilesX * tilesY))
                }
            }
            val scale = min(1f, maxSide.toFloat() / max(outW, outH))
            val tw = (outW * scale).roundToInt().coerceAtLeast(1)
            val th = (outH * scale).roundToInt().coerceAtLeast(1)
            if (tw == outW && th == outH) return big
            val res = Bitmap.createScaledBitmap(big, tw, th, true)
            big.recycle()
            return res
        }
    }
}
