package com.utako.app.ui.share.cutout

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Turns the network's mattes of some frames into a steady matte for every frame (video cut-out).
 * Where the picture stays, uncertain parts hold instead of flickering; where it moves, the matte follows at once.
 * Plain JVM code, ported from Auvalys.
 */
internal class MatteTimeline(private val w: Int, private val h: Int, private val prior: ByteArray? = null, private val emit: (Int, ByteArray) -> Unit) {
    companion object {
        const val SHORT = 2
        const val LONG = 8
        const val ON = 0.75f
        const val OFF = 0.5f
        const val RATE = 0.3f
        const val CALM = 4f
        const val MOVE = 14f
    }

    private val size = w * h

    private class Key(val index: Int, val raw: ByteArray)
    private class Picture(val index: Int, val luma: ByteArray)

    private val keys = ArrayList<Key>()
    private var first = 0
    private var added = 0
    private var centre = 0
    private val count = ByteArray(size)
    private var winLo = 0
    private var winHi = 0
    private val pictures = ArrayDeque<Picture>()
    private var lastPicture = -1
    private var prevIndex = -1
    private var prevMedian = ByteArray(size)
    private var prevShare = ByteArray(size)
    private var curMedian = ByteArray(size)
    private var curShare = ByteArray(size)
    private val state = FloatArray(size)
    private val ref = FloatArray(size)
    private var started = false
    private val target = ByteArray(size)
    private val share = ByteArray(size)
    private val y = IntArray(size)
    private val d = IntArray(size)
    private val tmp = IntArray(size)
    private val rounded = ByteArray(size)
    private val eroded = ByteArray(size)
    private val out = ByteArray(size)
    private val sorted = IntArray(2 * SHORT + 1)
    private var next = 0
    private var finished = false

    val emitted: Int get() = next

    fun frame(index: Int, luma: ByteArray) {
        check(!finished) { "finished" }
        require(luma.size == size) { "wrong size" }
        require(index > lastPicture) { "frames must come in order" }
        pictures.addLast(Picture(index, luma))
        lastPicture = index
    }

    fun add(index: Int, raw: ByteArray) {
        check(!finished) { "finished" }
        require(raw.size == size) { "wrong size" }
        require(keys.isEmpty() || index > keys.last().index) { "frames must come in order" }
        keys += Key(index, raw)
        added++
        while (centre + LONG < added) ready(centre++)
    }

    fun finish(lastIndex: Int) {
        if (finished) return
        finished = true
        if (added == 0) return
        while (centre < added) ready(centre++)
        while (next <= lastIndex) push(next, prevMedian, prevShare, prevMedian, prevShare, 0f)
    }

    private fun key(n: Int): Key = keys[n - first]

    private fun ready(c: Int) {
        val lo = max(0, c - LONG)
        val hi = min(added, c + LONG + 1)
        while (winHi < hi) count(key(winHi++).raw, 1)
        while (winLo < lo) count(key(winLo++).raw, -1)
        val n = winHi - winLo
        for (i in 0 until size) curShare[i] = (((count[i].toInt() and 0xFF) * 255 + n / 2) / n).toByte()
        median(c)
        val k = key(c)
        if (prevIndex < 0) {
            while (next < k.index) push(next, curMedian, curShare, curMedian, curShare, 0f)
        } else {
            val span = (k.index - prevIndex).toFloat()
            while (next < k.index) push(next, prevMedian, prevShare, curMedian, curShare, (next - prevIndex) / span)
        }
        prevIndex = k.index
        prevMedian = curMedian.also { curMedian = prevMedian }
        prevShare = curShare.also { curShare = prevShare }
        while (first < winLo && first < c + 1 - SHORT) {
            keys.removeAt(0)
            first++
        }
    }

    private fun count(raw: ByteArray, by: Int) {
        for (i in 0 until size) if ((raw[i].toInt() and 0xFF) >= 128) count[i] = (count[i] + by).toByte()
    }

    private fun median(c: Int) {
        val a = Array(2 * SHORT + 1) { j -> key((c - SHORT + j).coerceIn(first, added - 1)).raw }
        val v = sorted
        for (i in 0 until size) {
            val x0 = a[0][i]
            var same = true
            for (j in 1 until a.size) {
                if (a[j][i] != x0) {
                    same = false
                    break
                }
            }
            if (same) {
                curMedian[i] = x0
                continue
            }
            for (j in a.indices) {
                val x = a[j][i].toInt() and 0xFF
                var p = j
                while (p > 0 && v[p - 1] > x) {
                    v[p] = v[p - 1]
                    p--
                }
                v[p] = x
            }
            curMedian[i] = v[a.size / 2].toByte()
        }
    }

    private fun push(f: Int, medA: ByteArray, shareA: ByteArray, medB: ByteArray, shareB: ByteArray, t: Float) {
        MatteOps.lerp(medA, medB, t, target)
        MatteOps.lerp(shareA, shareB, t, share)
        while (pictures.isNotEmpty() && pictures.first().index < f) pictures.removeFirst()
        val pic = pictures.firstOrNull()?.takeIf { it.index == f }?.also { pictures.removeFirst() }
        if (pic != null) {
            for (i in 0 until size) y[i] = (pic.luma[i].toInt() and 0xFF) shl 4
            MatteOps.box(y, w, h, 1, tmp)
        }
        val on = (ON * 255f).roundToInt()
        val off = (OFF * 255f).roundToInt()
        if (!started) {
            started = true
            val start = prior ?: target
            for (i in 0 until size) {
                state[i] = want((start[i].toInt() and 0xFF).toFloat(), (target[i].toInt() and 0xFF).toFloat(), share[i].toInt() and 0xFF, on, off)
                ref[i] = if (pic != null) y[i] / 16f else 0f
            }
        }
        if (pic != null) {
            for (i in 0 until size) d[i] = abs(y[i] - (ref[i] * 16f).roundToInt())
            MatteOps.box(d, w, h, 2, tmp)
        }
        val span = MOVE - CALM
        for (i in 0 until size) {
            val g = if (pic == null) 1f else ((d[i] / 16f - CALM) / span).coerceIn(0f, 1f)
            val s = state[i]
            val tv = (target[i].toInt() and 0xFF).toFloat()
            val hold = want(s, tv, share[i].toInt() and 0xFF, on, off)
            val v = s + g * (tv - s) + (1f - g) * RATE * (hold - s)
            state[i] = v
            if (pic != null && g > 0f) ref[i] += g * (y[i] / 16f - ref[i])
            rounded[i] = v.roundToInt().coerceIn(0, 255).toByte()
        }
        MatteOps.erode(rounded, w, h, eroded)
        MatteOps.edge(eroded, out)
        emit(f, out)
        next = f + 1
    }

    private fun want(s: Float, tv: Float, share: Int, on: Int, off: Int): Float =
        when {
            share >= on && tv > s -> tv
            share <= off && tv < s -> tv
            else -> s
        }
}
