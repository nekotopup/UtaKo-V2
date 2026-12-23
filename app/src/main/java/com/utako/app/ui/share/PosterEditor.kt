package com.utako.app.ui.share

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import com.utako.app.R
import com.utako.app.data.source.Song
import com.utako.app.ui.Icon
import com.utako.app.ui.Icons
import com.utako.app.ui.components.LocalImageClient
import com.utako.app.ui.components.coverBitmap
import com.utako.app.ui.components.tintOf
import com.utako.app.ui.share.cutout.CutQuality
import com.utako.app.ui.share.cutout.CutoutProblem
import com.utako.app.ui.share.cutout.PersonCutout
import com.utako.app.ui.share.cutout.VideoCutout
import com.utako.app.ui.share.cutout.VideoFrames
import com.utako.app.ui.share.cutout.VideoMatte
import com.utako.app.ui.share.enhance.EnhanceLevel
import com.utako.app.ui.share.enhance.EnhanceMedia3
import com.utako.app.ui.share.stickers.StickerEditorHost
import com.utako.app.ui.share.stickers.StickerEditorState
import com.utako.app.ui.share.stickers.StickerLibrary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Random
import kotlin.math.roundToInt

/** Auvalys-style poster editor: live poster, ready looks, layouts, photo cut-out, HD enhance, glass, light, film, text, stickers and songs. */
private enum class PosterLook(val label: String, val apply: (PosterStyle) -> PosterStyle) {
    STAGE("Konser", { it.copy(layout = PosterLayout.HALO, ground = PosterGround.MESH, grade = PosterGrade.VIVID, glassKind = PosterGlassKind.CRYSTAL, lightCast = PosterCast.AMBER, lightKey = .8f, lightPool = .55f, bloom = .55f, flare = .45f, glints = .35f, grain = .12f, vignette = .5f) }),
    ROOM("Kamar", { it.copy(layout = PosterLayout.HERO, ground = PosterGround.FLAT, grade = PosterGrade.NATURAL, glassKind = PosterGlassKind.SATIN, lightCast = PosterCast.COVER, lightKey = .4f, lightPool = .25f, bloom = .08f, flare = 0f, glints = .05f, grain = .12f, vignette = .45f) }),
    RAIN("Hujan", { it.copy(layout = PosterLayout.HERO, ground = PosterGround.MIST, grade = PosterGrade.BLUE_HOUR, glassKind = PosterGlassKind.ICE, lightCast = PosterCast.INK, lightKey = .35f, lightPool = .3f, bloom = .1f, flare = 0f, glints = .1f, grain = .38f, vignette = .55f) }),
    CITY("Kota", { it.copy(layout = PosterLayout.GRID, ground = PosterGround.DUOTONE, grade = PosterGrade.FADED, glassKind = PosterGlassKind.WINDOW, lightCast = PosterCast.AMBER, lightKey = .45f, bloom = .15f, flare = .25f, grain = .25f, vignette = .45f) }),
    GALLERY("Galeri", { it.copy(layout = PosterLayout.SHELF, ground = PosterGround.FLAT, grade = PosterGrade.NATURAL, glassKind = PosterGlassKind.CRYSTAL, lightCast = PosterCast.COVER, lightKey = .5f, bloom = 0f, flare = 0f, glints = 0f, grain = .05f, vignette = .2f) }),
    SUNSET("Senja", { it.copy(layout = PosterLayout.PILE, ground = PosterGround.MESH, grade = PosterGrade.GOLDEN, glassKind = PosterGlassKind.TINTED, lightCast = PosterCast.DUSK, lightKey = .7f, lightPool = .5f, bloom = .35f, flare = .3f, glints = .2f, grain = .15f, vignette = .4f) }),
}

private val posterTools = PosterTool.entries
private val posterBuiltInStickers = listOf(
    "bird" to "Burung", "sparkle" to "Kilau", "bars" to "Bar suara",
    "disc" to "Piringan", "tape" to "Kaset", "wave" to "Gelombang",
)
private fun stickerGlyph(kind: String?): String = when (kind) {
    "bird" -> "🐦"; "sparkle" -> "✨"; "bars" -> "▥"; "disc" -> "◉"; "tape" -> "▭"; "wave" -> "〰"; else -> "✨"
}

internal fun posterLayoutCount() = PosterLayout.entries.size
internal fun posterLookCount() = PosterLook.entries.size
internal fun posterFormatCount() = PosterFormat.entries.size
internal fun posterFormatRatios() = PosterFormat.entries.map { it.ratio }

/** Test hook: draws a poster for one layout at a small size. */
internal fun renderPosterForTest(context: Context, cover: Bitmap, layout: Int): Bitmap =
    drawPoster(context, "Lagu Uji", "Artis Uji", listOf(cover), PosterStyle(layout = PosterLayout.entries[layout]), emptyMap(), emptyMap(), 180, 320)

internal fun renderPosterLookForTest(context: Context, cover: Bitmap, look: Int): Bitmap =
    drawPoster(context, "Lagu Uji", "Artis Uji", listOf(cover), PosterLook.entries[look].apply(PosterStyle()), emptyMap(), emptyMap(), 180, 320)

internal fun renderPosterPhotoForTest(context: Context, cover: Bitmap, photo: Bitmap, cardOverPerson: Boolean): Bitmap =
    drawPoster(
        context, "Lagu Uji", "Artis Uji", listOf(cover),
        PosterStyle(cardOverPerson = cardOverPerson, photo = PosterPhoto(key = 1, cutoutKey = 2, cutout = true)),
        mapOf(1 to photo, 2 to photo), emptyMap(), 180, 320,
    )

