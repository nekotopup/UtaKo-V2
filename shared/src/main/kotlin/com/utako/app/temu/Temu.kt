package com.utako.app.temu

import java.time.Instant
import java.time.ZoneId
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * Titik Temu: the match percentage and the shared daily mix. Same input = same output on every phone: members sorted by id,
 * only Random(seed), Locale.ROOT lower case, StrictMath for exp and pow.
 */

/** A member with their snapshot ([taste] null: not uploaded yet). */
class TemuMember(val id: String, val name: String, val taste: TasteSnapshot?)

/** A song of the mix and the members it comes from (ids, sorted). */
class TemuSong(val song: TasteSong, val from: List<String>)

/** The day's mix. [match] 0..100 (null with fewer than two tastes), [bridge] the song that connects the members, [enough] at least 10 songs. */
class TemuResult(val songs: List<TemuSong>, val match: Int?, val bridge: TasteSong?, val enough: Boolean)

object TemuMatch {
    const val ARTIST = 0.33
    const val LANGUAGE = 0.52
    const val ENERGY = 0.15
    const val SHARED = 2.0

    const val RELATED = 0.5
    const val UNKNOWN_LANGUAGE = 0.5
    const val UNKNOWN_ENERGY = 0.6

    /** How well two tastes match, 0..100. */
    fun score(a: TasteSnapshot, b: TasteSnapshot): Int {
        val keys = KeyCache()
        return scoreOf(Profile(a, keys), Profile(b, keys))
    }

    /** The group's match: the rounded mean of all pairs; null with fewer than two tastes. */
    fun group(tastes: List<TasteSnapshot>): Int? {
        if (tastes.size < 2) return null
        val keys = KeyCache()
        return groupOf(tastes.map { Profile(it, keys) })
    }

    /** The parts of a pair's match (for the calibration notes and tests), each 0..1. */
    class Parts(val artists: Double, val languages: Double, val energy: Double, val shared: Double, val score: Int)

    /** [score] with its parts. */
    fun parts(a: TasteSnapshot, b: TasteSnapshot): Parts {
        val keys = KeyCache()
        return partsOf(Profile(a, keys), Profile(b, keys))
    }

    internal fun groupOf(ps: List<Profile>): Int? {
        if (ps.size < 2) return null
        val work = Work(Index.of(ps))
        var sum = 0L
        var n = 0
        for (i in ps.indices) for (j in i + 1 until ps.size) {
            sum += partsOf(ps[i], ps[j], work).score
            n++
        }
        return Math.round(sum.toDouble() / n).toInt()
    }

    internal fun scoreOf(a: Profile, b: Profile): Int = partsOf(a, b, null).score

    private class Work(val index: Index) {
        val stamp = Stamp(index.size)
        val mark = DoubleArray(index.size)
    }

    private fun partsOf(a: Profile, b: Profile, shared: Work? = null): Parts {
        if (a.empty || b.empty) return Parts(0.0, 0.0, 0.0, 0.0, 0)
        val work = shared ?: Work(Index.of(listOf(a, b)))
        val links = Links(work.index, listOf(a, b))
        val art = (cover(links, a, b, work) + cover(links, b, a, work)) / 2
        val lang = if (a.langs != null && b.langs != null) LangKernel.similarity(a.langs, b.langs) else UNKNOWN_LANGUAGE
        val energy = if (a.energy != null && b.energy != null) EnergyBins.overlap(a.energy, b.energy) else UNKNOWN_ENERGY
        val songs = sharedSongs(a, b)
        val base = ARTIST * art + LANGUAGE * lang + ENERGY * energy
        val total = base + (1 - base) * (1 - StrictMath.exp(-SHARED * songs))
        return Parts(art, lang, energy, songs, Math.round(100 * total.coerceIn(0.0, 1.0)).toInt().coerceIn(0, 100))
    }

    private fun cover(links: Links, from: Profile, to: Profile, work: Work): Double {
        val mark = work.mark
        for (i in to.artistIdx) mark[i] = 1.0
        var s = 0.0
        for ((n, i) in from.artistIdx.withIndex()) {
            val best = if (mark[i] > 0.0) 1.0 else RELATED * links.best(i, mark, work.stamp)
            s += from.artistShare[n] * best
        }
        for (i in to.artistIdx) mark[i] = 0.0
        return s.coerceIn(0.0, 1.0)
    }

    private fun sharedSongs(a: Profile, b: Profile): Double {
        var s = 0.0
        var x = 0
        var y = 0
        val ra = a.recSorted
        val rb = b.recSorted
        while (x < ra.size && y < rb.size) {
            val c = ra[x].compareTo(rb[y])
            if (c < 0) {
                x++
            } else if (c > 0) {
                y++
            } else {
                s += minOf(a.recShare[x], b.recShare[y])
                x++
                y++
            }
        }
        return s.coerceIn(0.0, 1.0)
    }
}

object TemuMix {
    private val JAKARTA: ZoneId = ZoneId.of("Asia/Jakarta")

    const val SHARED_PART = 0.4
    const val PER_ARTIST = 3
    const val ROTATION = 0.35
    const val SHARED_ROTATION = 0.1
    const val FIT_FLOOR = 0.25
    const val OWN = 0.6

