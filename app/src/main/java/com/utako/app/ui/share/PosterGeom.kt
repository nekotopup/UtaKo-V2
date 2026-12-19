package com.utako.app.ui.share

import android.graphics.Matrix
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Geometry ported 1:1 from Auvalys: format working sizes (e39.q0), the 3x3 card projection
 * (t01 / w01 CardSpot) and the initial layout generator (qy0.b / qy0.c).
 */
internal data class CardSpot(
    val x: Float, val y: Float, val width: Float,
    val roll: Float = 0f, val yaw: Float = 0f, val pitch: Float = 0f,
    val elevation: Float = 48f, val playhead: Float = 0f,
    val overPerson: Boolean = false,
)

private const val GOLD = 0.6180339887f
private const val PHI = 1.618034f
private const val HYP = 2203.2705f // hypot(1080, 1920)

/** Auvalys e39.q0: base poster size keeps 1080x1920 area, max side 1920, rounded like a65.L. */
internal fun posterBaseSize(ratioW: Double, ratioH: Double): Pair<Int, Int> {
    val s = sqrt(2073600.0 / (ratioW * ratioH))
    var w = ratioW * s
    var h = ratioH * s
    val m = max(w, h) / 1920.0
    if (m > 1.0) { w /= m; h /= m }
    return w.roundToInt() to h.roundToInt()
}

private fun clamp(v: Float, lo: Float, hi: Float) = if (lo <= hi) v.coerceIn(lo, hi) else lo

/** qy0.h: card width limit. */
private fun sizeH(a: Float, b: Float): Float = max(160f, min(min(a, b / 1.5f), 960f))

/** qy0.e / xi0.b: bottom edge left for the layout (watermark band). */
internal fun posterBottomEdge(w: Int, h: Int): Float = h - (w * 168f / 1080f)

private fun phase(i: Int): Float = ((i * GOLD + 0.33333334f) % 1f + 1f) % 1f

private fun hxaB(v: Float, a: Float, b: Float, c: Float): Float = (v * a + b) * c

/** qy0.d: how far a span must move to fit inside [0, total]. */
private fun fitShift(minV: Float, maxV: Float, total: Float): Float {
    if (maxV - minV > total) return total / 2f - (minV + maxV) / 2f
    if (minV < 0f) return -minV
    if (maxV > total) return total - maxV
    return 0f
}

/** qy0.c: keeps a card's rotated bounding box inside the poster, width clamped like the UI does. */
internal fun clampSpot(s: CardSpot, w: Int, h: Int): CardSpot {
    val width = clamp(s.width, 160f, 960f)
    val f2 = 1.5f * width
    val rad = Math.toRadians(s.roll.toDouble())
    val sa = abs(sin(rad).toFloat()); val ca = abs(cos(rad).toFloat())
    val f3 = f2 * sa + width * ca
    val f4 = f2 * ca + width * sa
    val bottom = posterBottomEdge(w, h)
    val dx = fitShift(s.x - f3 / 2f, s.x + f3 / 2f, w.toFloat())
    val dy = fitShift(s.y - f4 / 2f, s.y + f4 / 2f, bottom)
    if (dx == 0f && dy == 0f && width == s.width) return s
    return s.copy(x = s.x + dx, y = s.y + dy, width = width)
}

/** t01.h: rotation matrix for roll/yaw/pitch (x, y, z basis). */
private fun rotation(spot: CardSpot, vx: Float, vy: Float, vz: Float, out: FloatArray, at: Int) {
    val roll = Math.toRadians(spot.roll.toDouble())
    val pitch = Math.toRadians(clamp(spot.pitch, -75f, 75f).toDouble())
    val yaw = Math.toRadians(clamp(spot.yaw, -75f, 75f).toDouble())
    val x1 = cos(roll) * vx - sin(roll) * vy
    val y1 = cos(roll) * vy + sin(roll) * vx
    val y2 = sin(pitch) * vz + cos(pitch) * y1
    val z2 = cos(pitch) * vz + sin(pitch) * (-y1)
    val x3 = sin(yaw) * z2 + cos(yaw) * x1
    val z3 = cos(yaw) * z2 + sin(yaw) * (-x1)
    out[at] = x3.toFloat(); out[at + 1] = y2.toFloat(); out[at + 2] = z3.toFloat()
}

/** t01.a: 3x3 rotation matrix rows. */
private fun rotationMatrix(spot: CardSpot): FloatArray {
    val m = FloatArray(9)
    rotation(spot, 1f, 0f, 0f, m, 0)
    rotation(spot, 0f, 1f, 0f, m, 3)
    rotation(spot, 0f, 0f, 1f, m, 6)
    return m
}