@Composable
fun PosterEditorPage(
    target: ShareTarget, available: List<Song> = emptyList(), onBack: () -> Unit, session: PosterSession? = null,
) {
    val context = LocalContext.current
    val client = LocalImageClient.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val posterSession = remember {
        session ?: PosterSession.create(context, target.songs.map { it.id }).also { PosterSession.cleanup(context, keep = it.id) }
    }
    var style by remember { mutableStateOf(PosterStyle()) }
    var songs by remember { mutableStateOf(target.songs) }
    var tool by remember { mutableStateOf(PosterTool.ARRANGE) }
    var cardEditing by remember { mutableStateOf(false) }
    var selectedText by remember { mutableStateOf<Int?>(null) }
    var selectedSticker by remember { mutableStateOf<Int?>(null) }
    var textDraft by remember { mutableStateOf("") }
    var askLeave by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var undo by remember { mutableStateOf(listOf<PosterStyle>()) }
    var redo by remember { mutableStateOf(listOf<PosterStyle>()) }
    var nextId by remember { mutableStateOf(1) }
    var retouchKey by remember { mutableStateOf<Int?>(null) }
    var motionOn by remember { mutableStateOf(true) }
    var showExport by remember { mutableStateOf(false) }
    var outKind by remember { mutableStateOf(PosterOut.PICTURE) }
    var outRes by remember { mutableStateOf(1080) }
    var outFps by remember { mutableStateOf(30) }
    var outDur by remember { mutableStateOf(10) }
    var outFormat by remember { mutableStateOf("PNG") }
    var outJpegQ by remember { mutableStateOf(95) }
    var outAudio by remember { mutableStateOf(true) }
    var outBusy by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var outDone by remember { mutableStateOf<ExportedPoster?>(null) }
    val photoBitmaps = remember { mutableStateMapOf<Int, Bitmap>() }
    val stickerBitmaps = remember { mutableStateMapOf<Int, Bitmap>() }
    var myStickers by remember { mutableStateOf(emptyList<StickerLibrary.Entry>()) }
    val stickerThumbs = remember { mutableStateMapOf<String, Bitmap>() }
    var stickerEditor by remember { mutableStateOf<StickerEditorState?>(null) }
    var persistJob by remember { mutableStateOf<Job?>(null) }
    var videoMatte by remember { mutableStateOf<VideoMatte?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            videoMatte?.close()
            videoMatte = null
        }
    }

    fun refreshStickers() {
        scope.launch {
            val list = withContext(Dispatchers.IO) { StickerLibrary.list(context) }
            myStickers = list
            for (e in list) {
                if (stickerThumbs.containsKey(e.id)) continue
                withContext(Dispatchers.IO) { StickerLibrary.thumbnail(context, e.id) }?.let { stickerThumbs[e.id] = it }
            }
        }
    }

    fun schedulePersist() {
        // ponytail: one photo + cut-out per poster session; extend the session files when video backgrounds or
        // multiple source photos are added.
        persistJob?.cancel()
        val styleNow = style
        val songsNow = songs
        val idNow = nextId
        val photosNow = photoBitmaps.toMap()
        val titleNow = songsNow.firstOrNull()?.title ?: target.title
        val artistNow = songsNow.firstOrNull()?.artist ?: target.subtitle
        persistJob = scope.launch {
            delay(350)
            withContext(Dispatchers.IO) {
                runCatching {
                    posterSession.saveDoc(PosterDraft(ShareTarget(titleNow, artistNow, songsNow, target.playlist), styleNow, idNow))
                    val ph = styleNow.photo
                    if (ph == null) posterSession.clearPhoto() else {
                        photosNow[ph.key]?.let { posterSession.savePhoto(it) }
                        val cut = ph.cutoutKey?.let { photosNow[it] }
                        if (ph.cutout && cut != null) posterSession.saveCutout(cut) else posterSession.cutoutFile.delete()
                    }
                }
            }
        }
    }

    fun apply(next: PosterStyle) {
        if (next == style) return
        undo = (undo + style).takeLast(24); redo = emptyList(); style = next
        schedulePersist()
    }

    fun restoreFromSession() {
        scope.launch {
            val draft = withContext(Dispatchers.IO) { posterSession.loadDoc() }
            if (draft != null) {
                if (draft.target.songs.isNotEmpty()) songs = draft.target.songs
                nextId = draft.nextId
                style = draft.style
                val ph = draft.style.photo
                if (ph != null) {
                    val main = withContext(Dispatchers.IO) { posterSession.loadPhoto() }
                    val cut = if (ph.cutout && ph.cutoutKey != null) withContext(Dispatchers.IO) { posterSession.loadCutout() } else null
                    if (main != null) {
                        photoBitmaps[ph.key] = main
                        if (cut != null && ph.cutoutKey != null) photoBitmaps[ph.cutoutKey] = cut
                    } else {
                        style = style.copy(photo = null)
                    }
                }
                draft.style.stickers.forEach { st ->
                    val libId = st.libraryId ?: return@forEach
                    val imgId = st.imageId ?: return@forEach
                    if (stickerBitmaps.containsKey(imgId)) return@forEach
                    withContext(Dispatchers.IO) { StickerLibrary.load(context, libId) }?.let { stickerBitmaps[imgId] = it }
                }
                val v = draft.style.video
                if (v != null) {
                    val lengthMs = PosterClip.length(outDur, v.durationMs) * 1000L
                    val start = PosterClip.videoStart(v.startMs, lengthMs, v.durationMs)
                    val matte = withContext(Dispatchers.IO) {
                        VideoCutout.find(posterSession.videoCutDir, v.uri, start, lengthMs)
                    }
                    if (matte != null) {
                        videoMatte?.close()
                        videoMatte = matte
                    }
                }
            }
            refreshStickers()
            StickerEditorState.restore(context, posterSession)?.let { stickerEditor = it }
        }
    }

    LaunchedEffect(posterSession) { restoreFromSession() }

    fun loadBitmap(uri: Uri, maxSide: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / sample > maxSide * 2) sample *= 2
        val decode = BitmapFactory.Options().apply { inSampleSize = sample }
        val raw = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, decode) } ?: return null
        val longSide = maxOf(raw.width, raw.height)
        if (longSide > maxSide) {
            val s = maxSide.toFloat() / longSide
            Bitmap.createScaledBitmap(raw, (raw.width * s).toInt().coerceAtLeast(1), (raw.height * s).toInt().coerceAtLeast(1), true).also { if (it != raw) raw.recycle() }
        } else raw
    }.getOrNull()

    var pendingPhoto by remember { mutableStateOf(false) }
    var pendingSticker by remember { mutableStateOf(false) }
    fun clearVideoCutout() {
        videoMatte?.close()
        videoMatte = null
        runCatching { posterSession.videoCutDir.deleteRecursively() }
    }
    fun removeVideo() {
        clearVideoCutout()
        val p = style.photo
        if (p != null) {
            photoBitmaps.remove(p.key)
            p.cutoutKey?.let { photoBitmaps.remove(it) }
        }
        apply(style.copy(video = null, photo = null, videoEnhance = EnhanceLevel.OFF))
    }
    fun updateVideoStart(rawMs: Long) {
        val v = style.video ?: return
        val lenMs = PosterClip.length(outDur, v.durationMs) * 1000L
        val start = PosterClip.videoStart(rawMs, lenMs, v.durationMs)
        if (start == v.startMs) return
        clearVideoCutout()
        val p = style.photo
        apply(style.copy(video = v.copy(startMs = start), photo = p?.copy(cutoutKey = null, cutout = false)))
        if (p != null) {
            scope.launch {
                val info = VideoSource.Info(v.durationMs, v.width, v.height, 0, v.hasAudio)
                val frame = withContext(Dispatchers.IO) { VideoSource.frame(context, Uri.parse(v.uri), start, 1080, info) }
                if (frame != null && style.photo?.key == p.key) {
                    val key = nextId++
                    photoBitmaps.remove(p.key)
                    photoBitmaps[key] = frame
                    apply(style.copy(photo = p.copy(key = key)))
                }
            }
        }
    }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = "Memuat video…" to 0f
        scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val info = VideoSource.read(context, uri) ?: return@runCatching null
                    if (info.durationMs < PosterClip.MIN_VIDEO_MS) return@runCatching null
                    VideoSource.keepAccess(context, uri)
                    val lenMs = PosterClip.length(outDur, info.durationMs) * 1000L
                    val start = PosterClip.defaultVideoStart(lenMs, info.durationMs)
                    val frame = VideoSource.frame(context, uri, start, 1080, info) ?: return@runCatching null
                    Triple(info, start, frame)
                }.getOrNull()
            }
            busy = null
            if (loaded == null) {
                Toast.makeText(context, "Video tidak bisa dibuka atau terlalu pendek", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val (info, start, frame) = loaded
            clearVideoCutout()
            photoBitmaps.clear()
            val key = nextId++
            photoBitmaps[key] = frame
            apply(style.copy(
                video = PosterVideo(uri.toString(), info.durationMs, info.width, info.height, info.hasAudio, start),
                photo = PosterPhoto(key = key),
                videoEnhance = EnhanceLevel.OFF,
            ))
        }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) { pendingPhoto = false; return@rememberLauncherForActivityResult }
        busy = "Memuat foto…" to 0f
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { loadBitmap(uri, 1400) }
            busy = null; pendingPhoto = false
            if (bmp == null) { Toast.makeText(context, "Foto tidak bisa dibuka", Toast.LENGTH_SHORT).show(); return@launch }
            if (style.video != null) clearVideoCutout()
            val key = nextId++; photoBitmaps[key] = bmp
            val old = style.photo
            apply(style.copy(video = null, videoEnhance = EnhanceLevel.OFF, photo = (old ?: PosterPhoto(key = key)).copy(key = key, cutoutKey = null, cutout = false)))
        }
    }
    val stickerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        pendingSticker = false
        if (uri == null) return@rememberLauncherForActivityResult
        if (style.stickers.size >= 8) {
            Toast.makeText(context, "Stiker sudah penuh. Hapus satu dulu.", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        stickerEditor = StickerEditorState.forNew(context, posterSession, listOf(uri))
    }

    val cover by produceState<Bitmap?>(null, songs.firstOrNull()?.id, songs.firstOrNull()?.thumbnailUrl, songs.firstOrNull()?.localThumbPath) {
        value = songs.firstOrNull()?.let { withContext(Dispatchers.IO) { coverBitmap(client, it.thumbnailUrl, it.localThumbPath, resolver) } }
    }
    val covers by produceState<List<Bitmap>>(emptyList(), songs.map { it.id }) {
        value = withContext(Dispatchers.IO) { songs.take(4).mapNotNull { coverBitmap(client, it.thumbnailUrl, it.localThumbPath, resolver) } }
    }
    val title = songs.firstOrNull()?.title ?: target.title
    val artist = songs.firstOrNull()?.artist ?: target.subtitle
    val tracks = songs.map { it.title to it.artist }
    val tick = busy?.second
    val infinite = rememberInfiniteTransition(label = "posterMotion")
    val motionPhase by infinite.animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "posterPhase")

    val liveVideo = style.video != null && style.photo?.cutout != true
    val preview by produceState<Bitmap?>(null, style, cover, covers, title, artist, tracks, photoBitmaps.size, stickerBitmaps.size, tick, liveVideo) {
        val c = cover ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val w = 1080
            drawPoster(context, title, artist, covers.ifEmpty { listOf(c) }, style, photoBitmaps.toMap(), stickerBitmaps.toMap(), w, (w / style.format.ratio).toInt().coerceAtLeast(2), tracks = tracks, videoPreview = liveVideo)
        }
    }
    // A cut-out video previews its moving masked frames from the VideoMatte pack at a modest 12 fps.
    val cutoutVideoPreview by produceState<Bitmap?>(null, style, cover, covers, title, artist, tracks, photoBitmaps.size, stickerBitmaps.size, videoMatte, outDur) {
        val v = style.video
        val matte = videoMatte
        val c = cover
        if (v == null || matte == null || style.photo?.cutout != true || c == null) {
            value = null
            return@produceState
        }
        val lenMs = PosterClip.length(outDur, v.durationMs) * 1000L
        val start = PosterClip.videoStart(v.startMs, lenMs, v.durationMs)
        val fadeMs = PosterClip.loopFadeMs(start)
        val photosNow = photoBitmaps.toMap()
        val stickersNow = stickerBitmaps.toMap()
        val coversNow = covers.ifEmpty { listOf(c) }
        val styleNow = style
        val titleNow = title
        val artistNow = artist
        val tracksNow = tracks
        withContext(Dispatchers.Default) {
            val source = matte.previewSource(lenMs, fadeMs)
            val t0 = android.os.SystemClock.uptimeMillis()
            while (isActive) {
                val t = ((android.os.SystemClock.uptimeMillis() - t0) % lenMs).toDouble()
                val frame = source(t)
                val bmp = frame?.let {
                    val w = 540
                    val h = (w / styleNow.format.ratio).toInt().coerceAtLeast(2)
                    drawPoster(
                        context, titleNow, artistNow, coversNow, styleNow, photosNow, stickersNow, w, h,
                        tracks = tracksNow, videoFrame = it,
                    )
                }
                if (bmp != null) withContext(Dispatchers.Main) { value = bmp }
                delay(80)
            }
        }
    }
    fun fullBitmap(): Bitmap? {
        val c = cover ?: return null
        val w = 1080
        return drawPoster(context, title, artist, covers.ifEmpty { listOf(c) }, style, photoBitmaps.toMap(), stickerBitmaps.toMap(), w, (w / style.format.ratio).toInt().coerceAtLeast(2), tracks = tracks)
    }

    BackHandler(enabled = !askLeave) { askLeave = true }
    if (askLeave) AlertDialog(
        onDismissRequest = { askLeave = false },
        containerColor = Color(0xFF1F2228),
        title = { Text("Keluar dari poster?", color = Color.White) },
        text = { Text("Poster yang belum disimpan akan hilang.", color = Color.White.copy(alpha = .75f)) },
        confirmButton = { TextButton({ askLeave = false; onBack() }) { Text("Keluar", color = Color(0xFFFF8A3D)) } },
        dismissButton = { TextButton({ askLeave = false }) { Text("Tetap di sini", color = Color.White.copy(alpha = .7f)) } },
    )

    fun runVideoCutout() {
        val v = style.video ?: return
        val p = style.photo ?: return
        val still = photoBitmaps[p.key] ?: return
        if (busy != null) return
        val lengthMs = PosterClip.length(outDur, v.durationMs) * 1000L
        val start = PosterClip.videoStart(v.startMs, lengthMs, v.durationMs)
        val cancel = PersonCutout.Cancel()
        busy = "Memotong latar video…" to 0f
        scope.launch {
            var stillMask: Bitmap? = null
            try {
                val stillRes = withContext(Dispatchers.Default) {
                    runCatching { PersonCutout.run(context, still, cancel) { f -> busy = "Memotong latar video…" to (f * 0.1f) } }.getOrNull()
                }
                stillMask = stillRes?.mask
                if (stillMask != null) {
                    val mask = stillMask
                    val person = withContext(Dispatchers.Default) { runCatching { PersonCutout.personLayer(still, mask) }.getOrNull() }
                    if (person != null) {
                        val key = nextId++; photoBitmaps[key] = person
                        apply(style.copy(photo = (style.photo ?: p).copy(cutoutKey = key, cutout = true)))
                    }
                }
                val dir = File(posterSession.videoCutDir, "c" + System.currentTimeMillis().toString(36))
                val out = withContext(Dispatchers.Default) {
                    VideoCutout.run(
                        context, Uri.parse(v.uri), v.width, v.height, start, lengthMs,
                        PosterClip.loopFadeMs(start), still, stillMask, dir,
                        PersonCutout.lowRam(context), CutQuality.FAST, cancel,
                    ) { f -> busy = "Memotong latar video…" to (0.1f + 0.9f * f) }
                }
                if (cancel.cancelled) return@launch
                val matte = out.matte
                if (matte != null) {
                    videoMatte?.close()
                    videoMatte = matte
                    posterSession.videoCutDir.listFiles()?.forEach { if (it != matte.dir) it.deleteRecursively() }
                } else {
                    val message = when (out.problem) {
                        CutoutProblem.NO_PERSON -> "Orang tidak terlihat di video ini"
                        CutoutProblem.OUT_OF_MEMORY -> "Fon terlalu berat. Coba video yang lebih pendek."
                        else -> "Latar video tidak bisa dipotong"
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (t: Throwable) {
                Toast.makeText(context, "Latar video tidak bisa dipotong", Toast.LENGTH_SHORT).show()
            } finally {
                busy = null
                stillMask?.recycle()
            }
        }
    }

    fun runCutout(openRetouch: Boolean = false) {
        if (style.video != null) { runVideoCutout(); return }
        val p = style.photo ?: return
        val src = photoBitmaps[p.key] ?: return
        busy = "Memotong latar…" to 0f
        scope.launch {
            val cancel = PersonCutout.Cancel()
            val res = withContext(Dispatchers.Default) {
                runCatching { PersonCutout.run(context, src, cancel) { f -> busy = "Memotong latar…" to f } }.getOrNull()
            }
            var out = res?.mask?.let { mask ->
                withContext(Dispatchers.Default) { runCatching { PersonCutout.personLayer(src, mask) }.getOrNull() }
                    .also { mask.recycle() }
            }
            var byColour = false
            if (out == null) {
                out = withContext(Dispatchers.Default) { runCatching { PosterModels.removeBackgroundByColour(src) }.getOrNull() }
                byColour = out != null
            }
            busy = null
            if (out == null) { Toast.makeText(context, "Orang tidak terlihat di foto ini", Toast.LENGTH_SHORT).show(); return@launch }
            if (byColour) Toast.makeText(context, "Tidak ada orang. Latar dihapus berdasarkan warna.", Toast.LENGTH_LONG).show()
            val key = nextId++; photoBitmaps[key] = out
            apply(style.copy(photo = (style.photo ?: p).copy(cutoutKey = key, cutout = true)))
            if (openRetouch) retouchKey = key
        }
    }
    fun runEnhance(level: EnhanceLevel = EnhanceLevel.HD) {
        val p = style.photo ?: return
        val src = photoBitmaps[p.key] ?: return
        val label = if (level == EnhanceLevel.HD) "Meningkatkan kualitas…" else "Memperjelas foto…"
        busy = label to 0f
        scope.launch {
            val out = withContext(Dispatchers.Default) {
                runCatching { PosterEnhance.run(context, src, level) { f -> busy = label to f } }.getOrNull()
            }
            busy = null
            if (out == null) { Toast.makeText(context, "Tidak bisa meningkatkan foto", Toast.LENGTH_SHORT).show(); return@launch }
            val key = nextId++; photoBitmaps[key] = out
            apply(style.copy(photo = (style.photo ?: p).copy(key = key, cutoutKey = null, cutout = false)))
        }
    }

    val activeStickerEditor = stickerEditor
    if (activeStickerEditor != null) {
        StickerEditorHost(activeStickerEditor) { savedId, place, next ->
            if (savedId != null) {
                refreshStickers()
                val bmp = StickerLibrary.load(context, savedId)
                if (bmp != null) {
                    if (place) {
                        if (style.stickers.size < 8) {
                            val key = nextId++; stickerBitmaps[key] = bmp
                            val id = nextId++
                            apply(style.copy(stickers = style.stickers + PosterSticker(id = id, imageId = key, libraryId = savedId, x = .5f, y = .4f)))
                            selectedSticker = id
                        }
                    } else {
                        var updated = style
                        val matches = style.stickers.filter { it.libraryId == savedId }
                        for (stk in matches) {
                            val key = nextId++; stickerBitmaps[key] = bmp
                            updated = updated.copy(stickers = updated.stickers.map { if (it.id == stk.id) it.copy(imageId = key) else it })
                        }
                        if (updated != style) apply(updated)
                    }
                }
            }
            stickerEditor = next
        }
        return
    }

    val retouchCut = retouchKey?.let { photoBitmaps[it] }
    val retouchRgb = style.photo?.let { photoBitmaps[it.key] }
    if (retouchCut != null && retouchRgb != null) {
        PosterRetouchScreen(
            retouchRgb, retouchCut, busy,
            onRecut = { runCutout(openRetouch = true) },
            onCancel = { retouchKey = null },
            onDone = { bmp ->
                val key = nextId++; photoBitmaps[key] = bmp
                apply(style.copy(photo = (style.photo ?: PosterPhoto(key = key)).copy(cutoutKey = key, cutout = true)))
                retouchKey = null
            },
        )
        return
    }

    fun startExport() {
        if (outBusy != null) return
        val c0 = cover ?: return
        val coversNow = covers.ifEmpty { listOf(c0) }
        val photosNow = photoBitmaps.toMap()
        val stickersNow = stickerBitmaps.toMap()
        val styleNow = style
        val titleNow = title
        val artistNow = artist
        val tracksNow = tracks
        val kind = outKind
        val res = outRes; val fps = outFps; val dur = outDur; val fmt = outFormat; val jq = outJpegQ
        val audioWanted = outAudio
        outDone = null
        outBusy = (when (kind) {
            PosterOut.PICTURE -> "Membuat gambar…"
            PosterOut.VIDEO -> "Membuat video… 0%"
            PosterOut.MOTION_PHOTO -> "Membuat foto bergerak… 0%"
        }) to 0f
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    when (kind) {
                        PosterOut.PICTURE -> {
                            val w = 1080
                            val h = (w / styleNow.format.ratio).roundToInt().coerceAtLeast(2)
                            val bmp = drawPoster(context, titleNow, artistNow, coversNow, styleNow, photosNow, stickersNow, w, h, tracks = tracksNow)
                            val (bytes, mime) = savePosterBitmapBytes(bmp, fmt, jq)
                            bmp.recycle()
                            val name = "utako-poster-${System.currentTimeMillis()}.${if (fmt == "JPEG") "jpg" else "png"}"
                            savePosterFile(context, bytes, PosterOut.PICTURE, name, mime, pictures = true)?.let { ExportedPoster(it, PosterOut.PICTURE, mime) }
                        }
                        PosterOut.VIDEO, PosterOut.MOTION_PHOTO -> {
                            val (w, h) = posterVideoSize(styleNow.format.ratio, res)
                            val v = styleNow.video
                            val durNow = if (v != null) PosterClip.length(dur, v.durationMs) else dur
                            val lengthMs = durNow * 1000L
                            val stamp = System.currentTimeMillis()
                            val tmp = File(context.cacheDir, "poster-$stamp.mp4")
                            val prefix = if (kind == PosterOut.VIDEO) "Membuat video…" else "Membuat foto bergerak…"
                            var frames: VideoFrames? = null
                            var leadIn: List<Bitmap> = emptyList()
                            var fadeMs = 0L
                            var activeMatte: VideoMatte? = null
                            var audioSpec: PosterAudio? = null
                            var ok = false
                            if (v != null) {
                                val start = PosterClip.videoStart(v.startMs, lengthMs, v.durationMs)
                                if (audioWanted && v.hasAudio) audioSpec = PosterAudio(context, Uri.parse(v.uri), start, lengthMs)
                                fadeMs = PosterClip.loopFadeMs(start)
                                val info = VideoSource.Info(v.durationMs, v.width, v.height, 0, v.hasAudio)
                                val (cw, ch) = PosterClip.captureSize(v.width, v.height, w.toFloat(), h.toFloat(), maxOf(w, h))
                                leadIn = if (fadeMs > 0) VideoSource.leadIn(context, Uri.parse(v.uri), start, fadeMs, maxOf(2, cw / 2), maxOf(2, ch / 2), info) else emptyList()
                                if (leadIn.isEmpty()) fadeMs = 0
                                activeMatte = if (styleNow.photo?.cutout == true) videoMatte?.takeIf { it.covers(v.uri, start, lengthMs) } else null
                                val vf = VideoFrames(
                                    context, Uri.parse(v.uri), start, start + lengthMs, cw, ch, fps,
                                    VideoFrames.capacity(1, cw, ch),
                                    EnhanceMedia3.effects(styleNow.videoEnhance),
                                ) { bmp, tUs -> blendLoopFrame(bmp, tUs / 1000f, lengthMs, fadeMs, leadIn) }
                                frames = vf
                                vf.start()
                            }
                            try {
                                ok = encodePosterMp4(
                                    tmp, w, h, fps, durNow,
                                    drawFrame = { phase ->
                                        val vf = frames
                                        val vid = v
                                        if (vf != null && vid != null) {
                                            val tUs = (phase * durNow * 1_000_000L).toLong()
                                            val fr = vf.acquire(tUs)
                                            try {
                                                val tMs = tUs / 1000f
                                                val fm = activeMatte?.matteAt(tMs, lengthMs, fadeMs, leadIn.size)
                                                drawPoster(
                                                    context, titleNow, artistNow, coversNow, styleNow, photosNow, stickersNow, w, h, phase, tracksNow,
                                                    videoFrame = VideoFrame(fr.bitmap, vid.width, vid.height, fm),
                                                )
                                            } finally {
                                                vf.release(fr)
                                            }
                                        } else {
                                            drawPoster(context, titleNow, artistNow, coversNow, styleNow, photosNow, stickersNow, w, h, phase, tracksNow)
                                        }
                                    },
                                    onProgress = { f -> outBusy = "$prefix ${(f * 100).toInt()}%" to f },
                                    audio = audioSpec,
                                )
                            } finally {
                                frames?.stop()
                                leadIn.forEach { it.recycle() }
                            }
                            if (!ok) { tmp.delete(); null }
                            else if (kind == PosterOut.VIDEO) {
                                val bytes = tmp.readBytes(); tmp.delete()
                                val name = "utako-poster-$stamp.mp4"
                                savePosterFile(context, bytes, PosterOut.VIDEO, name, "video/mp4", pictures = false)?.let { ExportedPoster(it, PosterOut.VIDEO, "video/mp4") }
                            } else {
                                val bmp = drawPoster(context, titleNow, artistNow, coversNow, styleNow, photosNow, stickersNow, w, h, 0f, tracksNow)
                                val jpeg = jpegBytes(bmp, jq); bmp.recycle()
                                val packed = File(context.cacheDir, "poster-$stamp.MP.jpg")
                                packMotionPhoto(jpeg, tmp, packed); tmp.delete()
                                val bytes = packed.readBytes(); packed.delete()
                                val name = "utako-poster-$stamp.MP.jpg"
                                savePosterFile(context, bytes, PosterOut.MOTION_PHOTO, name, "image/jpeg", pictures = true)?.let { ExportedPoster(it, PosterOut.MOTION_PHOTO, "image/jpeg") }
                            }
                        }
                    }
                }.getOrNull()
            }
            outBusy = null
            if (result != null) outDone = result else Toast.makeText(context, "Poster tidak bisa dibuat. Coba lagi.", Toast.LENGTH_SHORT).show()
        }
    }

    Surface(Modifier.fillMaxSize(), color = Color(0xFF0E0F12)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ askLeave = true }) { Icon(Icons.Back, "Kembali", tint = Color.White) }
                Text("Poster lagu", Modifier.padding(start = 2.dp), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Spacer(Modifier.weight(1f))
                IconButton({ if (undo.isNotEmpty()) { redo = (redo + style).takeLast(24); style = undo.last(); undo = undo.dropLast(1); schedulePersist() } }, enabled = undo.isNotEmpty()) {
                    Icon(Icons.Whole, "Urungkan", tint = if (undo.isNotEmpty()) Color.White else Color.White.copy(alpha = .3f))
                }
                IconButton({ if (redo.isNotEmpty()) { undo = (undo + style).takeLast(24); style = redo.last(); redo = redo.dropLast(1); schedulePersist() } }, enabled = redo.isNotEmpty()) {
                    Icon(Icons.Repeat, "Ulangi", tint = if (redo.isNotEmpty()) Color.White else Color.White.copy(alpha = .3f))
                }
                TextButton(enabled = preview != null && busy == null, onClick = { outDone = null; showExport = true }) {
                    Text("Simpan", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
            val latestStyle by rememberUpdatedState(style)
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(
                    style.format.short, Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF1F2228)).clickable { apply(style.copy(format = style.format.next())) }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                    color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (motionOn) "Bergerak" else "Diam",
                        Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF1F2228)).clickable { motionOn = !motionOn }
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                    )
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF1F2228)).clickable { apply(randomLook(style)) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                        Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Shuffle, null, Modifier.size(16.dp), tint = Color.White)
                        Text("Acak", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), Alignment.Center) {
                Box(
                    Modifier.aspectRatio(style.format.ratio).clip(RoundedCornerShape(18.dp)).background(Color(0xFF17191E))
                        .clickable {
                            if (tool == PosterTool.TEXT || tool == PosterTool.STICKER || tool == PosterTool.ARRANGE) cardEditing = true
                            tool = PosterTool.ARRANGE
                        }
                        .pointerInput(tool, style.lightPinned) {
                            if (tool == PosterTool.LIGHT && latestStyle.lightPinned) {
                                fun move(o: Offset) {
                                    apply(latestStyle.copy(
                                        lightX = (o.x / size.width).coerceIn(.02f, .98f),
                                        lightY = (o.y / size.height).coerceIn(.02f, .98f),
                                    ))
                                }
                                detectDragGestures(onDragStart = { move(it) }) { change, _ -> move(change.position); change.consume() }
                            }
                        },
                ) {
                    val v = style.video
                    if (liveVideo && v != null) {
                        val base = posterBaseSize(style.format.rw.toDouble(), style.format.rh.toDouble())
                        PosterVideoLayer(
                            v, style.photo, base.first, base.second,
                            PosterClip.length(outDur, v.durationMs) * 1000L, style.videoEnhance,
                            Modifier.fillMaxSize(),
                        )
                    }
                    (cutoutVideoPreview ?: preview)?.let { bmp ->
                        Image(
                            bmp.asImageBitmap(), "Pratinjau poster",
                            Modifier.fillMaxSize().graphicsLayer {
                                if (motionOn) {
                                    val a = kotlin.math.sin(motionPhase * 6.2831855f).toFloat()
                                    val s = 1f + .022f * a
                                    scaleX = s; scaleY = s
                                    translationY = 5.dp.toPx() * a
                                    rotationZ = .6f * a
                                }
                            },
                            contentScale = ContentScale.Crop,
                            filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                        )
                    }
                    if (tool == PosterTool.LIGHT && style.lightPinned) {
                        Canvas(Modifier.matchParentSize()) {
                            val p = Offset(size.width * style.lightX, size.height * style.lightY)
                            drawCircle(Color(0xFFFFE0B0).copy(alpha = .25f), 18.dp.toPx(), p)
                            drawCircle(Color(0xFFFFE0B0), 6.dp.toPx(), p)
                            drawCircle(Color.White.copy(alpha = .7f), 10.dp.toPx(), p, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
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
            Text("Gaya siap", Modifier.padding(start = 20.dp, top = 2.dp), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(12.dp)) {
                PosterLookChip("Acak", true) { apply(randomLook(style)) }
                PosterLook.entries.forEach { look -> PosterLookChip(look.label, false) { apply(look.apply(style)) } }
            }
            Text(
                when {
                    selectedText != null -> "Ketuk teks untuk mengubahnya"
                    selectedSticker != null -> "Ketuk stiker untuk mengubahnya"
                    cardEditing && tool == PosterTool.ARRANGE -> "Putar, miringkan atau ubah lebar kartu"
                    else -> "Ketuk kartu untuk mengubahnya"
                },
                Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .55f),
            )
            Box(Modifier.fillMaxWidth().heightIn(min = 168.dp, max = 214.dp).padding(horizontal = 12.dp, vertical = 4.dp)) {
                Column(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(Color(0xFF17191E)).verticalScroll(rememberScrollState()).padding(12.dp)) {
                    Text(toolTitle(tool, cardEditing), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    Spacer(Modifier.height(6.dp))
                    when (tool) {
                        PosterTool.ARRANGE -> if (cardEditing) CardArrangePanel(style, title, artist, ::apply, { if (songs.size > 1) songs = songs.drop(1) + songs.first() }) else ArrangePanel(style, title, ::apply)
                        PosterTool.BACKDROP -> BackdropPanel(
                            style, ::apply, { pendingPhoto = true; photoPicker.launch("image/*") },
                            { videoPicker.launch(arrayOf("video/*")) }, ::removeVideo, ::updateVideoStart, outDur,
                            ::runCutout, ::runEnhance, { retouchKey = style.photo?.cutoutKey }, busy != null,
                        )
                        PosterTool.GLASS -> GlassPanel(style, ::apply)
                        PosterTool.LIGHT -> LightPanel(style, ::apply)
                        PosterTool.FILM -> FilmPanel(style, ::apply)
                        PosterTool.TEXT -> TextPanel(style, textDraft, { textDraft = it }, selectedText, { selectedText = it }, ::apply, { nextId++ })
                        PosterTool.STICKER -> StickerPanel(
                            style, selectedSticker, { selectedSticker = it }, ::apply, stickerBitmaps,
                            myStickers, stickerThumbs, { pendingSticker = true; stickerPicker.launch("image/*") },
                            onPlaceLibrary = { libId ->
                                if (style.stickers.size >= 8) {
                                    Toast.makeText(context, "Stiker sudah penuh. Hapus satu dulu.", Toast.LENGTH_SHORT).show()
                                } else {
                                    scope.launch {
                                        val bmp = withContext(Dispatchers.IO) { StickerLibrary.load(context, libId) }
                                        if (bmp == null) { Toast.makeText(context, "Stiker tidak bisa dibuka", Toast.LENGTH_SHORT).show(); return@launch }
                                        val key = nextId++; stickerBitmaps[key] = bmp
                                        val id = nextId++
                                        apply(style.copy(stickers = style.stickers + PosterSticker(id = id, imageId = key, libraryId = libId, x = .5f, y = .4f)))
                                        selectedSticker = id
                                    }
                                }
                            },
                            onEditLibrary = { libId -> StickerEditorState.forExisting(context, posterSession, libId)?.let { stickerEditor = it } },
                            onRemoveLibrary = { libId ->
                                scope.launch {
                                    withContext(Dispatchers.IO) { StickerLibrary.remove(context, libId) }
                                    stickerThumbs.remove(libId)
                                    refreshStickers()
                                    if (style.stickers.any { it.libraryId == libId }) apply(style.copy(stickers = style.stickers.filter { it.libraryId != libId }))
                                }
                            },
                        )
                        PosterTool.SONGS -> SongsPanel(songs, available, ::apply, { newSongs -> songs = newSongs; schedulePersist() })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                posterTools.forEach { t ->
                    val on = t == tool
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { tool = t; if (t != PosterTool.ARRANGE) cardEditing = false; if (t != PosterTool.TEXT) selectedText = null; if (t != PosterTool.STICKER) selectedSticker = null; if (t == PosterTool.BACKDROP || t == PosterTool.TEXT || t == PosterTool.STICKER) cardEditing = false }.padding(vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Icon(toolIcon(t), t.label, Modifier.size(21.dp), tint = if (on) Color(0xFFFF8A3D) else Color.White.copy(alpha = .65f))
                        Text(t.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = if (on) Color(0xFFFF8A3D) else Color.White.copy(alpha = .65f), maxLines = 1)
                    }
                }
            }
        }
    }
    if (showExport) PosterExportSheet(
        kind = outKind, onKind = { outKind = it; outDone = null },
        format = outFormat, onFormat = { outFormat = it },
        jpegQ = outJpegQ, onJpegQ = { outJpegQ = it },
        res = outRes, onRes = { outRes = it },
        fps = outFps, onFps = { outFps = it },
        dur = outDur, onDur = { outDur = it },
        hasVideoAudio = style.video?.hasAudio == true, audioOn = outAudio, onAudio = { outAudio = it },
        ratio = style.format.ratio, formatLabel = style.format.short,
        busy = outBusy, done = outDone,
        onMake = ::startExport,
        onShare = { outDone?.let { sharePoster(context, it.uri, it.mime) } },
        onMakeAgain = { outDone = null },
        onDismiss = { if (outBusy == null) { showExport = false; outDone = null } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PosterExportSheet(
    kind: PosterOut, onKind: (PosterOut) -> Unit,
    format: String, onFormat: (String) -> Unit,
    jpegQ: Int, onJpegQ: (Int) -> Unit,
    res: Int, onRes: (Int) -> Unit,
    fps: Int, onFps: (Int) -> Unit,
    dur: Int, onDur: (Int) -> Unit,
    hasVideoAudio: Boolean, audioOn: Boolean, onAudio: (Boolean) -> Unit,
    ratio: Float, formatLabel: String,
    busy: Pair<String, Float>?, done: ExportedPoster?,
    onMake: () -> Unit, onShare: () -> Unit, onMakeAgain: () -> Unit, onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Color(0xFF17191E)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Bagikan poster", style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
            if (done != null) {
                Text(done.out.readyLabel, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = Color.White)
                val (w, h) = if (done.out == PosterOut.PICTURE) 1080 to (1080 / ratio).roundToInt() else posterVideoSize(ratio, res)
                val info = if (done.out == PosterOut.PICTURE) "Ukuran $w × $h px ($formatLabel)"
                else "$w × $h px • $fps fps • $dur dtk"
                Text(info, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .65f))
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                    SheetButton("Bagikan", true, Modifier.weight(1f), onShare)
                    SheetButton("Buat lagi", false, Modifier.weight(1f), onMakeAgain)
                }
            } else {
                ChipsRow(PosterOut.entries.map { it.label }, kind.ordinal) { onKind(PosterOut.entries[it]) }
                Spacer(Modifier.height(4.dp))
                if (kind == PosterOut.PICTURE) {
                    Text("Format", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
                    ChipsRow(listOf("PNG", "JPEG"), if (format == "JPEG") 1 else 0) { onFormat(if (it == 0) "PNG" else "JPEG") }
                    if (format == "JPEG") {
                        Text("Kualitas", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
                        ChipsRow(listOf("Hemat", "Seimbang", "Terbaik"), posterJpegQuality.indexOf(jpegQ).coerceAtLeast(0)) { onJpegQ(posterJpegQuality[it]) }
                    }
                    val w = 1080
                    val h = (w / ratio).roundToInt().coerceAtLeast(2)
                    Text("Ukuran $w × $h px ($formatLabel)", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .65f))
                } else {
                    Text("Durasi", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
                    ChipsRow(posterDurations.map { "$it dtk" }, posterDurations.indexOf(dur).coerceAtLeast(0)) { onDur(posterDurations[it]) }
                    Text("Suara", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
                    if (hasVideoAudio) ChipsRow(listOf("Suara video", "Tanpa suara"), if (audioOn) 0 else 1) { onAudio(it == 0) }
                    else ChipsRow(listOf("Tanpa suara"), 0) {}
                    Text("Kualitas", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
                    ChipsRow(posterResolutions.map { if (it >= 1440) "2K" else "${it}p" }, posterResolutions.indexOf(res).coerceAtLeast(0)) { onRes(posterResolutions[it]) }
                    Text("FPS", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
                    ChipsRow(posterFpsList.map { "$it" }, posterFpsList.indexOf(fps).coerceAtLeast(0)) { onFps(posterFpsList[it]) }
                    val (w, h) = posterVideoSize(ratio, res)
                    Text("$w × $h px • $fps fps • $dur dtk", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .65f))
                }
                busy?.let { (label, frac) ->
                    Text(label, style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .8f))
                    if (frac > 0f) LinearProgressIndicator(progress = { frac.coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(6.dp), color = Color(0xFFFF8A3D))
                    else LinearProgressIndicator(Modifier.fillMaxWidth().height(6.dp), color = Color(0xFFFF8A3D))
                }
                Spacer(Modifier.height(4.dp))
                val makeLabel = when (kind) {
                    PosterOut.PICTURE -> "Buat gambar"
                    PosterOut.VIDEO -> "Buat video"
                    PosterOut.MOTION_PHOTO -> "Buat foto bergerak"
                }
                SheetButton(makeLabel, true, Modifier.fillMaxWidth(), onMake, enabled = busy == null)
            }
        }
    }
}

@Composable
private fun SheetButton(label: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        modifier.height(48.dp).clip(RoundedCornerShape(14.dp))
            .background(if (primary) Color(0xFFFF8A3D).copy(alpha = if (enabled) 1f else .4f) else Color.White.copy(alpha = .1f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = if (primary) Color(0xFF2A1205) else Color.White, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
}

private fun toolTitle(tool: PosterTool, cardEditing: Boolean) = when (tool) {
    PosterTool.ARRANGE -> if (cardEditing) "Kartu" else "Susunan"
    PosterTool.BACKDROP -> "Latar"
    PosterTool.GLASS -> "Kaca"
    PosterTool.LIGHT -> "Cahaya"
    PosterTool.FILM -> "Film"
    PosterTool.TEXT -> "Teks"
    PosterTool.STICKER -> "Stiker"
    PosterTool.SONGS -> "Lagu"
}

private fun toolIcon(tool: PosterTool) = when (tool) {
    PosterTool.BACKDROP -> Icons.Palette
    PosterTool.ARRANGE -> Icons.Sort
    PosterTool.GLASS -> Icons.Picture
    PosterTool.LIGHT -> Icons.ScreenOn
    PosterTool.FILM -> Icons.Mix
    PosterTool.TEXT -> Icons.Edit
    PosterTool.STICKER -> Icons.Sparkle
    PosterTool.SONGS -> Icons.List
}

@Composable
private fun PosterLookChip(label: String, shuffle: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(56.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            Modifier.size(44.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF3B2A5A), Color(0xFFFF8A3D), Color(0xFF17191E))))
                .border(1.dp, Color.White.copy(alpha = .25f), CircleShape),
            Alignment.Center,
        ) { if (shuffle) Icon(Icons.Shuffle, null, Modifier.size(18.dp), tint = Color.White) }
        Text(label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = Color.White.copy(alpha = .85f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChipsRow(labels: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Text(
                label, Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFFFF8A3D) else Color.White.copy(alpha = .1f))
                    .clickable { onPick(i) }.padding(horizontal = 12.dp, vertical = 7.dp),
                style = MaterialTheme.typography.labelMedium, color = if (on) Color(0xFF2A1205) else Color.White.copy(alpha = .85f), maxLines = 1,
            )
        }
    }
}

@Composable
private fun PosterSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.width(112.dp), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = .8f), maxLines = 1)
        Slider(value, onChange, Modifier.weight(1f).height(30.dp), valueRange = range)
        Text("${((value - range.start) / (range.endInclusive - range.start) * 100).toInt()}%", Modifier.width(34.dp), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    }
}

@Composable
private fun ArrangePanel(style: PosterStyle, title: String, set: (PosterStyle) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        PosterLayout.entries.forEach { layout ->
            val on = layout == style.layout
            Column(
                Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = if (on) .16f else .06f))
                    .border(1.5.dp, if (on) Color(0xFFFF8A3D) else Color.Transparent, RoundedCornerShape(12.dp))
                    .clickable { set(style.copy(layout = layout)) }.padding(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(8.dp)).background(Brush.linearGradient(listOf(Color(0xFF343B4D), Color(0xFF1B1E27)))), contentAlignment = Alignment.Center) {
                    Text(title.take(10), color = Color.White, style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 3.dp))
                    Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).width(22.dp).height(3.dp).background(Color(0xFFFF8A3D)))
                }
                Text(layout.label, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp), color = if (on) Color.White else Color.White.copy(alpha = .7f))
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Ketuk kartu untuk ubah lebar, putar, miring", Modifier.weight(1f), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .5f))
        TextButton({ set(style.copy(cardWidth = .72f, cardRoll = 0f, cardYaw = 0f, cardPitch = 0f, cardFloat = 0f, cardX = 0f, cardY = 0f)) }) { Text("Susun ulang", color = Color(0xFFFF8A3D)) }
    }
}

