package com.utako.app.ui.share

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Output types of the poster share sheet, in Auvalys's tab order. */
internal enum class PosterOut(val label: String, val mime: String, val ext: String, val readyLabel: String) {
    VIDEO("Video", "video/mp4", "mp4", "Video siap"),
    MOTION_PHOTO("Foto bergerak", "image/jpeg", "MP.jpg", "Foto bergerak siap"),
    PICTURE("Gambar", "image/png", "png", "Gambar siap"),
}

internal val posterResolutions = listOf(720, 1080, 1440)
internal val posterFpsList = listOf(24, 30, 60)
internal val posterDurations = listOf(8, 10, 12, 15)
internal val posterJpegQuality = listOf(75, 85, 95)

internal data class ExportedPoster(val uri: Uri, val out: PosterOut, val mime: String)

/** Video size for a poster ratio, matching Auvalys's 16:9 working box with even sides. */
internal fun posterVideoSize(ratio: Float, shortSide: Int): Pair<Int, Int> {
    val maxW: Float
    val maxH: Float
    if (ratio <= 1f) { maxW = shortSide.toFloat(); maxH = shortSide * 16f / 9f }
    else { maxW = shortSide * 16f / 9f; maxH = shortSide.toFloat() }
    val h = min(maxH, maxW / ratio)
    val w = h * ratio
    fun even(v: Float): Int = max(2, ((v / 2f).roundToInt() * 2))
    return even(w) to even(h)
}

internal fun posterBitrate(w: Int, h: Int): Int {
    val s = min(w, h)
    return if (s >= 1080) 8_000_000 else if (s >= 720) 5_000_000 else 2_500_000
}

/** Appends the MP4 to the JPEG and writes the Google Motion Photo XMP header, like Auvalys. */
internal fun packMotionPhoto(jpeg: ByteArray, mp4: File, out: File) {
    require(jpeg.size >= 4 && jpeg[0].toInt() and 255 == 255 && jpeg[1].toInt() and 255 == 216) { "not a JPEG" }
    val len = mp4.length()
    val xmp = "<?xpacket begin=\"\ufeff\" id=\"W5M0MpCehiHzreSzNTczkc9d\"?>\n" +
        "<x:xmpmeta xmlns:x=\"adobe:ns:meta/\" x:xmptk=\"Utako\">\n" +
        " <rdf:RDF xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\">\n" +
        "  <rdf:Description rdf:about=\"\"\n" +
        "    xmlns:Camera=\"http://ns.google.com/photos/1.0/camera/\"\n" +
        "    xmlns:Container=\"http://ns.google.com/photos/1.0/container/\"\n" +
        "    xmlns:Item=\"http://ns.google.com/photos/1.0/container/item/\"\n" +
        "   Camera:MotionPhoto=\"1\"\n" +
        "   Camera:MotionPhotoVersion=\"1\"\n" +
        "   Camera:MotionPhotoPresentationTimestampUs=\"0\">\n" +
        "   <Container:Directory>\n" +
        "    <rdf:Seq>\n" +
        "     <rdf:li rdf:parseType=\"Resource\">\n" +
        "      <Container:Item\n" +
        "       Item:Mime=\"image/jpeg\"\n" +
        "       Item:Semantic=\"Primary\"\n" +
        "       Item:Length=\"0\"/>\n" +
        "     </rdf:li>\n" +
        "     <rdf:li rdf:parseType=\"Resource\">\n" +
        "      <Container:Item\n" +
        "       Item:Mime=\"video/mp4\"\n" +
        "       Item:Semantic=\"MotionPhoto\"\n" +
        "       Item:Length=\"$len\"/>\n" +
        "     </rdf:li>\n" +
        "    </rdf:Seq>\n" +
        "   </Container:Directory>\n" +
        "  </rdf:Description>\n" +
        " </rdf:RDF>\n" +
        "</x:xmpmeta>\n" +
        "<?xpacket end=\"w\"?>"
    val prefix = "http://ns.adobe.com/xap/1.0/\u0000".toByteArray(Charsets.UTF_8)
    val payload = prefix + xmp.toByteArray(Charsets.UTF_8)
    require(payload.size <= 65533) { "XMP too large" }
    var i = 2
    while (i + 4 <= jpeg.size && jpeg[i].toInt() and 255 == 255) {
        val marker = jpeg[i + 1].toInt() and 255
        if (marker != 0xE0 && marker != 0xE1) break
        val segLen = ((jpeg[i + 2].toInt() and 255) shl 8) or (jpeg[i + 3].toInt() and 255)
        i += segLen + 2
    }
    BufferedOutputStream(FileOutputStream(out), 65536).use { os ->
        os.write(jpeg, 0, i)
        val seg = payload.size + 2
        os.write(byteArrayOf(0xFF.toByte(), 0xE1.toByte(), (seg ushr 8).toByte(), (seg and 255).toByte()))
        os.write(payload)
        os.write(jpeg, i, jpeg.size - i)
        mp4.inputStream().use { it.copyTo(os, 65536) }
    }
}

