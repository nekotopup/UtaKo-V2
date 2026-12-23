package com.utako.app.ui.share.stickers

import android.graphics.Bitmap
import android.graphics.Rect
import java.util.ArrayDeque
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Background removal for stickers. Works on ARGB pixel arrays; never touches the UI thread. Ported from Auvalys. */
internal object StickerCut {
    enum class Method { KEEP, COLOUR, PERSON }

    private fun dist(a: Int, b: Int): Float {
        val dr = ((a shr 16) and 0xFF) - ((b shr 16) and 0xFF)
        val dg = ((a shr 8) and 0xFF) - ((b shr 8) and 0xFF)
        val db = (a and 0xFF) - (b and 0xFF)
        return sqrt((dr * dr + dg * dg + db * db).toFloat())
    }

    private fun border(px: IntArray, w: Int, h: Int): IntArray {
        val out = ArrayList<Int>(2 * (w + h))
        for (x in 0 until w) {
            out += px[x]
            out += px[(h - 1) * w + x]
        }
        for (y in 1 until h - 1) {
            out += px[y * w]
            out += px[y * w + w - 1]
        }
        return out.toIntArray()
    }

    fun autoMethod(px: IntArray, w: Int, h: Int): Method {
        var clear = 0
        for (c in px) if ((c ushr 24) < 250) clear++
        val b = border(px, w, h)
        var clearBorder = 0
        for (c in b) if ((c ushr 24) < 250) clearBorder++
        if (clear >= px.size * 0.005f || clearBorder >= b.size * 0.05f) return Method.KEEP
        val main = palette(b, 1).firstOrNull() ?: return Method.PERSON
        var near = 0
        for (c in b) if (dist(c, main) <= 30f) near++
        return if (near >= b.size * 0.8f) Method.COLOUR else Method.PERSON
    }

    fun palette(borderPx: IntArray, max: Int = 6): List<Int> {
        class Cluster(var r: Long, var g: Long, var b: Long, var n: Int) {
            fun color(): Int = (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
        }
        val clusters = ArrayList<Cluster>()
        for (c in borderPx) {
            if ((c ushr 24) < 128) continue
            val hit = clusters.firstOrNull { dist(it.color(), c) <= 26f }
            if (hit != null) {
                hit.r += (c shr 16) and 0xFF
                hit.g += (c shr 8) and 0xFF
                hit.b += c and 0xFF
                hit.n++
            } else if (clusters.size < 48) {
                clusters += Cluster(((c shr 16) and 0xFF).toLong(), ((c shr 8) and 0xFF).toLong(), (c and 0xFF).toLong(), 1)
            }
        }
        val minCount = borderPx.size * 0.03f
        return clusters.filter { it.n >= minCount }.sortedByDescending { it.n }.take(max).map { it.color() }
    }

    fun byColour(px: IntArray, w: Int, h: Int, tolerance: Float, smooth: Float, cancelled: () -> Boolean = { false }): ByteArray {
        val tol = 8f + 92f * tolerance.coerceIn(0f, 1f)
        val pal = palette(border(px, w, h))
        val removed = BooleanArray(w * h)
        val alpha = ByteArray(w * h) { i -> (px[i] ushr 24).toByte() }
        if (pal.isEmpty()) return alpha
        fun nearPal(c: Int): Float {
            var best = Float.MAX_VALUE
            for (p in pal) best = min(best, dist(c, p))
            return best
        }
        val queue = ArrayDeque<Int>()
        fun seed(i: Int) {
            if (!removed[i] && nearPal(px[i]) <= tol) {
                removed[i] = true
                queue.add(i)
            }
        }
        for (x in 0 until w) { seed(x); seed((h - 1) * w + x) }
        for (y in 0 until h) { seed(y * w); seed(y * w + w - 1) }
        var steps = 0
        while (queue.isNotEmpty()) {
            if (++steps % 65536 == 0 && cancelled()) break
            val i = queue.removeFirst()
            val x = i % w
            val y = i / w
            val c = px[i]
            for (k in 0 until 4) {
                val nx = x + (if (k == 0) 1 else if (k == 1) -1 else 0)
                val ny = y + (if (k == 2) 1 else if (k == 3) -1 else 0)
                if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                val j = ny * w + nx
                if (removed[j]) continue
                val q = px[j]
                val dp = nearPal(q)
                if (dp <= tol || (dist(q, c) <= tol * 0.35f && dp <= tol * 1.6f)) {
                    removed[j] = true
                    queue.add(j)
                }
            }
        }
        for (i in 0 until w * h) if (removed[i]) alpha[i] = 0
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (removed[i]) continue
            var edge = false
            for (dy in -1..1) for (dx in -1..1) {
                val xx = x + dx
                val yy = y + dy
                if (xx in 0 until w && yy in 0 until h && removed[yy * w + xx]) edge = true
            }
            if (!edge) continue
            val c = px[i]
            var bg = pal[0]
            var bd = Float.MAX_VALUE
            for (p in pal) dist(c, p).let { if (it < bd) { bd = it; bg = p } }
            val a = (bd / (tol * 1.8f)).coerceIn(0.15f, 1f)
            if (a < 1f) {
                val r = unmix((c shr 16) and 0xFF, (bg shr 16) and 0xFF, a)
                val g = unmix((c shr 8) and 0xFF, (bg shr 8) and 0xFF, a)
                val b = unmix(c and 0xFF, bg and 0xFF, a)
                px[i] = (c and 0xFF000000.toInt()) or (r shl 16) or (g shl 8) or b
                alpha[i] = ((alpha[i].toInt() and 0xFF) * a).roundToInt().toByte()
            }
        }
        dropSpecks(alpha, w, h, max(24, (w * h) / 2500))
        if (smooth > 0.01f) soften(alpha, w, h, max(1, (smooth * 4f).roundToInt()))
        return alpha
    }

