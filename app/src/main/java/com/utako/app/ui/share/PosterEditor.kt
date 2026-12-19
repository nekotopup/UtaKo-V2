package com.utako.app.ui.share

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Random

/** Auvalys-style poster editor: live poster, ready looks, layouts, photo cut-out, HD enhance, glass, light, film, text, stickers and songs. */
private enum class PosterFormat(val label: String, val ratio: Float, val short: String) {
    STORY("Story", 9f / 16f, "9:16 story"),
    PIN("Pin", 2f / 3f, "2:3 pin"),
    CAMERA("Kamera", 3f / 4f, "3:4 kamera"),
    FEED("Feed", 4f / 5f, "4:5 feed"),
    SQUARE("Persegi", 1f, "1:1 persegi"),
    CAMERA_WIDE("Kamera mendatar", 16f / 9f, "16:9 kamera"),
    FILM("Film", 16f / 9f, "16:9 film"),
    LINK("Tautan", 1.91f, "1.91:1 tautan");

    fun next() = entries[(ordinal + 1) % entries.size]
}

private enum class PosterLayout(val label: String) {
    GRID("Kisi"), SHELF("Rak"), TOWER("Menara"), HALO("Lingkar"), HERO("Utama"),
    CAROUSEL("Korsel"), PILE("Tumpuk"), RIBBON("Pita"), STEPS("Tangga")
}

private enum class PosterGround(val label: String) {
    AUTO("Otomatis"), MIST("Kabut sampul"), MESH("Campuran warna"), FLAT("Polos"), DUOTONE("Dua warna")
}

private enum class PosterGrade(val label: String) {
    NATURAL("Alami"), VIVID("Cerah"), FADED("Pudar"), GOLDEN("Jam emas"), BLUE_HOUR("Jam biru"), MONO("Hitam putih")
}

private enum class PosterGlassKind(val label: String) {
    ICE("Es"), SATIN("Satin"), WINDOW("Jendela"), CRYSTAL("Kristal"), TINTED("Riben")
}

private enum class PosterCast(val label: String, val argb: Int) {
    INK("Tinta", 0xFF0B0B0C.toInt()), AMBER("Kuning", 0xFFFFB84D.toInt()),
    DUSK("Senja", 0xFFFF7A59.toInt()), COVER("Sampul", 0)
}

private enum class PosterTool(val label: String) {
    BACKDROP("Latar"), ARRANGE("Susun"), GLASS("Kaca"), LIGHT("Cahaya"),
    FILM("Film"), TEXT("Teks"), STICKER("Stiker"), SONGS("Lagu")
}

private enum class PosterTextStyle(val label: String) {
    CLEAN("Bersih"), BOLD("Tebal"), SERIF("Serif"), HIGHLIGHT("Sorot"),
    OUTLINE("Garis tepi"), HEADLINE("Judul"), TYPEWRITER("Mesin tik"), STAMP("Cap")
}

private data class PosterText(
    val id: Int, val text: String, val style: PosterTextStyle = PosterTextStyle.CLEAN,
    val color: Int = AColor.WHITE, val x: Float = .5f, val y: Float = .86f, val size: Float = 48f, val angle: Float = 0f,
)

private data class PosterSticker(
    val id: Int, val emoji: String? = null, val imageId: Int? = null,
    val x: Float = .82f, val y: Float = .16f, val scale: Float = 1f, val angle: Float = 0f,
)

private data class PosterPhoto(
    val key: Int, val cutoutKey: Int? = null, val cutout: Boolean = false,
    val zoom: Float = 1f, val shiftX: Float = 0f, val shiftY: Float = 0f,
    val rotate: Float = 0f, val blur: Float = 0f, val darken: Float = 0f,
    val mirror: Boolean = false, val fill: Boolean = true,
)

private data class PosterStyle(
    val format: PosterFormat = PosterFormat.STORY,
    val layout: PosterLayout = PosterLayout.HERO,
    val ground: PosterGround = PosterGround.AUTO,
    val grade: PosterGrade = PosterGrade.NATURAL,
    val glassKind: PosterGlassKind = PosterGlassKind.CRYSTAL,
    val glassHaze: Float = .35f,
    val glassShade: Float = .35f,
    val glassGloss: Float = .5f,
    val glassEdge: Float = .4f,
    val glassCorner: Float = 26f,
    val glassFocal: Float = .5f,
    val glassBokeh: Float = .3f,
    val glassTint: Boolean = true,
    val lightPinned: Boolean = false,
    val lightSpread: Float = .5f,
    val lightDepth: Float = .5f,
    val lightKey: Float = .55f,
    val lightRim: Float = .35f,
    val lightPool: Float = .35f,
    val lightTone: Float = .5f,
    val lightCast: PosterCast = PosterCast.COVER,
    val bloom: Float = 0f,
    val glints: Float = 0f,
    val flare: Float = 0f,
    val grain: Float = .15f,
    val vignette: Float = .4f,
    val cardWidth: Float = .72f,
    val cardRoll: Float = 0f,
    val cardYaw: Float = 0f,
    val cardPitch: Float = 0f,
    val cardFloat: Float = 0f,
    val cardX: Float = 0f,
    val cardY: Float = 0f,
    val cardOverPerson: Boolean = true,
    val cardMoment: Float = 0f,
    val photo: PosterPhoto? = null,
    val texts: List<PosterText> = emptyList(),
    val stickers: List<PosterSticker> = emptyList(),
)

