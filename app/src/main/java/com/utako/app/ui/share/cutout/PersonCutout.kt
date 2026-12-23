package com.utako.app.ui.share.cutout

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Why a cut-out did not give a person. */
enum class CutoutProblem { NO_PERSON, FAILED, OUT_OF_MEMORY, NOT_SUPPORTED }

class CutoutResult(
    /** The matte (ALPHA_8) at the source size, or null on a problem. */
    val mask: Bitmap?,
    val problem: CutoutProblem? = null,
)

/**
 * Automatic cut-out of a person with the MODNet portrait matting network, run by ONNX Runtime on the phone's CPU.
 * The model ships packed (assets/poster/modnet.aumn) and is rebuilt into a normal ONNX file once. Ported from Auvalys.
 */
internal object PersonCutout {
    private const val TAG = "UtakoCutout"
    private const val ASSET = "poster/modnet.aumn"
    private const val MODEL_FILE = "modnet-v1.onnx"

    @Volatile private var session: OrtSession? = null
    private val sessionLock = Any()

    val supported: Boolean by lazy {
        runCatching { OrtEnvironment.getEnvironment(); true }.getOrElse {
            Log.w(TAG, "ONNX Runtime not available", it)
            false
        }
    }

    private fun modelFile(context: Context): File = ModelPack.unpack(context, ASSET, MODEL_FILE)