    private fun unmix(c: Int, bg: Int, a: Float): Int = ((c - (1f - a) * bg) / a).roundToInt().coerceIn(0, 255)

    fun dropSpecks(alpha: ByteArray, w: Int, h: Int, minArea: Int) {
        val seen = BooleanArray(w * h)
        val queue = ArrayDeque<Int>()
        val comp = ArrayList<Int>()
        for (start in 0 until w * h) {
            if (seen[start] || (alpha[start].toInt() and 0xFF) < 16) continue
            comp.clear()
            seen[start] = true
            queue.add(start)
            while (queue.isNotEmpty()) {
                val i = queue.removeFirst()
                comp += i
                val x = i % w
                val y = i / w
                if (x > 0) visit(i - 1, alpha, seen, queue)
                if (x < w - 1) visit(i + 1, alpha, seen, queue)
                if (y > 0) visit(i - w, alpha, seen, queue)
                if (y < h - 1) visit(i + w, alpha, seen, queue)
                if (comp.size >= minArea && queue.size > 0 && comp.size > minArea * 4) {
                    while (queue.isNotEmpty()) {
                        val j = queue.removeFirst()
                        val jx = j % w
                        val jy = j / w
                        if (jx > 0) visit(j - 1, alpha, seen, queue)
                        if (jx < w - 1) visit(j + 1, alpha, seen, queue)
                        if (jy > 0) visit(j - w, alpha, seen, queue)
                        if (jy < h - 1) visit(j + w, alpha, seen, queue)
                    }
                }
            }
            if (comp.size < minArea) for (i in comp) alpha[i] = 0
        }
    }

    private fun visit(j: Int, alpha: ByteArray, seen: BooleanArray, q: ArrayDeque<Int>) {
        if (!seen[j] && (alpha[j].toInt() and 0xFF) >= 16) {
            seen[j] = true
            q.add(j)
        }
    }

    fun soften(alpha: ByteArray, w: Int, h: Int, r: Int) {
        val src = IntArray(w * h) { (alpha[it].toInt() and 0xFF) shl 24 }
        val tmp = IntArray(w * h)
        boxH(src, tmp, w, h, r)
        boxV(tmp, src, w, h, r)
        for (i in 0 until w * h) {
            val old = alpha[i].toInt() and 0xFF
            val blurred = src[i] ushr 24
            if (old == 0 && blurred < 128) continue
            alpha[i] = blurred.toByte()
        }
    }

    private fun boxH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (y in 0 until h) {
            val row = y * w
            var a = 0
            for (k in -r..r) a += src[row + k.coerceIn(0, w - 1)] ushr 24
            for (x in 0 until w) {
                dst[row + x] = (a / div) shl 24
                a += (src[row + min(w - 1, x + r + 1)] ushr 24) - (src[row + max(0, x - r)] ushr 24)
            }
        }
    }

    private fun boxV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = 2 * r + 1
        for (x in 0 until w) {
            var a = 0
            for (k in -r..r) a += src[k.coerceIn(0, h - 1) * w + x] ushr 24
            for (y in 0 until h) {
                dst[y * w + x] = (a / div) shl 24
                a += (src[min(h - 1, y + r + 1) * w + x] ushr 24) - (src[max(0, y - r) * w + x] ushr 24)
            }
        }
    }

    fun keptBounds(alpha: ByteArray, w: Int, h: Int, pad: Int = 2): Rect? {
        var l = w
        var t = h
        var r = -1
        var b = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                if ((alpha[row + x].toInt() and 0xFF) > 8) {
                    if (x < l) l = x
                    if (x > r) r = x
                    if (y < t) t = y
                    if (y > b) b = y
                }
            }
        }
        if (r < 0) return null
        return Rect(max(0, l - pad), max(0, t - pad), min(w, r + 1 + pad), min(h, b + 1 + pad))
    }

    fun compose(px: IntArray, alpha: ByteArray, w: Int, h: Int): Bitmap? {
        val box = keptBounds(alpha, w, h) ?: return null
        val bw = box.width()
        val bh = box.height()
        val out = IntArray(bw * bh)
        for (y in 0 until bh) for (x in 0 until bw) {
            val i = (box.top + y) * w + box.left + x
            out[y * bw + x] = ((alpha[i].toInt() and 0xFF) shl 24) or (px[i] and 0x00FFFFFF)
        }
        return Bitmap.createBitmap(out, bw, bh, Bitmap.Config.ARGB_8888)
    }
}