/** The video background's own audio to mux into a poster video or motion photo. */
internal class PosterAudio(val context: Context, val uri: Uri, val startMs: Long, val durationMs: Long)

/** H.264 MP4 encoder for poster video and motion photo. [drawFrame] gets phase 0..1. */
internal fun encodePosterMp4(
    out: File, w: Int, h: Int, fps: Int, durationSec: Int,
    drawFrame: (Float) -> Bitmap, onProgress: (Float) -> Unit,
    audio: PosterAudio? = null,
): Boolean {
    if (w < 2 || h < 2 || w % 2 != 0 || h % 2 != 0) return false
    val mime = MediaFormat.MIMETYPE_VIDEO_AVC
    val format = MediaFormat.createVideoFormat(mime, w, h).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        setInteger(MediaFormat.KEY_BIT_RATE, posterBitrate(w, h))
        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }
    val extractor = audio?.let { a -> runCatching { MediaExtractor().apply { setDataSource(a.context, a.uri, null) } }.getOrNull() }
    var audioSrcTrack = -1
    var audioFormat: MediaFormat? = null
    if (extractor != null) {
        audioSrcTrack = (0 until extractor.trackCount).firstOrNull { i ->
            runCatching { extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }.getOrDefault(false)
        } ?: -1
        if (audioSrcTrack >= 0) {
            audioFormat = runCatching { extractor.getTrackFormat(audioSrcTrack) }.getOrNull()
            if (audioFormat != null) runCatching { extractor.selectTrack(audioSrcTrack) }
        }
    }
    val codec = MediaCodec.createEncoderByType(mime)
    val muxer = MediaMuxer(out.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    var started = false
    var stopped = false
    return try {
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        codec.start()
        val total = fps * durationSec
        val info = MediaCodec.BufferInfo()
        var frame = 0
        var inputDone = false
        var outputDone = false
        var track = -1
        var audioMuxTrack = -1
        while (!outputDone) {
            if (!inputDone) {
                val inIdx = codec.dequeueInputBuffer(10_000)
                if (inIdx >= 0) {
                    if (frame < total) {
                        val image = codec.getInputImage(inIdx)
                        val bmp = drawFrame(frame.toFloat() / total)
                        if (image == null) return false
                        fillYuv(image, bmp, w, h)
                        bmp.recycle()
                        val pts = frame * 1_000_000L / fps
                        codec.queueInputBuffer(inIdx, 0, w * h * 3 / 2, pts, 0)
                        frame++
                        onProgress(frame.toFloat() / total)
                    } else {
                        codec.queueInputBuffer(inIdx, 0, 0, frame * 1_000_000L / fps, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    }
                }
            }
            val outIdx = codec.dequeueOutputBuffer(info, 10_000)
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                track = muxer.addTrack(codec.outputFormat)
                val af = audioFormat
                if (af != null) audioMuxTrack = runCatching { muxer.addTrack(af) }.getOrDefault(-1)
                muxer.start(); started = true
            } else if (outIdx >= 0) {
                val buf = codec.getOutputBuffer(outIdx)
                if (buf != null && info.size > 0 && started) {
                    if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        buf.position(info.offset)
                        buf.limit(info.offset + info.size)
                        muxer.writeSampleData(track, buf, info)
                    }
                }
                codec.releaseOutputBuffer(outIdx, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
            }
        }
        if (started && audioMuxTrack >= 0 && extractor != null && audio != null && audioSrcTrack >= 0) {
            writeAudio(extractor, audioMuxTrack, muxer, audio, durationSec * 1_000_000L)
        }
        if (started) { muxer.stop(); stopped = true }
        true
    } catch (_: Throwable) {
        false
    } finally {
        runCatching { codec.stop() }; runCatching { codec.release() }
        runCatching { extractor?.release() }
        runCatching { if (started && !stopped) muxer.stop() }; runCatching { muxer.release() }
    }
}

