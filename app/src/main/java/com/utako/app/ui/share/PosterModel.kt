package com.utako.app.ui.share

import android.graphics.Color as AColor
import com.utako.app.ui.share.enhance.EnhanceLevel

internal enum class PosterFormat(val label: String, val ratio: Float, val short: String, val rw: Int, val rh: Int) {
    STORY("Story", 9f / 16f, "9:16 story", 9, 16),
    PIN("Pin", 2f / 3f, "2:3 pin", 2, 3),
    CAMERA("Kamera", 3f / 4f, "3:4 kamera", 3, 4),
    FEED("Feed", 4f / 5f, "4:5 feed", 4, 5),
    SQUARE("Persegi", 1f, "1:1 persegi", 1, 1),
    CAMERA_WIDE("Kamera mendatar", 4f / 3f, "4:3 kamera mendatar", 4, 3),
    FILM("Film", 3f / 2f, "3:2 film", 3, 2),
    VIDEO("Video", 16f / 9f, "16:9 video", 16, 9),
    LINK("Tautan", 1.91f, "1.91:1 tautan", 191, 100);

    fun next() = entries[(ordinal + 1) % entries.size]
}

internal enum class PosterLayout(val label: String) {
    GRID("Kisi"), SHELF("Rak"), TOWER("Menara"), HALO("Lingkar"), HERO("Utama"),
    CAROUSEL("Korsel"), PILE("Tumpuk"), RIBBON("Pita"), STEPS("Tangga")
}

internal enum class PosterGround(val label: String) {
    AUTO("Otomatis"), MIST("Kabut sampul"), MESH("Campuran warna"), FLAT("Polos"), DUOTONE("Dua warna")
}

internal enum class PosterGrade(val label: String) {
    NATURAL("Alami"), VIVID("Cerah"), FADED("Pudar"), GOLDEN("Jam emas"), BLUE_HOUR("Jam biru"), MONO("Hitam putih")
}

internal enum class PosterGlassKind(val label: String) {
    ICE("Es"), SATIN("Satin"), WINDOW("Jendela"), CRYSTAL("Kristal"), TINTED("Riben")
}

internal enum class PosterCast(val label: String, val argb: Int) {
    INK("Tinta", 0xFF0B0B0C.toInt()), AMBER("Kuning", 0xFFFFB84D.toInt()),
    DUSK("Senja", 0xFFFF7A59.toInt()), COVER("Sampul", 0)
}

internal enum class PosterTool(val label: String) {
    BACKDROP("Latar"), ARRANGE("Susun"), GLASS("Kaca"), LIGHT("Cahaya"),
    FILM("Film"), TEXT("Teks"), STICKER("Stiker"), SONGS("Lagu")
}

internal enum class PosterTextStyle(val label: String) {
    CLEAN("Bersih"), BOLD("Tebal"), SERIF("Serif"), HIGHLIGHT("Sorot"),
    OUTLINE("Garis tepi"), HEADLINE("Judul"), TYPEWRITER("Mesin tik"), STAMP("Cap")
}

internal data class PosterText(
    val id: Int, val text: String, val style: PosterTextStyle = PosterTextStyle.CLEAN,
    val color: Int = AColor.WHITE, val x: Float = .5f, val y: Float = .86f, val size: Float = 48f, val angle: Float = 0f,
)

internal data class PosterSticker(
    val id: Int, val kind: String? = null, val imageId: Int? = null, val libraryId: String? = null,
    val x: Float = .82f, val y: Float = .16f, val scale: Float = 1f, val angle: Float = 0f,
)

internal data class PosterPhoto(
    val key: Int, val cutoutKey: Int? = null, val cutout: Boolean = false,
    val zoom: Float = 1f, val shiftX: Float = 0f, val shiftY: Float = 0f,
    val rotate: Float = 0f, val blur: Float = 0f, val darken: Float = 0f,
    val mirror: Boolean = false, val fill: Boolean = true,
)

internal data class PosterStyle(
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
    val lightX: Float = .35f,
    val lightY: Float = .12f,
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
    val video: PosterVideo? = null,
    val videoEnhance: EnhanceLevel = EnhanceLevel.OFF,
    val texts: List<PosterText> = emptyList(),
    val stickers: List<PosterSticker> = emptyList(),
)
