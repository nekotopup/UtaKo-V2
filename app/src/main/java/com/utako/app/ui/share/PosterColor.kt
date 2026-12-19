package com.utako.app.ui.share

import android.graphics.Bitmap
import android.graphics.Color
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Colour math used by Auvalys's ground/light layers: CIE LCH (pv6.Z) and cover palette (vn3/jw1). */
internal object PosterColor {
    private val cache = WeakHashMap<Bitmap, List<Int>>()

    /** Up to six dominant cover colours, like jw1.a from the cover palette. */
    fun palette(cover: Bitmap): List<Int> = synchronized(cache) {
        cache[cover] ?: extractPalette(cover).also { cache[cover] = it }
    }

    private fun extractPalette(cover: Bitmap): List<Int> {
        val small = runCatching { Bitmap.createScaledBitmap(cover, 24, 24, true) }.getOrNull() ?: return listOf(0xFF32263A.toInt())
        val pixels = IntArray(small.width * small.height)
        small.getPixels(pixels, 0, small.width, 0, 0, small.width, small.height)
        if (small !== cover) small.recycle()
        val buckets = HashMap<Int, IntArray>()
        for (p in pixels) {
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            // skip near-black/near-white pixels so the hue colours survive
            val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
            if (mx - mn < 12 || mx < 24 || mn > 235) continue
            val key = ((r shr 5) shl 10) or ((g shr 5) shl 5) or (b shr 5)
            val acc = buckets.getOrPut(key) { IntArray(4) }
            acc[0] += r; acc[1] += g; acc[2] += b; acc[3]++
        }
        val list = buckets.values.sortedByDescending { it[3] }.take(6).map { acc ->
            val n = acc[3].coerceAtLeast(1)
            Color.rgb(acc[0] / n, acc[1] / n, acc[2] / n)
        }
        return list.ifEmpty { listOf(0xFF4A4060.toInt(), 0xFFB06040.toInt()) }
    }

    /** Standard sRGB -> CIE LCH (hue deg, chroma, L* 0..100). */
    fun rgbToLch(argb: Int): FloatArray {
        fun lin(c: Int): Double {
            val v = c / 255.0
            return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        }
        val r = lin((argb shr 16) and 255); val g = lin((argb shr 8) and 255); val b = lin(argb and 255)
        val x = (0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 95.047
        val y = (0.2126729 * r + 0.7151522 * g + 0.0721750 * b) / 100.0
        val z = (0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 108.883
        fun f(t: Double) = if (t > 216.0 / 24389.0) cbrt(t) else (24389.0 / 27.0 * t + 16.0) / 116.0
        val fx = f(x); val fy = f(y); val fz = f(z)
        val l = 116.0 * fy - 16.0
        val a = 500.0 * (fx - fy)
        val bb = 200.0 * (fy - fz)
        val c = hypot(a, bb)
        var h = Math.toDegrees(atan2(bb, a))
        if (h < 0) h += 360.0
        return floatArrayOf(h.toFloat(), c.toFloat(), l.toFloat())
    }

    /** CIE LCH -> sRGB (pv6.Z), soft clipped to the sRGB cube. */
    fun lchToArgb(hue: Float, chroma: Float, tone: Float): Int {
        if (chroma < 1e-4f || tone < 1e-4f || tone > 99.9999f) {
            val v = ((tone / 100.0).coerceIn(0.0, 1.0) * 255.0).toInt().coerceIn(0, 255)
            return Color.rgb(v, v, v)
        }
        val rad = Math.toRadians(hue.toDouble())
        val l = tone.toDouble()
        val a = chroma * cos(rad)
        val b = chroma * sin(rad)
        val fy = (l + 16.0) / 116.0
        val fx = fy + a / 500.0
        val fz = fy - b / 200.0
        fun inv(t: Double): Double {
            val t3 = t * t * t
            return if (t3 > 216.0 / 24389.0) t3 else (116.0 * t - 16.0) / (24389.0 / 27.0)
        }
        val x = 95.047 * inv(fx) / 100.0
        val y = 100.0 * inv(fy) / 100.0
        val z = 108.883 * inv(fz) / 100.0
        val rl = 3.2404542 * x - 1.5371385 * y - 0.4985314 * z
        val gl = -0.9692660 * x + 1.8760108 * y + 0.0415560 * z
        val bl = 0.0556434 * x - 0.2040259 * y + 1.0572252 * z
        fun enc(v: Double): Int {
            val c = v.coerceIn(0.0, 1.0)
            val s = if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055
            return (s * 255.0).toInt().coerceIn(0, 255)
        }
        return Color.rgb(enc(rl), enc(gl), enc(bl))
    }

    fun toneColor(color: Int, tone: Float): Int = rgbToLch(color).let { lchToArgb(it[0], min(it[1], 48f), tone) }

    /** a25.c: cast colour at tone 70 from the tone choice / cover palette. */
    fun castToneColor(cast: PosterCast, tone: Int, palette: List<Int>, coverTone: Float): Int {
        val base = when (cast) {
            PosterCast.COVER -> palette[Math.floorMod(tone, palette.size)]
            else -> castBaseColor(cast, palette.first())
        }
        val lch = rgbToLch(base)
        val hue = when (cast) {
            PosterCast.COVER -> lch[0]
            else -> lch[0]
        }
        val c = min(lch[1], 48f)
        return lchToArgb(hue, c, coverTone)
    }

    /** Fixed hues for INK/AMBER/DUSK casts from a25/a25.d. */
    fun castBaseColor(cast: PosterCast, coverColor: Int): Int {
        val hsv = rgbToLch(coverColor)
        return when (cast) {
            PosterCast.INK -> lchToArgb(245f, 5f, 15f)
            PosterCast.AMBER -> lchToArgb(65f, 24f, 15f)
            PosterCast.DUSK -> lchToArgb(245f, 24f, 15f)
            PosterCast.COVER -> lchToArgb(hsv[0], min(hsv[1], 48f), 15f)
        }
    }

    fun lightToneColor(cast: PosterCast, tone: Int, palette: List<Int>, lightTone: Float, coverColor: Int): Int {
        val base = if (cast == PosterCast.COVER) palette[Math.floorMod(tone, palette.size)] else castBaseColor(cast, coverColor)
        val lch = rgbToLch(base)
        val hue = when (cast) {
            PosterCast.COVER -> lch[0]
            else -> lch[0]
        }
        val c = if (cast == PosterCast.COVER) min(lch[1], 48f) else min(lch[1], 70f)
        val l = 70f + (lightTone - .5f) * 20f
        return lchToArgb(hue, c, l)
    }

    fun absDiff(a: Float, b: Float) = abs(a - b)
    fun dist(x: Float, y: Float) = sqrt(x * x + y * y)
}