/** Copies compressed audio samples of the clip's part into the MP4 muxer; keeps the video if the source codec cannot be muxed. */
private fun writeAudio(extractor: MediaExtractor, track: Int, muxer: MediaMuxer, audio: PosterAudio, clipUs: Long) {
    val startUs = audio.startMs * 1000L
    runCatching { extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC) }
    val buf = java.nio.ByteBuffer.allocateDirect(1024 * 1024)
    val info = MediaCodec.BufferInfo()
    while (true) {
        val size = runCatching { extractor.readSampleData(buf, 0) }.getOrDefault(-1)
        if (size < 0) break
        val pts = extractor.sampleTime
        if (pts < 0) break
        if (pts < startUs) {
            if (!extractor.advance()) break
            continue
        }
        val rel = pts - startUs
        if (rel >= clipUs) break
        info.set(0, size, rel, if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
        buf.position(0)
        buf.limit(size)
        if (runCatching { muxer.writeSampleData(track, buf, info) }.isFailure) break
        if (!extractor.advance()) break
    }
}

private fun fillYuv(image: android.media.Image, bmp: Bitmap, w: Int, h: Int) {
    val px = IntArray(w * h)
    bmp.getPixels(px, 0, w, 0, 0, w, h)
    val yb = ByteArray(w * h)
    val ub = ByteArray((w / 2) * (h / 2))
    val vb = ByteArray((w / 2) * (h / 2))
    for (j in 0 until h) {
        val row = j * w
        for (i in 0 until w) {
            val p = px[row + i]
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            yb[row + i] = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).coerceIn(0, 255).toByte()
            if (j % 2 == 0 && i % 2 == 0) {
                val k = (j / 2) * (w / 2) + (i / 2)
                ub[k] = (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
                vb[k] = (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).coerceIn(0, 255).toByte()
            }
        }
    }
    val planes = image.planes
    writePlane(planes[0], yb, w, h)
    writePlane(planes[1], ub, w / 2, h / 2)
    writePlane(planes[2], vb, w / 2, h / 2)
}

private fun writePlane(plane: android.media.Image.Plane, data: ByteArray, w: Int, h: Int) {
    val buf = plane.buffer
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    for (row in 0 until h) {
        val off = row * rowStride
        val src = row * w
        if (pixelStride == 1) {
            buf.position(off); buf.put(data, src, w)
        } else {
            for (col in 0 until w) buf.put(off + col * pixelStride, data[src + col])
        }
    }
}

internal fun jpegBytes(bitmap: Bitmap, quality: Int): ByteArray =
    ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(1, 100), it) }.toByteArray()

/** Saves a poster file into Pictures/Utako, Movies/Utako or the app pictures folder. */
internal fun savePosterFile(
    context: Context, bytes: ByteArray, out: PosterOut, fileName: String, mime: String,
    pictures: Boolean,
): Uri? = runCatching {
    val dirName = if (pictures) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_MOVIES
    if (Build.VERSION.SDK_INT >= 29) {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$dirName/Utako")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = if (pictures) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        val resolver = context.contentResolver
        val uri = resolver.insert(collection, values) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: return null
        values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0); resolver.update(uri, values, null, null)
        uri
    } else {
        val dir = File(context.getExternalFilesDir(dirName), "Utako").apply { mkdirs() }
        val file = File(dir, fileName)
        file.outputStream().use { it.write(bytes) }
        FileProvider.getUriForFile(context, "${context.packageName}.poster", file)
    }
}.getOrNull()

internal fun savePosterBitmapBytes(bitmap: Bitmap, format: String, jpegQuality: Int): Pair<ByteArray, String> =
    if (format == "JPEG") jpegBytes(bitmap, jpegQuality) to "image/jpeg"
    else ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray() to "image/png"

internal fun sharePoster(context: Context, uri: Uri, mime: String): Boolean = runCatching {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Bagikan poster").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
}.getOrDefault(false)

internal fun isMotionPhotoSupported() = true
