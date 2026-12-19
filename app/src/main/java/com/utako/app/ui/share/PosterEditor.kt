package com.utako.app.ui.share

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.utako.app.ui.theme.onAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Random

/** Auvalys-style poster editor: a live 9:16 poster with ready looks, layouts, glass, light, film, text, stickers and songs. */
private enum class PosterFormat(val label: String, val ratio: Float, val short: String) {
    STORY("9:16 story", 9f / 16f, "9:16"),
    FEED("4:5 feed", 4f / 5f, "4:5"),
    CAMERA("3:4 camera", 3f / 4f, "3:4"),
    SQUARE("1:1 square", 1f, "1:1");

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
    ICE("Es"), SATIN("Satin"), WINDOW("Jendela"), CRYSTAL("Kristal"), TINTED("Berwarna")
}

private enum class PosterCast(val label: String, val argb: Int) {
    INK("Tinta", 0xFF0B0B0C.toInt()), AMBER("Kuning", 0xFFFFB84D.toInt()),
    DUSK("Senja", 0xFFFF7A59.toInt()), COVER("Sampul", 0)
}

private enum class PosterTool(val label: String) {
    BACKDROP("Latar"), ARRANGE("Susun"), GLASS("Kaca"), LIGHT("Cahaya"),
    FILM("Film"), TEXT("Teks"), STICKER("Stiker"), SONGS("Lagu")
}

private data class PosterText(val id: Int, val text: String, val style: String = "Bersih", val color: Int = AColor.WHITE)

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
    val cardOverPerson: Boolean = true,
    val texts: List<PosterText> = emptyList(),
    val stickers: List<String> = emptyList(),
)

private enum class PosterLook(val label: String, val apply: (PosterStyle) -> PosterStyle) {
    STAGE("Konser", { it.copy(layout = PosterLayout.HALO, ground = PosterGround.MESH, grade = PosterGrade.VIVID, glassKind = PosterGlassKind.CRYSTAL, lightCast = PosterCast.AMBER, lightKey = .8f, lightPool = .55f, bloom = .55f, flare = .45f, glints = .35f, grain = .12f, vignette = .5f) }),
    RAIN("Kamar Hujan", { it.copy(layout = PosterLayout.HERO, ground = PosterGround.MIST, grade = PosterGrade.BLUE_HOUR, glassKind = PosterGlassKind.SATIN, lightCast = PosterCast.INK, lightKey = .35f, lightPool = .3f, bloom = .1f, flare = 0f, glints = .1f, grain = .38f, vignette = .55f) }),
    CITY("Kota", { it.copy(layout = PosterLayout.GRID, ground = PosterGround.DUOTONE, grade = PosterGrade.FADED, glassKind = PosterGlassKind.WINDOW, lightCast = PosterCast.AMBER, lightKey = .45f, bloom = .15f, flare = .25f, grain = .25f, vignette = .45f) }),
    GALLERY("Galeri", { it.copy(layout = PosterLayout.SHELF, ground = PosterGround.FLAT, grade = PosterGrade.NATURAL, glassKind = PosterGlassKind.CRYSTAL, lightCast = PosterCast.COVER, lightKey = .5f, bloom = 0f, flare = 0f, glints = 0f, grain = .05f, vignette = .2f) }),
    SUNSET("Senja", { it.copy(layout = PosterLayout.PILE, ground = PosterGround.MESH, grade = PosterGrade.GOLDEN, glassKind = PosterGlassKind.TINTED, lightCast = PosterCast.DUSK, lightKey = .7f, lightPool = .5f, bloom = .35f, flare = .3f, glints = .2f, grain = .15f, vignette = .4f) }),
}

private val posterTools = PosterTool.entries

internal fun posterLayoutCount() = PosterLayout.entries.size

/** Test hook: draws a poster for one layout at a small size. */
internal fun renderPosterForTest(context: Context, cover: Bitmap, layout: Int): Bitmap =
    drawPoster(context, "Lagu Uji", "Artis Uji", cover, PosterStyle(layout = PosterLayout.entries[layout]), 180, 320)

