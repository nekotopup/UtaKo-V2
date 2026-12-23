package com.utako.app.ui.share

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import com.utako.app.data.source.Song
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private inline fun <reified T : Enum<T>> e(name: String, d: T): T = enumValues<T>().firstOrNull { it.name == name } ?: d

/** Everything the poster editor writes into its session folder so it can come back after the app was killed. */
internal data class PosterDraft(
    val target: ShareTarget,
    val style: PosterStyle,
    val nextId: Int,
)

/**
 * The open poster's working folder in the cache: the source songs, the document, the photo and its cut-out, and an
 * unfinished sticker edit. Leaving the poster deletes it. Ported from Auvalys with org.json instead of
 * kotlinx.serialization.
 */
class PosterSession private constructor(val dir: File) {
    val id: String get() = dir.name
    val photoFile: File get() = File(dir, "photo.jpg")
    val cutoutFile: File get() = File(dir, "cutout.png")
    val maskFile: File get() = File(dir, "mask.bin")
    val videoCutDir: File get() = File(dir, "videocut").apply { mkdirs() }
    val stickerDraftDir: File get() = File(dir, "sticker").apply { mkdirs() }

    fun saveSources(ids: List<String>) = write("sources.txt", ids.take(MAX_SOURCES).joinToString("\n"))
    fun loadSources(): List<String> = read("sources.txt")?.lines()?.filter { it.isNotBlank() }.orEmpty()

    internal fun saveDoc(draft: PosterDraft) {
        val o = JSONObject()
        o.put("target", encodeTarget(draft.target))
        o.put("style", encodeStyle(draft.style))
        o.put("nextId", draft.nextId)
        write("doc.json", o.toString())
    }

    internal fun loadDoc(): PosterDraft? {
        val text = read("doc.json") ?: return null
        return runCatching {
            val o = JSONObject(text)
            val target = decodeTarget(o.getJSONObject("target"))
            val style = decodeStyle(o.getJSONObject("style"))
            PosterDraft(target, style, o.optInt("nextId", 1))
        }.getOrNull()
    }

    fun savePhoto(bitmap: Bitmap): Boolean = runCatching {
        val tmp = File(dir, "photo.jpg.part")
        FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        photoFile.delete()
        tmp.renameTo(photoFile)
    }.getOrDefault(false)

