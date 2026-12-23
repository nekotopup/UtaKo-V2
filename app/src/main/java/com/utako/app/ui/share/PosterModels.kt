package com.utako.app.ui.share

import android.content.Context
import android.graphics.Bitmap
import com.utako.app.ui.share.cutout.CutoutProblem
import com.utako.app.ui.share.cutout.ModelPack
import com.utako.app.ui.share.cutout.PersonCutout
import com.utako.app.ui.share.enhance.SuperResolution
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Compatibility facade around the ported Auvalys modules: [com.utako.app.ui.share.cutout] (MODNet person cut-out) and
 * [com.utako.app.ui.share.enhance] (Real-ESRGAN HD enhance and the fast filter). Keeps the old poster editor and tests
 * working while the new code calls the engines directly.
 */
internal object PosterModels {
    internal fun unpackForTest(context: Context, asset: String, name: String) = ModelPack.unpack(context, asset, name)

    /** Removes the background around the person in [src]; null when no person was found. */
    fun cutout(context: Context, src: Bitmap, fast: Boolean = false, progress: ((Float) -> Unit)? = null): Bitmap? {
        if (!PersonCutout.supported) return null
        val cancel = PersonCutout.Cancel()
        val res = runCatching { PersonCutout.run(context, src, cancel) { progress?.invoke(it) } }.getOrNull() ?: return null
        val mask = res.mask ?: return null
        return try {
            PersonCutout.personLayer(src, mask)
        } finally {
            mask.recycle()
        }
    }

    /** Fallback when MODNet sees no person: flood-clear the background from the photo's border by colour. */
    fun removeBackgroundByColour(src: Bitmap): Bitmap? {
        val w = src.width
        val h = src.height
        if (w < 2 || h < 2) return null
        val px = IntArray(w * h)
        src.getPixels(px, 0, w, 0, 0, w, h)
        val seen = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var head = 0; var tail = 0
        fun seed(i: Int) {
            if (!seen[i]) {
                seen[i] = true
                queue[tail++] = i
            }
        }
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
                if (!seen[q] && dist(c, px[q]) <= tol) {
                    seen[q] = true
                    queue[tail++] = q
                }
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
        if (!SuperResolution.supported) return null
        val outW = src.width * 4
        val outH = src.height * 4
        val scale = min(1f, maxSide.toFloat() / max(outW, outH))
        val tw = (outW * scale).roundToInt().coerceAtLeast(1)
        val th = (outH * scale).roundToInt().coerceAtLeast(1)
        val cancel = SuperResolution.Cancel()
        return runCatching {
            SuperResolution.run(context, src, tw, th, cancel) { progress?.invoke(it) }
        }.getOrNull()
    }

    /** Kept for the old test: drops tiny specks and softens the mask. New code uses [PhotoMatte]. */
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
}