@Composable
fun PosterEditorPage(
    target: ShareTarget, available: List<Song> = emptyList(), onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val client = LocalImageClient.current
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()
    val song = target.songs.firstOrNull()
    var style by remember { mutableStateOf(PosterStyle()) }
    var tool by remember { mutableStateOf(PosterTool.ARRANGE) }
    var cardEditing by remember { mutableStateOf(false) }
    var songs by remember { mutableStateOf(target.songs) }
    var saving by remember { mutableStateOf(false) }
    var textDraft by remember { mutableStateOf("") }

    val cover by produceState<Bitmap?>(null, song?.id, song?.thumbnailUrl, song?.localThumbPath) {
        value = song?.let { withContext(Dispatchers.Default) { coverBitmap(client, it.thumbnailUrl, it.localThumbPath, resolver) } }
    }
    val title = songs.firstOrNull()?.title ?: target.title
    val artist = songs.firstOrNull()?.artist ?: target.subtitle

    val preview by produceState<Bitmap?>(null, style.format, style.layout, style.ground, style.grade, style.glassKind, style.glassHaze, style.glassShade, style.glassGloss, style.glassEdge, style.glassCorner, style.glassFocal, style.glassBokeh, style.glassTint, style.lightPinned, style.lightSpread, style.lightDepth, style.lightKey, style.lightRim, style.lightPool, style.lightTone, style.lightCast, style.bloom, style.glints, style.flare, style.grain, style.vignette, style.cardWidth, style.cardRoll, style.cardYaw, style.cardPitch, style.cardFloat, style.cardOverPerson, style.texts, style.stickers, cover, title, artist) {
        val c = cover ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val w = 540
            drawPoster(context, title, artist, c, style, w, (w / style.format.ratio).toInt().coerceAtLeast(2))
        }
    }

    fun fullBitmap(): Bitmap? {
        val c = cover ?: return null
        val w = 1080
        return drawPoster(context, title, artist, c, style, w, (w / style.format.ratio).toInt().coerceAtLeast(2))
    }

    Surface(Modifier.fillMaxSize(), color = Color(0xFF0B0B0C)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.Back, "Kembali", tint = Color.White) }
                Text("Poster lagu", Modifier.padding(start = 2.dp), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), color = Color.White)
                Spacer(Modifier.weight(1f))
                IconButton({
                    scope.launch {
                        runCatching { fullBitmap()?.let { sharePicture(context, it) } }
                    }
                }, enabled = preview != null) { Icon(Icons.Share, "Bagikan", tint = Color.White) }
                TextButton(enabled = preview != null && !saving, onClick = {
                    saving = true
                    scope.launch {
                        val ok = runCatching { fullBitmap()?.let { withContext(Dispatchers.IO) { savePoster(context, it) } } }.getOrNull() == true
                        saving = false
                        Toast.makeText(context, if (ok) "Poster disimpan di Galeri (Pictures/Utako)" else "Tidak bisa menyimpan. Coba lagi.", Toast.LENGTH_SHORT).show()
                    }
                }) { Text(if (saving) "Menyimpan" else "Simpan", color = Color.White, fontWeight = FontWeight.Bold) }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), Alignment.Center) {
                Box(
                    Modifier.aspectRatio(style.format.ratio).clip(RoundedCornerShape(18.dp)).background(Color(0xFF17191E))
                        .clickable { tool = PosterTool.ARRANGE; cardEditing = true },
                ) {
                    preview?.let { bmp -> Image(bmp.asImageBitmap(), "Pratinjau poster", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                    Row(Modifier.fillMaxWidth().padding(12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        Text(
                            style.format.label, Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = .5f)).clickable { style = style.copy(format = style.format.next()) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                        )
                        Row(
                            Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = .5f)).clickable { style = randomLook(style) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            Arrangement.spacedBy(6.dp), Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Shuffle, null, Modifier.size(16.dp), tint = Color.White)
                            Text("Acak", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Text("Gaya siap", Modifier.padding(start = 20.dp, top = 6.dp), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp)) {
                PosterLookChip("Acak", true) { style = randomLook(style) }
                PosterLook.entries.forEach { look ->
                    PosterLookChip(look.label, false) { style = look.apply(style) }
                }
            }
            Text(
                if (cardEditing && tool == PosterTool.ARRANGE) "Putar, miringkan atau ubah lebar kartu" else "Ketuk kartu untuk mengubahnya",
                Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .55f),
            )
            Box(Modifier.fillMaxWidth().heightIn(min = 144.dp, max = 196.dp).padding(horizontal = 16.dp, vertical = 6.dp)) {
                Column(Modifier.fillMaxSize().clip(RoundedCornerShape(18.dp)).background(Color(0xFF17191E)).verticalScroll(rememberScrollState()).padding(14.dp)) {
                    Text(toolTitle(tool, cardEditing), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    when (tool) {
                        PosterTool.ARRANGE -> {
                            if (cardEditing) CardArrangePanel(style) { style = it }
                            else ArrangePanel(style) { style = it }
                        }
                        PosterTool.BACKDROP -> BackdropPanel(style) { style = it }
                        PosterTool.GLASS -> GlassPanel(style) { style = it }
                        PosterTool.LIGHT -> LightPanel(style) { style = it }
                        PosterTool.FILM -> FilmPanel(style) { style = it }
                        PosterTool.TEXT -> TextPanel(style, textDraft, { textDraft = it }) { style = it }
                        PosterTool.STICKER -> StickerPanel(style) { style = it }
                        PosterTool.SONGS -> SongsPanel(songs, available, title) { songs = it }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                posterTools.forEach { t ->
                    val on = t == tool
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { tool = t; if (t != PosterTool.ARRANGE) cardEditing = false }.padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(toolIcon(t), t.label, Modifier.size(22.dp), tint = if (on) Color(0xFFFF8A3D) else Color.White.copy(alpha = .65f))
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
    Column(Modifier.width(62.dp).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(
                Brush.linearGradient(listOf(Color(0xFF3B2A5A), Color(0xFFFF8A3D), Color(0xFF17191E))),
            ).border(1.dp, Color.White.copy(alpha = .25f), CircleShape),
            Alignment.Center,
        ) { if (shuffle) Icon(Icons.Shuffle, null, Modifier.size(20.dp), tint = Color.White) }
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
    Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(label, Modifier.width(118.dp), style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = .8f), maxLines = 1)
        Slider(value, onChange, Modifier.weight(1f).height(30.dp), valueRange = range)
        Text("${((value - range.start) / (range.endInclusive - range.start) * 100).toInt()}%", Modifier.width(36.dp), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    }
}

@Composable
private fun ArrangePanel(style: PosterStyle, set: (PosterStyle) -> Unit) {
    ChipsRow(PosterLayout.entries.map { it.label }, style.layout.ordinal) { set(style.copy(layout = PosterLayout.entries[it])) }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Ketuk pratinjau untuk mengubah kartu", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .5f))
        Spacer(Modifier.weight(1f))
        TextButton({ set(style.copy(cardWidth = .72f, cardRoll = 0f, cardYaw = 0f, cardPitch = 0f, cardFloat = 0f)) }) { Text("Susun ulang", color = Color(0xFFFF8A3D)) }
    }
}

@Composable
private fun CardArrangePanel(style: PosterStyle, set: (PosterStyle) -> Unit) {
    PosterSlider("Lebar", style.cardWidth, 0.5f..0.95f) { set(style.copy(cardWidth = it)) }
    PosterSlider("Putar", style.cardRoll, -30f..30f) { set(style.copy(cardRoll = it)) }
    PosterSlider("Miring kiri-kanan", style.cardYaw, -35f..35f) { set(style.copy(cardYaw = it)) }
    PosterSlider("Miring atas-bawah", style.cardPitch, -35f..35f) { set(style.copy(cardPitch = it)) }
    PosterSlider("Tinggi melayang", style.cardFloat, -40f..80f) { set(style.copy(cardFloat = it)) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton({ set(style.copy(cardRoll = 0f, cardYaw = 0f, cardPitch = 0f, cardWidth = .72f)) }) { Text("Luruskan", color = Color(0xFFFF8A3D)) }
        TextButton({ set(style.copy(cardOverPerson = !style.cardOverPerson)) }) { Text(if (style.cardOverPerson) "Di depan orang" else "Di belakang orang", color = Color(0xFFFF8A3D)) }
    }
}

@Composable
private fun BackdropPanel(style: PosterStyle, set: (PosterStyle) -> Unit) {
    Text("Dasar", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(6.dp))
    ChipsRow(PosterGround.entries.map { it.label }, style.ground.ordinal) { set(style.copy(ground = PosterGround.entries[it])) }
    Spacer(Modifier.height(10.dp))
    Text(
        when (style.ground) {
            PosterGround.AUTO -> "Otomatis memakai sampul sebagai kabut lembut."
            PosterGround.MIST -> "Kabut sampul: cover diburamkan menjadi latar."
            PosterGround.MESH -> "Campuran warna dari sampul dan aksen."
            PosterGround.FLAT -> "Polos dengan warna sampul gelap."
            PosterGround.DUOTONE -> "Dua warna: warna sampul dan aksen."
        },
        style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = .6f),
    )
}

@Composable
private fun GlassPanel(style: PosterStyle, set: (PosterStyle) -> Unit) {
    Text("Jenis kaca", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(6.dp))
    ChipsRow(PosterGlassKind.entries.map { it.label }, style.glassKind.ordinal) { set(style.copy(glassKind = PosterGlassKind.entries[it])) }
    Spacer(Modifier.height(6.dp))
    PosterSlider("Embun", style.glassHaze, 0f..1f) { set(style.copy(glassHaze = it)) }
    PosterSlider("Gelap", style.glassShade, 0f..1f) { set(style.copy(glassShade = it)) }
    PosterSlider("Kilap", style.glassGloss, 0f..1f) { set(style.copy(glassGloss = it)) }
    PosterSlider("Tebal tepi", style.glassEdge, 0f..1f) { set(style.copy(glassEdge = it)) }
    PosterSlider("Sudut", style.glassCorner, 6f..48f) { set(style.copy(glassCorner = it)) }
    PosterSlider("Lensa", style.glassFocal, 0f..1f) { set(style.copy(glassFocal = it)) }
    PosterSlider("Buram latar", style.glassBokeh, 0f..1f) { set(style.copy(glassBokeh = it)) }
    TextButton({ set(style.copy(glassTint = !style.glassTint)) }) { Text(if (style.glassTint) "Warna sampul: nyala" else "Warna sampul: mati", color = Color(0xFFFF8A3D)) }
    TextButton({ set(style.copy(glassKind = PosterGlassKind.CRYSTAL, glassHaze = .35f, glassShade = .35f, glassGloss = .5f, glassEdge = .4f, glassCorner = 26f, glassFocal = .5f, glassBokeh = .3f, glassTint = true)) }) { Text("Pakai kaca awal", color = Color(0xFFFF8A3D)) }
}

@Composable
private fun LightPanel(style: PosterStyle, set: (PosterStyle) -> Unit) {
    ChipsRow(listOf("Ikuti sampul", "Ditambatkan"), if (style.lightPinned) 1 else 0) { set(style.copy(lightPinned = it == 1)) }
    Spacer(Modifier.height(6.dp))
    PosterSlider("Sebar", style.lightSpread, 0f..1f) { set(style.copy(lightSpread = it)) }
    PosterSlider("Kedalaman", style.lightDepth, 0f..1f) { set(style.copy(lightDepth = it)) }
    PosterSlider("Cahaya utama", style.lightKey, 0f..1f) { set(style.copy(lightKey = it)) }
    PosterSlider("Tepi", style.lightRim, 0f..1f) { set(style.copy(lightRim = it)) }
    PosterSlider("Kolam", style.lightPool, 0f..1f) { set(style.copy(lightPool = it)) }
    PosterSlider("Nada", style.lightTone, 0f..1f) { set(style.copy(lightTone = it)) }
    Text("Warna cahaya", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(4.dp))
    ChipsRow(PosterCast.entries.map { it.label }, style.lightCast.ordinal) { set(style.copy(lightCast = PosterCast.entries[it])) }
}

@Composable
private fun FilmPanel(style: PosterStyle, set: (PosterStyle) -> Unit) {
    Text("Warna", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(6.dp))
    ChipsRow(PosterGrade.entries.map { it.label }, style.grade.ordinal) { set(style.copy(grade = PosterGrade.entries[it])) }
    Spacer(Modifier.height(8.dp))
    PosterSlider("Pendar", style.bloom, 0f..1f) { set(style.copy(bloom = it)) }
    PosterSlider("Kilau", style.glints, 0f..1f) { set(style.copy(glints = it)) }
    PosterSlider("Suar lensa", style.flare, 0f..1f) { set(style.copy(flare = it)) }
    PosterSlider("Butiran", style.grain, 0f..1f) { set(style.copy(grain = it)) }
    PosterSlider("Tepi gelap", style.vignette, 0f..1f) { set(style.copy(vignette = it)) }
}

@Composable
private fun TextPanel(style: PosterStyle, draft: String, onDraft: (String) -> Unit, set: (PosterStyle) -> Unit) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        OutlinedTextField(
            draft, onDraft, Modifier.weight(1f).heightIn(min = 48.dp), singleLine = true,
            placeholder = { Text("Tulis teks", color = Color.White.copy(alpha = .45f)) },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = Color.White),
        )
        TextButton(enabled = draft.isNotBlank() && style.texts.size < 6, onClick = {
            val nextId = (style.texts.maxOfOrNull { it.id } ?: 0) + 1
            set(style.copy(texts = style.texts + PosterText(nextId, draft.trim())))
            onDraft("")
        }) { Text("Tambah", color = Color(0xFFFF8A3D)) }
    }
    if (style.texts.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        style.texts.forEach { t ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Text(t.text, Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                TextButton({ set(style.copy(texts = style.texts.map { if (it.id == t.id) it.copy(style = nextTextStyle(it.style)) else it })) }) { Text(t.style, color = Color(0xFFFF8A3D)) }
                TextButton({ set(style.copy(texts = style.texts.filterNot { it.id == t.id })) }) { Text("Hapus", color = Color.White.copy(alpha = .6f)) }
            }
        }
    }
    if (style.texts.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text("Gaya huruf", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
        Spacer(Modifier.height(4.dp))
        ChipsRow(textStyles, textStyles.indexOf(style.texts.last().style).coerceAtLeast(0)) { i ->
            val last = style.texts.last()
            set(style.copy(texts = style.texts.map { if (it.id == last.id) it.copy(style = textStyles[i]) else it }))
        }
    }
}

private val textStyles = listOf("Bersih", "Tebal", "Judul", "Sorot", "Garis tepi", "Serif", "Cap", "Mesin tik")
private fun nextTextStyle(s: String) = textStyles[(textStyles.indexOf(s).coerceAtLeast(0) + 1) % textStyles.size]

@Composable
private fun StickerPanel(style: PosterStyle, set: (PosterStyle) -> Unit) {
    val builtIn = listOf("✨", "🐦", "⭐", "🌙", "🔥", "💫", "🫧", "🎧")
    Text("Bawaan", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        builtIn.forEach { e ->
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = .1f))
                    .clickable { if (style.stickers.size < 6) set(style.copy(stickers = style.stickers + e)) },
                Alignment.Center,
            ) { Text(e, fontSize = 22.sp) }
        }
    }
    if (style.stickers.isNotEmpty()) {
        Spacer(Modifier.height(8.dp))
        Text("Di poster (${style.stickers.size} dari 6)", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            style.stickers.forEachIndexed { i, e ->
                Text("$e ×", Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .1f)).clickable { set(style.copy(stickers = style.stickers.filterIndexed { j, _ -> j != i })) }.padding(horizontal = 10.dp, vertical = 5.dp), color = Color.White)
            }
        }
    }
}