@Composable
private fun CardArrangePanel(style: PosterStyle, title: String, artist: String, set: (PosterStyle) -> Unit, onSwap: () -> Unit) {
    PosterSlider("Lebar", style.cardWidth, 0.5f..0.95f) { set(style.copy(cardWidth = it)) }
    PosterSlider("Putar", style.cardRoll, -30f..30f) { set(style.copy(cardRoll = it)) }
    PosterSlider("Miring kiri-kanan", style.cardYaw, -35f..35f) { set(style.copy(cardYaw = it)) }
    PosterSlider("Miring atas-bawah", style.cardPitch, -35f..35f) { set(style.copy(cardPitch = it)) }
    PosterSlider("Tinggi melayang", style.cardFloat, -40f..80f) { set(style.copy(cardFloat = it)) }
    PosterSlider("Detik lagu", style.cardMoment, 0f..1f) { set(style.copy(cardMoment = it)) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        TextButton({ set(style.copy(cardRoll = 0f, cardYaw = 0f, cardPitch = 0f, cardWidth = .72f, cardFloat = 0f)) }) { Text("Luruskan", color = Color(0xFFFF8A3D)) }
        TextButton({ set(style.copy(cardOverPerson = !style.cardOverPerson)) }) { Text(if (style.cardOverPerson) "Di depan orang" else "Di belakang orang", color = Color(0xFFFF8A3D)) }
        TextButton({ set(style.copy(cardX = 0f, cardY = 0f)) }) { Text("Ke tengah", color = Color(0xFFFF8A3D)) }
        TextButton(onClick = onSwap) { Text("Ganti lagu", color = Color(0xFFFF8A3D)) }
    }
}

