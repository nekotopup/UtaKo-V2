package com.utako.app.ui.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.Log
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A video from the gallery used as the poster's background (or as the moving person layer). */
internal data class PosterVideo(
    val uri: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val hasAudio: Boolean,
    val startMs: Long = 0L,
)

/** A video frame for the moving modes, upright, with an optional person matte at its own size. */
internal class VideoFrame(val bitmap: Bitmap, val fullW: Int, val fullH: Int, val matte: FrameMatte? = null)

/** One frame's person matte: [w] x [h] alpha bytes. */
internal class FrameMatte(val alpha: ByteArray, val w: Int, val h: Int)

/** Applies the loop's end cross-fade into the lead-in frames, in place, on the reading thread. */
internal fun blendLoopFrame(frame: Bitmap, tMs: Float, lengthMs: Long, fadeMs: Long, leadIn: List<Bitmap>): Bitmap {
    val fade = PosterClip.loopFade(tMs, lengthMs, fadeMs, leadIn.size) ?: return frame
    val alpha = (fade.alpha * 255).roundToInt()
    if (alpha <= 0) return frame
    Canvas(frame).drawBitmap(
        leadIn[fade.index], null, RectF(0f, 0f, frame.width.toFloat(), frame.height.toFloat()),
        Paint(Paint.FILTER_BITMAP_FLAG).apply { this.alpha = alpha },
    )
    return frame
}

