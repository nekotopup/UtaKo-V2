package com.utako.app.ui.share.enhance

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import com.utako.app.ui.share.cutout.ModelPack
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The HD enhance of a small photo: Real-ESRGAN "realesr-general-x4v3" run by ONNX Runtime on the CPU, making the photo
 * four times as large and removing compression blocks and noise; the result is scaled to the poster's size. The model
 * ships packed (assets/poster/realesr.aumn) and is rebuilt into a float32 ONNX file once. Ported from Auvalys.
 */
internal object SuperResolution {
    private const val TAG = "UtakoEnhance"
    private const val ASSET = "poster/realesr.aumn"
    private const val MODEL_FILE = "realesr-general-x4v3-v1.onnx"
    const val SCALE = 4
    private const val TILE = 128
    private const val PAD = 10
    private const val CORE = TILE - 2 * PAD

    val supported: Boolean by lazy {
        runCatching { OrtEnvironment.getEnvironment(); true }.getOrElse {
            Log.w(TAG, "ONNX Runtime not available for the enhance", it)
            false
        }
    }

    class Cancel {
        @Volatile var cancelled = false
            private set
        @Volatile internal var run: OrtSession.RunOptions? = null

        fun cancel() {
            cancelled = true
            runCatching { run?.setTerminate(true) }
        }
    }

    fun run(context: Context, photo: Bitmap, outW: Int, outH: Int, cancel: Cancel, progress: (Float) -> Unit): Bitmap {
        val t0 = SystemClock.elapsedRealtime()
        val threads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)
        val file = ModelPack.unpack(context, ASSET, MODEL_FILE)
        val env = OrtEnvironment.getEnvironment()
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads)
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            runCatching { addConfigEntry("session.intra_op.allow_spinning", "0") }
        }
        val sw = photo.width
        val sh = photo.height
        val big = Bitmap.createBitmap(sw * SCALE, sh * SCALE, Bitmap.Config.ARGB_8888)
        val tilesX = (sw + CORE - 1) / CORE
        val tilesY = (sh + CORE - 1) / CORE
        val total = tilesX * tilesY
        var done = 0
        val tLoad = SystemClock.elapsedRealtime()
        env.createSession(file.absolutePath, options).use { session ->
            val loadMs = SystemClock.elapsedRealtime() - tLoad
            val plane = TILE * TILE
            val input = ByteBuffer.allocateDirect(4 * 3 * plane).order(ByteOrder.nativeOrder()).asFloatBuffer()
            val src = IntArray(sw * min(sh, TILE))
            val outPlane = TILE * SCALE * TILE * SCALE
            val outArr = FloatArray(3 * outPlane)
            val rows = IntArray(CORE * SCALE * CORE * SCALE)
            val runOptions = OrtSession.RunOptions()
            cancel.run = runOptions
            val tRun = SystemClock.elapsedRealtime()
            for (ty in 0 until tilesY) {
                val y0 = ty * CORE
                val top = y0 - PAD
                for (tx in 0 until tilesX) {
                    if (cancel.cancelled) throw CancellationException()
                    val x0 = tx * CORE
                    val left = x0 - PAD
                    for (r in 0 until TILE) {
                        val yy = (top + r).coerceIn(0, sh - 1)
                        photo.getPixels(src, 0, sw, 0, yy, sw, 1)
                        for (c in 0 until TILE) {
                            val px = src[(left + c).coerceIn(0, sw - 1)]
                            val i = r * TILE + c
                            input.put(i, ((px shr 16) and 0xFF) / 255f)
                            input.put(plane + i, ((px shr 8) and 0xFF) / 255f)
                            input.put(2 * plane + i, (px and 0xFF) / 255f)
                        }
                    }
                    input.rewind()
                    OnnxTensor.createTensor(env, input, longArrayOf(1, 3, TILE.toLong(), TILE.toLong())).use { tensor ->
                        session.run(mapOf("input" to tensor), runOptions).use { result ->
                            if (cancel.cancelled) throw CancellationException()
                            val out = result.get(0) as OnnxTensor
                            val fb = out.floatBuffer
                            fb.get(outArr, 0, min(outArr.size, fb.remaining()))
                        }
                    }
                    val cw = min(CORE, sw - x0) * SCALE
                    val ch = min(CORE, sh - y0) * SCALE
                    val ow = TILE * SCALE
                    for (r in 0 until ch) {
                        val sy = r + PAD * SCALE
                        for (c in 0 until cw) {
                            val i = sy * ow + c + PAD * SCALE
                            val red = (outArr[i] * 255f + 0.5f).toInt().coerceIn(0, 255)
                            val green = (outArr[outPlane + i] * 255f + 0.5f).toInt().coerceIn(0, 255)
                            val blue = (outArr[2 * outPlane + i] * 255f + 0.5f).toInt().coerceIn(0, 255)
                            rows[r * cw + c] = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
                        }
                    }
                    big.setPixels(rows, 0, cw, x0 * SCALE, y0 * SCALE, cw, ch)
                    done++
                    progress(0.97f * done / total)
                }
            }
            runOptions.close()
            cancel.run = null
            val runMs = SystemClock.elapsedRealtime() - tRun
            Log.i(TAG, "enhance HD network: ${sw}x$sh -> ${sw * SCALE}x${sh * SCALE} in $total tiles of $TILE px on $threads threads, ${runMs / max(1, total)} ms/tile, session $loadMs ms")
        }
        if (cancel.cancelled) {
            big.recycle()
            throw CancellationException()
        }
        val out = if (big.width == outW && big.height == outH) big else Bitmap.createScaledBitmap(big, outW, outH, true).also { if (it !== big) big.recycle() }
        progress(1f)
        Log.i(TAG, "enhance HD: ${sw}x$sh -> ${outW}x$outH in ${SystemClock.elapsedRealtime() - t0} ms")
        return out
    }

    fun inputSize(w: Int, h: Int, display: Float, maxPixels: Int): Pair<Int, Int>? {
        if (display < MIN_DISPLAY) return null
        val k = min(1f, sqrt(maxPixels / (w.toFloat() * h)))
        val iw = max(16, (w * k).roundToInt())
        val ih = max(16, (h * k).roundToInt())
        if (display / k < MIN_DISPLAY) return null
        return iw to ih
    }

    const val MIN_DISPLAY = 1.3f
}