@Composable
private fun BackdropPanel(
    style: PosterStyle, set: (PosterStyle) -> Unit, onPickPhoto: () -> Unit,
    onPickVideo: () -> Unit, onRemoveVideo: () -> Unit, onVideoStart: (Long) -> Unit, loopLenSec: Int,
    onCutout: () -> Unit, onEnhance: (EnhanceLevel) -> Unit, onRetouch: () -> Unit, busy: Boolean,
) {
    Text("Dasar", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(4.dp))
    ChipsRow(PosterGround.entries.map { it.label }, style.ground.ordinal) { set(style.copy(ground = PosterGround.entries[it])) }
    Spacer(Modifier.height(6.dp))
    val video = style.video
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        TextButton(onClick = onPickPhoto, enabled = !busy) { Text(if (style.photo == null) "Pilih foto" else "Ganti foto", color = Color(0xFFFF8A3D)) }
        TextButton(onClick = onPickVideo, enabled = !busy) { Text(if (video == null) "Pilih video" else "Ganti video", color = Color(0xFFFF8A3D)) }
        if (video != null) TextButton(onClick = onRemoveVideo, enabled = !busy) { Text("Hapus video", color = Color.White.copy(alpha = .65f)) }
        if (style.photo != null) {
            if (!style.photo.cutout) TextButton(onClick = onCutout, enabled = !busy) { Text(if (video != null) "Potong latar video" else "Potong latar", color = Color(0xFFFF8A3D)) }
            else if (video == null) TextButton(onClick = onRetouch, enabled = !busy) { Text("Rapikan", color = Color(0xFFFF8A3D)) }
            if (video == null) {
                TextButton(onClick = { onEnhance(EnhanceLevel.SHARP) }, enabled = !busy) { Text("Tajam", color = Color(0xFFFF8A3D)) }
                TextButton(onClick = { onEnhance(EnhanceLevel.HD) }, enabled = !busy) { Text("HD", color = Color(0xFFFF8A3D)) }
            }
            if (video == null) TextButton(onClick = { set(style.copy(photo = null)) }, enabled = !busy) { Text("Hapus foto", color = Color.White.copy(alpha = .65f)) }
        }
    }
    if (video != null) {
        Spacer(Modifier.height(4.dp))
        val lenMs = PosterClip.length(loopLenSec, video.durationMs) * 1000L
        val roomMs = maxOf(0L, video.durationMs - lenMs)
        Text(
            "Video latar ${video.durationMs / 1000} dtk · ${video.width}×${video.height}" + if (video.hasAudio) " · ada suara" else "",
            style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f),
        )
        if (roomMs > 0) {
            var videoDrag by remember(video.uri) { mutableStateOf<Float?>(null) }
            val shown = videoDrag ?: video.startMs.coerceIn(0L, roomMs).toFloat()
            Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mulai", Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = .8f))
                Slider(
                    value = shown,
                    onValueChange = { videoDrag = it },
                    onValueChangeFinished = {
                        videoDrag?.let { onVideoStart(it.toLong()) }
                        videoDrag = null
                    },
                    valueRange = 0f..roomMs.toFloat(),
                    modifier = Modifier.weight(1f).height(30.dp),
                    enabled = !busy,
                )
                Text("${(shown / 1000f).toInt()} dtk", Modifier.width(54.dp), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
            }
        }
        Text("Tingkatkan video", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
        Spacer(Modifier.height(2.dp))
        ChipsRow(
            listOf(EnhanceLevel.OFF, EnhanceLevel.SHARP, EnhanceLevel.HD).map { when (it) { EnhanceLevel.OFF -> "Mati"; EnhanceLevel.SHARP -> "Tajam"; EnhanceLevel.HD -> "HD" } },
            listOf(EnhanceLevel.OFF, EnhanceLevel.SHARP, EnhanceLevel.HD).indexOf(style.videoEnhance),
        ) { set(style.copy(videoEnhance = listOf(EnhanceLevel.OFF, EnhanceLevel.SHARP, EnhanceLevel.HD)[it])) }
    }
    val p = style.photo
    if (p != null) {
        PosterSlider("Geser kiri-kanan", p.shiftX, -1f..1f) { set(style.copy(photo = p.copy(shiftX = it))) }
        PosterSlider("Geser atas-bawah", p.shiftY, -1f..1f) { set(style.copy(photo = p.copy(shiftY = it))) }
        PosterSlider("Perbesar", p.zoom, 1f..3f) { set(style.copy(photo = p.copy(zoom = it))) }
        PosterSlider("Sudut putar", p.rotate, -180f..180f) { set(style.copy(photo = p.copy(rotate = it))) }
        PosterSlider("Buram", p.blur, 0f..1f) { set(style.copy(photo = p.copy(blur = it))) }
        PosterSlider("Gelap", p.darken, 0f..1f) { set(style.copy(photo = p.copy(darken = it))) }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(4.dp)) {
            TextButton({ set(style.copy(photo = p.copy(mirror = !p.mirror))) }) { Text(if (p.mirror) "Cermin: nyala" else "Cermin", color = Color(0xFFFF8A3D)) }
            TextButton({ set(style.copy(photo = p.copy(fill = !p.fill))) }) { Text(if (p.fill) "Isi bingkai" else "Paskan", color = Color(0xFFFF8A3D)) }
            if (p.cutout) TextButton({ set(style.copy(photo = p.copy(cutout = false))) }) { Text("Hapus potongan", color = Color.White.copy(alpha = .65f)) }
        }
        Text("Orang dari foto tetap tampil di depan.", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .5f))
    } else {
        Text("Pilih foto orang untuk dipotong latarnya, atau foto lanskap untuk latar.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .55f))
    }
}