/** t01.b: camera distance for a card. */
private fun cameraDistance(spot: CardSpot): Float {
    val focal = (clamp(50f, 18f, 200f) / 43.27f) * HYP
    val w = spot.width
    val diag = hypot(w, w * 720f / 480f)
    return max(focal, (spot.width / 480f * 16f + diag / 2f) * 1.5f)
}

/** t01.d: 3x3 homography mapping card-local 480x720 coordinates to poster coordinates. */
internal fun cardMatrix(spot: CardSpot, cardW: Float = 480f, cardH: Float = 720f): FloatArray {
    val f2 = spot.width / cardW
    val r = rotationMatrix(spot)
    val f3 = r[0] * f2; val f4 = r[1] * f2; val f5 = r[2] * f2
    val f6 = r[3] * f2; val f7 = r[4] * f2; val f8 = r[5] * f2
    val dist = cameraDistance(spot)
    val depth = (spot.width / 480f) * 0f
    val x0 = -cardW / 2f; val y0 = cardH / 2f
    val tx = (r[6] * depth) + (x0 * f3 - y0 * f6)
    val ty = (r[7] * depth) + (x0 * f4 - y0 * f7)
    val tz = (depth * r[8]) + (x0 * f5 - y0 * f8)
    val f14 = spot.x; val f16 = spot.y
    val f15 = 1f - tz / dist
    return floatArrayOf(
        f3 - (f14 * f5) / dist, f6 - (f14 * f8) / dist, f14 * f15 + tx,
        f4 - (f16 * f5) / dist, f7 - (f16 * f8) / dist, f16 * f15 + ty,
        -f5 / dist, -f8 / dist, f15,
    )
}

/** t01.f: projects a card-local point through the homography. */
internal fun projectCard(m: FloatArray, x: Float, y: Float): Pair<Float, Float> {
    val w = m[6] * x + m[7] * y + m[8]
    if (abs(w) < 1e-6f) return 0f to 0f
    return ((m[0] * x + m[1] * y + m[2]) / w) to ((m[3] * x + m[4] * y + m[5]) / w)
}

/** Android Matrix version of the homography (local 480x720 -> poster). */
internal fun cardAndroidMatrix(spot: CardSpot): Matrix {
    val m = cardMatrix(spot)
    return Matrix().apply { setValues(floatArrayOf(m[0], m[1], m[2], m[3], m[4], m[5], m[6], m[7], m[8])) }
}

/**
 * qy0.b port: initial card spots for one layout.
 * [auvalysOrdinal] follows Auvalys er4: 0 GRID, 1 SHELF, 2 TOWER, 3 HERO, 4 HALO, 5 CAROUSEL, 6 PILE, 7 STEPS, 8 RIBBON.
 */
