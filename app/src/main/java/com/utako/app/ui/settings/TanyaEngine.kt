package com.utako.app.ui.settings

import android.content.Context
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sqrt

/** What the Tanya intent model thinks a question is about, and how sure it is. */
internal data class IntentGuess(val intent: String, val confidence: Float)

/**
 * The Tanya intent model (assets/tanya/intent.onnx): a hashed bag-of-words (words, bigrams, char 3-5 grams, marker
 * and domain features) into a 8192-dim vector, then 8192 -> 128 ReLU -> 26 softmax intents. Same features and weights
 * as Auvalys's model; the ONNX file is read straight as protobuf so no runtime dependency is needed.
 */
internal class TanyaEngine private constructor(
    private val dim: Int,
    private val intents: List<String>,
    private val w1: FloatArray,
    private val b1: FloatArray,
    private val w2: FloatArray,
    private val b2: FloatArray,
    private val slang: Map<String, String>,
    private val slangPhrases: Set<String>,
    private val vocab: HashSet<String>,
    private val known: HashSet<String>,
    private val domain: HashSet<String>?,
    private val markers: Map<String, List<List<String>>>,
    private val vocabByFirst: Map<Char, List<String>>,
) {
    /** Normalized words (fuzzy-fixed, slang expanded); used by the ask page to match the catalog too. */
    fun normalizedWords(raw: String): List<String> = normalize(raw).first

    fun predict(raw: String, prevIntent: String? = null): IntentGuess? {
        val tokens = normalize(raw).second
        if (tokens.isEmpty() || w1.size != dim * b1.size || w2.size != b1.size * intents.size) return null
        val hidden = b1.size
        val nOut = intents.size
        val idx = featureIndices(tokens, prevIntent) ?: return null
        if (idx.isEmpty()) return null
        val scale = 1f / sqrt(idx.size.toFloat())
        val h = FloatArray(hidden) { b1[it] }
        for (k in idx) {
            val base = k * hidden
            if (base < 0 || base + hidden > w1.size) continue
            for (j in 0 until hidden) h[j] += w1[base + j] * scale
        }
        for (j in 0 until hidden) if (h[j] < 0f) h[j] = 0f
        val logits = FloatArray(nOut) { b2[it] }
        for (j in 0 until hidden) {
            val v = h[j]
            if (v > 0f) {
                val base = j * nOut
                if (base + nOut > w2.size) continue
                for (k in 0 until nOut) logits[k] += w2[base + k] * v
            }
        }
        var best = 0
        var max = Float.NEGATIVE_INFINITY
        for (i in 0 until nOut) if (logits[i] > max) { max = logits[i]; best = i }
        var sum = 0.0
        for (i in 0 until nOut) sum += exp((logits[i] - max).toDouble())
        val p = (1.0 / sum).toFloat()
        return IntentGuess(intents[best], p)
    }

    // ---- features (ya0.O in Auvalys) ----

    private fun featureIndices(tokens: List<String>, prevIntent: String?): IntArray? {
        val set = HashSet<Int>()
        fun add(s: String) { set.add(Integer.remainderUnsigned(fnv1a(s), dim)) }
        for (t in tokens) add("w:$t")
        for (i in 0 until tokens.size - 1) add("b:${tokens[i]}_${tokens[i + 1]}")
        for (t in tokens) {
            if (t == "#") continue
            val s = "<$t>"
            for (n in 3..5) {
                if (s.length < n) continue
                for (i in 0..s.length - n) add("c:" + s.substring(i, i + n))
            }
        }
        if (prevIntent != null) add("x:$prevIntent")
        val nonHash = tokens.filter { it != "#" }
        if (domain != null && nonHash.isNotEmpty()) {
            val miss = nonHash.count { it !in domain }
            add("o:" + minOf(miss, 3))
            add("q:" + ((nonHash.size / 2 + miss * 4) / nonHash.size))
        }
        for ((key, phrases) in markers) {
            var found = false
            for (ph in phrases) {
                if (found || ph.isEmpty() || ph.size > tokens.size) continue
                for (i in 0..tokens.size - ph.size) {
                    if (ph.indices.all { tokens[i + it] == ph[it] }) { found = true; break }
                }
            }
            if (found) add("m:$key")
        }
        return set.toIntArray()
    }

    // ---- normalizer (e9a.b / e9a.e in Auvalys) ----

    private fun normalize(raw: String): Pair<List<String>, List<String>> {
        val base = baseTokens(raw)
        val arr = ArrayList<String>(base.size)
        for (t in base) {
            val sb = StringBuilder(t)
            var i = 0
            while (i < sb.length) {
                var j = i
                while (j < sb.length && sb[j] == sb[i]) j++
                if (sb[i] in 'a'..'z' && j - i >= 3) sb.delete(i + 1, j)
                i += if (j - i >= 3) 1 else j - i
            }
            var st = sb.toString()
            if (st !in known) {
                val sb2 = StringBuilder(st.length)
                for (ch in st) if (sb2.isEmpty() || sb2.last() != ch || ch !in 'a'..'z') sb2.append(ch)
                val st2 = sb2.toString()
                if (st2 != st && st2 in known) st = st2
            }
            arr.add(st)
        }
        val expanded = ArrayList<String>(arr.size + 4)
        var i = 0
        while (i < arr.size) {
            val t = arr[i]
            val next = if (i + 1 < arr.size) arr[i + 1] else null
            if (next != null && t in slangPhrases) {
                val v = slang["$t $next"]
                if (v != null) { expanded.addAll(v.split(' ')); i += 2; continue }
            }
            val v = slang[t]
            if (v != null) expanded.addAll(v.split(' ')) else expanded.add(t)
            i++
        }
        val numbered = normalizeNumbers(expanded)
        val fixed = numbered.map { t ->
            var st = t
            if (st.length >= 4 && st !in vocab && st[0] !in '0'..'9') {
                val cands = vocabByFirst[st[0]]
                if (cands != null) for (w in cands) {
                    if (abs(w.length - st.length) <= 1 && editClose(st, w)) { st = w; break }
                }
            }
            st
        }
        val hashed = fixed.map { if (it.isNotEmpty() && it[0] in '0'..'9') "#" else it }
        return fixed to hashed
    }

    private fun baseTokens(raw: String): List<String> {
        var s = raw
        if (s.codePointCount(0, s.length) > 300) s = s.substring(0, s.offsetByCodePoints(0, 300))
        val n = Normalizer.normalize(s, Normalizer.Form.NFKD)
        val sb = StringBuilder(n.length)
        var i = 0
        while (i < n.length) {
            val cp = n.codePointAt(i)
            if (Character.getType(cp) != Character.NON_SPACING_MARK.toInt()) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        val low = sb.toString().lowercase(Locale.ROOT)
        val cps = low.codePoints().toArray()
        val out = StringBuilder(cps.size + 8)
        for (k in cps.indices) {
            val cp = cps[k]
            if (cp in 97..122 || cp in 48..57) out.appendCodePoint(cp)
            else if (cp == 37) out.append(" persen ")
            else if ((cp == 58 || cp == 46 || cp == 44) && k > 0 && k < cps.size - 1 && cps[k - 1] in 48..57 && cps[k + 1] in 48..57) {
                out.append(if (cp != 44) cp.toChar() else '.')
            } else out.append(' ')
        }
        val res = ArrayList<String>()
        for (t in out.toString().split(' ')) {
            if (t.isEmpty()) continue
            if (t.length >= 3 && t.last() == '2' && t.dropLast(1).all { it in 'a'..'z' }) {
                val p = t.dropLast(1)
                res.add(p); res.add(p)
            }
            val sb3 = StringBuilder()
            for (ch in t) {
                if (sb3.isNotEmpty() && (sb3.last() in 'a'..'z') != (ch in 'a'..'z')) { res.add(sb3.toString()); sb3.setLength(0) }
                sb3.append(ch)
            }
            if (sb3.isNotEmpty()) res.add(sb3.toString())
        }
        return res
    }

    private fun normalizeNumbers(input: List<String>): List<String> {
        val out = ArrayList<String>(input.size)
        var i = 0
        while (i < input.size) {
            val t = input[i]
            if (t == "seribu") { out.add("1000"); i++; continue }
            NUM_FRACTIONS[t]?.let { d ->
                out.add(if (d == Math.floor(d)) d.toLong().toString() else formatNumber(d)); i++; continue
            }
            if (t.isNotEmpty() && t[0] in '0'..'9' && t.all { it in '0'..'9' || it == '.' || it == ':' } && t.last() in '0'..'9') {
                if (t.all { it in '0'..'9' } && t.length <= 9) out.add(t.toLong().toString()) else out.add(t)
                i++; continue
            }
            val r = parseNumberAt(i, input)
            if (r != null) {
                var value = r.first.toDouble()
                var ni = r.second
                if (ni < input.size && input[ni] == "ribu") {
                    var v2 = value * 1000
                    ni++
                    val r2 = parseNumberAt(ni, input)
                    if (r2 != null) { v2 += r2.first; ni = r2.second }
                    value = v2
                }
                out.add(formatNumber(value)); i = ni; continue
            }
            out.add(t); i++
        }
        return out
    }

    private fun parseNumberAt(start: Int, a: List<String>): Pair<Long, Int>? {
        if (start >= a.size) return null
        if (a[start] == "seratus") {
            var v = 100L
            var i = start + 1
            if (i < a.size) {
                val w = a[i]
                val n = NUM_ONES[w]
                if (n != null) {
                    val nxt = a.getOrNull(i + 1)
                    when {
                        nxt == "belas" -> { v += n + 10; i += 2 }
                        nxt == "puluh" -> { v += n * 10; i += 2 }
                        else -> { v += n; i++ }
                    }
                } else if (NUM_TENS[w] != null) { v += NUM_TENS[w]!!; i++; NUM_ONES[a.getOrNull(i)]?.let { v += it; i++ } }
                else if (NUM_TEENS[w] != null) { v += NUM_TEENS[w]!!; i++ }
            }
            return v to i
        }
        var v = 0L
        var i = start
        var ok = false
        val n0 = NUM_ONES[a[i]]
        if (n0 != null && (a.getOrNull(i + 1) == "ratus" || a.getOrNull(i + 1) == "hundred")) { v += n0 * 100L; i += 2 }
        if (i < a.size) {
            val w = a[i]
            val n = NUM_ONES[w]
            val nxt = a.getOrNull(i + 1)
            when {
                n != null && nxt == "belas" -> { v += n + 10; i += 2; ok = true }
                n != null && nxt == "puluh" -> {
                    v += n * 10; i += 2; ok = true
                    val m = NUM_ONES[a.getOrNull(i)]
                    if (m != null) { v += m; i++ }
                }
                n != null -> { v += n; i++; ok = true }
                NUM_TENS[w] != null -> {
                    v += NUM_TENS[w]!!; i++; ok = true
                    val m = NUM_ONES[a.getOrNull(i)]
                    if (m != null) { v += m; i++ }
                }
                NUM_TEENS[w] != null -> { v += NUM_TEENS[w]!!; i++; ok = true }
            }
        } else if (v > 0) ok = true
        return if (ok) v to i else null
    }

    private fun formatNumber(v: Double): String =
        if (v == Math.floor(v)) v.toLong().toString() else String.format(Locale.ROOT, "%.3f", v).trimEnd('0').trimEnd('.')

    private fun editClose(a0: String, b0: String): Boolean {
        if (a0 == b0 || abs(a0.length - b0.length) > 1) return false
        if (a0.length != b0.length) {
            var a = a0
            var b = b0
            if (a.length > b.length) { a = b0; b = a0 }
            var i = 0
            while (i < a.length && a[i] == b[i]) i++
            return a.substring(i) == b.substring(i + 1)
        }
        var d1 = -1
        var d2 = -1
        var count = 0
        for (i in a0.indices) if (a0[i] != b0[i]) { count++; if (count == 1) d1 = i else if (count == 2) d2 = i }
        if (count == 1) return true
        return count == 2 && d2 == d1 + 1 && a0[d1] == b0[d2] && a0[d2] == b0[d1]
    }

    internal companion object {
        val NUM_ONES: Map<String, Long> = buildMap {
            listOf("nol", "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan").forEachIndexed { i, w -> put(w, i.toLong()) }
            listOf("siji" to 1, "loro" to 2, "telu" to 3, "papat" to 4, "limo" to 5, "enem" to 6, "pitu" to 7, "wolu" to 8, "songo" to 9,
                "hiji" to 1, "tilu" to 3, "opat" to 4, "genep" to 6, "dalapan" to 8, "salapan" to 9,
                "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9).forEach { (w, n) -> put(w, n.toLong()) }
        }
        val NUM_TEENS: Map<String, Long> = mapOf("sepuluh" to 10, "sapuluh" to 10, "sebelas" to 11, "seratus" to 100, "seribu" to 1000,
            "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15, "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19)
        val NUM_TENS: Map<String, Long> = mapOf("twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90)
        val NUM_FRACTIONS: Map<String, Double> = mapOf("setengah" to 0.5, "seperempat" to 0.25, "half" to 0.5)

        fun fnv1a(s: String): Int {
            var h = -2128831035
            for (byte in s.toByteArray(Charsets.UTF_8)) h = (h xor (byte.toInt() and 255)) * 16777619
            return h
        }

        fun load(context: Context): TanyaEngine? = runCatching {
            val assets = context.assets
            val meta = JSONObject(assets.open("tanya/model-meta.json").bufferedReader().use { it.readText() })
            val dim = meta.getInt("dim")
            val intentsJson = meta.getJSONArray("intents")
            val intents = List(intentsJson.length()) { intentsJson.getString(it) }
            val lex = JSONObject(assets.open("tanya/lexicon.json").bufferedReader().use { it.readText() })
            val slangObj = lex.optJSONObject("slang") ?: JSONObject()
            val slang = buildMap { slangObj.keys().forEach { k -> slangObj.optString(k).takeIf { it.isNotBlank() }?.let { put(k, it) } } }
            val vocab = HashSet<String>()
            lex.optJSONArray("vocab")?.let { a -> for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotBlank() }?.let { vocab.add(it) } }
            val domain = lex.optJSONArray("domain")?.let { a ->
                HashSet<String>().apply { for (i in 0 until a.length()) a.optString(i).takeIf { it.isNotBlank() }?.let { add(it) } }
            }
            val markers = HashMap<String, List<List<String>>>()
            lex.optJSONObject("markers")?.let { m ->
                for (key in m.keys()) {
                    val arr = m.optJSONArray(key) ?: continue
                    val phrases = (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() }?.split(' ') }.filter { it.isNotEmpty() }
                    if (phrases.isNotEmpty()) markers[key] = phrases
                }
            }
            val vocabByFirst = HashMap<Char, MutableList<String>>()
            for (w in vocab) if (w.length >= 4) vocabByFirst.getOrPut(w[0]) { ArrayList() }.add(w)
            val known = HashSet<String>()
            known.addAll(vocab); known.addAll(slang.keys); known.addAll(NUM_ONES.keys); known.addAll(NUM_TEENS.keys)
            known.addAll(NUM_TENS.keys); known.addAll(NUM_FRACTIONS.keys)
            val slangPhrases = slang.keys.filter { it.contains(' ') }.toSet()
            val model = assets.open("tanya/intent.onnx").use { it.readBytes() }
            val tensors = HashMap<String, FloatArray>()
            forEachField(model, 0, model.size) { num, wire, s, e, _ ->
                if (num == 7 && wire == 2) {
                    forEachField(model, s, e) { gn, gw, gs, ge, _ ->
                        if (gn == 5 && gw == 2) {
                            var name: String? = null
                            var rawStart = -1
                            var rawEnd = -1
                            forEachField(model, gs, ge) { tn, tw, ts, te, _ ->
                                if (tn == 8 && tw == 2) name = String(model, ts, te - ts, Charsets.UTF_8)
                                else if (tn == 9 && tw == 2) { rawStart = ts; rawEnd = te }
                            }
                            if (name != null && rawStart >= 0 && rawEnd > rawStart) {
                                val raw = model.copyOfRange(rawStart, rawEnd)
                                val arr = FloatArray(raw.size / 4)
                                ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(arr)
                                tensors[name!!] = arr
                            }
                        }
                    }
                }
            }
            val w1 = tensors["w1"] ?: error("w1 missing")
            val b1 = tensors["b1"] ?: error("b1 missing")
            val w2 = tensors["w2"] ?: error("w2 missing")
            val b2 = tensors["b2"] ?: error("b2 missing")
            val hidden = b1.size
            require(w1.size == dim * hidden && w2.size == hidden * intents.size && b2.size == intents.size) { "intent.onnx does not fit model-meta.json" }
            TanyaEngine(dim, intents, w1, b1, w2, b2, slang, slangPhrases, vocab, known, domain, markers, vocabByFirst)
        }.getOrNull()

        fun readVarint(b: ByteArray, start: Int, end: Int): Pair<Long, Int> {
            var result = 0L
            var shift = 0
            var p = start
            while (p < end) {
                val x = b[p++].toInt() and 0xff
                result = result or ((x and 0x7f).toLong() shl shift)
                if (x and 0x80 == 0) return result to p
                shift += 7
                if (shift > 63) break
            }
            throw IllegalArgumentException("bad varint")
        }

        inline fun forEachField(b: ByteArray, start: Int, end: Int, f: (num: Int, wire: Int, s: Int, e: Int, v: Long) -> Unit) {
            var p = start
            while (p < end) {
                var r = readVarint(b, p, end)
                val key = r.first
                p = r.second
                val num = (key ushr 3).toInt()
                when ((key and 7).toInt()) {
                    0 -> { r = readVarint(b, p, end); f(num, 0, -1, -1, r.first); p = r.second }
                    1 -> p += 8
                    2 -> {
                        r = readVarint(b, p, end)
                        val len = r.first.toInt()
                        val s = r.second
                        if (len < 0 || s + len > end) throw IllegalArgumentException("bad length")
                        f(num, 2, s, s + len, 0)
                        p = s + len
                    }
                    5 -> p += 4
                    else -> throw IllegalArgumentException("bad wire")
                }
            }
        }
    }
}