@Composable
private fun GlassPanel(style: PosterStyle, set: (PosterStyle) -> Unit) {
    Text("Jenis kaca", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(4.dp))
    ChipsRow(PosterGlassKind.entries.map { it.label }, style.glassKind.ordinal) { set(style.copy(glassKind = PosterGlassKind.entries[it])) }
    Spacer(Modifier.height(4.dp))
    PosterSlider("Embun", style.glassHaze, 0f..1f) { set(style.copy(glassHaze = it)) }
    PosterSlider("Gelap", style.glassShade, 0f..1f) { set(style.copy(glassShade = it)) }
    PosterSlider("Kilap", style.glassGloss, 0f..1f) { set(style.copy(glassGloss = it)) }
    PosterSlider("Tebal tepi", style.glassEdge, 0f..1f) { set(style.copy(glassEdge = it)) }
    PosterSlider("Sudut", style.glassCorner, 6f..48f) { set(style.copy(glassCorner = it)) }
    PosterSlider("Lensa", style.glassFocal, 0f..1f) { set(style.copy(glassFocal = it)) }
    PosterSlider("Buram latar", style.glassBokeh, 0f..1f) { set(style.copy(glassBokeh = it)) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        TextButton({ set(style.copy(glassTint = !style.glassTint)) }) { Text(if (style.glassTint) "Warna sampul: nyala" else "Warna sampul: mati", color = Color(0xFFFF8A3D)) }
        TextButton({ set(style.copy(glassKind = PosterGlassKind.CRYSTAL, glassHaze = .35f, glassShade = .35f, glassGloss = .5f, glassEdge = .4f, glassCorner = 26f, glassFocal = .5f, glassBokeh = .3f, glassTint = true)) }) { Text("Pakai kaca awal", color = Color(0xFFFF8A3D)) }
    }
}

@Composable
private fun LightPanel(style: PosterStyle, set: (PosterStyle) -> Unit) {
    ChipsRow(listOf("Ikuti sampul", "Ditambatkan"), if (style.lightPinned) 1 else 0) { set(style.copy(lightPinned = it == 1)) }
    if (style.lightPinned) Text("Geser titik untuk memindah cahaya. Potong latar akan menyesuaikannya.", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .5f))
    Spacer(Modifier.height(4.dp))
    PosterSlider("Luas cahaya", style.lightSpread, 0f..1f) { set(style.copy(lightSpread = it)) }
    PosterSlider("Gelap bayangan", style.lightDepth, 0f..1f) { set(style.copy(lightDepth = it)) }
    PosterSlider("Sorot", style.lightKey, 0f..1f) { set(style.copy(lightKey = it)) }
    PosterSlider("Tepi bercahaya", style.lightRim, 0f..1f) { set(style.copy(lightRim = it)) }
    PosterSlider("Pantulan di dasar", style.lightPool, 0f..1f) { set(style.copy(lightPool = it)) }
    PosterSlider("Nada", style.lightTone, 0f..1f) { set(style.copy(lightTone = it)) }
    Text("Warna cahaya", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(4.dp))
    ChipsRow(PosterCast.entries.map { it.label }, style.lightCast.ordinal) { set(style.copy(lightCast = PosterCast.entries[it])) }
    TextButton({ set(style.copy(lightPinned = false, lightX = .35f, lightY = .12f, lightSpread = .5f, lightDepth = .5f, lightKey = .55f, lightRim = .35f, lightPool = .35f, lightTone = .5f, lightCast = PosterCast.COVER)) }) { Text("Pakai cahaya awal", color = Color(0xFFFF8A3D)) }
}

@Composable
private fun FilmPanel(style: PosterStyle, set: (PosterStyle) -> Unit) {
    Text("Warna", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(4.dp))
    ChipsRow(PosterGrade.entries.map { it.label }, style.grade.ordinal) { set(style.copy(grade = PosterGrade.entries[it])) }
    Spacer(Modifier.height(4.dp))
    PosterSlider("Pendar", style.bloom, 0f..1f) { set(style.copy(bloom = it)) }
    PosterSlider("Kilau", style.glints, 0f..1f) { set(style.copy(glints = it)) }
    PosterSlider("Suar lensa", style.flare, 0f..1f) { set(style.copy(flare = it)) }
    PosterSlider("Butiran", style.grain, 0f..1f) { set(style.copy(grain = it)) }
    PosterSlider("Tepi gelap", style.vignette, 0f..1f) { set(style.copy(vignette = it)) }
}

@Composable
private fun TextPanel(style: PosterStyle, draft: String, onDraft: (String) -> Unit, selected: Int?, onSelect: (Int?) -> Unit, set: (PosterStyle) -> Unit, allocId: () -> Int) {
    val sel = style.texts.firstOrNull { it.id == selected } ?: style.texts.lastOrNull()
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        OutlinedTextField(
            draft, onDraft, Modifier.weight(1f).heightIn(min = 48.dp), singleLine = true,
            placeholder = { Text("Tambah teks", color = Color.White.copy(alpha = .45f)) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
        )
        TextButton(enabled = draft.isNotBlank() && style.texts.size < 6, onClick = {
            val id = allocId()
            set(style.copy(texts = style.texts + PosterText(id = id, text = draft.trim())))
            onDraft(""); onSelect(id)
        }) { Text("Tambah", color = Color(0xFFFF8A3D)) }
    }
    if (style.texts.isNotEmpty()) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), Arrangement.spacedBy(6.dp)) {
            style.texts.forEachIndexed { i, t ->
                val on = t.id == sel?.id
                Text(
                    "${i + 1}. ${t.text}", Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFFFF8A3D) else Color.White.copy(alpha = .1f)).clickable { onSelect(t.id) }.padding(horizontal = 10.dp, vertical = 5.dp),
                    color = if (on) Color(0xFF2A1205) else Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                )
            }
            TextButton({ if (sel != null) set(style.copy(texts = style.texts.filterNot { it.id == sel.id })); onSelect(null) }) { Text("Hapus teks", color = Color.White.copy(alpha = .6f)) }
        }
        if (sel != null) {
            OutlinedTextField(
                sel.text, { v -> set(style.copy(texts = style.texts.map { if (it.id == sel.id) it.copy(text = v) else it })) },
                Modifier.fillMaxWidth().heightIn(min = 48.dp), singleLine = true,
                placeholder = { Text("Tulis sesuatu", color = Color.White.copy(alpha = .45f)) },
                label = { Text("Ubah teks", color = Color.White.copy(alpha = .55f)) },
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
            )
            Spacer(Modifier.height(4.dp))
            Text("Gaya huruf", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
            Spacer(Modifier.height(4.dp))
            ChipsRow(PosterTextStyle.entries.map { it.label }, sel.style.ordinal) { i ->
                set(style.copy(texts = style.texts.map { if (it.id == sel.id) it.copy(style = PosterTextStyle.entries[i]) else it }))
            }
            Spacer(Modifier.height(4.dp))
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text("Warna", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
                val colors = listOf(AColor.WHITE, 0xFFFF8A3D.toInt(), 0xFFFF7EB6.toInt(), 0xFF7DD3FC.toInt(), 0xFF0E0F12.toInt())
                colors.forEach { col ->
                    Box(Modifier.size(26.dp).clip(CircleShape).background(Color(col)).border(if (sel.color == col) 2.dp else 1.dp, if (sel.color == col) Color(0xFFFF8A3D) else Color.White.copy(alpha = .4f), CircleShape)
                        .clickable { set(style.copy(texts = style.texts.map { if (it.id == sel.id) it.copy(color = col) else it })) })
                }
            }
            PosterSlider("Ukuran", sel.size, 24f..120f) { v -> set(style.copy(texts = style.texts.map { if (it.id == sel.id) it.copy(size = v) else it })) }
            PosterSlider("Sudut putar", sel.angle, -60f..60f) { v -> set(style.copy(texts = style.texts.map { if (it.id == sel.id) it.copy(angle = v) else it })) }
            PosterSlider("Naik-turun", sel.y, .1f..1f) { v -> set(style.copy(texts = style.texts.map { if (it.id == sel.id) it.copy(y = v) else it })) }
            PosterSlider("Kiri-kanan", sel.x, .1f..9f) { v -> set(style.copy(texts = style.texts.map { if (it.id == sel.id) it.copy(x = v) else it })) }
        }
    }
}