    fun day(now: Long): String = Instant.ofEpochMilli(now).atZone(JAKARTA).toLocalDate().toString()

    /** FNV-1a 64 of "$temuId|$day". */
    fun seed(temuId: String, day: String): Long {
        var h = -0x340d631b7bdddcdbL
        for (b in "$temuId|$day".toByteArray(Charsets.UTF_8)) {
            h = h xor (b.toLong() and 0xff)
            h *= 0x100000001b3L
        }
        return h
    }

    private class Rec(val key: String) {
        val holders = ArrayList<Int>(2)
        val weights = ArrayList<Int>(2)
        lateinit var song: TasteSong
        var songKeys: List<String> = emptyList()
        var minW = 0
        var noise = 0.0
    }

    private class Cand(val member: Int, val rec: Rec, val song: TasteSong, val keys: List<String>, val rank: Double)

    fun build(members: List<TemuMember>, seed: Long, size: Int = 50): TemuResult = build(members, seed, size, ROTATION)

    internal fun build(members: List<TemuMember>, seed: Long, size: Int, rotation: Double): TemuResult {
        val keys = KeyCache()
        val sorted =
            members.filter { it.taste != null }
                .sortedWith(compareBy<TemuMember> { it.id }.thenByDescending { it.taste!!.at }.thenByDescending { it.taste!!.songs.size })
        val ids = ArrayList<String>()
        val ps = ArrayList<Profile>()
        for (m in sorted) {
            if (ids.lastOrNull() == m.id) continue
            val p = Profile(m.taste!!, keys)
            if (p.empty) continue
            ids += m.id
            ps += p
        }
        val n = ps.size
        val match = TemuMatch.groupOf(ps)
        if (n == 0 || size <= 0) return TemuResult(emptyList(), match, null, false)

        val recs = HashMap<String, Rec>()
        val recList = ArrayList<Rec>()
        for ((m, p) in ps.withIndex()) {
            for (i in p.songs.indices) {
                val key = p.recs[i]
                val r = recs.getOrPut(key) { Rec(key).also { recList += it } }
                if (r.holders.lastOrNull() == m) continue
                val s = p.songs[i]
                if (r.holders.isEmpty() || s.w > r.song.w) {
                    r.song = s
                    r.songKeys = p.songKeys[i]
                }
                r.holders += m
                r.weights += s.w.coerceIn(1, 1000)
            }
        }
        for (r in recList) {
            r.minW = r.weights.minOrNull() ?: 0
            r.noise = 2 * Random(mix64(seed xor fnv64(r.key))).nextDouble() - 1
        }

        val links = Links(Index.of(ps), ps)
        val fit = Fit(links, ps)
        val rot = rotation * Math.sqrt(2.0 / maxOf(n, 2))
        val own = ArrayList<List<Cand>>(n)
        var bridgeAlone: Pair<Double, Cand>? = null
        for ((m, p) in ps.withIndex()) {
            val list = ArrayList<Cand>(p.songs.size)
            val seen = HashSet<String>()
            for (i in p.songs.indices) {
                val s = p.songs[i]
                val r = recs.getValue(p.recs[i])
                if (!seen.add(r.key)) continue
                var sum = 0.0
                var low = Math.sqrt(s.w.coerceIn(1, 1000) / 1000.0)
                var all = low
                for (o in 0 until n) {
                    if (o == m) continue
                    val f = if (o in r.holders) 1.0 else fit.to(m, i, o)
                    sum += f
                    low = minOf(low, f)
                    all += f
                }
                val fitOthers = if (n > 1) sum / (n - 1) else 1.0
                val rank = (FIT_FLOOR + (1 - FIT_FLOOR) * fitOthers) * StrictMath.pow(s.w.coerceIn(1, 1000) / 1000.0, OWN) * StrictMath.exp(rot * r.noise)
                val c = Cand(m, r, s, p.songKeys[i], rank)
                list += c
                if (n > 1 && r.holders.size == 1) {
                    val v = 0.7 * low + 0.3 * all / n
                    val b = bridgeAlone
                    if (b == null || v > b.first || v == b.first && r.key < b.second.rec.key) bridgeAlone = v to c
                }
            }
            list.sortWith(compareByDescending<Cand> { it.rank }.thenBy { it.rec.key })
            own += list
        }

        val shared = recList.filter { it.holders.size >= 2 }
        val bridgeRec: Rec? =
            if (n < 2) null
            else shared.minWithOrNull(compareByDescending<Rec> { it.holders.size }.thenByDescending { it.minW }.thenBy { it.key })
        val bridge: TasteSong? = bridgeRec?.song ?: bridgeAlone?.second?.song

        val out = ArrayList<Pair<Rec, TasteSong>>(size)
        val used = HashSet<String>()
        val perArtist = HashMap<String, Int>()
        fun take(r: Rec, s: TasteSong, k: List<String>): Boolean {
            if (out.size >= size || r.key in used) return false
            val main = k.firstOrNull()
            if (main != null && (perArtist[main] ?: 0) >= PER_ARTIST) return false
            used += r.key
            if (main != null) perArtist[main] = (perArtist[main] ?: 0) + 1
            out += r to s
            return true
        }
        val count = IntArray(n)
        if (bridgeRec != null) {
            take(bridgeRec, bridgeRec.song, bridgeRec.songKeys)
        } else {
            bridgeAlone?.second?.let { if (take(it.rec, it.song, it.keys)) count[it.member]++ }
        }
        val sharedRank = HashMap<Rec, Double>()
        for (r in shared) sharedRank[r] = Math.sqrt(r.holders.size.toDouble() / n) * Math.sqrt(r.minW / 1000.0) * StrictMath.exp(SHARED_ROTATION * r.noise)
        val sharedRanked = shared.sortedWith(compareByDescending<Rec> { sharedRank.getValue(it) }.thenBy { it.key })
        val sharedCap = Math.floor(size * SHARED_PART).toInt()
        for (r in sharedRanked) {
            if (out.size >= sharedCap) break
            take(r, r.song, r.songKeys)
        }
        val ptr = IntArray(n)
        val start = Math.floorMod(seed, n.toLong()).toInt()
        val turn = IntArray(n) { (start + it) % n }
        while (out.size < size) {
            var m = -1
            for (x in turn) if (ptr[x] < own[x].size && (m < 0 || count[x] < count[m])) m = x
            if (m < 0) break
            val q = own[m]
            while (ptr[m] < q.size) {
                val c = q[ptr[m]++]
                if (c.rec.holders.size >= 2) continue
                if (take(c.rec, c.song, c.keys)) {
                    count[m]++
                    break
                }
            }
        }
        for (r in sharedRanked) {
            if (out.size >= size) break
            take(r, r.song, r.songKeys)
        }

        val mixSongs = out.map { (_, s) -> mixSong(s) }
        val rel = Rel(links)
        val order = MixOrder.order(out.indices.toList(), { mixSongs[it] }, null, rel::of, Random(seed))
        val songs = order.map { i -> TemuSong(out[i].second, out[i].first.holders.map { ids[it] }) }
        return TemuResult(songs, match, bridge, songs.size >= 10)
    }

