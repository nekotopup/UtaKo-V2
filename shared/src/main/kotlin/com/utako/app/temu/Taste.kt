package com.utako.app.temu

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

/** One song of a member's taste. [w] 1..1000, [d] seconds, [l] language code, [k] kind code, [e] energy 0..100. */
data class TasteSong(
    val id: String,
    val t: String = "",
    val a: List<String> = emptyList(),
    val d: Int? = null,
    val th: String? = null,
    val w: Int = 1,
    val l: String? = null,
    val k: String? = null,
    val e: Int? = null,
    val r: Boolean = false,
)

/** A related artist from the phone's artist map, [w] 1..100. */
data class TasteLink(val n: String, val w: Int = 1)

/** One artist of a member's taste, [w] 1..1000, [nb] at most 8 related artists. */
data class TasteArtist(val n: String, val w: Int = 1, val nb: List<TasteLink> = emptyList())

/** What a member shares: best songs and artists of the last 180 days and the language shares. */
data class TasteSnapshot(
    val v: Int = 1,
    val at: Long = 0L,
    val songs: List<TasteSong> = emptyList(),
    val artists: List<TasteArtist> = emptyList(),
    val langs: Map<String, Float> = emptyMap(),
)

object Codes {
    fun langCode(l: Lang): String =
        when (l) {
            Lang.JAVANESE -> "jv"
            Lang.SUNDANESE -> "su"
            Lang.INDONESIAN -> "id"
            Lang.ENGLISH -> "en"
            Lang.KOREAN -> "ko"
            Lang.JAPANESE -> "ja"
            Lang.CHINESE -> "zh"
            Lang.ARABIC -> "ar"
            Lang.HINDI -> "hi"
            Lang.THAI -> "th"
            Lang.SPANISH -> "es"
        }

    fun kindCode(k: MoodText.Kind): String =
        when (k) {
            MoodText.Kind.SLOWED -> "slowed"
            MoodText.Kind.PARTY -> "party"
            MoodText.Kind.LIVELY -> "lively"
            MoodText.Kind.CALM -> "calm"
        }

    val LANGS: List<String> = Lang.entries.map(::langCode)

    val KINDS: List<String> = MoodText.Kind.entries.map(::kindCode)

    private val LANG_OF: Map<String, Lang> = Lang.entries.associateBy(::langCode)
    private val KIND_OF: Map<String, MoodText.Kind> = MoodText.Kind.entries.associateBy(::kindCode)

    fun lang(code: String?): Lang? = code?.let { LANG_OF[it.trim().lowercase()] }

    fun kind(code: String?): MoodText.Kind? = code?.let { KIND_OF[it.trim().lowercase()] }
}

object TasteJson {
    const val MAX_SONGS = 150
    const val MAX_ARTISTS = 60
    const val MAX_LINKS = 8
    const val MAX_ID = 32
    const val MAX_TITLE = 200
    const val MAX_NAME = 100
    const val MAX_SONG_ARTISTS = 3
    const val MAX_THUMB = 500
    const val MAX_DURATION = 86_400
    const val MAX_BYTES = 64 * 1024

    fun write(s: TasteSnapshot): String {
        val o = JSONObject()
        o.put("v", s.v)
        o.put("at", s.at)
        val songs = JSONArray()
        for (x in s.songs) songs.put(songToJson(x))
        o.put("songs", songs)
        val artists = JSONArray()
        for (x in s.artists) artists.put(artistToJson(x))
        o.put("artists", artists)
        val langs = JSONObject()
        for ((k, v) in s.langs) langs.put(k, v.toDouble())
        o.put("langs", langs)
        return o.toString()
    }

    private fun songToJson(x: TasteSong): JSONObject {
        val o = JSONObject()
        o.put("id", x.id)
        o.put("t", x.t)
        val a = JSONArray()
        for (n in x.a) a.put(n)
        o.put("a", a)
        if (x.d != null) o.put("d", x.d)
        if (x.th != null) o.put("th", x.th)
        o.put("w", x.w)
        if (x.l != null) o.put("l", x.l)
        if (x.k != null) o.put("k", x.k)
        if (x.e != null) o.put("e", x.e)
        o.put("r", x.r)
        return o
    }