@Composable
private fun StickerPanel(
    style: PosterStyle, selected: Int?, onSelect: (Int?) -> Unit, set: (PosterStyle) -> Unit, bitmaps: Map<Int, Bitmap>,
    myStickers: List<StickerLibrary.Entry>, thumbs: Map<String, Bitmap>, onAddPhoto: () -> Unit,
    onPlaceLibrary: (String) -> Unit, onEditLibrary: (String) -> Unit, onRemoveLibrary: (String) -> Unit,
) {
    Text("Bawaan", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        posterBuiltInStickers.forEach { (kind, label) ->
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .1f)).clickable {
                if (style.stickers.size < 8) { val id = (style.stickers.maxOfOrNull { it.id } ?: 0) + 1; set(style.copy(stickers = style.stickers + PosterSticker(id = id, kind = kind))); onSelect(id) }
            }, Alignment.Center) { Text(stickerGlyph(kind), fontSize = 20.sp) }
        }
        TextButton(onClick = onAddPhoto) { Text("Buat stiker", color = Color(0xFFFF8A3D)) }
    }
    Text("Stiker kamu", Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    if (myStickers.isEmpty()) {
        Text("Belum ada stiker. Buat dari foto kamu.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .5f))
    } else {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            myStickers.forEach { e ->
                val thumb = thumbs[e.id]
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(Color.White.copy(alpha = .1f)).clickable { onPlaceLibrary(e.id) }, Alignment.Center) {
                        if (thumb != null) Image(thumb.asImageBitmap(), null, Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Crop)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton({ onEditLibrary(e.id) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                            Text("Ubah", color = Color(0xFFFF8A3D), fontSize = 10.sp)
                        }
                        TextButton({ onRemoveLibrary(e.id) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 4.dp, vertical = 0.dp)) {
                            Text("Hapus", color = Color.White.copy(alpha = .55f), fontSize = 10.sp)
                        }
                    }
                }
            }
        }
    }
    if (style.stickers.isEmpty()) return
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp), Arrangement.spacedBy(6.dp)) {
        style.stickers.forEachIndexed { i, s ->
            val on = s.id == selected
            val bmp = s.imageId?.let { bitmaps[it] }
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFFFF8A3D) else Color.White.copy(alpha = .1f)).clickable { onSelect(s.id) }.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.size(20.dp).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
                else Text(stickerGlyph(s.kind), fontSize = 14.sp)
                Text("${i + 1}", color = if (on) Color(0xFF2A1205) else Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }
        TextButton({ if (selected != null) set(style.copy(stickers = style.stickers.filterNot { it.id == selected })); onSelect(null) }) { Text("Hapus stiker", color = Color.White.copy(alpha = .6f)) }
    }
    val sel = style.stickers.firstOrNull { it.id == selected } ?: style.stickers.lastOrNull()
    if (sel != null) {
        if (sel.libraryId != null) TextButton({ onEditLibrary(sel.libraryId) }) { Text("Ubah stiker", color = Color(0xFFFF8A3D)) }
        PosterSlider("Ukuran", sel.scale, .3f..2.5f) { v -> set(style.copy(stickers = style.stickers.map { if (it.id == sel.id) it.copy(scale = v) else it })) }
        PosterSlider("Sudut putar", sel.angle, -60f..60f) { v -> set(style.copy(stickers = style.stickers.map { if (it.id == sel.id) it.copy(angle = v) else it })) }
        PosterSlider("Naik-turun", sel.y, 0.05f..0.95f) { v -> set(style.copy(stickers = style.stickers.map { if (it.id == sel.id) it.copy(y = v) else it })) }
        PosterSlider("Kiri-kanan", sel.x, 0.05f..0.95f) { v -> set(style.copy(stickers = style.stickers.map { if (it.id == sel.id) it.copy(x = v) else it })) }
    }
}

@Composable
private fun SongsPanel(songs: List<Song>, available: List<Song>, set: (PosterStyle) -> Unit, onSongs: (List<Song>) -> Unit) {
    Text("Di poster (${songs.size} dari 4)", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(4.dp))
    songs.forEachIndexed { i, s ->
        Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            Text("${i + 1}. ${s.title}", Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (i > 0) TextButton({ onSongs(songs.toMutableList().also { val x = it.removeAt(i); it.add(i - 1, x) }) }) { Text("Naikkan", color = Color(0xFFFF8A3D), fontSize = 11.sp) }
            if (songs.size > 1) TextButton({ onSongs(songs.filterNot { it.id == s.id }) }) { Text("Keluarkan", color = Color.White.copy(alpha = .6f), fontSize = 11.sp) }
        }
    }
    val extras = available.filter { a -> songs.none { it.id == a.id } }.take(8)
    if (extras.isNotEmpty() && songs.size < 4) {
        Spacer(Modifier.height(4.dp))
        Text("Dari daftar", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            extras.forEach { a ->
                Text(
                    a.title, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .1f)).clickable { onSongs(songs + a) }.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = Color.White, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                )
            }
        }
    } else if (available.isEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text("Antrean kosong. Putar lagu lain untuk menambah dari daftar.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .5f))
    }
}

private fun randomLook(style: PosterStyle): PosterStyle {
    val r = Random(System.nanoTime())
    val look = PosterLook.entries[r.nextInt(PosterLook.entries.size)]
    val picked = look.apply(style)
    return picked.copy(
        layout = PosterLayout.entries[r.nextInt(PosterLayout.entries.size)],
        grade = PosterGrade.entries[r.nextInt(PosterGrade.entries.size)],
        ground = PosterGround.entries[r.nextInt(PosterGround.entries.size)],
        cardRoll = (r.nextInt(21) - 10) * .4f,
        cardWidth = .62f + r.nextFloat() * .24f,
    )
}

/** Saves the poster PNG to Pictures/Utako; on Android 9 and older falls back to app pictures. */
private fun savePoster(context: Context, bitmap: Bitmap): Boolean = runCatching {
    val name = "utako-poster-${System.currentTimeMillis()}.png"
    if (Build.VERSION.SDK_INT >= 29) {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Utako")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return false
        resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: return false
        values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0); resolver.update(uri, values, null, null)
        true
    } else {
        val dir = java.io.File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "Utako").apply { mkdirs() }
        java.io.File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        true
    }
}.getOrDefault(false)

// ---------- poster drawing (1080-wide canvas, scaled to the chosen format) ----------

private fun drawPoster(
    context: Context, title: String, artist: String, covers: List<Bitmap>, style: PosterStyle,
    photos: Map<Int, Bitmap>, stickers: Map<Int, Bitmap>, outW: Int, outH: Int,
    phase: Float = -1f, tracks: List<Pair<String, String>> = emptyList(),
    videoFrame: VideoFrame? = null, videoPreview: Boolean = false,
): Bitmap {
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val base = posterBaseSize(style.format.rw.toDouble(), style.format.rh.toDouble())
    val w = base.first.toFloat()
    val h = base.second.toFloat()
    c.scale(outW / w, outH / h)
    val cover = covers.firstOrNull() ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    val tint = runCatching { tintOf(cover).let { AColor.rgb((it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) } }.getOrDefault(0xFF32263A.toInt())
    val dark = mix(tint, 0xFF07070A.toInt(), .62f)
    val accent = AColor.rgb(0xFF, 0x8A, 0x3D)
    val font = ResourcesCompat.getFont(context, R.font.albertsans)
    val anim = phase >= 0f
    val wave = if (anim) kotlin.math.sin(phase * 6.2831855f).toFloat() else 0f
    val photo = style.photo
    val videoMode = style.video != null || videoFrame != null
    val stillBg = photo?.let { photos[it.key] }
    val cutoutBmp = photo?.let { if (it.cutout && it.cutoutKey != null) photos[it.cutoutKey] else null }
    val photoBitmap = when {
        videoFrame != null -> videoFrame.bitmap
        cutoutBmp != null -> cutoutBmp
        else -> stillBg
    }
    val fullBg = if (videoMode) (videoFrame?.bitmap ?: stillBg) else if (photo != null && !(photo.cutout && photo.cutoutKey != null)) photoBitmap else null
    val bornPerson = if (videoFrame?.matte != null) maskFramePerson(videoFrame) else null
    val personBmp = if (videoMode) (bornPerson ?: if (photo?.cutout == true) cutoutBmp else null)
    else if (photo?.cutout == true && photo.cutoutKey != null) photoBitmap else null

    // layout spots first: ground AUTO, light glow, shadows and cards all use them
    fun coverAt(i: Int): Bitmap = covers.getOrNull(i) ?: cover
    val cardCount = covers.size.coerceIn(1, 4)
    val spots = posterLayoutSpots(posterLayoutOrdinalAuvalys(style.layout.name), cardCount, w.toInt(), h.toInt()).map { s ->
        val widthScale = style.cardWidth / .72f
        val unit = w / 1080f
        clampSpot(
            s.copy(
                x = s.x + style.cardX * unit,
                y = s.y + (style.cardFloat + style.cardY) * unit,
                width = s.width * widthScale,
                roll = s.roll + style.cardRoll,
                yaw = s.yaw + style.cardYaw,
                pitch = s.pitch + style.cardPitch,
            ),
            w.toInt(), h.toInt(),
        )
    }
    val palette = PosterColor.palette(cover)

    // ground layer (eq7.c / vn3.c): AUTO radial, COVER_MIST blur, MESH + DUOTONE 3x3 palette mesh, FLAT tone 15
    if (!videoPreview) drawPosterGround(c, style.ground, cover, palette, spots, w, h)

    val lightVx = (if (style.lightPinned) style.lightX else .22f) - .5f
    val lightVy = (if (style.lightPinned) style.lightY else .1f) - .5f
    val lightHyp = kotlin.math.hypot(lightVx.toDouble(), lightVy.toDouble()).toFloat().coerceAtMost(1f)

    val art = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(gradeMatrix(style.grade)) }
    fun drawFullCover(bmp: Bitmap, p: Paint, darken: Float, blur: Float) {
        if (photo == null) return
        c.drawRect(0f, 0f, w, h, Paint().apply { color = dark; alpha = 60 })
        val m = posterPhotoMatrix(w.toInt(), h.toInt(), bmp.width, bmp.height, photo.zoom, photo.shiftX, photo.shiftY, photo.rotate, photo.mirror, photo.fill)
        if (blur > 0f) {
            val small = Bitmap.createScaledBitmap(bmp, 24, 24, true)
            val sm = Matrix(m)
            sm.preScale(bmp.width / 24f, bmp.height / 24f)
            c.drawBitmap(small, sm, p)
            small.recycle()
        } else {
            c.drawBitmap(bmp, m, p)
        }
        if (darken > 0f) {
            val bounds = RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat())
            m.mapRect(bounds)
            c.drawRect(bounds, Paint().apply { color = AColor.BLACK; alpha = (darken * 180).toInt() })
        }
    }
    fun drawVideoPerson() {
        val bmp = personBmp ?: return
        if (photo == null) return
        if (videoMode) drawFullCover(bmp, Paint(art), 0f, 0f)
        else {
            val p = Paint(art)
            c.save()
            val cx = w / 2; val cy = h / 2
            c.translate(cx + photo.shiftX * w, cy + photo.shiftY * h)
            c.rotate(photo.rotate)
            if (photo.mirror) c.scale(-1f, 1f)
            val srcW = bmp.width.toFloat(); val srcH = bmp.height.toFloat()
            val scale = minOf(w * .9f / srcW, h * .72f / srcH) * photo.zoom * (1f + wave * .015f)
            val dw = srcW * scale; val dh = srcH * scale
            c.drawBitmap(bmp, null, RectF(-dw / 2, -dh / 2, dw / 2, dh / 2), p)
            c.restore()
        }
    }
    if (!videoPreview) {
        if (fullBg != null && photo != null) drawFullCover(fullBg, Paint(art), photo.darken, photo.blur)
        drawVideoPerson()
    }

    // light layer: vn3.d glow around cards (SCREEN) + film flare pool/bokeh along the light direction
    drawPosterLight(c, style, spots, palette, lightVx, lightVy, lightHyp, tint, w, h)

    // shadows layer: rounded card silhouettes projected with t01.d, cast opposite the light (qy0/pw2.e0/W)
    if (style.lightDepth > 0.01f && spots.isNotEmpty()) {
        val reach = 192f
        val shadowAngle = Math.toDegrees(kotlin.math.atan2(lightVy.toDouble(), lightVx.toDouble())).toFloat() + 180f
        val fTan = reach / kotlin.math.tan(Math.toRadians((90.0 - lightHyp * 75.0).toDouble())).toFloat()
        val dx = kotlin.math.cos(Math.toRadians((((shadowAngle % 360f) + 360f) % 360f).toDouble())).toFloat() * fTan
        val dy = kotlin.math.sin(Math.toRadians((((shadowAngle % 360f) + 360f) % 360f).toDouble())).toFloat() * fTan
        val blur = reach * kotlin.math.tan(Math.toRadians((Math.pow(113.20755, style.lightSpread.coerceIn(0f, 1f).toDouble()) * 0.53) / 2.0)).toFloat() + 1f
        val shadow = posterShadowColor(style.lightCast, tint)
        val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AColor.argb((style.lightDepth.coerceIn(0f, 1f) * 255f * .75f).toInt().coerceIn(0, 255), AColor.red(shadow), AColor.green(shadow), AColor.blue(shadow))
            maskFilter = BlurMaskFilter(blur.coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL)
        }
        val corner = posterCardCorner(style)
        val localPath = Path().apply { addRoundRect(RectF(0f, 0f, 480f, 720f), corner, corner, Path.Direction.CW) }
        spots.forEach { spot ->
            c.save()
            c.translate(dx, dy)
            c.concat(cardAndroidMatrix(spot))
            c.drawPath(localPath, sp)
            c.restore()
        }
    }
    spots.forEachIndexed { idx, spot ->
        val cardBmp = Bitmap.createBitmap(960, 1440, Bitmap.Config.ARGB_8888)
        val cc = Canvas(cardBmp)
        cc.scale(2f, 2f)
        val rect = RectF(0f, 0f, 480f, 720f)
        drawCardFrame(cc, coverAt(idx), rect, posterCardCorner(style), art, style, tint, cropShift = idx * .12f)
        val track = tracks.getOrNull(idx)
        drawGlassCard(cc, rect, style, tint, font, track?.first?.ifBlank { null } ?: title, track?.second?.ifBlank { null } ?: artist)
        val m = cardAndroidMatrix(spot)
        m.preScale(0.5f, 0.5f)
        c.drawBitmap(cardBmp, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        cardBmp.recycle()
    }

    // cut-out person in front of the card
    if (!videoPreview && personBmp != null && !style.cardOverPerson) drawVideoPerson()

    // glints layer: sparkles around card corners, twinkling while moving
    if (style.glints > 0f && spots.isNotEmpty()) {
        val rnd = Random(7)
        val baseAlpha = (style.glints * 210).toInt().coerceIn(0, 255)
        val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(baseAlpha, 255, 245, 220) }
        val count = (12 * style.glints).roundToInt().coerceIn(2, 24)
        repeat(count) { idx ->
            val spot = spots[idx % spots.size]
            val m = cardMatrix(spot)
            val cornerX = if (idx % 2 == 0) 480f else 0f
            val cornerY = if ((idx / 2) % 2 == 0) 720f else 0f
            val jitterX = (rnd.nextFloat() - .5f) * 120f
            val jitterY = (rnd.nextFloat() - .5f) * 120f
            val p = projectCard(m, cornerX + jitterX, cornerY + jitterY)
            val x = p.first; val y = p.second
            val s = 5f + rnd.nextFloat() * 10f
            if (x < 0f || y < 0f || x > w || y > h) return@repeat
            if (anim) gp.alpha = (baseAlpha * (.65f + .35f * kotlin.math.sin(phase * 6.2831855f * 3f + idx * 1.7f).toFloat())).toInt().coerceIn(0, 255)
            c.drawCircle(x, y, s, gp)
            c.drawRect(x - s * 2.4f, y - 1.2f, x + s * 2.4f, y + 1.2f, gp)
            c.drawRect(x - 1.2f, y - s * 2.4f, x + 1.2f, y + s * 2.4f, gp)
        }
    }

    // custom texts
    style.texts.forEach { t ->
        val tw = w * t.x; val ty = h * t.y
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER; textSize = t.size
            color = t.color
            typeface = when (t.style) {
                PosterTextStyle.BOLD, PosterTextStyle.HEADLINE, PosterTextStyle.STAMP -> Typeface.create(font, Typeface.BOLD)
                PosterTextStyle.SERIF -> Typeface.SERIF
                PosterTextStyle.TYPEWRITER -> Typeface.MONOSPACE
                else -> font ?: Typeface.DEFAULT
            }
            setShadowLayer(10f, 0f, 3f, AColor.argb(180, 0, 0, 0))
        }
        c.save(); c.rotate(t.angle, tw, ty)
        if (t.style == PosterTextStyle.HIGHLIGHT) {
            val width = p.measureText(t.text)
            c.drawRoundRect(RectF(tw - width / 2 - 18f, ty - t.size * .92f, tw + width / 2 + 18f, ty + t.size * .26f), 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF8A3D.toInt() })
            p.color = 0xFF2A1205.toInt(); p.clearShadowLayer()
        }
        if (t.style == PosterTextStyle.OUTLINE) {
            p.style = Paint.Style.STROKE; p.strokeWidth = 3f
            c.drawText(t.text, tw, ty, p)
            p.style = Paint.Style.FILL; p.color = AColor.WHITE
        }
        c.drawText(t.text, tw, ty, p)
        c.restore()
    }
    // stickers
    style.stickers.forEach { st ->
        val x = w * st.x; val y = h * st.y
        val bmp = st.imageId?.let { stickers[it] }
        c.save(); c.rotate(st.angle, x, y)
        if (bmp != null) {
            val sz = 130f * st.scale
            c.drawBitmap(bmp, null, RectF(x - sz / 2, y - sz / 2, x + sz / 2, y + sz / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        } else if (st.kind != null) {
            drawBuiltInSticker(c, st.kind, x, y, 160f * st.scale, accent)
        } else {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 92f * st.scale; textAlign = Paint.Align.CENTER }
            c.drawText("✨", x, y + 30f * st.scale, p)
        }
        c.restore()
    }

    // mark layer: Auvalys's centered bottom mark (xi0.a), with Utako in place of Auvalys
    val ink = CardInk(Color(dark), Color(mix(dark, 0xFF000000.toInt(), .4f)), Color.White, Color.White.copy(alpha = .8f), Color(accent))
    drawPosterMark(c, font, w, h, ink)

    // lens + film layers
    if (style.bloom > 0f) c.drawRect(0f, 0f, w, h, Paint().apply { shader = RadialGradient(w * .5f, h * .28f, w * .7f, intArrayOf(AColor.argb((style.bloom * 130).toInt(), 255, 255, 255), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP) })
    if (style.vignette > 0f) {
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = RadialGradient(w / 2, h / 2, kotlin.math.hypot(w / 2.0, h / 2.0).toFloat(), intArrayOf(AColor.TRANSPARENT, AColor.argb((style.vignette * 210).toInt(), 0, 0, 0)), floatArrayOf(.52f, 1f), Shader.TileMode.CLAMP)
        })
    }
    if (style.grain > 0f) {
        val rnd = Random(42)
        val gp = Paint().apply { color = AColor.WHITE; alpha = (style.grain * 38).toInt().coerceIn(0, 90) }
        repeat(1600) { c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, 1.2f + rnd.nextFloat(), gp) }
    }
    bornPerson?.recycle()
    return out
}

