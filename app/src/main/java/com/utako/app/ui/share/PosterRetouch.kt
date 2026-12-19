package com.utako.app.ui.share

import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

internal enum class RetouchTool(val label: String, val tip: String) {
    LASSO("Lingkari", "Lingkari yang mau disimpan."),
    TAP("Ketuk", "Ketuk bagian untuk membuang atau mengembalikannya."),
    BRUSH("Kuas", "Sapu untuk membuang. Mulai di bagian pudar untuk mengembalikan."),
}

/**
 * Cut-out mask being retouched: [rgb] comes from the original photo (so erased parts can come back),
 * the alpha base comes from the cut-out result.
 */
internal class PosterMask(rgb: Bitmap, alphaSource: Bitmap) {
    val width: Int = rgb.width
    val height: Int = rgb.height
    private val rgbPx = IntArray(width * height)
    val base = ByteArray(width * height)
    var mask: ByteArray
    var ghost = true
    val preview: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val undo = ArrayDeque<ByteArray>()
    private val redo = ArrayDeque<ByteArray>()
    private val maxUndo = 20

    init {
        val px = IntArray(width * height)
        rgb.getPixels(px, 0, width, 0, 0, width, height)
        for (i in px.indices) rgbPx[i] = px[i] and 0x00FFFFFF
        val aligned = if (alphaSource.width == width && alphaSource.height == height) alphaSource
        else Bitmap.createScaledBitmap(alphaSource, width, height, true)
        val ap = IntArray(width * height)
        aligned.getPixels(ap, 0, width, 0, 0, width, height)
        if (aligned !== alphaSource) aligned.recycle()
        for (i in ap.indices) base[i] = (ap[i] ushr 24).toByte()
        mask = base.copyOf()
        refresh()
    }

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun alphaAt(x: Int, y: Int): Int = if (x in 0 until width && y in 0 until height) mask[y * width + x].toInt() and 255 else 0

    fun refresh(left: Int = 0, top: Int = 0, right: Int = width, bottom: Int = height) {
        val l = left.coerceIn(0, width); val t = top.coerceIn(0, height)
        val r = right.coerceIn(0, width); val b = bottom.coerceIn(0, height)
        if (r <= l || b <= t) return
        val rw = r - l; val rh = b - t
        val out = IntArray(rw * rh)
        for (y in t until b) {
            val row = y * width
            for (x in l until r) {
                val i = row + x
                var a = mask[i].toInt() and 255
                if (ghost) a = max(a, (base[i].toInt() and 255) * 25 / 100)
                out[(y - t) * rw + (x - l)] = rgbPx[i] or (a shl 24)
            }
        }
        preview.setPixels(out, 0, rw, l, t, rw, rh)
    }

    private fun pushUndo() {
        undo.addLast(mask.copyOf())
        while (undo.size > maxUndo) undo.removeFirst()
        redo.clear()
    }

    fun undo(): Boolean {
        val prev = undo.removeLastOrNull() ?: return false
        redo.addLast(mask); mask = prev
        refresh(); return true
    }

    fun redo(): Boolean {
        val next = redo.removeLastOrNull() ?: return false
        undo.addLast(mask); mask = next
        refresh(); return true
    }

    private fun paintCircle(cx: Float, cy: Float, radius: Float, value: Byte): IntArray {
        val l = max(0, floor(cx - radius).toInt()); val t = max(0, floor(cy - radius).toInt())
        val r = min(width, ceil(cx + radius).toInt() + 1); val b = min(height, ceil(cy + radius).toInt() + 1)
        val r2 = radius * radius
        val dy0 = max(t, floor(cy - radius).toInt()); val dy1 = min(b, ceil(cy + radius).toInt() + 1)
        val dx0 = max(l, floor(cx - radius).toInt()); val dx1 = min(r, ceil(cx + radius).toInt() + 1)
        for (y in dy0 until dy1) {
            val yy = y + 0.5f - cy
            for (x in dx0 until dx1) {
                val xx = x + 0.5f - cx
                if (xx * xx + yy * yy <= r2) mask[y * width + x] = value
            }
        }
        return intArrayOf(l, t, r, b)
    }

    fun brush(x0: Float, y0: Float, x1: Float, y1: Float, radius: Float, restore: Boolean, push: Boolean) {
        if (push) pushUndo()
        val value = if (restore) 255.toByte() else 0
        val dist = kotlin.math.hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat()
        val steps = max(1, ceil(dist / max(1f, radius * 0.35f)).toInt())
        var l = width; var t = height; var r = 0; var b = 0
        for (s in 0..steps) {
            val k = s.toFloat() / steps
            val cx = x0 + (x1 - x0) * k; val cy = y0 + (y1 - y0) * k
            val box = paintCircle(cx, cy, radius, value)
            l = min(l, box[0]); t = min(t, box[1]); r = max(r, box[2]); b = max(b, box[3])
        }
        refresh(l - 1, t - 1, r + 1, b + 1)
    }

    fun beginStroke() = pushUndo()

