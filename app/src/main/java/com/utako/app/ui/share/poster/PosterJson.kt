package com.utako.app.ui.share.poster

import com.utako.app.ui.share.poster.cutout.CutQuality
import com.utako.app.ui.share.poster.cutout.VideoCutMeta
import com.utako.app.ui.share.poster.enhance.EnhanceLevel
import org.json.JSONArray
import org.json.JSONObject

/** Session JSON for the poster document and the video cut-out description (no extra serialization dependency). */
object PosterJson {
    private fun <T : Enum<T>> enum(o: JSONObject, key: String, values: Array<T>, def: T): T =
        runCatching { values.first { it.name == o.optString(key, def.name) } }.getOrDefault(def)

    fun docToJson(d: PosterDoc): String = JSONObject().apply {
        put("shape", d.shape.name)
        put("songs", JSONArray().apply {
            d.songs.forEach { s -> put(JSONObject().apply {
                put("id", s.id); put("title", s.title); put("artist", s.artist)
                s.coverUrl?.let { put("coverUrl", it) }
                s.durationSec?.let { put("durationSec", it) }
            }) }
        })
        put("cards", JSONArray().apply {
            d.cards.forEach { c -> put(JSONObject().apply {
                put("x", c.x.toDouble()); put("y", c.y.toDouble()); put("scale", c.scale.toDouble())
                put("turn", c.turn.toDouble()); put("tiltSide", c.tiltSide.toDouble()); put("tiltForward", c.tiltForward.toDouble())
                put("lift", c.lift.toDouble()); put("moved", c.moved)
            }) }
        })
        put("arrangement", d.arrangement.name)
        put("glass", JSONObject().apply {
            val g = d.glass
            put("perspective", g.perspective.toDouble()); put("thickness", g.thickness.toDouble()); put("frost", g.frost.toDouble())
            put("opacity", g.opacity.toDouble()); put("corners", g.corners.toDouble()); put("reflection", g.reflection.toDouble())
            put("depthOfField", g.depthOfField.toDouble()); put("shadowStrength", g.shadowStrength.toDouble()); put("shadowBlur", g.shadowBlur.toDouble())
            put("shadowDistance", g.shadowDistance.toDouble()); put("shadowDirection", g.shadowDirection.toDouble())
            put("shadowTone", g.shadowTone.name); put("directionTouched", g.directionTouched)
        })
        put("background", d.background.name)
        put("vignette", d.vignette.toDouble())
        put("photo", JSONObject().apply {
            val p = d.photo
            put("zoom", p.zoom.toDouble()); put("panX", p.panX.toDouble()); put("panY", p.panY.toDouble())
            put("rotation", p.rotation); put("mirror", p.mirror); put("dim", p.dim.toDouble()); put("blur", p.blur.toDouble())
            put("cardLight", p.cardLight.toDouble()); put("lightColor", p.lightColor.name); put("moves", p.moves); put("enhance", p.enhance.name)
        })
        put("look", JSONObject().apply {
            val l = d.look
            put("grade", l.grade.name); put("glow", l.glow.toDouble()); put("keyLight", l.keyLight.toDouble())
            put("streak", l.streak.toDouble()); put("sparkle", l.sparkle.toDouble()); put("grain", l.grain.toDouble()); put("rim", l.rim.toDouble())
        })
        put("stickers", JSONArray().apply {
            d.stickers.forEach { s -> put(JSONObject().apply {
                put("uid", s.uid); put("kind", s.kind.name); s.userId?.let { put("userId", it) }
                put("x", s.x.toDouble()); put("y", s.y.toDouble()); put("size", s.size.toDouble())
                put("turn", s.turn.toDouble()); put("mirror", s.mirror)
            }) }
        })
        put("texts", JSONArray().apply {
            d.texts.forEach { t -> put(JSONObject().apply {
                put("uid", t.uid); put("text", t.text); put("style", t.style.name); put("color", t.color)
                put("x", t.x.toDouble()); put("y", t.y.toDouble()); put("size", t.size.toDouble()); put("turn", t.turn.toDouble())
            }) }
        })
        put("format", d.format.name)
        put("jpegQuality", d.jpegQuality)
        d.video?.let { v -> put("video", JSONObject().apply {
            put("uri", v.uri); put("durationMs", v.durationMs); put("width", v.width); put("height", v.height)
            put("hasAudio", v.hasAudio); put("startMs", v.startMs)
        }) }
        put("motion", JSONObject().apply {
            val m = d.motion
            put("output", m.output.name); put("lengthSec", m.lengthSec); put("sound", m.sound.name)
            put("songIndex", m.songIndex); put("songStartMs", m.songStartMs)
        })
    }.toString()