@Composable
private fun SongsPanel(songs: List<Song>, available: List<Song>, title: String, set: (List<Song>) -> Unit) {
    Text("Di poster (${songs.size} dari 4)", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
    Spacer(Modifier.height(4.dp))
    songs.forEachIndexed { i, s ->
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Text("${i + 1}. ${s.title}", Modifier.weight(1f), color = Color.White, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (i > 0) TextButton({ set(songs.toMutableList().also { val x = it.removeAt(i); it.add(i - 1, x) }) }) { Text("Naikkan", color = Color(0xFFFF8A3D), fontSize = 11.sp) }
            if (songs.size > 1) TextButton({ set(songs.filterNot { it.id == s.id }) }) { Text("Keluarkan", color = Color.White.copy(alpha = .6f), fontSize = 11.sp) }
        }
    }
    val extras = available.filter { a -> songs.none { it.id == a.id } }.take(8)
    if (extras.isNotEmpty() && songs.size < 4) {
        Spacer(Modifier.height(6.dp))
        Text("Dari daftar", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = .55f))
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            extras.forEach { a ->
                Text(
                    a.title, Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .1f)).clickable { set(songs + a) }.padding(horizontal = 12.dp, vertical = 6.dp),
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

private fun drawPoster(context: Context, title: String, artist: String, cover: Bitmap, style: PosterStyle, outW: Int, outH: Int): Bitmap {
    val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
    val c = Canvas(out)
    val w = 1080f
    val h = w / style.format.ratio
    c.scale(outW / w, outH / h)
    val tint = runCatching { tintOf(cover).let { AColor.rgb((it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) } }.getOrDefault(0xFF32263A.toInt())
    val dark = mix(tint, 0xFF07070A.toInt(), .62f)
    val accent = AColor.rgb(0xFF, 0x8A, 0x3D)
    val white = AColor.WHITE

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
        PosterGround.FLAT -> {
            c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, 0f, h, dark, mix(dark, 0xFF000000.toInt(), .45f), Shader.TileMode.CLAMP) })
        }
        PosterGround.DUOTONE -> {
            c.drawRect(0f, 0f, w, h, Paint().apply { shader = LinearGradient(0f, 0f, w, h, mix(tint, 0xFF000000.toInt(), .35f), mix(tint, accent, .55f), Shader.TileMode.CLAMP) })
        }
    }
    drawBlurredCover(c, cover, 0f, 0f, w, h, 30)
    c.drawRect(0f, 0f, w, h, Paint().apply { color = dark; alpha = if (ground == PosterGround.MIST) 70 else 135 })

    // light: key, rim, pool, cast colour
    val cast = if (style.lightCast == PosterCast.COVER) tint else style.lightCast.argb
    val keyAlpha = (style.lightKey * (140 + style.lightTone * 70)).toInt().coerceIn(0, 235)
    c.drawRect(0f, 0f, w, h, Paint().apply {
        shader = RadialGradient(w * (if (style.lightPinned) .35f else .22f), h * .1f, w * (.55f + style.lightSpread * .8f),
            intArrayOf(AColor.argb(keyAlpha, AColor.red(cast), AColor.green(cast), AColor.blue(cast)), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP)
    })
    c.drawRect(0f, 0f, w, h, Paint().apply {
        shader = RadialGradient(w * .92f, h * .28f, w * (.35f + style.lightRim * .5f),
            intArrayOf(AColor.argb((style.lightRim * 190).toInt(), 255, 235, 210), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP)
    })
    c.drawRect(0f, 0f, w, h, Paint().apply {
        shader = RadialGradient(w * .5f, h * (1.05f - style.lightDepth * .2f), w * (.55f + style.lightPool * .5f),
            intArrayOf(AColor.argb((style.lightPool * 180).toInt(), AColor.red(mix(accent, cast, .5f)), AColor.green(mix(accent, cast, .5f)), AColor.blue(mix(accent, cast, .5f))), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP)
    })

    // grade colour filter for artwork
    val gradeFilter = ColorMatrixColorFilter(gradeMatrix(style.grade))
    val art = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { colorFilter = gradeFilter }
    val font = ResourcesCompat.getFont(context, R.font.albertsans)

    // layout around the upper part of the poster; info card follows the layout
    val top = 190f
    val area = RectF(90f, top, w - 90f, h - 430f)
    var card = RectF(w * .12f, h * .56f, w * .88f, h * .56f + 260f)
    fun fitCard(r: RectF): RectF = r
    when (style.layout) {
        PosterLayout.HERO -> {
            val s = minOf(area.width(), area.height()) * .72f * (style.cardWidth + .25f)
            val r = RectF((w - s) / 2, area.top + 30f, (w + s) / 2, area.top + 30f + s)
            drawCardFrame(c, cover, r, 32f, art, style, tint, font)
            card = RectF(w * .12f, r.bottom - 110f, w * .88f, r.bottom + 170f)
        }
        PosterLayout.GRID -> {
            val gap = 22f; val side = (area.width() - gap) / 2; val y = area.top + 40f
            for (i in 0 until 4) {
                val r = RectF(area.left + (i % 2) * (side + gap), y + (i / 2) * (side * .72f + gap), area.left + (i % 2) * (side + gap) + side, y + (i / 2) * (side * .72f + gap) + side * .72f)
                drawCardFrame(c, cover, r, 26f, art, style, tint, font, cropShift = i * .12f)
            }
            card = RectF(w * .12f, area.top + 40f + side * 1.44f + gap + 24f, w * .88f, area.top + 40f + side * 1.44f + gap + 250f)
        }
        PosterLayout.SHELF -> {
            val s = 560f * (style.cardWidth + .25f)
            val r = RectF((w - s) / 2, area.top + 50f, (w + s) / 2, area.top + 50f + s)
            drawCardFrame(c, cover, r, 20f, art, style, tint, font)
            c.drawRect(r.left, r.bottom + 8f, r.right, r.bottom + 16f, Paint().apply { color = AColor.argb(70, 255, 255, 255) })
            card = RectF(w * .12f, r.bottom + 44f, w * .88f, r.bottom + 280f)
        }
        PosterLayout.TOWER -> {
            val s = 520f
            for (k in 2 downTo 0) {
                val r = RectF((w - s) / 2 + k * 28f - 28f, area.top + 30f + k * 70f, (w + s) / 2 + k * 28f - 28f, area.top + 30f + k * 70f + s * .72f)
                if (k == 0) drawCardFrame(c, cover, r, 28f, art, style, tint, font)
                else {
                    c.drawRoundRect(r, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(140, AColor.red(tint), AColor.green(tint), AColor.blue(tint)) })
                }
            }
            card = RectF(w * .12f, area.top + 30f + s * .72f + 120f, w * .88f, area.top + 30f + s * .72f + 350f)
        }
        PosterLayout.HALO -> {
            val r = minOf(area.width(), area.height()) * .68f * (style.cardWidth + .22f)
            c.drawCircle(w / 2, area.top + 30f + r / 2, r * .70f, Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = RadialGradient(w / 2, area.top + 30f + r / 2, r, intArrayOf(AColor.argb(150, AColor.red(accent), AColor.green(accent), AColor.blue(accent)), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP) })
            val dst = RectF(w / 2 - r / 2, area.top + 30f, w / 2 + r / 2, area.top + 30f + r)
            c.save(); c.clipPath(Path().apply { addOval(dst, Path.Direction.CW) }); c.drawBitmap(cover, centerCrop(cover, dst.width() / dst.height()), dst, art); c.restore()
            c.drawCircle(w / 2, area.top + 30f + r / 2, r / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 5f; color = AColor.argb(190, 255, 255, 255) })
            card = RectF(w * .12f, area.top + 30f + r + 34f, w * .88f, area.top + 30f + r + 264f)
        }
        PosterLayout.CAROUSEL -> {
            val s = 540f
            for (k in listOf(-1, 1)) {
                c.save(); c.rotate(k * 11f, w / 2, area.top + 320f)
                val r = RectF(w / 2 - s / 2 + k * 80f, area.top + 50f, w / 2 + s / 2 + k * 80f, area.top + 50f + s)
                c.drawRoundRect(r, 26f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(150, AColor.red(mix(tint, accent, .35f)), AColor.green(mix(tint, accent, .35f)), AColor.blue(mix(tint, accent, .35f))) })
                c.restore()
            }
            val r = RectF(w / 2 - s / 2, area.top + 50f, w / 2 + s / 2, area.top + 50f + s)
            drawCardFrame(c, cover, r, 26f, art, style, tint, font)
            card = RectF(w * .12f, r.bottom + 30f, w * .88f, r.bottom + 260f)
        }
        PosterLayout.PILE -> {
            val s = 500f
            for (k in listOf(-1, 1)) {
                c.save(); c.rotate(k * 13f, w / 2, area.top + 300f)
                val r = RectF(w / 2 - s / 2 + k * 34f, area.top + 80f, w / 2 + s / 2 + k * 34f, area.top + 80f + s)
                c.save(); c.clipPath(Path().apply { addRoundRect(r, 24f, 24f, Path.Direction.CW) }); c.drawBitmap(cover, centerCrop(cover, 1f), r, Paint(art).apply { alpha = 150 }); c.restore()
                c.restore()
            }
            val r = RectF(w / 2 - s / 2, area.top + 70f + style.cardFloat, w / 2 + s / 2, area.top + 70f + style.cardFloat + s)
            drawCardFrame(c, cover, r, 24f, art, style, tint, font)
            card = RectF(w * .12f, r.bottom + 40f, w * .88f, r.bottom + 270f)
        }
        PosterLayout.RIBBON -> {
            val r = RectF(60f, area.top + 130f, w - 60f, area.top + 450f)
            c.save(); c.rotate(-6f, w / 2, r.centerY())
            c.save(); c.clipPath(Path().apply { addRoundRect(r, 24f, 24f, Path.Direction.CW) }); c.drawBitmap(cover, centerCrop(cover, r.width() / r.height()), r, art); c.restore()
            c.restore()
            card = RectF(w * .12f, area.top + 520f, w * .88f, area.top + 520f + 260f)
        }
        PosterLayout.STEPS -> {
            val s = 420f
            for (k in listOf(2, 1, 0)) {
                val r = RectF(area.left + k * 120f, area.top + 40f + k * 110f, area.left + k * 120f + s, area.top + 40f + k * 110f + s)
                drawCardFrame(c, cover, r, 24f, art, style, tint, font, cropShift = k * .1f)
            }
            card = RectF(w * .12f, area.top + 40f + 330f + 300f, w * .88f, minOf(h - 150f, area.top + 40f + 330f + 300f + 240f))
        }
    }

    // apply card transform (roll/yaw/pitch/width/float) around info card
    val cx = card.centerX(); val cy = card.centerY()
    c.save()
    c.translate(cx, cy + style.cardFloat)
    c.rotate(style.cardRoll)
    c.scale(style.cardWidth / .72f, 1f - kotlin.math.abs(style.cardPitch) * .001f)
    c.translate(-cx, -cy)
    drawGlassCard(c, card, style, tint, font, title, artist, songsCount = 1)
    c.restore()

    // custom text and stickers
    var textY = card.bottom + 70f
    style.texts.forEach { t -> drawCustomText(c, t, w / 2, textY, font); textY += 84f }
    style.stickers.forEachIndexed { i, e ->
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 84f; textAlign = Paint.Align.CENTER }
        val x = if (i % 2 == 0) w - 130f - (i / 2) * 40f else 130f + (i / 2) * 40f
        val y = 230f + (i / 2) * 120f + (if (i % 2 == 0) 40f else 0f)
        c.drawText(e, x, y, p)
    }

    // watermark "Utako"
    val ink = CardInk(Color(dark), Color(mix(dark, 0xFF000000.toInt(), .4f)), Color.White, Color.White.copy(alpha = .8f), Color(accent))
    drawWatermark(c, font, w / 20f, 70f, 105f, ink)

    // film: vignette, bloom, flare, glints, grain
    if (style.vignette > 0f) {
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = RadialGradient(w / 2, h / 2, kotlin.math.hypot(w / 2.0, h / 2.0).toFloat(), intArrayOf(AColor.TRANSPARENT, AColor.argb((style.vignette * 210).toInt(), 0, 0, 0)), floatArrayOf(.52f, 1f), Shader.TileMode.CLAMP)
        })
    }
    if (style.bloom > 0f) {
        c.drawRect(0f, 0f, w, h, Paint().apply {
            shader = RadialGradient(w * .5f, h * .28f, w * .7f, intArrayOf(AColor.argb((style.bloom * 130).toInt(), 255, 255, 255), AColor.TRANSPARENT), null, Shader.TileMode.CLAMP)
        })
    }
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

