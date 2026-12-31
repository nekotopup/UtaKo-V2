package com.utako.app.ui.qr

import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.Size
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as DrawSize
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.EncodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.BitMatrix
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.utako.app.ui.Icons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** A QR of [text], black on a white tile (camera apps read only dark on light), made off the main thread. */
@Composable
fun QrImage(text: String, modifier: Modifier = Modifier) {
    val matrix by produceState<BitMatrix?>(null, text) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 0, EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M))
            }.getOrNull()
        }
    }
    Box(modifier.clip(RoundedCornerShape(20.dp)).background(Color.White).padding(16.dp)) {
        val m = matrix ?: return@Box
        Canvas(Modifier.fillMaxSize()) {
            val cell = size.minDimension / m.width
            for (y in 0 until m.height) {
                var x = 0
                while (x < m.width) {
                    if (!m.get(x, y)) { x++; continue }
                    var end = x
                    while (end < m.width && m.get(end, y)) end++
                    drawRect(Color.Black, topLeft = Offset(x * cell, y * cell), size = DrawSize((end - x) * cell + 0.5f, cell + 0.5f))
                    x = end
                }
            }
        }
    }
}

/** Full-screen QR scanner dialog; [onCode] answers whether the code was accepted (refused codes keep scanning). */
@Composable
fun QrScanDialog(onCode: (String) -> Boolean, onCameraError: () -> Unit, onCancel: () -> Unit, prompt: String) {
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            QrScanner(onResult = onCode, onCameraError = onCameraError, modifier = Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.Center).size(260.dp).border(2.dp, Color.White, RoundedCornerShape(16.dp)))
            Text(
                prompt,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp, vertical = 64.dp),
            )
            IconButton(onClick = onCancel, modifier = Modifier.statusBarsPadding().padding(start = 4.dp, top = 4.dp).align(Alignment.TopStart)) {
                Icon(Icons.Close, "Tutup", tint = Color.White)
            }
        }
    }
}

/** Back camera preview with ZXing reading QR codes only (no sound, any orientation). */
@Composable
fun QrScanner(onResult: (String) -> Boolean, onCameraError: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var request by remember { mutableStateOf<SurfaceRequest?>(null) }
    val latestResult by rememberUpdatedState(onResult)
    val latestError by rememberUpdatedState(onCameraError)

    DisposableEffect(lifecycleOwner) {
        val main = Handler(Looper.getMainLooper())
        val busy = AtomicBoolean(false)
        val disposed = AtomicBoolean(false)
        val executor = Executors.newSingleThreadExecutor()
        var provider: ProcessCameraProvider? = null
        val preview = Preview.Builder().build().also { it.setSurfaceProvider { r -> request = r } }
        val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                    .build(),
            )
            .build()
        analysis.setAnalyzer(executor, QrAnalyzer { text ->
            if (busy.compareAndSet(false, true)) {
                main.post {
                    if (disposed.get()) return@post
                    val accepted = runCatching { latestResult(text) }.getOrDefault(false)
                    if (!accepted) main.postDelayed({ busy.set(false) }, 1500)
                }
            }
        })
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener(
            {
                if (disposed.get()) return@addListener
                try {
                    val p = future.get()
                    provider = p
                    val selector = when {
                        runCatching { p.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }.getOrDefault(false) -> CameraSelector.DEFAULT_BACK_CAMERA
                        runCatching { p.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) }.getOrDefault(false) -> CameraSelector.DEFAULT_FRONT_CAMERA
                        else -> null
                    }
                    if (selector == null) latestError() else p.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                } catch (e: Exception) {
                    Log.w("UtakoQr", "camera failed: ${e.javaClass.simpleName}")
                    latestError()
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            disposed.set(true)
            runCatching { provider?.unbind(preview, analysis) }
            analysis.clearAnalyzer()
            executor.shutdown()
            request = null
        }
    }

    Box(modifier.background(Color.Black)) {
        request?.let { CameraXViewfinder(surfaceRequest = it, modifier = Modifier.fillMaxSize()) }
    }
}

/** Reads QR codes from the brightness plane of each camera frame; tries the inverted picture too (dark-mode QR). */
private class QrAnalyzer(private val onFound: (String) -> Unit) : ImageAnalysis.Analyzer {
    private val reader = QRCodeReader()
    private val hints = mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true)
    private var data = ByteArray(0)
    private var frame = 0

    override fun analyze(image: ImageProxy) {
        try {
            val plane = image.planes.firstOrNull() ?: return
            val width = image.width
            val height = image.height
            val stride = plane.rowStride
            val needed = stride * height
            if (data.size < needed) data = ByteArray(needed)
            val buffer = plane.buffer
            buffer.rewind()
            buffer.get(data, 0, minOf(buffer.remaining(), needed))
            val source = PlanarYUVLuminanceSource(data, stride, height, 0, 0, width, height, false)
            val text = decode(source) ?: if (frame++ % 2 == 1) decode(source.invert()) else null
            if (!text.isNullOrBlank()) onFound(text)
        } catch (_: Throwable) {
            // a bad frame is skipped
        } finally {
            image.close()
        }
    }

    private fun decode(source: LuminanceSource): String? =
        try {
            reader.decode(BinaryBitmap(HybridBinarizer(source)), hints).text
        } catch (_: ReaderException) {
            null
        } finally {
            reader.reset()
        }
}