    private fun session(context: Context): OrtSession =
        session ?: synchronized(sessionLock) {
            session ?: run {
                val env = OrtEnvironment.getEnvironment()
                val threads = (Runtime.getRuntime().availableProcessors() - 1).coerceIn(1, 4)
                val options = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(threads)
                    setInterOpNumThreads(1)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }
                env.createSession(modelFile(context).absolutePath, options).also { session = it }
            }
        }

    internal fun openSession(context: Context, threads: Int): OrtSession {
        val env = OrtEnvironment.getEnvironment()
        val file = synchronized(sessionLock) { modelFile(context) }
        val options = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(threads)
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            runCatching { addConfigEntry("session.intra_op.allow_spinning", "0") }
        }
        return env.createSession(file.absolutePath, options)
    }

    fun release() {
        synchronized(sessionLock) {
            runCatching { session?.close() }
            session = null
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

    fun lowRam(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
        return am.isLowRamDevice || am.memoryClass < 192
    }

    private fun sizes(context: Context): List<Int> = if (lowRam(context)) listOf(320, 256) else listOf(384, 320, 256)

    fun run(context: Context, photo: Bitmap, cancel: Cancel, progress: (Float) -> Unit): CutoutResult {
        if (!supported) return CutoutResult(null, CutoutProblem.NOT_SUPPORTED)
        val oldPriority = runCatching { Process.getThreadPriority(Process.myTid()) }.getOrDefault(0)
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
        try {
            progress(0.02f)
            val sess = try {
                session(context)
            } catch (t: Throwable) {
                Log.w(TAG, "model could not be loaded", t)
                return CutoutResult(null, if (t is OutOfMemoryError) CutoutProblem.OUT_OF_MEMORY else CutoutProblem.FAILED)
            }
            progress(0.12f)
            for (short in sizes(context)) {
                if (cancel.cancelled) throw CancellationException()
                val (nw, nh) = netSize(photo.width, photo.height, short)
                if (!enoughMemory(context, nw, nh)) continue
                try {
                    progress(0.2f)
                    val t0 = SystemClock.elapsedRealtime()
                    val matte = infer(sess, photo, nw, nh, mirror = false, cancel) ?: continue
                    progress(0.55f)
                    val t1 = SystemClock.elapsedRealtime()
                    val mirrored = infer(sess, photo, nw, nh, mirror = true, cancel) ?: continue
                    progress(0.92f)
                    val t2 = SystemClock.elapsedRealtime()
                    val result = refine(matte, mirrored, nw, nh, photo)
                    Log.i(TAG, "photo cut-out: ${photo.width}x${photo.height}, network ${nw}x$nh twice (photo ${t1 - t0} ms, mirror ${t2 - t1} ms), matte ${SystemClock.elapsedRealtime() - t2} ms, result ${result.problem ?: "ok"}")
                    return result
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    if (cancel.cancelled) throw CancellationException()
                    Log.w(TAG, "cut-out at $short failed, trying smaller", t)
                    System.gc()
                }
            }
            return CutoutResult(null, CutoutProblem.OUT_OF_MEMORY)
        } finally {
            runCatching { Process.setThreadPriority(oldPriority) }
        }
    }

    private fun netSize(w: Int, h: Int, short: Int): Pair<Int, Int> {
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

    internal fun enoughMemory(context: Context, nw: Int, nh: Int): Boolean {
        val need = nw.toLong() * nh * 720L + 40L * 1024 * 1024
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return true
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.availMem - 24L * 1024 * 1024 > need
    }

    private fun infer(sess: OrtSession, photo: Bitmap, nw: Int, nh: Int, mirror: Boolean, cancel: Cancel): FloatArray? {
        val scaled = Bitmap.createScaledBitmap(photo, nw, nh, true)
        val px = IntArray(nw * nh)
        scaled.getPixels(px, 0, nw, 0, 0, nw, nh)
        if (scaled !== photo) scaled.recycle()
        val plane = nw * nh
        val data = FloatBuffer.allocate(3 * plane)
        val arr = data.array()
        for (y in 0 until nh) {
            val row = y * nw
            for (x in 0 until nw) {
                val c = px[row + if (mirror) nw - 1 - x else x]
                val i = row + x
                arr[i] = (((c shr 16) and 0xFF) / 255f - 0.5f) / 0.5f
                arr[plane + i] = (((c shr 8) and 0xFF) / 255f - 0.5f) / 0.5f
                arr[2 * plane + i] = ((c and 0xFF) / 255f - 0.5f) / 0.5f
            }
        }
        val env = OrtEnvironment.getEnvironment()
        val runOptions = OrtSession.RunOptions()
        cancel.run = runOptions
        OnnxTensor.createTensor(env, data, longArrayOf(1, 3, nh.toLong(), nw.toLong())).use { input ->
            if (cancel.cancelled) throw CancellationException()
            sess.run(mapOf(sess.inputNames.first() to input), runOptions).use { result ->
                if (cancel.cancelled) throw CancellationException()
                val out = result.get(0) as? OnnxTensor ?: return null
                val fb = out.floatBuffer
                val matte = FloatArray(plane)
                fb.get(matte, 0, min(plane, fb.remaining()))
                return matte
            }
        }
    }

    private fun refine(matte: FloatArray, mirrored: FloatArray, nw: Int, nh: Int, photo: Bitmap): CutoutResult {
        val bytes = ByteArray(nw * nh)
        PhotoMatte.combine(matte, mirrored, nw, nh, bytes)
        PhotoMatte.tidy(bytes, nw, nh)
        var covered = 0
        for (b in bytes) if ((b.toInt() and 0xFF) > 127) covered++
        if (covered < bytes.size * 0.02f) return CutoutResult(null, CutoutProblem.NO_PERSON)
        val small = Bitmap.createBitmap(nw, nh, Bitmap.Config.ALPHA_8)
        small.copyPixelsFromBuffer(ByteBuffer.wrap(bytes))
        val full = Bitmap.createBitmap(photo.width, photo.height, Bitmap.Config.ALPHA_8)
        Canvas(full).drawBitmap(small, null, RectF(0f, 0f, photo.width.toFloat(), photo.height.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
        small.recycle()
        feather(full)
        return CutoutResult(full)
    }

    private fun feather(mask: Bitmap) {
        val w = mask.width
        val h = mask.height
        val buf = ByteBuffer.allocate(mask.rowBytes * h)
        mask.copyPixelsToBuffer(buf)
        val stride = mask.rowBytes
        val src = buf.array()
        val dst = src.copyOf()
        for (y in 1 until h - 1) {
            for (x in 1 until w - 1) {
                val i = y * stride + x
                val c = src[i].toInt() and 0xFF
                if (c == 0 || c == 255) {
                    val n = (src[i - 1].toInt() and 0xFF) + (src[i + 1].toInt() and 0xFF) + (src[i - stride].toInt() and 0xFF) + (src[i + stride].toInt() and 0xFF)
                    if ((c == 0 && n == 0) || (c == 255 && n == 1020)) continue
                }
                var s = 0
                for (dy in -1..1) for (dx in -1..1) s += src[i + dy * stride + dx].toInt() and 0xFF
                dst[i] = (s / 9).toByte()
            }
        }
        mask.copyPixelsFromBuffer(ByteBuffer.wrap(dst))
    }

    fun personLayer(photo: Bitmap, mask: Bitmap): Bitmap {
        val t0 = SystemClock.elapsedRealtime()
        val w = photo.width
        val h = photo.height
        val m = if (mask.width == w && mask.height == h) mask else Bitmap.createScaledBitmap(mask, w, h, true)
        val stride = m.rowBytes
        val alphaBuf = ByteBuffer.allocate(stride * h)
        m.copyPixelsToBuffer(alphaBuf)
        val alpha = alphaBuf.array()
        val sw = max(1, w / EDGE_SCALE)
        val sh = max(1, h / EDGE_SCALE)
        val smallPhoto = Bitmap.createScaledBitmap(photo, sw, sh, true)
        val smallPx = IntArray(sw * sh)
        smallPhoto.getPixels(smallPx, 0, sw, 0, 0, sw, sh)
        if (smallPhoto !== photo) smallPhoto.recycle()
        val smallMask = Bitmap.createScaledBitmap(m, sw, sh, true)
        val smallBuf = ByteBuffer.allocate(smallMask.rowBytes * sh)
        smallMask.copyPixelsToBuffer(smallBuf)
        val smallAlpha = ByteArray(sw * sh)
        for (y in 0 until sh) System.arraycopy(smallBuf.array(), y * smallMask.rowBytes, smallAlpha, y * sw, sw)
        if (smallMask !== m) smallMask.recycle()
        val (near, back) = PhotoMatte.nearColours(smallPx, smallAlpha, sw, sh, EDGE_RADIUS)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val rows = 64
        val px = IntArray(w * rows)
        val res = IntArray(w * rows)
        val nearC = FloatArray(3)
        val backC = FloatArray(3)
        val kx = sw / w.toFloat()
        val ky = sh / h.toFloat()
        var y0 = 0
        while (y0 < h) {
            val n = min(rows, h - y0)
            photo.getPixels(px, 0, w, 0, y0, w, n)
            for (ry in 0 until n) {
                val y = y0 + ry
                for (x in 0 until w) {
                    val a = alpha[y * stride + x].toInt() and 0xFF
                    var c = px[ry * w + x]
                    if (a in 1..254) {
                        PhotoMatte.sample(near, sw, sh, (x + 0.5f) * kx, (y + 0.5f) * ky, nearC)
                        PhotoMatte.sample(back, sw, sh, (x + 0.5f) * kx, (y + 0.5f) * ky, backC)
                        c = PhotoMatte.edgeColour(c, a, nearC, backC)
                    }
                    res[ry * w + x] = (a shl 24) or (c and 0x00FFFFFF)
                }
            }
            out.setPixels(res, 0, w, 0, y0, w, n)
            y0 += n
        }
        if (m !== mask) m.recycle()
        Log.i(TAG, "person layer ${w}x$h: ${SystemClock.elapsedRealtime() - t0} ms")
        return out
    }

    private const val EDGE_SCALE = 4
    private const val EDGE_RADIUS = 3

    fun bounds(mask: Bitmap): RectF? {
        val w = mask.width
        val h = mask.height
        val buf = ByteBuffer.allocate(mask.rowBytes * h)
        mask.copyPixelsToBuffer(buf)
        val a = buf.array()
        var l = w
        var t = h
        var r = -1
        var b = -1
        val step = max(1, min(w, h) / 400)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                if ((a[y * mask.rowBytes + x].toInt() and 0xFF) > 128) {
                    if (x < l) l = x
                    if (x > r) r = x
                    if (y < t) t = y
                    if (y > b) b = y
                }
                x += step
            }
            y += step
        }
        return if (r < 0) null else RectF(l.toFloat(), t.toFloat(), (r + 1).toFloat(), (b + 1).toFloat())
    }

    fun lightSide(photo: Bitmap, mask: Bitmap): Float {
        val box = bounds(mask) ?: return 0f
        val small = 96
        val k = small / max(photo.width, photo.height).toFloat()
        val sw = max(2, (photo.width * k).roundToInt())
        val sh = max(2, (photo.height * k).roundToInt())
        val p = Bitmap.createScaledBitmap(photo, sw, sh, true)
        val m = Bitmap.createScaledBitmap(mask, sw, sh, true)
        val mb = ByteBuffer.allocate(m.rowBytes * sh)
        m.copyPixelsToBuffer(mb)
        val alpha = mb.array()
        val mid = box.centerX() * k
        var left = 0.0
        var right = 0.0
        var nl = 0
        var nr = 0
        for (y in 0 until sh) for (x in 0 until sw) {
            if ((alpha[y * m.rowBytes + x].toInt() and 0xFF) < 200) continue
            val c = p.getPixel(x, y)
            val lum = 0.2126 * ((c shr 16) and 0xFF) + 0.7152 * ((c shr 8) and 0xFF) + 0.0722 * (c and 0xFF)
            if (x < mid) { left += lum; nl++ } else { right += lum; nr++ }
        }
        if (p !== photo) p.recycle()
        if (m !== mask) m.recycle()
        if (nl == 0 || nr == 0) return 0f
        val l = left / nl
        val r = right / nr
        return ((l - r) / max(1.0, (l + r) / 2.0)).toFloat()
    }
}