    fun loadPhoto(): Bitmap? = runCatching {
        BitmapFactory.decodeFile(photoFile.absolutePath, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
    }.getOrNull()

    fun saveCutout(bitmap: Bitmap): Boolean = runCatching {
        val tmp = File(dir, "cutout.png.part")
        FileOutputStream(tmp).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        cutoutFile.delete()
        tmp.renameTo(cutoutFile)
    }.getOrDefault(false)

    fun loadCutout(): Bitmap? = runCatching {
        BitmapFactory.decodeFile(cutoutFile.absolutePath, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
    }.getOrNull()

    fun clearPhoto() {
        photoFile.delete()
        cutoutFile.delete()
        maskFile.delete()
    }

    fun delete() {
        runCatching { dir.deleteRecursively() }
    }

    private fun write(name: String, text: String) {
        runCatching {
            val tmp = File(dir, "$name.part")
            tmp.writeText(text)
            val target = File(dir, name)
            target.delete()
            tmp.renameTo(target)
        }
    }

    private fun read(name: String): String? = runCatching { File(dir, name).takeIf { it.isFile }?.readText() }.getOrNull()

    companion object {
        const val MAX_SOURCES = 600
        private const val MAX_SONGS = 60

        private fun root(context: Context) = File(context.cacheDir, "poster").apply { mkdirs() }

        fun create(context: Context, songIds: List<String>): PosterSession {
            val s = PosterSession(File(root(context), UUID.randomUUID().toString().take(16)).apply { mkdirs() })
            s.saveSources(songIds.distinct())
            return s
        }

        fun open(context: Context, id: String): PosterSession? = File(root(context), id).takeIf { it.isDirectory }?.let { PosterSession(it) }

        fun cleanup(context: Context, keep: String? = null) {
            val cutoff = System.currentTimeMillis() - 2 * 24 * 60 * 60 * 1000L
            root(context).listFiles()?.forEach { f -> if (f.name != keep && f.lastModified() < cutoff) f.deleteRecursively() }
        }
    }

    private fun encodeTarget(t: ShareTarget): JSONObject = JSONObject().apply {
        put("title", t.title)
        put("subtitle", t.subtitle)
        put("playlist", t.playlist)
        put("songs", JSONArray().apply { t.songs.take(MAX_SONGS).forEach { put(encodeSong(it)) } })
    }

    private fun decodeTarget(o: JSONObject): ShareTarget {
        val arr = o.optJSONArray("songs") ?: JSONArray()
        val songs = List(arr.length()) { decodeSong(arr.getJSONObject(it)) }
        return ShareTarget(o.optString("title"), o.optString("subtitle"), songs, o.optBoolean("playlist"))
    }

    private fun encodeSong(s: Song): JSONObject = JSONObject().apply {
        put("id", s.id)
        put("title", s.title)
        put("artist", s.artist)
        put("durationSec", s.durationSec)
        put("thumbnailUrl", s.thumbnailUrl ?: JSONObject.NULL)
        put("localThumbPath", s.localThumbPath ?: JSONObject.NULL)
    }

    private fun decodeSong(o: JSONObject): Song = Song(
        id = o.optString("id"),
        title = o.optString("title"),
        artist = o.optString("artist"),
        durationSec = o.optLong("durationSec"),
        thumbnailUrl = if (o.isNull("thumbnailUrl")) null else o.optString("thumbnailUrl"),
        localThumbPath = if (o.isNull("localThumbPath")) null else o.optString("localThumbPath"),
    )

    private fun encodeStyle(s: PosterStyle): JSONObject = JSONObject().apply {
        put("format", s.format.name); put("layout", s.layout.name); put("ground", s.ground.name)
        put("grade", s.grade.name); put("glassKind", s.glassKind.name)
        put("glassHaze", s.glassHaze.toDouble()); put("glassShade", s.glassShade.toDouble())
        put("glassGloss", s.glassGloss.toDouble()); put("glassEdge", s.glassEdge.toDouble())
        put("glassCorner", s.glassCorner.toDouble()); put("glassFocal", s.glassFocal.toDouble())
        put("glassBokeh", s.glassBokeh.toDouble()); put("glassTint", s.glassTint)
        put("lightPinned", s.lightPinned); put("lightX", s.lightX.toDouble()); put("lightY", s.lightY.toDouble())
        put("lightSpread", s.lightSpread.toDouble()); put("lightDepth", s.lightDepth.toDouble())
        put("lightKey", s.lightKey.toDouble()); put("lightRim", s.lightRim.toDouble())
        put("lightPool", s.lightPool.toDouble()); put("lightTone", s.lightTone.toDouble())
        put("lightCast", s.lightCast.name); put("bloom", s.bloom.toDouble()); put("glints", s.glints.toDouble())
        put("flare", s.flare.toDouble()); put("grain", s.grain.toDouble()); put("vignette", s.vignette.toDouble())
        put("cardWidth", s.cardWidth.toDouble()); put("cardRoll", s.cardRoll.toDouble())
        put("cardYaw", s.cardYaw.toDouble()); put("cardPitch", s.cardPitch.toDouble())
        put("cardFloat", s.cardFloat.toDouble()); put("cardX", s.cardX.toDouble()); put("cardY", s.cardY.toDouble())
        put("cardOverPerson", s.cardOverPerson); put("cardMoment", s.cardMoment.toDouble())
        put("videoEnhance", s.videoEnhance.name)
        put("video", s.video?.let { v ->
            JSONObject().apply {
                put("uri", v.uri); put("durationMs", v.durationMs); put("width", v.width)
                put("height", v.height); put("hasAudio", v.hasAudio); put("startMs", v.startMs)
            }
        } ?: JSONObject.NULL)
        put("photo", s.photo?.let { p ->
            JSONObject().apply {
                put("key", p.key); put("cutoutKey", p.cutoutKey ?: JSONObject.NULL); put("cutout", p.cutout)
                put("zoom", p.zoom.toDouble()); put("shiftX", p.shiftX.toDouble()); put("shiftY", p.shiftY.toDouble())
                put("rotate", p.rotate.toDouble()); put("blur", p.blur.toDouble()); put("darken", p.darken.toDouble())
                put("mirror", p.mirror); put("fill", p.fill)
            }
        } ?: JSONObject.NULL)
        put("texts", JSONArray().apply {
            s.texts.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id); put("text", t.text); put("style", t.style.name); put("color", t.color)
                    put("x", t.x.toDouble()); put("y", t.y.toDouble()); put("size", t.size.toDouble()); put("angle", t.angle.toDouble())
                })
            }
        })
        put("stickers", JSONArray().apply {
            s.stickers.forEach { st ->
                put(JSONObject().apply {
                    put("id", st.id); put("kind", st.kind ?: JSONObject.NULL); put("imageId", st.imageId ?: JSONObject.NULL)
                    put("libraryId", st.libraryId ?: JSONObject.NULL); put("x", st.x.toDouble()); put("y", st.y.toDouble())
                    put("scale", st.scale.toDouble()); put("angle", st.angle.toDouble())
                })
            }
        })
    }

    private fun decodeStyle(o: JSONObject): PosterStyle {
        val video = o.optJSONObject("video")?.let { v ->
            PosterVideo(
                uri = v.optString("uri"), durationMs = v.optLong("durationMs"), width = v.optInt("width"),
                height = v.optInt("height"), hasAudio = v.optBoolean("hasAudio"), startMs = v.optLong("startMs"),
            )
        }
        val photo = o.optJSONObject("photo")?.let { p ->
            PosterPhoto(
                key = p.optInt("key"), cutoutKey = if (p.isNull("cutoutKey")) null else p.optInt("cutoutKey"),
                cutout = p.optBoolean("cutout"), zoom = p.optDouble("zoom", 1.0).toFloat(),
                shiftX = p.optDouble("shiftX", 0.0).toFloat(), shiftY = p.optDouble("shiftY", 0.0).toFloat(),
                rotate = p.optDouble("rotate", 0.0).toFloat(), blur = p.optDouble("blur", 0.0).toFloat(),
                darken = p.optDouble("darken", 0.0).toFloat(), mirror = p.optBoolean("mirror"), fill = p.optBoolean("fill", true),
            )
        }
        val texts = o.optJSONArray("texts")?.let { arr ->
            List(arr.length()) { i ->
                val t = arr.getJSONObject(i)
                PosterText(t.optInt("id"), t.optString("text"), e(t.optString("style"), PosterTextStyle.CLEAN),
                    t.optInt("color", AColor.WHITE), t.optDouble("x", .5).toFloat(), t.optDouble("y", .86).toFloat(),
                    t.optDouble("size", 48.0).toFloat(), t.optDouble("angle", 0.0).toFloat())
            }
        }.orEmpty()
        val stickers = o.optJSONArray("stickers")?.let { arr ->
            List(arr.length()) { i ->
                val s = arr.getJSONObject(i)
                PosterSticker(s.optInt("id"), if (s.isNull("kind")) null else s.optString("kind"),
                    if (s.isNull("imageId")) null else s.optInt("imageId"),
                    if (s.isNull("libraryId")) null else s.optString("libraryId"),
                    s.optDouble("x", .82).toFloat(), s.optDouble("y", .16).toFloat(),
                    s.optDouble("scale", 1.0).toFloat(), s.optDouble("angle", 0.0).toFloat())
            }
        }.orEmpty()
        return PosterStyle(
            format = e(o.optString("format"), PosterFormat.STORY),
            layout = e(o.optString("layout"), PosterLayout.HERO),
            ground = e(o.optString("ground"), PosterGround.AUTO),
            grade = e(o.optString("grade"), PosterGrade.NATURAL),
            glassKind = e(o.optString("glassKind"), PosterGlassKind.CRYSTAL),
            glassHaze = o.optDouble("glassHaze", .35).toFloat(), glassShade = o.optDouble("glassShade", .35).toFloat(),
            glassGloss = o.optDouble("glassGloss", .5).toFloat(), glassEdge = o.optDouble("glassEdge", .4).toFloat(),
            glassCorner = o.optDouble("glassCorner", 26.0).toFloat(), glassFocal = o.optDouble("glassFocal", .5).toFloat(),
            glassBokeh = o.optDouble("glassBokeh", .3).toFloat(), glassTint = o.optBoolean("glassTint", true),
            lightPinned = o.optBoolean("lightPinned", false), lightX = o.optDouble("lightX", .35).toFloat(),
            lightY = o.optDouble("lightY", .12).toFloat(), lightSpread = o.optDouble("lightSpread", .5).toFloat(),
            lightDepth = o.optDouble("lightDepth", .5).toFloat(), lightKey = o.optDouble("lightKey", .55).toFloat(),
            lightRim = o.optDouble("lightRim", .35).toFloat(), lightPool = o.optDouble("lightPool", .35).toFloat(),
            lightTone = o.optDouble("lightTone", .5).toFloat(), lightCast = e(o.optString("lightCast"), PosterCast.COVER),
            bloom = o.optDouble("bloom", 0.0).toFloat(), glints = o.optDouble("glints", 0.0).toFloat(),
            flare = o.optDouble("flare", 0.0).toFloat(), grain = o.optDouble("grain", .15).toFloat(),
            vignette = o.optDouble("vignette", .4).toFloat(), cardWidth = o.optDouble("cardWidth", .72).toFloat(),
            cardRoll = o.optDouble("cardRoll", 0.0).toFloat(), cardYaw = o.optDouble("cardYaw", 0.0).toFloat(),
            cardPitch = o.optDouble("cardPitch", 0.0).toFloat(), cardFloat = o.optDouble("cardFloat", 0.0).toFloat(),
            cardX = o.optDouble("cardX", 0.0).toFloat(), cardY = o.optDouble("cardY", 0.0).toFloat(),
            cardOverPerson = o.optBoolean("cardOverPerson", true), cardMoment = o.optDouble("cardMoment", 0.0).toFloat(),
            photo = photo, video = video,
            videoEnhance = e(o.optString("videoEnhance"), com.utako.app.ui.share.enhance.EnhanceLevel.OFF),
            texts = texts, stickers = stickers,
        )
    }
}