private enum class PosterLook(val label: String, val apply: (PosterStyle) -> PosterStyle) {
    STAGE("Konser", { it.copy(layout = PosterLayout.HALO, ground = PosterGround.MESH, grade = PosterGrade.VIVID, glassKind = PosterGlassKind.CRYSTAL, lightCast = PosterCast.AMBER, lightKey = .8f, lightPool = .55f, bloom = .55f, flare = .45f, glints = .35f, grain = .12f, vignette = .5f) }),
    ROOM("Kamar", { it.copy(layout = PosterLayout.HERO, ground = PosterGround.FLAT, grade = PosterGrade.NATURAL, glassKind = PosterGlassKind.SATIN, lightCast = PosterCast.COVER, lightKey = .4f, lightPool = .25f, bloom = .08f, flare = 0f, glints = .05f, grain = .12f, vignette = .45f) }),
    RAIN("Hujan", { it.copy(layout = PosterLayout.HERO, ground = PosterGround.MIST, grade = PosterGrade.BLUE_HOUR, glassKind = PosterGlassKind.ICE, lightCast = PosterCast.INK, lightKey = .35f, lightPool = .3f, bloom = .1f, flare = 0f, glints = .1f, grain = .38f, vignette = .55f) }),
    CITY("Kota", { it.copy(layout = PosterLayout.GRID, ground = PosterGround.DUOTONE, grade = PosterGrade.FADED, glassKind = PosterGlassKind.WINDOW, lightCast = PosterCast.AMBER, lightKey = .45f, bloom = .15f, flare = .25f, grain = .25f, vignette = .45f) }),
    GALLERY("Galeri", { it.copy(layout = PosterLayout.SHELF, ground = PosterGround.FLAT, grade = PosterGrade.NATURAL, glassKind = PosterGlassKind.CRYSTAL, lightCast = PosterCast.COVER, lightKey = .5f, bloom = 0f, flare = 0f, glints = 0f, grain = .05f, vignette = .2f) }),
    SUNSET("Senja", { it.copy(layout = PosterLayout.PILE, ground = PosterGround.MESH, grade = PosterGrade.GOLDEN, glassKind = PosterGlassKind.TINTED, lightCast = PosterCast.DUSK, lightKey = .7f, lightPool = .5f, bloom = .35f, flare = .3f, glints = .2f, grain = .15f, vignette = .4f) }),
}

private val posterTools = PosterTool.entries
private val posterBuiltInStickers = listOf("🐦" to "Burung", "✨" to "Kilau", "⭐" to "Bintang", "🌙" to "Bulan", "🔥" to "Api", "💫" to "Pusar", "🫧" to "Gelembung", "🎧" to "Headphone")

