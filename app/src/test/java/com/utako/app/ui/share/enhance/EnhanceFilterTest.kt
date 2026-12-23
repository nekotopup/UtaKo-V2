package com.utako.app.ui.share.enhance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

class EnhanceFilterTest {
    private fun gray(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    private fun lum(c: Int) = ((c shr 16) and 0xFF) * 0.299 + ((c shr 8) and 0xFF) * 0.587 + (c and 0xFF) * 0.114
    private fun image(w: Int, h: Int, f: (Int, Int) -> Int) = ArrayPixels(w, h, IntArray(w * h) { i -> f(i % w, i / w) })
    private val hd = FilterParams.of(EnhanceLevel.HD)!!
    private val sharp = FilterParams.of(EnhanceLevel.SHARP)!!

    @Test fun flatColourStaysFlat() {
        val c = (0xFF shl 24) or (120 shl 16) or (64 shl 8) or 200
        for (p in listOf(sharp, hd)) {
            val src = image(97, 61) { _, _ -> c }
            val dst = ArrayPixels(181, 115)
            EnhanceFilter(p).run(src, dst)
            assertTrue(dst.data.all { it == c })
        }
    }

    @Test fun softEdgeGetsSteeperWithoutHalo() {
        val src = image(80, 40) { x, _ -> gray((40 + 160 / (1 + kotlin.math.exp(-(x - 40) / 0.8))).toInt()) }
        fun steepest(p: FilterParams): Triple<Double, Double, Double> {
            val dst = ArrayPixels(150, 75)
            EnhanceFilter(p).run(src, dst)
            val row = 37 * 150
            var steep = 0.0
            var lo = 255.0
            var hi = 0.0
            for (x in 1 until 150) {
                steep = max(steep, lum(dst.data[row + x]) - lum(dst.data[row + x - 1]))
                lo = min(lo, lum(dst.data[row + x]))
                hi = max(hi, lum(dst.data[row + x]))
            }
            return Triple(steep, lo, hi)
        }
        val (plain, _, _) = steepest(FilterParams(noise = 0.01f, sharpen = 0f, overshoot = 0f, clarity = 0f))
        val (steep, lo, hi) = steepest(hd)
        assertTrue("steepness $steep vs plain $plain", steep > plain * 1.15)
        assertTrue("range $lo..$hi", lo > 40 - 12 && hi < 200 + 12)
    }

    @Test fun noiseInFlatAreasCalmsDown() {
        val r = Random(7)
        val src = image(64, 64) { _, _ -> gray(128 + r.nextInt(-3, 4)) }
        val dst = ArrayPixels(64, 64)
        EnhanceFilter(hd).run(src, dst)
        fun spread(a: IntArray): Double {
            val m = a.map { lum(it) }.average()
            return a.map { (lum(it) - m) * (lum(it) - m) }.average()
        }
        assertTrue(spread(dst.data) < spread(src.data) * 0.6)
    }

    @Test fun bandsAndRegionsGiveTheSamePixels() {
        val r = Random(11)
        val src = image(150, 170) { x, y -> (0xFF shl 24) or (((x * 7 + y * 3 + r.nextInt(0, 30)) and 0xFF) shl 16) or (((x * y / 9) and 0xFF) shl 8) or ((y * 5 + r.nextInt(0, 20)) and 0xFF) }
        val whole = ArrayPixels(270, 300)
        EnhanceFilter(hd).run(src, whole)
        val parts = ArrayPixels(270, 300)
        val f = EnhanceFilter(hd)
        f.run(src, parts, intArrayOf(0, 0, 270, 133))
        f.run(src, parts, intArrayOf(0, 133, 270, 300))
        var same = 0
        for (i in whole.data.indices) {
            val a = whole.data[i]
            val b = parts.data[i]
            if (a == b) same++
            for (s in intArrayOf(16, 8, 0)) assertTrue(abs(((a shr s) and 0xFF) - ((b shr s) and 0xFF)) <= 2)
        }
        assertTrue("$same of ${whole.data.size} identical", same > whole.data.size * 0.99)
        val some = ArrayPixels(270, 300, IntArray(270 * 300) { 0x12345678 })
        EnhanceFilter(hd).run(src, some, intArrayOf(40, 50, 200, 210))
        for (y in 0 until 300) for (x in 0 until 270) {
            val inside = x in 40 until 200 && y in 50 until 210
            if (!inside) assertEquals(0x12345678, some.data[y * 270 + x]) else assertTrue(some.data[y * 270 + x] != 0x12345678)
        }
    }

    @Test fun superResolutionOnlyForPhotosThatAreEnlarged() {
        assertEquals(480 to 360, SuperResolution.inputSize(480, 360, 5.33f, 300_000))
        val (w, h) = SuperResolution.inputSize(1000, 750, 2.56f, 300_000)!!
        assertTrue(abs(w * h - 300_000) < 3_000)
        assertEquals(null, SuperResolution.inputSize(1080, 1440, 1.0f, 300_000))
    }
}