    fun tap(x: Float, y: Float, radius: Float) {
        pushUndo()
        val remove = alphaAt(x.toInt(), y.toInt()) >= 128
        val box = paintCircle(x, y, radius, if (remove) 0 else 255.toByte())
        refresh(box[0] - 1, box[1] - 1, box[2] + 1, box[3] + 1)
    }

    fun lasso(points: List<Pair<Float, Float>>) {
        if (points.size < 3) return
        pushUndo()
        mask.fill(0)
        var minY = height; var maxY = 0
        for (p in points) { minY = min(minY, floor(p.second).toInt()); maxY = max(maxY, ceil(p.second).toInt()) }
        val xs = ArrayList<Float>(8)
        for (y in max(0, minY) until min(height, maxY + 1)) {
            val sy = y + 0.5f
            xs.clear()
            var j = points.size - 1
            for (i in points.indices) {
                val a = points[i]; val b = points[j]
                if ((a.second <= sy) != (b.second <= sy)) {
                    xs += a.first + (sy - a.second) * (b.first - a.first) / (b.second - a.second)
                }
                j = i
            }
            xs.sort()
            var k = 0
            while (k + 1 < xs.size) {
                val x0 = max(0, ceil(xs[k]).toInt()); val x1 = min(width - 1, floor(xs[k + 1]).toInt())
                for (x in x0..x1) mask[y * width + x] = base[y * width + x]
                k += 2
            }
        }
        refresh()
    }

    fun clearAll() { pushUndo(); mask.fill(0); refresh() }
    fun resetOriginal() { pushUndo(); mask.fill(255.toByte()); refresh() }
    fun isEmpty(): Boolean = mask.all { it == 0.toByte() }

    fun resultBitmap(): Bitmap {
        val out = IntArray(width * height)
        for (i in out.indices) out[i] = rgbPx[i] or ((mask[i].toInt() and 255) shl 24)
        return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { it.setPixels(out, 0, width, 0, 0, width, height) }
    }
}