internal fun posterLayoutCount() = PosterLayout.entries.size
internal fun posterLookCount() = PosterLook.entries.size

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
    target: ShareTarget, available: List<Song> = emptyList(), onBack: () -> Unit,
) {
    val context = LocalContext.current
    val client = LocalImageClient.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    var style by remember { mutableStateOf(PosterStyle()) }
    var songs by remember { mutableStateOf(target.songs) }
    var tool by remember { mutableStateOf(PosterTool.ARRANGE) }
    var cardEditing by remember { mutableStateOf(false) }
    var selectedText by remember { mutableStateOf<Int?>(null) }
    var selectedSticker by remember { mutableStateOf<Int?>(null) }
    var textDraft by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var askLeave by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<Pair<String, Float>?>(null) }
    var undo by remember { mutableStateOf(listOf<PosterStyle>()) }
    var redo by remember { mutableStateOf(listOf<PosterStyle>()) }
    var nextId by remember { mutableStateOf(1) }
    val photoBitmaps = remember { mutableStateMapOf<Int, Bitmap>() }
    val stickerBitmaps = remember { mutableStateMapOf<Int, Bitmap>() }
    fun apply(next: PosterStyle) {
        if (next == style) return
        undo = (undo + style).takeLast(24); redo = emptyList(); style = next
    }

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
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) { pendingPhoto = false; return@rememberLauncherForActivityResult }
        busy = "Memuat foto…" to 0f
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { loadBitmap(uri, 1400) }
            busy = null; pendingPhoto = false
            if (bmp == null) { Toast.makeText(context, "Foto tidak bisa dibuka", Toast.LENGTH_SHORT).show(); return@launch }
            val key = nextId++; photoBitmaps[key] = bmp
            val old = style.photo
            apply(style.copy(photo = (old ?: PosterPhoto(key = key)).copy(key = key, cutoutKey = null, cutout = false)))
        }
    }
    val stickerPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) { pendingSticker = false; return@rememberLauncherForActivityResult }
        busy = "Memuat stiker…" to 0f
        scope.launch {
            val bmp = withContext(Dispatchers.IO) { loadBitmap(uri, 512) }
            busy = null; pendingSticker = false
            if (bmp == null) { Toast.makeText(context, "Stiker tidak bisa dibuka", Toast.LENGTH_SHORT).show(); return@launch }
            val key = nextId++; stickerBitmaps[key] = bmp
            if (style.stickers.size >= 8) { Toast.makeText(context, "Stiker sudah penuh. Hapus satu dulu.", Toast.LENGTH_SHORT).show(); return@launch }
            val id = nextId++
            apply(style.copy(stickers = style.stickers + PosterSticker(id = id, imageId = key, x = .5f, y = .4f)))
            selectedSticker = id
        }
    }

    val cover by produceState<Bitmap?>(null, songs.firstOrNull()?.id, songs.firstOrNull()?.thumbnailUrl, songs.firstOrNull()?.localThumbPath) {
        value = songs.firstOrNull()?.let { withContext(Dispatchers.IO) { coverBitmap(client, it.thumbnailUrl, it.localThumbPath, resolver) } }
    }
    val covers by produceState<List<Bitmap>>(emptyList(), songs.map { it.id }) {
        value = withContext(Dispatchers.IO) { songs.take(4).mapNotNull { coverBitmap(client, it.thumbnailUrl, it.localThumbPath, resolver) } }
    }
    val title = songs.firstOrNull()?.title ?: target.title
    val artist = songs.firstOrNull()?.artist ?: target.subtitle
    val tick = busy?.second

    val preview by produceState<Bitmap?>(null, style, cover, covers, title, artist, photoBitmaps.size, stickerBitmaps.size, tick) {
        val c = cover ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val w = 540
            drawPoster(context, title, artist, covers.ifEmpty { listOf(c) }, style, photoBitmaps.toMap(), stickerBitmaps.toMap(), w, (w / style.format.ratio).toInt().coerceAtLeast(2))
        }
    }
    fun fullBitmap(): Bitmap? {
        val c = cover ?: return null
        val w = 1080
        return drawPoster(context, title, artist, covers.ifEmpty { listOf(c) }, style, photoBitmaps.toMap(), stickerBitmaps.toMap(), w, (w / style.format.ratio).toInt().coerceAtLeast(2))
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

    fun runCutout() {
        val p = style.photo ?: return
        val src = photoBitmaps[p.key] ?: return
        busy = "Memotong latar…" to 0f
        scope.launch {
            val out = withContext(Dispatchers.Default) { runCatching { PosterModels.cutout(context, src) { f -> busy = "Memotong latar…" to f } }.getOrNull() }
            busy = null
            if (out == null) { Toast.makeText(context, "Tidak ada orang yang terdeteksi", Toast.LENGTH_SHORT).show(); return@launch }
            val key = nextId++; photoBitmaps[key] = out
            apply(style.copy(photo = (style.photo ?: p).copy(cutoutKey = key, cutout = true)))
        }
    }
    fun runEnhance() {
        val p = style.photo ?: return
        val src = photoBitmaps[p.key] ?: return
        busy = "Meningkatkan kualitas…" to 0f
        scope.launch {
            val out = withContext(Dispatchers.Default) { runCatching { PosterModels.enhance(context, src, 1600) { f -> busy = "Meningkatkan kualitas…" to f } }.getOrNull() }
            busy = null
            if (out == null) { Toast.makeText(context, "Tidak bisa meningkatkan foto", Toast.LENGTH_SHORT).show(); return@launch }
            val key = nextId++; photoBitmaps[key] = out
            apply(style.copy(photo = (style.photo ?: p).copy(key = key, cutoutKey = null, cutout = false)))
        }
    }

    Surface(Modifier.fillMaxSize(), color = Color(0xFF0E0F12)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton({ askLeave = true }) { Icon(Icons.Back, "Kembali", tint = Color.White) }
                Text("Poster lagu", Modifier.padding(start = 2.dp), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Spacer(Modifier.weight(1f))
                IconButton({ if (undo.isNotEmpty()) { redo = (redo + style).takeLast(24); style = undo.last(); undo = undo.dropLast(1) } }, enabled = undo.isNotEmpty()) {
                    Icon(Icons.Whole, "Urungkan", tint = if (undo.isNotEmpty()) Color.White else Color.White.copy(alpha = .3f))
                }
                IconButton({ if (redo.isNotEmpty()) { undo = (undo + style).takeLast(24); style = redo.last(); redo = redo.dropLast(1) } }, enabled = redo.isNotEmpty()) {
                    Icon(Icons.Repeat, "Ulangi", tint = if (redo.isNotEmpty()) Color.White else Color.White.copy(alpha = .3f))
                }
                TextButton(enabled = preview != null && !saving && busy == null, onClick = {
                    saving = true
                    scope.launch {
                        val ok = runCatching { fullBitmap()?.let { withContext(Dispatchers.IO) { savePoster(context, it) } } }.getOrNull() == true
                        saving = false
                        Toast.makeText(context, if (ok) "Poster disimpan di Galeri (Pictures/Utako)" else "Tidak bisa menyimpan. Coba lagi.", Toast.LENGTH_SHORT).show()
                    }
                }) { Text(if (saving) "Menyimpan" else "Simpan", color = Color.White, fontWeight = FontWeight.Bold) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), Alignment.Center) {
                Box(
                    Modifier.aspectRatio(style.format.ratio).clip(RoundedCornerShape(18.dp)).background(Color(0xFF17191E))
                        .clickable {
                            if (tool == PosterTool.TEXT || tool == PosterTool.STICKER || tool == PosterTool.ARRANGE) cardEditing = true
                            tool = PosterTool.ARRANGE
                        },
                ) {
                    preview?.let { bmp -> Image(bmp.asImageBitmap(), "Pratinjau poster", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(
                            style.format.short, Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = .55f)).clickable { apply(style.copy(format = style.format.next())) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = .55f)).clickable { apply(randomLook(style)) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Shuffle, null, Modifier.size(16.dp), tint = Color.White)
                            Text("Acak", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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
                        PosterTool.ARRANGE -> if (cardEditing) CardArrangePanel(style, title, artist, ::apply) else ArrangePanel(style, title, ::apply)
                        PosterTool.BACKDROP -> BackdropPanel(style, ::apply, { pendingPhoto = true; photoPicker.launch("image/*") }, ::runCutout, ::runEnhance, busy != null)
                        PosterTool.GLASS -> GlassPanel(style, ::apply)
                        PosterTool.LIGHT -> LightPanel(style, ::apply)
                        PosterTool.FILM -> FilmPanel(style, ::apply)
                        PosterTool.TEXT -> TextPanel(style, textDraft, { textDraft = it }, selectedText, { selectedText = it }, ::apply, { nextId++ })
                        PosterTool.STICKER -> StickerPanel(style, selectedSticker, { selectedSticker = it }, ::apply, stickerBitmaps, { pendingSticker = true; stickerPicker.launch("image/*") })
                        PosterTool.SONGS -> SongsPanel(songs, available, ::apply, { songs = it })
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
private fun CardArrangePanel(style: PosterStyle, title: String, artist: String, set: (PosterStyle) -> Unit) {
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
    }
}

@Composable
private fun BackdropPanel(style: PosterStyle, set: (PosterStyle) -> Unit, onPickPhoto: () -> Unit, onCutout: () -> Unit, onEnhance: () -> Unit, busy: Boolean) {
    Text("Dasar", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(4.dp))
    ChipsRow(PosterGround.entries.map { it.label }, style.ground.ordinal) { set(style.copy(ground = PosterGround.entries[it])) }
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        TextButton(onClick = onPickPhoto, enabled = !busy) { Text(if (style.photo == null) "Pilih foto" else "Ganti foto", color = Color(0xFFFF8A3D)) }
        if (style.photo != null) {
            TextButton(onClick = onCutout, enabled = !busy && !style.photo.cutout) { Text(if (style.photo.cutout) "Potongan aktif" else "Potong latar", color = Color(0xFFFF8A3D)) }
            TextButton(onClick = onEnhance, enabled = !busy) { Text("Perjelas foto", color = Color(0xFFFF8A3D)) }
            TextButton(onClick = { set(style.copy(photo = null)) }, enabled = !busy) { Text("Hapus foto", color = Color.White.copy(alpha = .65f)) }
        }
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
    TextButton({ set(style.copy(lightPinned = false, lightSpread = .5f, lightDepth = .5f, lightKey = .55f, lightRim = .35f, lightPool = .35f, lightTone = .5f, lightCast = PosterCast.COVER)) }) { Text("Pakai cahaya awal", color = Color(0xFFFF8A3D)) }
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
private fun StickerPanel(style: PosterStyle, selected: Int?, onSelect: (Int?) -> Unit, set: (PosterStyle) -> Unit, bitmaps: Map<Int, Bitmap>, onAddPhoto: () -> Unit) {
    Text("Bawaan", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(4.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        posterBuiltInStickers.forEach { (e, _) ->
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .1f)).clickable {
                if (style.stickers.size < 8) { val id = (style.stickers.maxOfOrNull { it.id } ?: 0) + 1; set(style.copy(stickers = style.stickers + PosterSticker(id = id, emoji = e))); onSelect(id) }
            }, Alignment.Center) { Text(e, fontSize = 20.sp) }
        }
        TextButton(onClick = onAddPhoto) { Text("Tambah stiker", color = Color(0xFFFF8A3D)) }
    }
    if (style.stickers.isEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text("Belum ada stiker. Tambahkan dari foto kamu.", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .5f))
        return
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 6.dp), Arrangement.spacedBy(6.dp)) {
        style.stickers.forEachIndexed { i, s ->
            val on = s.id == selected
            val bmp = s.imageId?.let { bitmaps[it] }
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(if (on) Color(0xFFFF8A3D) else Color.White.copy(alpha = .1f)).clickable { onSelect(s.id) }.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (bmp != null) Image(bmp.asImageBitmap(), null, Modifier.size(20.dp).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
                else Text(s.emoji ?: "✨", fontSize = 14.sp)
                Text("${i + 1}", color = if (on) Color(0xFF2A1205) else Color.White, style = MaterialTheme.typography.labelSmall)
            }
        }
        TextButton({ if (selected != null) set(style.copy(stickers = style.stickers.filterNot { it.id == selected })); onSelect(null) }) { Text("Hapus stiker", color = Color.White.copy(alpha = .6f)) }
    }
    val sel = style.stickers.firstOrNull { it.id == selected } ?: style.stickers.lastOrNull()
    if (sel != null) {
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
): Bitmap {
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val w = 1080f
    val h = w / style.format.ratio
    c.scale(outW / w, outH / h)
    val cover = covers.firstOrNull() ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    val tint = runCatching { tintOf(cover).let { AColor.rgb((it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) } }.getOrDefault(0xFF32263A.toInt())
    val dark = mix(tint, 0xFF07070A.toInt(), .62f)
    val accent = AColor.rgb(0xFF, 0x8A, 0x3D)
    val font = ResourcesCompat.getFont(context, R.font.albertsans)
    val photo = style.photo
    val photoBitmap = photo?.let { photos[if (it.cutout && it.cutoutKey != null) it.cutoutKey else it.key] }

    // ground
    val ground = if (style.ground == PosterGround.AUTO) PosterGround.MIST else style.ground
    when (ground) {
        PosterGround.MIST, PosterGround.AUTO -> {
            drawBlurredCover(c, cover, 0f, 0f, w, h, 24)
            c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, AColor.argb(110, 0, 0, 0), AColor.argb(220, 0, 0, 0), Shader.TileMode.CLAMP) })
            c.drawRect(0f, 0f, w, h, Paint().apply { color = dark; alpha = 70 })
        }
        PosterGround.MESH -> {
            c.drawRect(0f, 0f, w, h, Paint().apply { color = dark })
            c.drawRect(0f, 0f, w, h, Paint().apply { shader = RadialGradient(w * .15f, h * .12f, w * .9f, intArrayOf(AColor.argb(210, AColor.red(tint), AColor.green(tint), AColor.blue(tint)), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP) })
            c.drawRect(0f, 0f, w, h, Paint().apply { shader = RadialGradient(w * .9f, h * .75f, w * .8f, intArrayOf(AColor.argb(160, AColor.red(accent), AColor.green(accent), AColor.blue(accent)), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP) })
        }
        PosterGround.FLAT -> c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, dark, mix(dark, 0xFF000000.toInt(), .45f), Shader.TileMode.CLAMP) })
        PosterGround.DUOTONE -> c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, w, h, mix(tint, 0xFF000000.toInt(), .35f), mix(tint, accent, .55f), Shader.TileMode.CLAMP) })
    }
    drawBlurredCover(c, cover, 0f, 0f, w, h, 30)
    c.drawRect(0f, 0f, w, h, Paint().apply { color = dark; alpha = if (ground == PosterGround.MIST) 70 else 135 })

    // light
    val cast = if (style.lightCast == PosterCast.COVER) tint else style.lightCast.argb
    val keyAlpha = (style.lightKey * (140 + style.lightTone * 70)).toInt().coerceIn(0, 235)
    c.drawRect(0f, 0f, w, h, Paint().apply {
        shader = RadialGradient(w * (if (style.lightPinned) .35f else .22f), h * .1f, w * (.55f + style.lightSpread * .8f), intArrayOf(AColor.argb(keyAlpha, AColor.red(cast), AColor.green(cast), AColor.blue(cast)), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP)
    })
    c.drawRect(0f, 0f, w, h, Paint().apply {
        shader = RadialGradient(w * .92f, h * .28f, w * (.35f + style.lightRim * .5f), intArrayOf(AColor.argb((style.lightRim * 190).toInt(), 255, 235, 210), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP)
    })
    c.drawRect(0f, 0f, w, h, Paint().apply {
        shader = RadialGradient(w * .5f, h * (1.05f - style.lightDepth * .2f), w * (.55f + style.lightPool * .5f), intArrayOf(AColor.argb((style.lightPool * 180).toInt(), AColor.red(mix(accent, cast, .5f)), AColor.green(mix(accent, cast, .5f)), AColor.blue(mix(accent, cast, .5f))), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP)
    })

    val art = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(gradeMatrix(style.grade)) }
    fun drawPhotoLayer() {
        if (photoBitmap == null || photo == null) return
        val isCutout = photo.cutout && photo.cutoutKey != null
        if (!isCutout) {
            c.drawRect(0f, 0f, w, h, Paint().apply { color = dark; alpha = 60 })
        }
        c.save()
        val cx = w / 2; val cy = h / 2
        c.translate(cx + photo.shiftX * w, cy + photo.shiftY * h)
        c.rotate(photo.rotate)
        if (photo.mirror) c.scale(-1f, 1f)
        val srcW = photoBitmap.width.toFloat(); val srcH = photoBitmap.height.toFloat()
        val base = if (isCutout) minOf(w * .9f / srcW, h * .72f / srcH) * photo.zoom
        else maxOf(w / srcW, h / srcH) * photo.zoom
        val dw = srcW * base; val dh = srcH * base
        val p = Paint(art)
        if (!isCutout && photo.blur > 0f) {
            val small = Bitmap.createScaledBitmap(photoBitmap, 24, 24, true)
            p.isFilterBitmap = true
            c.drawBitmap(small, null, RectF(-dw / 2, -dh / 2, dw / 2, dh / 2), p)
            small.recycle()
        } else {
            c.drawBitmap(photoBitmap, null, RectF(-dw / 2, -dh / 2, dw / 2, dh / 2), p)
        }
        if (!isCutout) c.drawRect(RectF(-dw / 2, -dh / 2, dw / 2, dh / 2), Paint().apply { color = AColor.BLACK; alpha = (photo.darken * 180).toInt() })
        c.restore()
    }
    drawPhotoLayer()

    // layout around the upper part of the poster; info card follows the layout
    val top = 170f
    val area = RectF(80f, top, w - 80f, (h - 390f).coerceAtLeast(top + 240f))
    var card = RectF(w * .12f, h * .56f, w * .88f, h * .56f + 250f)
    fun coverAt(i: Int): Bitmap = covers.getOrNull(i) ?: cover
    when (style.layout) {
        PosterLayout.HERO -> {
            val s = minOf(area.width(), area.height()) * .70f * (style.cardWidth + .25f)
            val r = RectF((w - s) / 2, area.top + 30f, (w + s) / 2, area.top + 30f + s)
            drawCardFrame(c, coverAt(0), r, 32f, art, style, tint)
            card = RectF(w * .12f, (r.bottom - 100f).coerceAtMost(h - 330f), w * .88f, (r.bottom - 100f).coerceAtMost(h - 330f) + 260f)
        }
        PosterLayout.GRID -> {
            val gap = 20f; val side = (area.width() - gap) / 2; val cellH = side * .82f; val y = area.top + 30f
            val n = covers.size.coerceIn(1, 4)
            for (i in 0 until 4) {
                val r = RectF(area.left + (i % 2) * (side + gap), y + (i / 2) * (cellH + gap), area.left + (i % 2) * (side + gap) + side, y + (i / 2) * (cellH + gap) + cellH)
                if (i < n) drawCardFrame(c, coverAt(i), r, 26f, art, style, tint, cropShift = i * .12f)
                else c.drawRoundRect(r, 26f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(90, 255, 255, 255) })
            }
            val ct = (y + cellH * 2 + gap + 20f).coerceAtMost(h - 330f)
            card = RectF(w * .12f, ct, w * .88f, ct + 250f)
        }
        PosterLayout.SHELF -> {
            val s = 560f * (style.cardWidth + .25f)
            val r = RectF((w - s) / 2, area.top + 40f, (w + s) / 2, area.top + 40f + s)
            drawCardFrame(c, coverAt(0), r, 20f, art, style, tint)
            c.drawRect(r.left, r.bottom + 8f, r.right, r.bottom + 16f, Paint().apply { color = AColor.argb(70, 255, 255, 255) })
            card = RectF(w * .12f, r.bottom + 40f, w * .88f, r.bottom + 290f)
        }
        PosterLayout.TOWER -> {
            val s = 500f
            for (k in 2 downTo 0) {
                val r = RectF((w - s) / 2 + k * 26f - 26f, area.top + 30f + k * 64f, (w + s) / 2 + k * 26f - 26f, area.top + 30f + k * 64f + s * .72f)
                if (k == 0) drawCardFrame(c, coverAt(0), r, 28f, art, style, tint)
                else c.drawRoundRect(r, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(120, AColor.red(tint), AColor.green(tint), AColor.blue(tint)) })
            }
            val ct = (area.top + 30f + s * .72f + 110f).coerceAtMost(h - 320f)
            card = RectF(w * .12f, ct, w * .88f, ct + 250f)
        }
        PosterLayout.HALO -> {
            val r = minOf(area.width(), area.height()) * .68f * (style.cardWidth + .22f)
            c.drawCircle(w / 2, area.top + 30f + r / 2, r * .70f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(w / 2, area.top + 30f + r / 2, r, intArrayOf(AColor.argb(150, AColor.red(accent), AColor.green(accent), AColor.blue(accent)), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP) })
            val dst = RectF(w / 2 - r / 2, area.top + 30f, w / 2 + r / 2, area.top + 30f + r)
            c.save(); c.clipPath(Path().apply { addOval(dst, Path.Direction.CW) }); c.drawBitmap(coverAt(0), centerCrop(coverAt(0), 1f), dst, art); c.restore()
            c.drawCircle(w / 2, area.top + 30f + r / 2, r / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 5f; color = AColor.argb(190, 255, 255, 255) })
            val ct = (area.top + 30f + r + 30f).coerceAtMost(h - 330f)
            card = RectF(w * .12f, ct, w * .88f, ct + 250f)
        }
        PosterLayout.CAROUSEL -> {
            val s = 520f
            for (k in listOf(-1, 1)) {
                c.save(); c.rotate(k * 11f, w / 2, area.top + 310f)
                val r = RectF(w / 2 - s / 2 + k * 80f, area.top + 40f, w / 2 + s / 2 + k * 80f, area.top + 40f + s)
                c.drawRoundRect(r, 26f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(140, AColor.red(mix(tint, accent, .35f)), AColor.green(mix(tint, accent, .35f)), AColor.blue(mix(tint, accent, .35f))) })
                c.restore()
            }
            val r = RectF(w / 2 - s / 2, area.top + 40f, w / 2 + s / 2, area.top + 40f + s)
            drawCardFrame(c, coverAt(0), r, 26f, art, style, tint)
            card = RectF(w * .12f, (r.bottom + 30f).coerceAtMost(h - 330f), w * .88f, (r.bottom + 30f).coerceAtMost(h - 330f) + 250f)
        }
        PosterLayout.PILE -> {
            val s = 480f
            for (k in listOf(-1, 1)) {
                c.save(); c.rotate(k * 13f, w / 2, area.top + 290f)
                val r = RectF(w / 2 - s / 2 + k * 34f, area.top + 70f, w / 2 + s / 2 + k * 34f, area.top + 70f + s)
                c.save(); c.clipPath(Path().apply { addRoundRect(r, 24f, 24f, Path.Direction.CW) }); c.drawBitmap(coverAt(0), centerCrop(coverAt(0), 1f), r, Paint(art).apply { alpha = 140 }); c.restore()
                c.restore()
            }
            val r = RectF(w / 2 - s / 2, area.top + 60f + style.cardFloat, w / 2 + s / 2, area.top + 60f + style.cardFloat + s)
            drawCardFrame(c, coverAt(0), r, 24f, art, style, tint)
            val ct = (r.bottom + 40f).coerceAtMost(h - 330f)
            card = RectF(w * .12f, ct, w * .88f, ct + 250f)
        }
        PosterLayout.RIBBON -> {
            val r = RectF(60f, area.top + 110f, w - 60f, area.top + 430f)
            c.save(); c.rotate(-6f, w / 2, r.centerY())
            c.save(); c.clipPath(Path().apply { addRoundRect(r, 24f, 24f, Path.Direction.CW) }); c.drawBitmap(coverAt(0), centerCrop(coverAt(0), r.width() / r.height()), r, art); c.restore()
            c.restore()
            val ct = (area.top + 500f).coerceAtMost(h - 330f)
            card = RectF(w * .12f, ct, w * .88f, ct + 250f)
        }
        PosterLayout.STEPS -> {
            val s = 400f
            for (k in listOf(2, 1, 0)) {
                val r = RectF(area.left + k * 120f, area.top + 30f + k * 100f, area.left + k * 120f + s, area.top + 30f + k * 100f + s)
                drawCardFrame(c, coverAt(k), r, 24f, art, style, tint, cropShift = k * .1f)
            }
            val ct = (area.top + 30f + 300f + 300f).coerceAtMost(h - 330f)
            card = RectF(w * .12f, ct, w * .88f, ct + 250f)
        }
    }

    // card transform
    val cx = card.centerX(); val cy = card.centerY()
    c.save()
    c.translate(cx + style.cardX, cy + style.cardFloat + style.cardY)
    c.rotate(style.cardRoll)
    c.scale(style.cardWidth / .72f, 1f - kotlin.math.abs(style.cardPitch) * .001f)
    c.translate(-cx, -cy)
    drawGlassCard(c, card, style, tint, font, title, artist, maxOf(1, covers.size))
    c.restore()
    // cut-out person in front of the card
    if (photoBitmap != null && photo != null && photo.cutout && photo.cutoutKey != null && !style.cardOverPerson) drawPhotoLayer()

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
    style.stickers.forEachIndexed { i, st ->
        val x = w * st.x; val y = h * st.y
        val bmp = st.imageId?.let { stickers[it] }
        c.save(); c.rotate(st.angle, x, y)
        if (bmp != null) {
            val sz = 130f * st.scale
            c.drawBitmap(bmp, null, RectF(x - sz / 2, y - sz / 2, x + sz / 2, y + sz / 2), Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 92f * st.scale; textAlign = Paint.Align.CENTER }
            c.drawText(st.emoji ?: "✨", x, y + 30f * st.scale, p)
        }
        c.restore()
    }

    // watermark "Utako"
    val ink = CardInk(Color(dark), Color(mix(dark, 0xFF000000.toInt(), .4f)), Color.White, Color.White.copy(alpha = .8f), Color(accent))
    drawWatermark(c, font, w / 20f, 70f, 105f, ink)

    // film
    if (style.vignette > 0f) {
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = RadialGradient(w / 2, h / 2, kotlin.math.hypot(w / 2.0, h / 2.0).toFloat(), intArrayOf(AColor.TRANSPARENT, AColor.argb((style.vignette * 210).toInt(), 0, 0, 0)), floatArrayOf(.52f, 1f), Shader.TileMode.CLAMP)
        })
    }
    if (style.bloom > 0f) c.drawRect(0f, 0f, w, h, Paint().apply { shader = RadialGradient(w * .5f, h * .28f, w * .7f, intArrayOf(AColor.argb((style.bloom * 130).toInt(), 255, 255, 255), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP) })
    if (style.flare > 0f) {
        val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(w * .1f, h * .15f, w * .9f, h * .7f, intArrayOf(AColor.TRANSPARENT, AColor.argb((style.flare * 150).toInt(), 255, 225, 190), AColor.TRANSPARENT), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        }
        c.save(); c.rotate(-22f, w / 2, h / 2); c.drawOval(RectF(-w * .2f, h * .18f, w * 1.2f, h * .34f), fp); c.restore()
    }
    if (style.glints > 0f) {
        val rnd = Random(7)
        val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb((style.glints * 210).toInt(), 255, 245, 220) }
        repeat((14 * style.glints).toInt().coerceAtLeast(2)) {
            val x = 80f + rnd.nextFloat() * (w - 160f); val y = 160f + rnd.nextFloat() * (h - 320f); val s = 5f + rnd.nextFloat() * 10f
            c.drawCircle(x, y, s, gp)
            c.drawRect(x - s * 2.4f, y - 1.2f, x + s * 2.4f, y + 1.2f, gp)
            c.drawRect(x - 1.2f, y - s * 2.4f, x + 1.2f, y + s * 2.4f, gp)
        }
    }
    if (style.grain > 0f) {
        val rnd = Random(42)
        val gp = Paint().apply { color = AColor.WHITE; alpha = (style.grain * 38).toInt().coerceIn(0, 90) }
        repeat(1600) { c.drawCircle(rnd.nextFloat() * w, rnd.nextFloat() * h, 1.2f + rnd.nextFloat(), gp) }
    }
    return out
}