    private fun artistToJson(x: TasteArtist): JSONObject {
        val o = JSONObject()
        o.put("n", x.n)
        o.put("w", x.w)
        val nb = JSONArray()
        for (l in x.nb) {
            val lo = JSONObject()
            lo.put("n", l.n)
            lo.put("w", l.w)
            nb.put(lo)
        }
        o.put("nb", nb)
        return o
    }

    fun read(text: String): TasteSnapshot? = runCatching { tidy(parseSnapshot(JSONObject(text))) }.getOrNull()

    fun readElement(e: Any?): TasteSnapshot? = runCatching { tidy(parseSnapshot(e as JSONObject)) }.getOrNull()

    private fun parseSnapshot(o: JSONObject): TasteSnapshot {
        val songs = mutableListOf<TasteSong>()
        val arr = o.optJSONArray("songs") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val x = arr.optJSONObject(i) ?: continue
            val aList = mutableListOf<String>()
            val aArr = x.optJSONArray("a") ?: JSONArray()
            for (j in 0 until aArr.length()) aList += aArr.optString(j)
            songs += TasteSong(
                id = x.optString("id"),
                t = x.optString("t", ""),
                a = aList,
                d = if (x.has("d")) x.optInt("d") else null,
                th = if (x.has("th")) x.optString("th") else null,
                w = x.optInt("w", 1),
                l = if (x.has("l")) x.optString("l") else null,
                k = if (x.has("k")) x.optString("k") else null,
                e = if (x.has("e")) x.optInt("e") else null,
                r = x.optBoolean("r", false),
            )
        }
        val artists = mutableListOf<TasteArtist>()
        val artArr = o.optJSONArray("artists") ?: JSONArray()
        for (i in 0 until artArr.length()) {
            val x = artArr.optJSONObject(i) ?: continue
            val nb = mutableListOf<TasteLink>()
            val nbArr = x.optJSONArray("nb") ?: JSONArray()
            for (j in 0 until nbArr.length()) {
                val l = nbArr.optJSONObject(j) ?: continue
                nb += TasteLink(l.optString("n"), l.optInt("w", 1))
            }
            artists += TasteArtist(x.optString("n"), x.optInt("w", 1), nb)
        }
        val langs = LinkedHashMap<String, Float>()
        val langObj = o.optJSONObject("langs") ?: JSONObject()
        val keys = langObj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            langs[k] = langObj.optDouble(k, 0.0).toFloat()
        }
        return TasteSnapshot(
            v = o.optInt("v", 1),
            at = o.optLong("at", 0L),
            songs = songs,
            artists = artists,
            langs = langs,
        )
    }

    fun tidy(s: TasteSnapshot): TasteSnapshot {
        val ids = HashSet<String>()
        val songs = ArrayList<TasteSong>(minOf(s.songs.size, MAX_SONGS))
        for (x in s.songs) {
            if (songs.size >= MAX_SONGS) break
            val id = x.id.trim()
            if (!validId(id) || !ids.add(id)) continue
            songs +=
                TasteSong(
                    id = id,
                    t = text(x.t, MAX_TITLE),
                    a = names(x.a, MAX_SONG_ARTISTS),
                    d = x.d?.takeIf { it in 1..MAX_DURATION },
                    th = thumb(x.th),
                    w = x.w.coerceIn(1, 1000),
                    l = Codes.lang(x.l)?.let(Codes::langCode),
                    k = Codes.kind(x.k)?.let(Codes::kindCode),
                    e = x.e?.coerceIn(0, 100),
                    r = x.r,
                )
        }
        val keys = HashSet<String>()
        val artists = ArrayList<TasteArtist>(minOf(s.artists.size, MAX_ARTISTS))
        for (x in s.artists) {
            if (artists.size >= MAX_ARTISTS) break
            val n = text(x.n, MAX_NAME)
            val k = ArtistGraph.key(n)
            if (k.isEmpty() || !keys.add(k)) continue
            val linkKeys = HashSet<String>().apply { add(k) }
            val nb = ArrayList<TasteLink>(minOf(x.nb.size, MAX_LINKS))
            for (l in x.nb) {
                if (nb.size >= MAX_LINKS) break
                val ln = text(l.n, MAX_NAME)
                val lk = ArtistGraph.key(ln)
                if (lk.isEmpty() || !linkKeys.add(lk)) continue
                nb += TasteLink(ln, l.w.coerceIn(1, 100))
            }
            artists += TasteArtist(n, x.w.coerceIn(1, 1000), nb)
        }
        val langs = LinkedHashMap<String, Float>()
        val given = HashMap<String, Float>()
        for ((c, v) in s.langs) {
            val code = Codes.lang(c)?.let(Codes::langCode) ?: continue
            if (!v.isFinite()) continue
            given[code] = maxOf(given[code] ?: 0f, v.coerceIn(0f, 1f))
        }
        for (c in Codes.LANGS) given[c]?.let { if (it > 0f) langs[c] = it }
        return TasteSnapshot(v = s.v, at = s.at, songs = songs, artists = artists, langs = langs)
    }

    internal fun validId(id: String): Boolean =
        id.isNotEmpty() && id.length <= MAX_ID && id.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' || it == '-' }

    internal fun text(s: String, max: Int): String {
        var t = s
        if (t.any { it.isISOControl() }) t = String(CharArray(t.length) { if (t[it].isISOControl()) ' ' else t[it] })
        t = t.trim()
        if (t.length <= max) return t
        var end = max
        if (Character.isHighSurrogate(t[end - 1])) end--
        return t.substring(0, end).trimEnd()
    }

    private fun names(list: List<String>, max: Int): List<String> {
        val out = ArrayList<String>(minOf(list.size, max))
        val keys = HashSet<String>()
        for (raw in list) {
            if (out.size >= max) break
            val n = text(raw, MAX_NAME)
            val k = ArtistGraph.key(n)
            if (k.isNotEmpty() && keys.add(k)) out += n
        }
        return out
    }

    private fun thumb(th: String?): String? {
        val t = th?.trim() ?: return null
        if (t.length > MAX_THUMB || !t.startsWith("https://", ignoreCase = true) || t.length <= 8) return null
        return if (t.any { it.isWhitespace() || it.isISOControl() }) null else t
    }
}