/** eq7.c / vn3.c ground layer. */
private fun drawPosterGround(c: Canvas, ground: PosterGround, cover: Bitmap, palette: List<Int>, spots: List<CardSpot>, w: Float, h: Float) {
    when (ground) {
        PosterGround.AUTO -> {
            val cx = if (spots.isEmpty()) w / 2f else spots.map { it.x }.sorted()[spots.size / 2]
            val cy = if (spots.isEmpty()) h / 2f else spots.map { it.y }.sorted()[spots.size / 2]
            val lch = PosterColor.rgbToLch(palette.first())
            val hue = lch[0]
            val chroma = lch[1].coerceIn(8f, 48f)
            val colors = intArrayOf(
                PosterColor.lchToArgb(hue, chroma, 20f),
                PosterColor.lchToArgb(hue, chroma, 15f),
                PosterColor.lchToArgb(hue, chroma, 5f),
            )
            c.drawRect(0f, 0f, w, h, Paint().apply {
                shader = RadialGradient(cx, cy, kotlin.math.hypot(w / 2.0, h / 2.0).toFloat(), colors, floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
            })
        }
        PosterGround.MIST -> {
            val small = Bitmap.createScaledBitmap(cover, 32, 32, true)
            c.drawBitmap(small, null, RectF(0f, 0f, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
            small.recycle()
            c.drawRect(0f, 0f, w, h, Paint().apply { color = AColor.argb(69, 0, 0, 0) })
        }
        PosterGround.MESH, PosterGround.DUOTONE -> {
            val verts = IntArray(9)
            for (i in 0 until 9) {
                val lch = PosterColor.rgbToLch(palette[i % palette.size])
                val odd = (((i / 3) + (i % 3)) % 2) != 0
                verts[i] = PosterColor.lchToArgb(lch[0], lch[1].coerceAtMost(48f), if (odd) 30f else 20f)
            }
            val bmp = Bitmap.createBitmap(verts, 3, 3, Bitmap.Config.ARGB_8888)
            val m = Matrix()
            m.setRectToRect(RectF(0.5f, 0.5f, 2.5f, 2.5f), RectF(0f, 0f, w, h), Matrix.ScaleToFit.FILL)
            c.drawBitmap(bmp, m, Paint(Paint.FILTER_BITMAP_FLAG))
            bmp.recycle()
        }
        PosterGround.FLAT -> {
            val lch = PosterColor.rgbToLch(palette.first())
            c.drawRect(0f, 0f, w, h, Paint().apply { color = PosterColor.lchToArgb(lch[0], lch[1].coerceAtMost(48f), 15f) })
        }
    }
}

/** vn3.d light glow around cards + the flare pool/bokeh hexagons along the light direction. */
private fun drawPosterLight(
    c: Canvas, style: PosterStyle, spots: List<CardSpot>, palette: List<Int>,
    lightVx: Float, lightVy: Float, lightHyp: Float, coverTint: Int, w: Float, h: Float,
) {
    val screen = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN)
    val rim = style.lightRim.coerceIn(0f, 1f)
    if (rim > 0f) {
        spots.forEachIndexed { i, s ->
            val color = PosterColor.lightToneColor(style.lightCast, i, palette, style.lightTone, coverTint)
            val radius = s.elevation * 2f + kotlin.math.hypot(s.width.toDouble(), (s.width * 1.5f).toDouble()).toFloat() / 2f
            val centerAlpha = (255f * 0.5f * rim).toInt().coerceIn(0, 255)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(s.x, s.y, radius, AColor.argb(centerAlpha, AColor.red(color), AColor.green(color), AColor.blue(color)), AColor.argb(0, AColor.red(color), AColor.green(color), AColor.blue(color)), Shader.TileMode.CLAMP)
                xfermode = screen
            }
            c.drawCircle(s.x, s.y, radius, p)
        }
    }
    val flare = style.flare.coerceIn(0f, 1f)
    if (flare <= 0.0039f) return
    val fI = flare * kotlin.math.cos(Math.toRadians((90.0 - lightHyp * 75.0))).toFloat()
    if (fI <= 0.0039f) return
    val cx = w / 2f; val cy = h / 2f
    val diag = kotlin.math.hypot(cx.toDouble(), cy.toDouble()).toFloat()
    val angle = Math.toDegrees(kotlin.math.atan2(lightVy.toDouble(), lightVx.toDouble())).toFloat()
    val rad = Math.toRadians(angle.toDouble())
    val lx = cx + kotlin.math.cos(rad).toFloat() * diag
    val ly = cy + kotlin.math.sin(rad).toFloat() * diag
    val pool = PosterColor.lightToneColor(style.lightCast, 0, palette, style.lightTone, coverTint)
    val alpha = (255f * fI * 0.25f).toInt().coerceIn(0, 255)
    val p1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(lx, ly, diag / 2f, AColor.argb((alpha * 2).coerceAtMost(255), AColor.red(pool), AColor.green(pool), AColor.blue(pool)), AColor.argb(0, AColor.red(pool), AColor.green(pool), AColor.blue(pool)), Shader.TileMode.CLAMP)
        xfermode = screen
    }
    c.drawCircle(lx, ly, diag / 2f, p1)
    val factors = floatArrayOf(0.381966f, -0.618034f, -1f, -1.618034f)
    val minSide = minOf(w, h)
    factors.forEachIndexed { idx, f ->
        val px = cx + (lx - cx) * f
        val py = cy + (ly - cy) * f
        val hexR = ((kotlin.math.abs(f) / 2f) + 0.5f) * (1f / 12f) * minSide
        val col = PosterColor.lightToneColor(style.lightCast, idx, palette, style.lightTone, coverTint)
        val edge = (alpha / 3).coerceAtLeast(1)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(px, py, hexR, AColor.argb(alpha, AColor.red(col), AColor.green(col), AColor.blue(col)), AColor.argb(edge, AColor.red(col), AColor.green(col), AColor.blue(col)), Shader.TileMode.CLAMP)
            xfermode = screen
        }
        val path = Path()
        for (k in 0 until 6) {
            val a = rad + k * Math.PI / 3.0
            val vx = px + kotlin.math.cos(a).toFloat() * hexR
            val vy = py + kotlin.math.sin(a).toFloat() * hexR
            if (k == 0) path.moveTo(vx, vy) else path.lineTo(vx, vy)
        }
        path.close()
        c.drawPath(path, p)
    }
}

/** t01.g: default card corner radius in 480x720 local units, mapped from the glass corner slider. */
private fun posterCardCorner(style: PosterStyle): Float =
    (style.glassCorner.coerceIn(6f, 48f) / 26f * 50.63f).coerceIn(8f, 120f)

/** a25.d: dark cast colour at tone 15 from the cover hue (or the fixed cast hues). */
private fun posterShadowColor(cast: PosterCast, cover: Int): Int {
    val hsv = FloatArray(3)
    AColor.colorToHSV(cover, hsv)
    val hue = when (cast) {
        PosterCast.INK -> 245f
        PosterCast.AMBER -> 65f
        PosterCast.DUSK -> 245f
        PosterCast.COVER -> hsv[0]
    }
    val sat = when (cast) {
        PosterCast.INK -> 5f
        PosterCast.AMBER, PosterCast.DUSK -> 24f
        PosterCast.COVER -> minOf(hsv[1], 48f)
    } / 100f
    return AColor.HSVToColor(floatArrayOf(hue, sat, 0.15f))
}