private fun drawCardFrame(c: Canvas, cover: Bitmap, r: RectF, corner: Float, art: Paint, style: PosterStyle, tint: Int, cropShift: Float = 0f) {
    c.drawRoundRect(r, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(110, 0, 0, 0); setShadowLayer(34f, 0f, 18f, AColor.argb(160, 0, 0, 0)) })
    c.save(); c.clipPath(Path().apply { addRoundRect(r, corner, corner, Path.Direction.CW) })
    c.drawBitmap(cover, centerCrop(cover, r.width() / r.height(), cropShift), r, art)
    c.drawRect(r, Paint().apply { shader = LinearGradient(r.left, r.top, r.left, r.bottom, AColor.argb(30, 255, 255, 255), AColor.argb(90, 0, 0, 0), Shader.TileMode.CLAMP) })
    c.restore()
    c.drawRoundRect(r, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.5f; color = AColor.argb((style.glassEdge * 150).toInt(), 255, 255, 255) })
}

private fun drawGlassCard(c: Canvas, r: RectF, style: PosterStyle, tint: Int, font: Typeface?, title: String, artist: String, songsCount: Int) {
    val corner = style.glassCorner.coerceIn(8f, 48f)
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
            .setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).build()
        c.save(); c.translate(x, y); l.draw(c); c.restore()
        return y + l.height
    }
    val y0 = r.top + pad - 4f
    val y1 = drawLayout(title, titlePaint, r.left + pad, y0, 2)
    val sub = if (songsCount > 1) "$artist  •  $songsCount lagu" else artist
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