internal fun posterLayoutSpots(
    auvalysOrdinal: Int, count: Int, w: Int, h: Int,
    pointX: Float? = null, pointY: Float? = null,
): List<CardSpot> {
    if (count <= 0) return emptyList()
    val left = 60f; val top = 60f; val right = w - 60f; val bottom = posterBottomEdge(w, h)
    val areaW = right - left
    val areaH = bottom - top
    val cx = (left + right) / 2f
    val cy = (top + bottom) / 2f
    val portrait = h > w
    val raw: List<CardSpot> = when (auvalysOrdinal) {
        0 -> { // GRID
            var cols = 1
            var best = 0f
            for (c in 1..count) {
                val rows = ceil(count.toDouble() / c).toInt()
                val cell = (areaW - (c - 1) * 48f) / c
                val cand = min(cell, ((areaH - (rows - 1) * 48f) / rows) / 1.5f)
                if (cand > best) { best = cand; cols = c }
            }
            val cell = min(best, 960f)
            val rows = ceil(count.toDouble() / cols).toInt()
            val cellH = cell * 1.5f
            val startY = cy - (((rows - 1) * 48f + rows * cellH) / 2f)
            List(count) { i ->
                val row = i / cols
                val first = row * cols
                val rowCount = min(cols, count - first)
                val col = i - first
                val x = cell / 2f + (cell + 48f) * col + (cx - (((rowCount - 1) * 48f + rowCount * cell) / 2f))
                val y = cellH / 2f + (cellH + 48f) * row + startY
                CardSpot(x, y, cell, elevation = (if ((row + col) % 2 == 0) 1f else 1.5f) * 48f)
            }.mapIndexed { i, s -> clampSpot(s.copy(playhead = phase(i)), w, h) }
        }
        1 -> { // SHELF
            val cap = areaH * (if (portrait) 0.5f else 0.8f)
            val n = count.toFloat()
            val gap = (areaW - (n - 1) * 48f) / n
            val tall = gap >= 288f
            val base = if (tall) gap else areaW / (n - (n - 1) / 3f)
            val cardH = sizeH(base, cap)
            val step = if (tall) cardH + 48f else cardH * 2f / 3f
            val half = cardH * 1.5f / 2f
            val y = min((areaH * 2f / 3f) + 60f + half, bottom - half)
            val halfN = (count - 1) / 2f
            List(count) { i ->
                val off = i - halfN
                val yaw = if (count == 1) 0f else (-30f * off) / max(1f, halfN)
                val elev = (1.5f - (abs(off) * 0.5f) / max(1f, halfN)) * 48f
                val s = CardSpot(cx + off * step, y, cardH, yaw = yaw, elevation = elev)
                clampSpot(s.copy(playhead = phase(i)), w, h)
            }
        }
        2 -> { // TOWER
            val widthFac = if (portrait) 0.5f else 0.33333334f
            val cardW = sizeH(areaW * widthFac, areaH / (count - (count - 1) * 0.25f))
            val cellH = cardW * 1.5f
            val x = if (pointX == null || pointX <= cx) right - cardW * 3f / 5f else cardW * 3f / 5f + 60f
            val startY = cy - ((count * cellH - ((count - 1) * cellH * 0.25f)) / 2f)
            List(count) { i ->
                val sign = if (i % 2 == 0) 1f else -1f
                val px = sign * cardW / 10f + x
                val py = i * cellH * 0.75f + (cellH / 2f + startY)
                val elev = min(i / 2f + 1f, 4f) * 48f
                val s = CardSpot(px, py, cardW, roll = -sign * 3f, elevation = elev)
                clampSpot(s.copy(playhead = phase(i)), w, h)
            }
        }
        3 -> { // HERO
            val cardH = sizeH(areaW * (if (count == 1) 0.8f else 1f / PHI), areaH * 4f / 5f)
            val small = cardH * 2f / 3f
            val main = CardSpot(cx, cy, cardH, elevation = 144f, playhead = phase(0))
            val rest = (0 until count - 1).map { k ->
                val sign = if (k % 2 == 0) -1f else 1f
                val ring = k / 2 + 1
                val s = CardSpot(
                    cx + (((ring - 0.5f) * small / 2f + cardH / 2f) * sign),
                    cy - (small * ring / 6f),
                    small, roll = sign * 6f * ring, yaw = -sign * 12f, elevation = 48f / ring,
                )
                clampSpot(s.copy(playhead = phase(k + 1)), w, h)
            }
            listOf(clampSpot(main.copy(width = cardH), w, h)) + rest
        }
        4 -> { // HALO
            val px = if (pointX != null) clamp(pointX, 60f, right) else cx
            val py = if (pointY != null) clamp(pointY, 60f, bottom) else cy
            val cardH = sizeH(areaW * (if (count <= 4) 0.5f else 0.4f), areaH * 2f / 5f)
            val radX = max(areaW / 2f - cardH / 2f, cardH * 3f / 5f)
            val radY = max(areaH / 2f - (cardH * 1.5f) / 2f, 4f * cardH / 5f)
            val rawList: List<CardSpot> = if (count == 1) {
                val a = Math.toRadians(135.0)
                listOf(CardSpot((radX * cos(a)).toFloat() + px, (radY * sin(a)).toFloat() + py, cardH * 6f / 5f, roll = -4f, yaw = 14f, elevation = 72f))
            } else if (pointX != null || count < 3) {
                List(count) { i ->
                    val a = Math.toRadians(((i + 0.5) * 300.0) / count + 300.0)
                    val sn = sin(a).toFloat(); val cs = cos(a).toFloat()
                    CardSpot(
                        radX * cs + px, radY * sn + py, cardH * ((sn + 5f) / 6f),
                        roll = (((i * GOLD) % 1f) * 2f - 1f) * 8f + cs * 5f * sn,
                        yaw = cs * -22f, elevation = hxaB(sn, 0.75f, 1.25f, 48f),
                    )
                }
            } else {
                val card = sizeH(areaW * 3f / 8f, areaH * 2f / 5f)
                val rx = areaW / 2f - card / 2f
                val ry = areaH / 2f - (1.5f * card) / 2f
                val ringN = count - 1
                val stepDeg = 360.0 / ringN
                val main = CardSpot(cx, cy, card * 6f / 5f, roll = -1.5f, elevation = 144f)
                val rest = List(ringN) { j ->
                    val a = Math.toRadians(j * stepDeg + stepDeg / 2.0 + 270.0)
                    val cs = cos(a).toFloat(); val sn = sin(a).toFloat()
                    val mx = max(abs(cs), abs(sn))
                    val k = j + 1
                    CardSpot(
                        (rx * cs / mx) + cx, (ry * sn / mx) + cy, ((sn + 20f) * card) / 20f,
                        roll = (((k * GOLD) % 1f) * 2f - 1f) * 3f + cs * 8f * sn,
                        yaw = cs * -16f, elevation = ((sn / 2f) + 1f) * 48f,
                    )
                }
                listOf(main) + rest
            }
            rawList.mapIndexed { i, s -> clampSpot(s.copy(playhead = phase(i)), w, h) }
        }
        5 -> { // CAROUSEL
            val card = sizeH(areaW * (if (portrait) 0.5f else 0.3f), areaH * 0.5f)
            val radX = areaW / 2f - card / 3f
            val y = areaH * (if (portrait) 1f / PHI else 0.5f) + 60f
            List(count) { i ->
                val deg = if (count == 1) 0f else ((120f * i) / (count - 1)) - 60f
                val a = Math.toRadians(deg.toDouble())
                val sn = sin(a).toFloat(); val cs = cos(a).toFloat()
                val s = CardSpot(
                    cx + sn * radX, y - (1f - cs) * (card * 0.25f), hxaB(cs, 0.25f, 0.75f, card),
                    yaw = deg / 2f, elevation = hxaB(cs, 2.5f, 0.5f, 48f),
                )
                clampSpot(s.copy(playhead = phase(i)), w, h)
            }
        }
        6 -> { // PILE
            val card = sizeH((areaW - 48f) / 2f, areaH / 2f)
            val half = card * 1.5f / 2f
            val cyHole = clamp(h / PHI, 60f + half, bottom - half)
            List(count) { i ->
                val k = count - 1 - i
                val kf = k.toFloat()
                val radius = (card / 2f) * sqrt(kf)
                val a = Math.toRadians(kf * 360.0 / (PHI * PHI))
                val s = CardSpot(
                    cos(a).toFloat() * radius + cx, sin(a).toFloat() * radius + cyHole, card,
                    roll = hxaB(kf, 2.5f, 3f, if (k % 2 == 0) 1f else -1f),
                    elevation = (((i * 1.5f) / max(1, count - 1)) + 0.5f) * 48f,
                )
                clampSpot(s.copy(playhead = phase(i)), w, h)
            }
        }
        7 -> { // STEPS
            val card = if (portrait) sizeH((areaW - (count - 1) * 48f) / count, areaH * 0.75f)
            else sizeH(areaW * 0.55f, (areaH - (count - 1) * 48f) / count)
            val h15 = card * 1.5f
            List(count) { i ->
                val t = if (count == 1) 0.5f else i / (count - 1f)
                val s = CardSpot(
                    (areaW - card) * t + card / 2f + 60f,
                    (areaH - h15) * t + h15 / 2f + 60f,
                    card, yaw = 18f, elevation = (t + 0.5f) * 48f,
                )
                clampSpot(s.copy(playhead = phase(i)), w, h)
            }
        }
        8 -> { // RIBBON
            val n = count
            val card = sizeH((areaW / ((n - 1) * 0.75f + 1f)) * cos(Math.toRadians(-8.0)).toFloat(), areaH / 2f)
            val step = 0.75f * card
            val y = clamp((h * 2f) / 3f, 60f, bottom)
            val tan = tan(Math.toRadians(-8.0)).toFloat()
            List(count) { i ->
                val dx = (i - (n - 1) / 2f) * step
                val s = CardSpot(
                    cx + dx, dx * tan + y, card, roll = -8f,
                    elevation = (if (i % 2 == 0) 1f else 2f) * 48f,
                )
                clampSpot(s.copy(playhead = phase(i)), w, h)
            }
        }
        else -> emptyList()
    }
    return raw
}

/** eq7.h port: photo transform relative to the base poster size. */
internal fun posterPhotoMatrix(
    baseW: Int, baseH: Int, srcW: Int, srcH: Int,
    zoom: Float, shiftX: Float, shiftY: Float, rotate: Float, mirror: Boolean, fill: Boolean,
): Matrix {
    val m = Matrix()
    val scale = (if (fill) max(baseW.toFloat() / srcW, baseH.toFloat() / srcH) else min(baseW.toFloat() / srcW, baseH.toFloat() / srcH)) * zoom
    m.setScale(scale, scale)
    m.postTranslate(-baseW / 2f, -baseH / 2f)
    if (mirror) m.postScale(-1f, 1f)
    m.postRotate(rotate)
    m.postTranslate(baseW / 2f + shiftX * baseW * 0.5f, baseH / 2f + shiftY * baseH * 0.5f)
    return m
}

internal fun posterLayoutOrdinalAuvalys(layoutName: String): Int = when (layoutName) {
    "GRID" -> 0
    "SHELF" -> 1
    "TOWER" -> 2
    "HERO" -> 3
    "HALO" -> 4
    "CAROUSEL" -> 5
    "PILE" -> 6
    "STEPS" -> 7
    "RIBBON" -> 8
    else -> 3
}