private fun drawCardFrame(c: Canvas, cover: Bitmap, r: RectF, corner: Float, art: Paint, style: PosterStyle, tint: Int, font: Typeface?, cropShift: Float = 0f) {
    c.drawRoundRect(r, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(110, 0, 0, 0); setShadowLayer(34f, 0f, 18f, AColor.argb(160, 0, 0, 0)) })
    c.save(); c.clipPath(Path().apply { addRoundRect(r, corner, corner, Path.Direction.CW) })
    val src = centerCrop(cover, r.width() / r.height(), cropShift)
    c.drawBitmap(cover, src, r, art)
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
    // haze and gloss
    c.save(); c.clipPath(Path().apply { addRoundRect(r, corner, corner, Path.Direction.CW) })
    c.drawRect(r, Paint().apply { shader = LinearGradient(r.left, r.top, r.right, r.bottom, AColor.argb((style.glassGloss * 120).toInt(), 255, 255, 255), AColor.TRANSPARENT, Shader.TileMode.CLAMP) })
    c.drawRect(r, Paint().apply { shader = LinearGradient(r.left, r.bottom - r.height() * .45f, r.right, r.bottom, AColor.TRANSPARENT, AColor.argb((60 + shade * 110).toInt(), 0, 0, 0), Shader.TileMode.CLAMP) })
    if (style.glassBokeh > 0f) {
        val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb((style.glassBokeh * 80).toInt(), 255, 255, 255) }
        repeat(5) { i -> c.drawCircle(r.left + r.width() * (.15f + i * .19f), r.top + r.height() * (.2f + (i % 2) * .55f), 22f + i * 5f, bp) }
    }
    c.restore()
    // edge / rim highlight
    c.drawRoundRect(r, corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 2.5f + style.glassEdge * 3f; color = AColor.argb((60 + style.glassEdge * 150).toInt(), 255, 255, 255) })
    c.drawRoundRect(RectF(r.left + 2f, r.top + 2f, r.right - 2f, r.bottom - 2f), corner, corner, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.STROKE; strokeWidth = 1.2f; color = AColor.argb((style.glassFocal * 80).toInt(), 255, 255, 255) })

    // text
    val pad = 34f
    val titleSize = if (title.length > 22) 48f else 60f
    val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font ?: Typeface.DEFAULT_BOLD; textSize = titleSize; color = AColor.WHITE
        setShadowLayer(8f, 0f, 2f, AColor.argb(150, 0, 0, 0))
    }
    val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = font ?: Typeface.DEFAULT; textSize = 30f; color = AColor.argb(215, 255, 255, 255)
        setShadowLayer(6f, 0f, 1f, AColor.argb(130, 0, 0, 0))
    }
    val innerW = r.width() - pad * 2 - 70f
    fun drawLayout(text: String, p: TextPaint, x: Float, y: Float, maxLines: Int): Float {
        val l = StaticLayout.Builder.obtain(text, 0, text.length, p, innerW.toInt().coerceAtLeast(40))
            .setMaxLines(maxLines).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).setBreakStrategy(Layout.BREAK_STRATEGY_BALANCED).build()
        c.save(); c.translate(x, y); l.draw(c); c.restore()
        return y + l.height
    }
    val y0 = r.top + pad - 4f
    val y1 = drawLayout(title, titlePaint, r.left + pad, y0, 2)
    drawLayout(artist, artistPaint, r.left + pad, y1 + 4f, 1)
    // music glyph on the right
    val gx = r.right - pad - 22f; val gy = r.centerY() - 10f
    val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.WHITE; alpha = 220 }
    c.drawCircle(gx, gy, 22f, gp)
    c.drawRect(gx - 4f, gy - 46f, gx + 2f, gy, gp)
    c.drawRect(gx + 2f, gy - 46f, gx + 22f, gy - 38f, gp)
    if (songsCount > 1) {
        c.drawCircle(gx - 22f, gy + 26f, 10f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AColor.argb(210, 255, 255, 255); this.style = Paint.Style.STROKE; strokeWidth = 3f })
    }
    // accent underline
    c.drawRoundRect(RectF(r.left + pad, r.bottom - 34f, r.left + pad + 84f, r.bottom - 28f), 3f, 3f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF8A3D.toInt() })
}

private fun drawCustomText(c: Canvas, t: PosterText, x: Float, y: Float, font: Typeface?) {
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = when (t.style) { "Judul" -> 72f; "Cap" -> 46f; "Mesin tik" -> 42f; else -> 48f }
        color = t.color
        typeface = when (t.style) { "Tebal", "Judul", "Cap" -> Typeface.create(font, Typeface.BOLD); "Serif" -> Typeface.SERIF; "Mesin tik" -> Typeface.MONOSPACE; else -> font ?: Typeface.DEFAULT }
        setShadowLayer(10f, 0f, 3f, AColor.argb(180, 0, 0, 0))
    }
    if (t.style == "Highlight") {
        val tw = p.measureText(t.text)
        c.drawRoundRect(RectF(x - tw / 2 - 20f, y - 48f, x + tw / 2 + 20f, y + 14f), 14f, 14f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF8A3D.toInt() })
        p.color = 0xFF2A1205.toInt()
    }
    if (t.style == "Garis tepi") {
        p.style = Paint.Style.STROKE; p.strokeWidth = 3f; p.color = AColor.WHITE
        c.drawText(t.text, x, y, p)
    } else c.drawText(t.text, x, y, p)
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