/** xi0.a: bottom band mark, centred horizontally, text 15 * (w/1080 * 3) px, icon 20 * (w/1080 * 3) px. */
private fun drawPosterMark(c: Canvas, font: Typeface?, w: Float, h: Float, ink: CardInk) {
    val k = w / 1080f
    val f2 = k * 3f
    val icon = 20f * f2
    val gap = icon / 4f
    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font ?: Typeface.DEFAULT; textSize = 15f * f2
        color = AColor.argb(225, 255, 255, 255)
        setShadowLayer(k * 6f, 0f, k * 1.5f, AColor.argb(160, 0, 0, 0))
    }
    val label = "Utako"
    val textW = tp.measureText(label)
    val left = (w - (icon + gap + textW)) / 2f
    val top = h - (k * 28f) - icon
    val fm = tp.fontMetrics
    val baseline = top + icon / 2f - (fm.ascent + fm.descent) / 2f
    val bars = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(225, 255, 255, 255) }
    listOf(.55f, 1f, .7f).forEachIndexed { i, bh ->
        val x = left + i * .34f * icon
        c.drawRoundRect(x, top + icon - icon * bh, x + .2f * icon, top + icon, .1f * icon, .1f * icon, bars)
    }
    c.drawText(label, left + icon + gap, baseline, tp)
}

private fun drawCardFrame(c: Canvas, cover: Bitmap, r: RectF, corner: Float, art: Paint, style: PosterStyle, tint: Int, cropShift: Float = 0f) {
    c.drawRoundRect(r, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(110, 0, 0, 0); setShadowLayer(34f, 0f, 18f, AColor.argb(160, 0, 0, 0)) })
    c.save(); c.clipPath(Path().apply { addRoundRect(r, corner, corner, Path.Direction.CW) })
    c.drawBitmap(cover, centerCrop(cover, r.width() / r.height(), cropShift), r, art)
    c.drawRect(r, Paint().apply { shader = LinearGradient(r.left, r.top, r.left, r.bottom, AColor.argb(30, 255, 255, 255), AColor.argb(90, 0, 0, 0), Shader.TileMode.CLAMP) })
    c.restore()
    c.drawRoundRect(r, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.5f; color = AColor.argb((style.glassEdge * 150).toInt(), 255, 255, 255) })
}

private fun drawGlassCard(c: Canvas, r: RectF, style: PosterStyle, tint: Int, font: Typeface?, title: String, artist: String) {
    val corner = posterCardCorner(style)
    val haze = style.glassHaze
    val shade = style.glassShade
    val base = when (style.glassKind) {
        PosterGlassKind.ICE -> AColor.argb((150 - shade * 70).toInt(), 225, 240, 255)
        PosterGlassKind.SATIN -> AColor.argb((175 - shade * 80).toInt(), 240, 232, 224)
        PosterGlassKind.WINDOW -> AColor.argb((115 - shade * 45).toInt(), 255, 255, 255)
        PosterGlassKind.CRYSTAL -> AColor.argb((145 - shade * 65).toInt(), 255, 255, 255)
        PosterGlassKind.TINTED -> AColor.argb((175 - shade * 70).toInt(), AColor.red(mix(tint, 0xFFFFFFFF.toInt(), .25f)), AColor.green(mix(tint, 0xFFFFFFFF.toInt(), .25f)), AColor.blue(mix(tint, 0xFFFFFFFF.toInt(), .25f)))
    }
    val fill = if (style.glassTint && style.glassKind != PosterGlassKind.ICE) mix(base, mix(tint, 0xFFFFFFFF.toInt(), .35f), .25f) else base
    c.drawRoundRect(r, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(110, 0, 0, 0); setShadowLayer(36f, 0f, 20f, AColor.argb(150, 0, 0, 0)) })
    c.drawRoundRect(r, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mix(0x00000000, fill, 1f); alpha = AColor.alpha(fill) })
    c.save(); c.clipPath(Path().apply { addRoundRect(r, corner, corner, Path.Direction.CW) })
    c.drawRect(r, Paint().apply { shader = LinearGradient(r.left, r.top, r.right, r.bottom, AColor.argb((style.glassGloss * 120).toInt(), 255, 255, 255), AColor.TRANSPARENT, Shader.TileMode.CLAMP) })
    c.drawRect(r, Paint().apply { shader = LinearGradient(r.left, r.bottom - r.height() * .45f, r.right, r.bottom, AColor.TRANSPARENT, AColor.argb((60 + shade * 110).toInt(), 0, 0, 0), Shader.TileMode.CLAMP) })
    if (style.glassBokeh > 0f) {
        val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb((style.glassBokeh * 80).toInt(), 255, 255, 255) }
        repeat(5) { i -> c.drawCircle(r.left + r.width() * (.15f + i * .19f), r.top + r.height() * (.2f + (i % 2) * .55f), 22f + i * 5f, bp) }
    }
    c.restore()
    c.drawRoundRect(r, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.5f + style.glassEdge * 3f; color = AColor.argb((60 + style.glassEdge * 150).toInt(), 255, 255, 255) })
    c.drawRoundRect(RectF(r.left + 2f, r.top + 2f, r.right - 2f, r.bottom - 2f), corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 1.2f; color = AColor.argb((style.glassFocal * 80).toInt(), 255, 255, 255) })

    val pad = 32f
    val titleSize = if (title.length > 22) 44f else 56f
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font ?: Typeface.DEFAULT_BOLD; textSize = titleSize; color = AColor.WHITE
        setShadowLayer(8f, 0f, 2f, AColor.argb(150, 0, 0, 0))
    }
    val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font ?: Typeface.DEFAULT; textSize = 28f; color = AColor.argb(215, 255, 255, 255)
        setShadowLayer(6f, 0f, 1f, AColor.argb(130, 0, 0, 0))
    }
    val innerW = r.width() - pad * 2 - 66f
    fun drawLayout(text: String, p: TextPaint, x: Float, y: Float, maxLines: Int): Float {
        val l = StaticLayout.Builder.obtain(text, 0, text.length, p, innerW.toInt().coerceAtLeast(40))
            .setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
        c.save(); c.translate(x, y); l.draw(c); c.restore()
        return y + l.height
    }
    val y0 = r.top + pad - 4f
    val y1 = drawLayout(title, titlePaint, r.left + pad, y0, 2)
    val sub = artist
    drawLayout(sub, artistPaint, r.left + pad, y1 + 4f, 1)
    val gx = r.right - pad - 20f; val gy = r.centerY() - 8f
    val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.WHITE; alpha = 220 }
    c.drawCircle(gx, gy, 20f, gp)
    c.drawRect(gx - 4f, gy - 42f, gx + 2f, gy, gp)
    c.drawRect(gx + 2f, gy - 42f, gx + 20f, gy - 34f, gp)
    // three little waveform dots like Auvalys's card mark
    val muted = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(190, 255, 255, 255); this.style = Paint.Style.STROKE; strokeWidth = 4f }
    for (k in 0 until 3) c.drawCircle(r.left + pad + 18f + k * 28f, r.bottom - 42f, if (k == 1) 8f else 5f, muted)
    c.drawRoundRect(RectF(r.left + pad, r.bottom - 26f, r.left + pad + 84f, r.bottom - 21f), 3f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF8A3D.toInt() })
}

private fun drawBuiltInSticker(c: Canvas, kind: String, x: Float, y: Float, size: Float, accent: Int) {
    val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.WHITE }
    val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent }
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.WHITE; style = Paint.Style.STROKE; strokeWidth = size * .07f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    val r = size * .42f
    when (kind) {
        "bird" -> {
            val p = Path()
            val wing = size * .26f
            p.moveTo(x - r, y + size * .2f)
            p.quadTo(x - wing, y - wing, x, y)
            p.quadTo(x + wing, y - wing, x + r, y + size * .2f)
            p.quadTo(x + wing, y, x, y + size * .08f)
            p.quadTo(x - wing, y, x - r, y + size * .2f)
            p.close()
            c.drawPath(p, fill)
            c.drawCircle(x, y + size * .26f, size * .055f, accentPaint)
        }
        "sparkle" -> {
            val p = Path()
            val a = size * .48f; val b = size * .1f
            p.moveTo(x, y - a); p.quadTo(x + b, y - b, x + a, y)
            p.quadTo(x + b, y + b, x, y + a); p.quadTo(x - b, y + b, x - a, y)
            p.quadTo(x - b, y - b, x, y - a); p.close()
            c.drawPath(p, fill)
            c.drawCircle(x + size * .34f, y - size * .3f, size * .05f, accentPaint)
        }
        "bars" -> {
            val hs = floatArrayOf(.38f, .68f, .96f, .72f, .46f)
            val bw = size * .11f; val gap = size * .055f
            val left = x - (bw * 5 + gap * 4) / 2
            for (i in hs.indices) {
                val bh = size * .8f * hs[i]
                val l = left + i * (bw + gap)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (i == 2) accent else AColor.WHITE }
                c.drawRoundRect(RectF(l, y + size * .42f - bh, l + bw, y + size * .42f), bw / 2, bw / 2, p)
            }
        }
        "disc" -> {
            c.drawCircle(x, y, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF15171D.toInt() })
            c.drawCircle(x, y, r * .92f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.WHITE; style = Paint.Style.STROKE; strokeWidth = size * .04f })
            c.drawCircle(x, y, r * .62f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.WHITE; style = Paint.Style.STROKE; strokeWidth = size * .025f })
            c.drawCircle(x, y, r * .3f, accentPaint)
            c.drawCircle(x, y, r * .08f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF15171D.toInt() })
        }
        "tape" -> {
            val rect = RectF(x - r, y - r * .62f, x + r, y + r * .62f)
            c.drawRoundRect(rect, size * .1f, size * .1f, fill)
            c.drawRoundRect(RectF(x - r * .76f, y - r * .36f, x + r * .76f, y + r * .34f), size * .06f, size * .06f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF15171D.toInt() })
            c.drawCircle(x - r * .38f, y, r * .22f, accentPaint)
            c.drawCircle(x + r * .38f, y, r * .22f, accentPaint)
            c.drawRoundRect(RectF(x - r * .3f, y + r * .42f, x + r * .3f, y + r * .54f), 3f, 3f, accentPaint)
        }
        "wave" -> {
            val p = Path()
            p.moveTo(x - r, y)
            var px = x - r
            val step = size * .16f
            var up = true
            while (px < x + r - 1f) {
                val nx = (px + step).coerceAtMost(x + r)
                p.cubicTo(px + step * .35f, y + if (up) -size * .3f else size * .3f, nx - step * .35f, y + if (up) -size * .3f else size * .3f, nx, y)
                px = nx; up = !up
            }
            c.drawPath(p, stroke)
            c.drawCircle(x + r, y, size * .055f, accentPaint)
        }
    }
}

private fun drawBlurredCover(c: Canvas, cover: Bitmap, x: Float, y: Float, w: Float, h: Float, down: Int) {
    val small = Bitmap.createScaledBitmap(cover, down, down, true)
    c.drawBitmap(small, null, RectF(x, y, x + w, y + h), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { alpha = 190 })
    small.recycle()
}

private fun centerCrop(b: Bitmap, ratio: Float, shift: Float = 0f): Rect {
    if (ratio >= 1f) {
        val w = (b.height * ratio).toInt().coerceAtMost(b.width)
        val max = (b.width - w).coerceAtLeast(0)
        val left = ((max * (.5f + shift * .5f)).toInt()).coerceIn(0, max)
        return Rect(left, 0, left + w, b.height)
    }
    val h = (b.width / ratio).toInt().coerceAtMost(b.height)
    val max = (b.height - h).coerceAtLeast(0)
    val top = ((max * (.5f + shift * .5f)).toInt()).coerceIn(0, max)
    return Rect(0, top, b.width, top + h)
}

private fun mix(a: Int, b: Int, t: Float): Int {
    fun ch(x: Int, y: Int) = (x + (y - x) * t).toInt().coerceIn(0, 255)
    return AColor.argb(ch(AColor.alpha(a), AColor.alpha(b)), ch(AColor.red(a), AColor.red(b)), ch(AColor.green(a), AColor.green(b)), ch(AColor.blue(a), AColor.blue(b)))
}

private fun gradeMatrix(g: PosterGrade): ColorMatrix = when (g) {
    PosterGrade.NATURAL -> ColorMatrix()
    PosterGrade.VIVID -> ColorMatrix().apply { setSaturation(1.35f) }
    PosterGrade.FADED -> ColorMatrix().apply { setSaturation(.65f); postConcat(ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, 16f, 0f, 1f, 0f, 0f, 14f, 0f, 0f, 1f, 0f, 18f, 0f, 0f, 0f, 1f, 0f))) }
    PosterGrade.GOLDEN -> ColorMatrix(floatArrayOf(1.12f, .04f, 0f, 0f, 14f, 0f, 1.02f, 0f, 0f, 4f, 0f, 0f, .86f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
    PosterGrade.BLUE_HOUR -> ColorMatrix(floatArrayOf(.86f, 0f, 0f, 0f, 0f, 0f, .96f, .04f, 0f, 6f, 0f, .04f, 1.12f, 0f, 12f, 0f, 0f, 0f, 1f, 0f))
    PosterGrade.MONO -> ColorMatrix().apply { setSaturation(0f) }
}
