package com.utako.app.ui.share.cutout

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Which frames a video cut-out covers and when a finished one still fits the poster, as plain maths.
 * Times are relative to the part's start: the lead-in has negative times, the part itself runs 0..[lengthMs].
 */
internal class VideoCutPlan(val startMs: Long, val lengthMs: Long, val fadeMs: Long, val fps: Int = 30) {
    val leadInFrames: Int = ((fadeMs * fps + 999) / 1000).toInt()
    val mainFrames: Int = ((lengthMs * fps + 999) / 1000).toInt()
    val totalFrames: Int get() = leadInFrames + mainFrames

    fun leadInTimeUs(relUs: Long): Long = relUs - fadeMs * 1000
    fun leadInFrameUs(i: Int): Long = -fadeMs * 1000 + i * 1_000_000L / fps

    companion object {
        fun previewSize(videoW: Int, videoH: Int, longSide: Int): Pair<Int, Int> {
            val k = min(1f, longSide / max(videoW, videoH).toFloat())
            return even(videoW * k) to even(videoH * k)
        }

        fun netSize(w: Int, h: Int, short: Int): Pair<Int, Int> {
            val k = short / min(w, h).toFloat()
            var nw = (w * k / 32f).roundToInt() * 32
            var nh = (h * k / 32f).roundToInt() * 32
            if (max(nw, nh) > 1024) {
                val f = 1024f / max(nw, nh)
                nw = (nw * f / 32f).toInt() * 32
                nh = (nh * f / 32f).toInt() * 32
            }
            return max(32, nw) to max(32, nh)
        }

        private fun even(v: Float) = max(2, (v / 2f).roundToInt() * 2)
    }
}

enum class CutQuality { FAST, FINE }

/** What a finished video cut-out on the disk is for. */
data class VideoCutMeta(
    val version: Int = VERSION,
    val uri: String,
    val startMs: Long,
    val lengthMs: Long,
    val fadeMs: Long,
    val frames: Int,
    val maskW: Int,
    val maskH: Int,
    val previewW: Int,
    val previewH: Int,
    val videoW: Int,
    val videoH: Int,
    val quality: CutQuality = CutQuality.FAST,
) {
    fun covers(uri: String, startMs: Long, lengthMs: Long): Boolean =
        version == VERSION && this.uri == uri && this.startMs == startMs && lengthMs <= this.lengthMs && frames > 0

    companion object {
        const val VERSION = 1

        internal fun toJson(m: VideoCutMeta): String = org.json.JSONObject().apply {
            put("version", m.version); put("uri", m.uri); put("startMs", m.startMs); put("lengthMs", m.lengthMs)
            put("fadeMs", m.fadeMs); put("frames", m.frames); put("maskW", m.maskW); put("maskH", m.maskH)
            put("previewW", m.previewW); put("previewH", m.previewH); put("videoW", m.videoW); put("videoH", m.videoH)
            put("quality", m.quality.name)
        }.toString()

        internal fun fromJson(text: String): VideoCutMeta? = runCatching {
            val o = org.json.JSONObject(text)
            VideoCutMeta(
                version = o.optInt("version", VERSION), uri = o.getString("uri"), startMs = o.getLong("startMs"),
                lengthMs = o.getLong("lengthMs"), fadeMs = o.getLong("fadeMs"), frames = o.getInt("frames"),
                maskW = o.getInt("maskW"), maskH = o.getInt("maskH"), previewW = o.getInt("previewW"),
                previewH = o.getInt("previewH"), videoW = o.getInt("videoW"), videoH = o.getInt("videoH"),
                quality = if (o.optString("quality") == CutQuality.FINE.name) CutQuality.FINE else CutQuality.FAST,
            )
        }.getOrNull()
    }
}