/** The person layer of a video frame: frame pixels masked by its matte (scaled to the frame). */
internal fun maskFramePerson(frame: VideoFrame): Bitmap? {
    val mask = frame.matte ?: return null
    val w = frame.bitmap.width
    val h = frame.bitmap.height
    if (w < 1 || h < 1) return null
    val srcMask = IntArray(mask.w * mask.h) { (mask.alpha[it].toInt() and 0xFF) shl 24 }
    val maskBmp = Bitmap.createBitmap(mask.w, mask.h, Bitmap.Config.ARGB_8888).apply { setPixels(srcMask, 0, mask.w, 0, 0, mask.w, mask.h) }
    val scaled = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    Canvas(scaled).drawBitmap(maskBmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
    maskBmp.recycle()
    val ap = IntArray(w * h)
    scaled.getPixels(ap, 0, w, 0, 0, w, h)
    scaled.recycle()
    val px = IntArray(w * h)
    frame.bitmap.getPixels(px, 0, w, 0, 0, w, h)
    for (i in px.indices) px[i] = (px[i] and 0x00FFFFFF) or (ap[i] and 0xFF000000.toInt())
    return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
}

/** Rules of a moving poster's video part and loop cross-fade (plain maths, ported from Auvalys). */
internal object PosterClip {
    val LENGTHS = listOf(8, 10, 12, 15)
    const val DEFAULT_LENGTH = 10
    const val MIN_VIDEO_MS = 2_000L
    const val LOOP_FADE_MS = 400L

    fun lengths(videoMs: Long?): List<Int> {
        if (videoMs == null || videoMs <= 0) return LENGTHS
        val fit = LENGTHS.filter { it * 1000L <= videoMs }
        if (fit.isNotEmpty()) return fit
        val own = (videoMs / 1000).toInt()
        return if (own * 1000L >= MIN_VIDEO_MS) listOf(own) else emptyList()
    }

    fun length(chosen: Int, videoMs: Long?): Int {
        val options = lengths(videoMs)
        if (options.isEmpty()) return DEFAULT_LENGTH
        if (chosen in options) return chosen
        return options.minByOrNull { kotlin.math.abs(it - chosen) } ?: options.first()
    }

    fun videoStart(startMs: Long, lengthMs: Long, videoMs: Long): Long = startMs.coerceIn(0, max(0, videoMs - lengthMs))

    fun defaultVideoStart(lengthMs: Long, videoMs: Long): Long = if (videoMs >= lengthMs + LOOP_FADE_MS) LOOP_FADE_MS else 0L

    fun loopFadeMs(startMs: Long): Long = min(LOOP_FADE_MS, max(0, startMs))

    class LoopFade(val alpha: Float, val index: Int)

    fun loopFade(tMs: Float, lengthMs: Long, fadeMs: Long, frames: Int): LoopFade? {
        if (fadeMs <= 0 || frames <= 0) return null
        val from = lengthMs - fadeMs
        if (tMs < from) return null
        val f = ((tMs - from) / fadeMs).coerceIn(0f, 1f)
        val alpha = f * f * (3 - 2 * f)
        if (alpha <= 0f) return null
        val index = ((tMs - from) * 30f / 1000f).toInt().coerceIn(0, frames - 1)
        return LoopFade(alpha, index)
    }

    private fun even(v: Float): Int = max(2, (v / 2f).roundToInt() * 2)

    fun captureSize(videoW: Int, videoH: Int, displayW: Float, displayH: Float, maxLong: Int): Pair<Int, Int> {
        val k = min(1f, max(displayW / videoW, displayH / videoH)).coerceAtLeast(0.05f)
        var w = videoW * k
        var h = videoH * k
        val long = max(w, h)
        if (long > maxLong) {
            w *= maxLong / long
            h *= maxLong / long
        }
        return even(w) to even(h)
    }
}

/**
 * Reads video facts and single frames with the platform's MediaMetadataRetriever, plus the lead-in frames used by the
 * loop cross-fade. Ported from Auvalys.
 */
internal object VideoSource {
    private const val TAG = "UtakoPoster"

    class Info(val durationMs: Long, val width: Int, val height: Int, val rotation: Int, val hasAudio: Boolean)

    fun read(context: Context, uri: Uri): Info? =
        withRetriever(context, uri) { r ->
            if (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") return@withRetriever null
            val duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: return@withRetriever null
            val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: return@withRetriever null
            val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: return@withRetriever null
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val audio = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            val turned = ((rot % 360) + 360) % 180 == 90
            if (w <= 0 || h <= 0 || duration <= 0) null else Info(duration, if (turned) h else w, if (turned) w else h, rot, audio)
        }

    fun keepAccess(context: Context, uri: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }

    fun frame(context: Context, uri: Uri, timeMs: Long, maxSide: Int, info: Info): Bitmap? =
        withRetriever(context, uri) { r -> grab(r, timeMs, maxSide, info, MediaMetadataRetriever.OPTION_CLOSEST) }

    fun leadIn(context: Context, uri: Uri, startMs: Long, fadeMs: Long, w: Int, h: Int, info: Info): List<Bitmap> {
        if (fadeMs <= 0) return emptyList()
        val n = (fadeMs * 30 / 1000).toInt().coerceAtLeast(1)
        return withRetriever(context, uri) { r ->
            val out = ArrayList<Bitmap>(n)
            for (i in 0 until n) {
                val t = startMs - fadeMs + i * 1000L / 30
                val b = grab(r, t.coerceAtLeast(0), max(w, h), info, MediaMetadataRetriever.OPTION_CLOSEST) ?: break
                out += if (b.width == w && b.height == h) b else Bitmap.createScaledBitmap(b, w, h, true).also { if (it !== b) b.recycle() }
            }
            if (out.size < n) {
                out.forEach { it.recycle() }
                emptyList()
            } else out
        } ?: emptyList()
    }

    private fun grab(r: MediaMetadataRetriever, timeMs: Long, maxSide: Int, info: Info, option: Int): Bitmap? {
        val us = timeMs * 1000
        val raw =
            try {
                if (Build.VERSION.SDK_INT >= 27) {
                    val side = minOf(maxSide, max(info.width, info.height))
                    r.getScaledFrameAtTime(us, option, side, side)
                } else {
                    r.getFrameAtTime(us, option)
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "frame at $timeMs ms failed", e)
                null
            } catch (e: OutOfMemoryError) {
                null
            } ?: return null
        return upright(raw, info, maxSide)
    }

    private fun upright(b: Bitmap, info: Info, maxSide: Int): Bitmap {
        var bmp = b
        val wantPortrait = info.height > info.width
        val isPortrait = bmp.height > bmp.width
        if (info.width != info.height && wantPortrait != isPortrait) {
            val m = Matrix().apply { postRotate(info.rotation.toFloat()) }
            bmp = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true).also { if (it !== b) b.recycle() }
        }
        val long = max(bmp.width, bmp.height)
        if (long > maxSide) {
            val k = maxSide / long.toFloat()
            bmp = Bitmap.createScaledBitmap(bmp, max(1, (bmp.width * k).roundToInt()), max(1, (bmp.height * k).roundToInt()), true).also { if (it !== bmp) bmp.recycle() }
        }
        if (bmp.config != Bitmap.Config.ARGB_8888) bmp = bmp.copy(Bitmap.Config.ARGB_8888, false).also { bmp.recycle() }
        return bmp
    }

    private fun <T> withRetriever(context: Context, uri: Uri, block: (MediaMetadataRetriever) -> T?): T? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            block(r)
        } catch (e: RuntimeException) {
            Log.w(TAG, "video $uri cannot be read", e)
            null
        } finally {
            runCatching { r.release() }
        }
    }
}