    private fun mixSong(s: TasteSong): MixSong {
        val lang = Codes.lang(s.l)
        val kind = Codes.kind(s.k)
        val vec = lang?.let { l -> FloatArray(Lang.entries.size).also { it[l.ordinal] = 1f } }
        val energy = energyOf(s)?.toFloat() ?: MixSong.ORDINARY
        return MixSong(s.a, lang, energy, kind, s.r, vec)
    }

    private class Fit(private val links: Links, private val ps: List<Profile>) {
        private val stamp = Stamp(links.size)
        private val marks = arrayOfNulls<DoubleArray>(ps.size)
        private val cache = arrayOfNulls<DoubleArray>(ps.size)

        private val songIdx = ps.map { p -> Array(p.songs.size) { s -> IntArray(p.songKeys[s].size) { links.of(p.songKeys[s][it]) } } }

        private fun mark(o: Int): DoubleArray =
            marks[o] ?: DoubleArray(links.size).also { m ->
                val p = ps[o]
                for ((n, i) in p.artistIdx.withIndex()) m[i] = 0.5 + 0.5 * Math.sqrt(p.artistLike.getValue(p.artistKeys[n]))
                marks[o] = m
            }

        private fun cover(i: Int, o: Int): Double {
            val c = cache[o] ?: DoubleArray(links.size) { -1.0 }.also { cache[o] = it }
            if (c[i] >= 0.0) return c[i]
            val m = mark(o)
            val v = maxOf(m[i], links.best(i, m, stamp))
            c[i] = v
            return v
        }

        fun to(m: Int, s: Int, o: Int): Double {
            val p = ps[o]
            val from = ps[m]
            var artist = 0.0
            val idx = songIdx[m][s]
            for ((t, i) in idx.withIndex()) {
                if (i < 0) continue
                artist = maxOf(artist, cover(i, o) * if (t == 0) 1.0 else 0.8)
            }
            val l = from.songLang[s]
            val aff = p.langAffinity
            val lang = if (l < 0 || aff == null || p.langBest <= 0.0) 0.5 else (aff[l] / p.langBest).coerceIn(0.0, 1.0)
            val e = from.songEnergy[s]
            val h = p.energy
            val energy = if (e.isNaN() || h == null || p.energyPeak <= 0.0) 0.5 else (EnergyBins.at(h, e) / p.energyPeak).coerceIn(0.0, 1.0)
            return 0.55 * artist + 0.30 * lang + 0.15 * energy
        }
    }

    private class Rel(private val links: Links) {
        private val cache = HashMap<Long, Float>()

        fun of(a: String, b: String): Float? {
            if (a == b) return 1f
            val i = links.of(a)
            val j = links.of(b)
            if (i < 0 || j < 0) return null
            val key = if (i < j) i.toLong() shl 32 or j.toLong() else j.toLong() shl 32 or i.toLong()
            val v = cache.getOrPut(key) { links.rel(i, j).toFloat() }
            return if (v < 0f) null else v
        }
    }
}