@Composable
internal fun PosterRetouchScreen(
    rgb: Bitmap, cutout: Bitmap, busy: Pair<String, Float>?,
    onRecut: () -> Unit, onCancel: () -> Unit, onDone: (Bitmap) -> Unit,
) {
    val context = LocalContext.current
    val mask = remember(rgb, cutout) { PosterMask(rgb, cutout) }
    var version by remember { mutableStateOf(0) }
    var tool by remember { mutableStateOf(RetouchTool.BRUSH) }
    var brush by remember { mutableStateOf(.4f) }
    var ghost by remember { mutableStateOf(true) }
    var dirty by remember { mutableStateOf(false) }
    var lasso by remember { mutableStateOf<List<Pair<Float, Float>>?>(null) }
    var askLeave by remember { mutableStateOf(false) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    fun radius(): Float = (brush * min(mask.width, mask.height) * .16f).coerceAtLeast(2f)
    fun mark() { dirty = true; version++ }

    if (askLeave) AlertDialog(
        onDismissRequest = { askLeave = false },
        containerColor = Color(0xFF1F2228),
        title = { Text("Buang perubahan stiker?", color = Color.White) },
        text = { Text("Hasil rapikan yang belum disimpan akan hilang.", color = Color.White.copy(alpha = .75f)) },
        confirmButton = { TextButton({ askLeave = false; onCancel() }) { Text("Buang", color = Color(0xFFFF8A3D)) } },
        dismissButton = { TextButton({ askLeave = false }) { Text("Batal", color = Color.White.copy(alpha = .7f)) } },
    )

    Surface(Modifier.fillMaxSize(), color = Color(0xFF0E0F12)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ if (dirty) askLeave = true else onCancel() }) { Icon(Icons.Back, "Kembali", tint = Color.White) }
                Text("Rapikan stiker", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White, maxLines = 1)
                IconButton({ if (mask.undo()) { mark() } }, enabled = mask.canUndo && busy == null) {
                    Icon(Icons.Whole, "Urungkan", tint = if (mask.canUndo && busy == null) Color.White else Color.White.copy(alpha = .3f))
                }
                IconButton({ if (mask.redo()) { mark() } }, enabled = mask.canRedo && busy == null) {
                    Icon(Icons.Repeat, "Ulangi", tint = if (mask.canRedo && busy == null) Color.White else Color.White.copy(alpha = .3f))
                }
                TextButton(enabled = busy == null, onClick = onRecut) { Text("Potong lagi", color = Color(0xFFFF8A3D), fontSize = 12.sp) }
                TextButton(enabled = busy == null && !mask.isEmpty(), onClick = {
                    if (mask.isEmpty()) Toast.makeText(context, "Semua bagian terhapus. Kembalikan sebagian dulu.", Toast.LENGTH_SHORT).show()
                    else onDone(mask.resultBitmap())
                }) { Text("Selesai", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                val ratio = mask.width.toFloat() / mask.height
                val maxRatio = maxWidth / maxHeight
                val boxW = if (maxRatio > ratio) maxHeight * ratio else maxWidth
                val boxH = if (maxRatio > ratio) maxHeight else maxWidth / ratio
                val bmp = mask.preview.asImageBitmap()
                Box(
                    Modifier.size(boxW, boxH).clip(RoundedCornerShape(14.dp)).background(Color(0xFF17191E))
                        .onSizeChanged { viewSize = it }
                        .pointerInput(tool, brush, mask, busy) {
                            if (busy != null) return@pointerInput
                            fun toPx(o: Offset): Pair<Float, Float> =
                                (o.x / size.width * mask.width).coerceIn(0f, mask.width - 1f) to (o.y / size.height * mask.height).coerceIn(0f, mask.height - 1f)
                            var strokeRestore = false
                            when (tool) {
                                RetouchTool.BRUSH -> detectDragGestures(
                                    onDragStart = { o ->
                                        val (x, y) = toPx(o)
                                        strokeRestore = mask.alphaAt(x.toInt(), y.toInt()) < 128
                                        mask.beginStroke()
                                        mask.brush(x, y, x, y, radius(), strokeRestore, push = false)
                                        mark()
                                    },
                                    onDrag = { change, _ ->
                                        val (px, py) = toPx(change.position)
                                        val (ox, oy) = change.previousPosition.let { toPx(it) }
                                        mask.brush(ox, oy, px, py, radius(), strokeRestore, push = false)
                                        mark(); change.consume()
                                    },
                                )
                                RetouchTool.TAP -> detectTapGestures { o ->
                                    val (x, y) = toPx(o); mask.tap(x, y, radius()); mark()
                                }
                                RetouchTool.LASSO -> detectDragGestures(
                                    onDragStart = { o ->
                                        val (x, y) = toPx(o); lasso = listOf(x / mask.width to y / mask.height)
                                    },
                                    onDrag = { change, _ ->
                                        val (x, y) = toPx(change.position)
                                        val pts = lasso.orEmpty() + (x / mask.width to y / mask.height)
                                        lasso = pts; change.consume()
                                    },
                                    onDragEnd = {
                                        val pts = lasso
                                        if (pts != null && pts.size >= 3) {
                                            mask.lasso(pts.map { it.first * mask.width to it.second * mask.height }); mark()
                                        }
                                        lasso = null
                                    },
                                    onDragCancel = { lasso = null },
                                )
                            }
                        },
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        version
                        drawImage(bmp, dstOffset = IntOffset.Zero, dstSize = IntSize(size.width.toInt(), size.height.toInt()))
                        lasso?.let { pts ->
                            if (pts.size >= 2) {
                                val p = Path()
                                p.moveTo(pts[0].first * size.width, pts[0].second * size.height)
                                for (i in 1 until pts.size) p.lineTo(pts[i].first * size.width, pts[i].second * size.height)
                                drawPath(p, Color(0xFFFF8A3D), style = Stroke(width = 3.dp.toPx()))
                            }
                        }
                    }
                    busy?.let { (label, frac) ->
                        Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .6f)).padding(24.dp), Arrangement.Center, Alignment.CenterHorizontally) {
                            Text(label, color = Color.White, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(12.dp))
                            if (frac > 0f) LinearProgressIndicator(progress = { frac.coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(6.dp), color = Color(0xFFFF8A3D))
                            else LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp), color = Color(0xFFFF8A3D))
                        }
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    RetouchTool.entries.forEach { t ->
                        val on = t == tool
                        Text(
                            t.label, Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFFFF8A3D) else Color.White.copy(alpha = .1f))
                                .clickable { tool = t; lasso = null }.padding(horizontal = 14.dp, vertical = 8.dp),
                            style = MaterialTheme.typography.labelMedium, color = if (on) Color(0xFF2A1205) else Color.White,
                        )
                    }
                    Text(mask.let { if (it.base.all { b -> (b.toInt() and 255) == 255 }) "Gambar ini sudah tanpa latar" else "" },
                        style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .45f))
                }
                Text(tool.tip, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .65f), textAlign = TextAlign.Start)
                if (tool == RetouchTool.BRUSH) {
                    Row(Modifier.fillMaxWidth().height(36.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Ukuran kuas", Modifier.size(92.dp, 20.dp), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = .8f))
                        Slider(brush, { brush = it }, Modifier.weight(1f).height(30.dp), valueRange = .05f..1f)
                        Text("${(brush * 40f + 8f).toInt()} dp", Modifier.size(48.dp, 20.dp), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
                    TextButton({ mask.resetOriginal(); mark() }, enabled = busy == null) { Text("Mulai dari foto asli", color = Color(0xFFFF8A3D), fontSize = 12.sp) }
                    TextButton({ mask.clearAll(); mark() }, enabled = busy == null) { Text("Buang", color = Color.White.copy(alpha = .7f), fontSize = 12.sp) }
                    TextButton({ ghost = !ghost; mask.ghost = ghost; mask.refresh(); mark() }, enabled = busy == null) {
                        Text(if (ghost) "Lihat hasil" else "Kembali sunting", color = Color(0xFFFF8A3D), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}