class TastePlay(
    val id: String,
    val title: String,
    val artists: List<String>,
    val durationSec: Int?,
    val thumbnail: String?,
    val recentMs: Long,
    val olderMs: Long,
    val liked: Boolean,
    val energy: Float?,
)

object TasteBuilder {
    const val OLDER = 0.35
    const val LIKED = 1.25
    const val LIKED_EXTRA_MS = 180_000.0
    const val MIN_MS = 30_000L
    const val LATER_ARTIST = 0.4

    fun score(p: TastePlay): Double {
        val base = p.recentMs.coerceAtLeast(0L) + OLDER * p.olderMs.coerceAtLeast(0L)
        return if (p.liked) base * LIKED + LIKED_EXTRA_MS else base
    }

    fun build(plays: List<TastePlay>, graph: ArtistGraph?, now: Long): TasteSnapshot {
        val merged = sortedMapOf<String, TastePlay>()
        for (p in plays) {
            val id = p.id.trim()
            if (!TasteJson.validId(id)) continue
            val old = merged[id]
            merged[id] =
                if (old == null) {
                    p
                } else {
                    TastePlay(
                        id, old.title.ifBlank { p.title }, old.artists.ifEmpty { p.artists }, old.durationSec ?: p.durationSec,
                        old.thumbnail ?: p.thumbnail, old.recentMs + p.recentMs, old.olderMs + p.olderMs, old.liked || p.liked,
                        old.energy ?: p.energy,
                    )
                }
        }
        val kept =
            merged.entries
                .filter { (_, p) -> p.recentMs.coerceAtLeast(0L) + p.olderMs.coerceAtLeast(0L) >= MIN_MS }
                .map { (id, p) -> Scored(id, p, score(p)) }
                .sortedWith(compareByDescending<Scored> { it.score }.thenBy { it.id })
        val best = kept.firstOrNull()?.score ?: return TasteSnapshot(at = now)
        if (best <= 0.0) return TasteSnapshot(at = now)
        val top = kept.take(TasteJson.MAX_SONGS)

        val artistScore = HashMap<String, Double>()
        val artistName = HashMap<String, String>()
        for (s in kept) {
            for ((i, name) in s.names.withIndex()) {
                val k = ArtistGraph.key(name)
                artistName.putIfAbsent(k, name)
                artistScore[k] = (artistScore[k] ?: 0.0) + if (i == 0) s.score else LATER_ARTIST * s.score
            }
        }
        val rankedArtists =
            artistScore.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key }).take(TasteJson.MAX_ARTISTS)
        val bestArtist = rankedArtists.firstOrNull()?.value ?: 1.0
        val artists =
            rankedArtists.map { (k, v) ->
                val name = artistName.getValue(k)
                val nb =
                    graph?.neighbours(name, TasteJson.MAX_LINKS).orEmpty().mapNotNull { (nk, r) ->
                        val w = (100f * r).roundToInt()
                        if (w < 1 || nk == k) null else TasteLink(artistName[nk] ?: nk, w.coerceAtMost(100))
                    }
                TasteArtist(name, (1000.0 * v / bestArtist).roundToInt().coerceIn(1, 1000), nb)
            }

        val shares = DoubleArray(Lang.entries.size)
        val songs =
            top.map { s ->
                val p = s.play
                val main = s.names.firstOrNull()
                val measured = p.energy?.takeIf { it.isFinite() }?.coerceIn(0f, 1f)
                val mix =
                    MixSong.of(
                        p.title, s.names, measured,
                        main?.let { graph?.langVotesOf(it) }.orEmpty(), main?.let { graph?.sceneVotesOf(it) }.orEmpty(),
                    )
                val lang = mix.lang
                if (mix.lang != null) {
                    shares[mix.lang.ordinal] += s.score
                }
                val energy = measured ?: MoodText.guess(p.title, main)
                TasteSong(
                    id = s.id,
                    t = TasteJson.text(p.title, TasteJson.MAX_TITLE),
                    a = s.names,
                    d = p.durationSec?.takeIf { it in 1..TasteJson.MAX_DURATION },
                    th = p.thumbnail?.trim()?.takeIf { it.length in 9..TasteJson.MAX_THUMB && it.startsWith("https://", true) && it.none(Char::isWhitespace) },
                    w = (1000.0 * s.score / best).roundToInt().coerceIn(1, 1000),
                    l = lang?.let(Codes::langCode),
                    k = mix.kind?.let(Codes::kindCode),
                    e = energy?.let { (it * 100f).roundToInt().coerceIn(0, 100) },
                    r = mix.religious,
                )
            }
        val total = shares.sum()
        val langs = LinkedHashMap<String, Float>()
        if (total > 0) {
            for (l in Lang.entries) {
                val v = shares[l.ordinal] / total
                if (v >= 0.005) langs[Codes.langCode(l)] = (Math.round(v * 1000.0) / 1000.0).toFloat()
            }
        }
        return fit(TasteSnapshot(v = 1, at = now, songs = songs, artists = artists, langs = langs))
    }

    private class Scored(val id: String, val play: TastePlay, val score: Double) {
        val names: List<String> =
            play.artists.map { TasteJson.text(it, TasteJson.MAX_NAME) }.filter { ArtistGraph.key(it).isNotEmpty() }
                .distinctBy(ArtistGraph::key).take(TasteJson.MAX_SONG_ARTISTS)
    }

    private fun bytes(s: TasteSnapshot): Int = TasteJson.write(s).toByteArray(Charsets.UTF_8).size

    private fun fit(s: TasteSnapshot): TasteSnapshot {
        val limit = TasteJson.MAX_BYTES - 1024
        var cur = s
        var size = bytes(cur)
        if (size > limit && cur.songs.size > 20) {
            var lo = 20
            var hi = cur.songs.size - 1
            while (lo < hi) {
                val mid = (lo + hi + 1) / 2
                if (bytes(cur.copy(songs = s.songs.take(mid))) <= limit) lo = mid else hi = mid - 1
            }
            cur = cur.copy(songs = s.songs.take(lo))
            size = bytes(cur)
        }
        if (size > limit) {
            cur = cur.copy(artists = cur.artists.map { it.copy(nb = it.nb.take(3)) })
            size = bytes(cur)
        }
        while (size > limit && cur.artists.size > 10) {
            cur = cur.copy(artists = cur.artists.dropLast(5))
            size = bytes(cur)
        }
        while (size > limit && cur.songs.isNotEmpty()) {
            cur = cur.copy(songs = cur.songs.dropLast(1))
            size = bytes(cur)
        }
        return cur
    }
}