    fun docFromJson(text: String): PosterDoc? = runCatching {
        val o = JSONObject(text)
        PosterDoc(
            shape = enum(o, "shape", PosterShape.entries.toTypedArray(), PosterShape.R9x16),
            songs = o.optJSONArray("songs")?.let { a -> List(a.length()) { i -> a.getJSONObject(i).let { s ->
                PosterSong(s.optString("id"), s.optString("title"), s.optString("artist"),
                    if (s.has("coverUrl") && !s.isNull("coverUrl")) s.optString("coverUrl") else null,
                    if (s.has("durationSec") && !s.isNull("durationSec")) s.optInt("durationSec") else null)
            } } }.orEmpty(),
            cards = o.optJSONArray("cards")?.let { a -> List(a.length()) { i -> a.getJSONObject(i).let { c ->
                CardState(c.optDouble("x", 0.0).toFloat(), c.optDouble("y", 0.0).toFloat(), c.optDouble("scale", 1.0).toFloat(),
                    c.optDouble("turn", 0.0).toFloat(), c.optDouble("tiltSide", 0.0).toFloat(), c.optDouble("tiltForward", 0.0).toFloat(),
                    c.optDouble("lift", 0.5).toFloat(), c.optBoolean("moved", false))
            } } }.orEmpty(),
            arrangement = enum(o, "arrangement", Arrangement.entries.toTypedArray(), Arrangement.ORBIT),
            glass = o.optJSONObject("glass")?.let { g -> GlassStyle(
                g.optDouble("perspective", 0.5).toFloat(), g.optDouble("thickness", 0.4).toFloat(), g.optDouble("frost", 0.6).toFloat(),
                g.optDouble("opacity", 0.85).toFloat(), g.optDouble("corners", 0.5).toFloat(), g.optDouble("reflection", 0.5).toFloat(),
                g.optDouble("depthOfField", 0.25).toFloat(), g.optDouble("shadowStrength", 0.6).toFloat(), g.optDouble("shadowBlur", 0.5).toFloat(),
                g.optDouble("shadowDistance", 0.5).toFloat(), g.optDouble("shadowDirection", 115.0).toFloat(),
                enum(g, "shadowTone", ShadowTone.entries.toTypedArray(), ShadowTone.NEUTRAL), g.optBoolean("directionTouched", false),
            ) } ?: GlassStyle(),
            background = enum(o, "background", Background.entries.toTypedArray(), Background.ORIGINAL),
            vignette = o.optDouble("vignette", 0.5).toFloat(),
            photo = o.optJSONObject("photo")?.let { p -> PhotoState(
                p.optDouble("zoom", 1.0).toFloat(), p.optDouble("panX", 0.0).toFloat(), p.optDouble("panY", 0.0).toFloat(),
                p.optInt("rotation", 0), p.optBoolean("mirror", false), p.optDouble("dim", 0.12).toFloat(),
                p.optDouble("blur", 0.0).toFloat(), p.optDouble("cardLight", 0.35).toFloat(),
                enum(p, "lightColor", LightColor.entries.toTypedArray(), LightColor.AUTO), p.optBoolean("moves", true),
                enum(p, "enhance", EnhanceLevel.entries.toTypedArray(), EnhanceLevel.OFF),
            ) } ?: PhotoState(),
            look = o.optJSONObject("look")?.let { l -> Look(
                enum(l, "grade", Grade.entries.toTypedArray(), Grade.ORIGINAL),
                l.optDouble("glow", 0.15).toFloat(), l.optDouble("keyLight", 0.3).toFloat(), l.optDouble("streak", 0.0).toFloat(),
                l.optDouble("sparkle", 0.45).toFloat(), l.optDouble("grain", 0.0).toFloat(), l.optDouble("rim", 0.5).toFloat(),
            ) } ?: Look(),
            stickers = o.optJSONArray("stickers")?.let { a -> List(a.length()) { i -> a.getJSONObject(i).let { s ->
                StickerItem(s.optString("uid"), enum(s, "kind", StickerKind.entries.toTypedArray(), StickerKind.BIRD),
                    if (s.has("userId") && !s.isNull("userId")) s.optString("userId") else null,
                    s.optDouble("x", 0.0).toFloat(), s.optDouble("y", 0.0).toFloat(), s.optDouble("size", 1.0).toFloat(),
                    s.optDouble("turn", 0.0).toFloat(), s.optBoolean("mirror", false))
            } } }.orEmpty(),
            texts = o.optJSONArray("texts")?.let { a -> List(a.length()) { i -> a.getJSONObject(i).let { t ->
                TextItem(t.optString("uid"), t.optString("text"), enum(t, "style", TextStyle.entries.toTypedArray(), TextStyle.CLEAN),
                    t.optInt("color", -1), t.optDouble("x", 0.0).toFloat(), t.optDouble("y", 0.0).toFloat(),
                    t.optDouble("size", 1.0).toFloat(), t.optDouble("turn", 0.0).toFloat())
            } } }.orEmpty(),
            format = enum(o, "format", ExportFormat.entries.toTypedArray(), ExportFormat.PNG),
            jpegQuality = o.optInt("jpegQuality", 92),
            video = o.optJSONObject("video")?.let { v -> PosterVideo(
                v.optString("uri"), v.optLong("durationMs"), v.optInt("width"), v.optInt("height"),
                v.optBoolean("hasAudio"), v.optLong("startMs", 0),
            ) },
            motion = o.optJSONObject("motion")?.let { m -> MotionChoice(
                enum(m, "output", MotionOutput.entries.toTypedArray(), MotionOutput.VIDEO),
                m.optInt("lengthSec", 10), enum(m, "sound", PosterSound.entries.toTypedArray(), PosterSound.SONG),
                m.optInt("songIndex", 0), m.optLong("songStartMs", -1),
            ) } ?: MotionChoice(),
        )
    }.getOrNull()

    fun metaToJson(m: VideoCutMeta): String = JSONObject().apply {
        put("version", m.version); put("uri", m.uri); put("startMs", m.startMs); put("lengthMs", m.lengthMs)
        put("fadeMs", m.fadeMs); put("frames", m.frames); put("maskW", m.maskW); put("maskH", m.maskH)
        put("previewW", m.previewW); put("previewH", m.previewH); put("videoW", m.videoW); put("videoH", m.videoH)
        put("quality", m.quality.name)
    }.toString()

    fun metaFromJson(text: String): VideoCutMeta? = runCatching {
        val o = JSONObject(text)
        val q = runCatching { CutQuality.valueOf(o.optString("quality", "FAST")) }.getOrDefault(CutQuality.FAST)
        VideoCutMeta(
            o.optInt("version", VideoCutMeta.VERSION), o.optString("uri"), o.optLong("startMs"), o.optLong("lengthMs"),
            o.optLong("fadeMs"), o.optInt("frames"), o.optInt("maskW"), o.optInt("maskH"), o.optInt("previewW"),
            o.optInt("previewH"), o.optInt("videoW"), o.optInt("videoH"), q,
        )
    }.getOrNull()
}
