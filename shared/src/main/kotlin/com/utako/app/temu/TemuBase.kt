package com.utako.app.temu

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.sqrt

/** The language a song is sung in, as far as matching needs it. Javanese, Sundanese, Indonesian and Malay are [nusantara]. */
enum class Lang(val nusantara: Boolean = false) {
    JAVANESE(true),
    SUNDANESE(true),
    INDONESIAN(true),
    ENGLISH,
    KOREAN,
    JAPANESE,
    CHINESE,
    ARABIC,
    HINDI,
    THAI,
    SPANISH,
}

/** Guesses a song's language from its title and an artist's name. */
object LangGuess {
    fun votes(title: String?): Map<Lang, Float> {
        val raw = title ?: return emptyMap()
        script(raw)?.let { return mapOf(it to 3f) }
        val words = words(clean(raw))
        if (words.isEmpty()) return emptyMap()
        val out = HashMap<Lang, Float>()
        for (w in words) {
            when {
                w in ARABIC_LATIN -> out.merge(Lang.ARABIC, 2f, Float::plus)
                w in JAVANESE -> out.merge(Lang.JAVANESE, 2f, Float::plus)
                w in SUNDANESE -> out.merge(Lang.SUNDANESE, 2f, Float::plus)
                w in INDONESIAN -> out.merge(Lang.INDONESIAN, 1f, Float::plus)
                w in ENGLISH -> out.merge(Lang.ENGLISH, 1f, Float::plus)
                w in SPANISH -> out.merge(Lang.SPANISH, 1f, Float::plus)
            }
        }
        return out
    }

    fun nameVotes(name: String?): Map<Lang, Float> = name?.let(::script)?.let { mapOf(it to 3f) }.orEmpty()

    fun arabicLatin(title: String?): Boolean = words(clean(title.orEmpty())).count { it in ARABIC_LATIN } >= 1

    fun guess(title: String?): Lang? = best(votes(title))

    fun best(votes: Map<Lang, Float>, min: Float = 1f): Lang? {
        val sorted = votes.entries.sortedByDescending { it.value }
        val top = sorted.firstOrNull() ?: return null
        if (top.value < min) return null
        val second = sorted.getOrNull(1)?.value ?: 0f
        return if (top.value > second) top.key else null
    }

    private fun script(s: String): Lang? {
        var han = 0
        for (ch in s) {
            when (ch.code) {
                in 0xAC00..0xD7AF, in 0x1100..0x11FF, in 0x3130..0x318F -> return Lang.KOREAN
                in 0x3040..0x30FF -> return Lang.JAPANESE
                in 0x0600..0x06FF -> return Lang.ARABIC
                in 0x0900..0x097F -> return Lang.HINDI
                in 0x0E00..0x0E7F -> return Lang.THAI
                in 0x4E00..0x9FFF -> han++
            }
        }
        return if (han >= 2) Lang.CHINESE else null
    }

    private fun clean(s: String): String {
        val sb = StringBuilder()
        var depth = 0
        for (ch in s) {
            when (ch) {
                '(', '[', '{', '【' -> depth++
                ')', ']', '}', '】' -> if (depth > 0) depth--
                else -> if (depth == 0) sb.append(ch)
            }
        }
        val low = sb.toString().lowercase()
        val cut = listOf(" feat.", " feat ", " ft.", " ft ", " featuring ").map { low.indexOf(it) }.filter { it >= 0 }.minOrNull()
        return if (cut != null) low.substring(0, cut) else low
    }

    private fun words(s: String): List<String> =
        s.split(Regex("[^\\p{L}\\p{N}']+")).map { it.trim('\'') }
            .flatMap { w -> if ('\'' in w) listOf(w) + w.split('\'') else listOf(w) }
            .filter { it.length >= 2 && it !in IGNORE }

    private val IGNORE =
        setOf(
            "official", "music", "video", "mv", "lyric", "lyrics", "lirik", "audio", "live", "version", "versi", "cover",
            "remix", "feat", "ft", "prod", "hd", "4k", "slowed", "reverb", "sped", "speed", "dj", "full", "bass", "viral",
            "tiktok", "terbaru", "original", "ost", "soundtrack", "acoustic", "akustik", "mix", "edit", "visualizer", "clip",
            "jedag", "jedug", "funkot", "breakbeat", "koplo", "dangdut", "nightcore", "instrumental", "karaoke", "x",
        )

    private val JAVANESE =
        setOf(
            "kowe", "ojo", "opo", "piye", "kepiye", "tresno", "tresna", "tresnaku", "tresnamu", "tresnane", "ati", "atiku",
            "atimu", "atine", "lungo", "lunga", "mulih", "mbalik", "medot", "kelingan", "eling", "sliramu", "slirane", "dewe",
            "dhewe", "dewekan", "loro", "lara", "ambyar", "rasah", "ora", "wes", "wis", "uwis", "karo", "nganti", "tenan",
            "nyawang", "cidro", "cidra", "bojo", "bojoku", "sugeng", "dalu", "ndalu", "kulo", "kula", "panjenengan", "sampean",
            "sampeyan", "iki", "kuwi", "ngene", "ngono", "mbok", "ndhuk", "nduk", "tekan", "tekane", "suwe", "isih", "wong",
            "uwong", "saklawase", "selawase", "gelo", "ngelali", "lali", "lilo", "lila", "ngimpi", "impen", "klebus", "sewu",
            "kutho", "kutha", "udan", "banyu", "tanpo", "satru", "dibandingke", "ikhlasno", "rungkad", "nemen", "purel",
            "bandha", "liyane", "dalan", "kartonyono", "ndang", "dolanan", "dolan", "wedi", "seneng", "nelongso", "kelangan",
            "mbiyen", "biyen", "saiki", "sesuk", "wingi", "iso", "ngerti", "ngerteni", "jodo", "yowes", "campursari",
            "jaranan", "gamelan", "langgam", "tembang", "lamunan", "kangmas", "tresnoku", "ngapusi", "dol",
            "angele", "gendhing", "omah", "ngalor", "ngidul", "lanang", "wadon", "sak",
        )

    private val SUNDANESE =
        setOf(
            "abdi", "anjeun", "kuring", "teu", "henteu", "kumaha", "deudeuh", "nyaah", "bogoh", "kabogoh", "wae", "euy", "jeung",
            "eta", "ieu", "nineung", "kasono", "salira", "moal", "pisan", "nyeri", "peurih", "ceurik", "mojang", "jajaka",
            "akang", "teteh", "sabaraha", "naon", "iraha", "jaipong", "jaipongan", "kacapi", "sunda", "cianjuran",
        )

    private val INDONESIAN =
        setOf(
            "aku", "kau", "kamu", "dia", "kita", "kami", "cinta", "hati", "yang", "dan", "untuk", "untukmu", "tak", "tidak",
            "takkan", "bukan", "jangan", "sayang", "rindu", "kangen", "selamanya", "dirimu", "diriku", "kasih", "cintaku",
            "hatiku", "hatimu", "sampai", "bila", "jika", "mencintaimu", "terima", "akan", "pergi", "pulang", "rumah", "ibu",
            "ayah", "sendiri", "malam", "hari", "hujan", "waktu", "hidup", "mimpi", "bahagia", "luka", "lagi", "masih",
            "sudah", "harus", "bisa", "tanpa", "dengan", "karena", "dari", "ini", "itu", "semua", "tetap", "setia", "salah",
            "cerita", "kisah", "selamat", "tinggal", "jalan", "kembali", "lupa", "maaf", "bersama", "berdua", "denganmu",
            "tentang", "kekasih", "bintang", "bulan", "senja", "pagi", "dunia", "nanti", "sejati", "janji", "ikhlas", "pamit",
            "sakit", "menangis", "tangis", "air", "mata", "lelah", "sepi", "jatuh", "terlalu", "pernah", "mungkin", "begitu",
            "seperti", "hanya", "satu", "dua", "pertama", "terakhir", "rasa", "merindukanmu", "melupakanmu", "pelangi",
            "penjaga", "hati-hati", "untungnya", "sial", "lantas", "tanpamu", "bersamamu", "milikmu", "milikku", "akhirnya",
        )

    private val ENGLISH =
        setOf(
            "the", "you", "your", "me", "my", "i'm", "love", "baby", "heart", "don't", "it's", "of", "in", "on", "to", "and",
            "for", "with", "all", "we", "us", "our", "be", "is", "are", "was", "never", "ever", "forever", "night", "day",
            "time", "life", "world", "home", "girl", "boy", "tonight", "feel", "want", "need", "like", "know", "way", "back",
            "go", "come", "let", "can't", "won't", "without", "someone", "somebody", "nobody", "everything", "nothing",
            "little", "last", "first", "one", "more", "still", "just", "only", "what", "when", "where", "why", "how", "who",
            "this", "that", "there", "here", "down", "lights", "dance", "happy", "perfect", "loved", "faded", "dynamite",
            "funk", "levitating", "blinding", "shape", "say", "tell", "give", "take", "make", "stay", "away", "die", "kiss",
            "dream", "dreams", "sky", "fire", "rain", "lonely", "alone", "goodbye", "hello", "sorry", "please", "yeah", "oh",
        )

    /** Arabic in Latin letters, as sholawat and qasidah titles are written in Indonesia. */
    private val ARABIC_LATIN =
        setOf(
            "habibi", "habibal", "habib", "habibati", "qolbi", "qalbi", "thoybah", "toyibah", "thaybah", "rahmatun", "rahmatan",
            "lil", "alamin", "alameen", "allah", "allahu", "muhammad", "rasul", "rasulullah", "nabi", "nabiyyi", "salamun",
            "alaika", "alaik", "alaihi", "sholli", "shollu", "sholawat", "shalawat", "sholawatan", "solawat", "maula",
            "maulana", "deen", "nurul", "mustofa", "mustafa", "ilahi", "robbi", "rabbi", "tholaal", "badru", "alaina",
            "insyaallah", "subhanallah", "astaghfirullah", "assalamualaikum", "assalamu", "marhaban", "hasbunallah", "hasbi",
            "ilaha", "illallah", "qosidah", "qasidah", "ahlan", "sahlan", "mahabbah", "mahalul", "qiyam", "yaa", "ummi",
            "abi", "jannah", "syafaat", "hubbu", "qomarun", "busyro", "lana", "sallim", "alal", "huwannur", "hadroh",
        )

    private val SPANISH = setOf("el", "las", "mi", "tu", "corazón", "amor", "te", "quiero", "despacito", "que", "por", "para", "sin", "bailando", "vida", "noche")
}

/** A first guess of a song's mood from its words (0 calm .. 1 party). */
object MoodText {
    private val SLOWED = listOf("slowed", "reverb", "lofi", "lo-fi", "lo fi", "lullaby", "nina bobo")
    private val PARTY =
        listOf(
            "dj", "funkot", "breakbeat", "break beat", "jedag jedug", "jedag-jedug", "jedagjedug", "jungle dutch", "dugem",
            "full bass", "bass boosted", "nightcore", "phonk", "hardstyle", "edm", "house music",
        )
    private val LIVELY = listOf("remix", "rmx", "mashup", "sped up", "speed up", "koplo", "goyang", "party", "jaipong")
    private val CALM = listOf("acoustic", "akustik", "unplugged", "piano version", "piano cover", "versi piano", "instrumental", "string version", "orchestra")

    /** What kind of version a title names. */
    enum class Kind(val energy: Float) { SLOWED(0.1f), PARTY(0.82f), LIVELY(0.7f), CALM(0.2f) }

    /** The guess for a song, or null when its words say nothing about the sound. */
    fun guess(title: String?, artist: String? = null): Float? = kind(title, artist)?.energy

    /** The version a title names, or null. */
    fun kind(title: String?, artist: String? = null): Kind? {
        val t = normal(title.orEmpty())
        if (t.isEmpty()) return null
        if (SLOWED.any { has(t, it) }) return Kind.SLOWED
        val a = normal(artist.orEmpty())
        if (PARTY.any { has(t, it) } || has(a, "dj")) return Kind.PARTY
        if (LIVELY.any { has(t, it) }) return Kind.LIVELY
        if (CALM.any { has(t, it) }) return Kind.CALM
        return null
    }

    /** Religious songs (sholawat, qasidah, nasyid, rohani): kept among their own kind. */
    fun religious(title: String?, artist: String? = null): Boolean {
        val t = normal(title.orEmpty() + " " + artist.orEmpty())
        return RELIGIOUS.any { has(t, it) }
    }

    private val RELIGIOUS =
        listOf(
            "sholawat", "shalawat", "solawat", "salawat", "qasidah", "qosidah", "kasidah", "nasyid", "hadroh", "hadrah",
            "religi", "rohani", "ya habibi", "ya nabi", "ya rasulullah", "rasulullah", "allahumma", "astaghfirullah",
            "subhanallah", "alhamdulillah", "bismillah", "maulid", "worship", "lagu rohani", "pujian",
        )

    private fun normal(s: String): String {
        if (s.isBlank()) return ""
        val sb = StringBuilder(s.length + 2).append(' ')
        var space = true
        for (ch in s.lowercase()) {
            val keep = ch.isLetterOrDigit() || ch == '-'
            if (keep) {
                sb.append(ch)
                space = false
            } else if (!space) {
                sb.append(' ')
                space = true
            }
        }
        if (!space) sb.append(' ')
        return sb.toString()
    }

    private fun has(text: String, word: String): Boolean = text.contains(" $word ")
}

/** Title handling shared with the engine: core form for the same-recording check. */
object Titles {
    private val OPEN_TO_CLOSE =
        mapOf(
            '(' to ')', '[' to ']', '{' to '}', '（' to '）', '【' to '】', '「' to '」', '『' to '』', '<' to '>', '《' to '》',
            '〈' to '〉', '＜' to '＞', '［' to '］', '〔' to '〕',
        )

    private val LABEL_WORDS =
        setOf(
            "remaster", "remastered", "remasterizado", "explicit", "clean", "deluxe", "edition", "bonus", "official", "audio",
            "video", "music", "lyric", "lyrics", "lirik", "letra", "letras", "paroles", "visualizer", "visualiser", "mv", "m/v", "hd",
            "hq", "4k", "8k", "uhd", "1080p", "720p", "mono", "stereo", "album", "single", "ep", "anniversary", "ost",
            "soundtrack", "track", "full", "the", "of", "and", "with", "from", "version", "ver", "color", "coded", "official",
            "subtitle", "subtitles", "sub", "subs", "romanized", "romanization", "eng", "english", "indo", "terjemahan", "video",
            "clip", "videoclip", "audio", "topic", "th", "st", "nd", "rd", "year", "years", "special", "expanded", "reissue",
        )

    private val LABEL_PHRASES = listOf("original mix", "original version", "album mix", "main mix", "album version", "original")

    private val LABEL_STARTS = listOf("from ", "prod", "taken from", "dari ")

    private val VERSION_WORDS =
        setOf(
            "live", "remix", "rmx", "mix", "acoustic", "unplugged", "instrumental", "karaoke", "acapella", "a cappella",
            "acappella", "demo", "edit", "cover", "sped", "sped up", "slowed", "reverb", "nightcore", "lofi", "lo fi",
            "orchestral", "extended", "session", "sessions", "stripped", "piano", "alternate", "rework", "reprise", "chopped",
            "screwed", "mashup", "bootleg", "akustik", "8d", "boosted", "remake",
        )

    private val CJK_VERSION = listOf("伴奏", "现场", "現場", "翻唱", "伴唱")

    private val FEAT_WORDS = listOf("feat.", "feat", "ft.", "ft", "featuring", "with", "w/", "bersama")

    fun normalize(s: String): String {
        val d = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        val sb = StringBuilder(d.length)
        for (c in d) {
            if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
            if (c.isLetterOrDigit()) sb.append(c)
        }
        return sb.toString()
    }

    private fun words(s: String): String {
        val d = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        val sb = StringBuilder(d.length)
        var space = false
        for (c in d) {
            if (Character.getType(c) == Character.NON_SPACING_MARK.toInt()) continue
            if (c.isLetterOrDigit()) {
                if (space && sb.isNotEmpty()) sb.append(' ')
                space = false
                sb.append(c)
            } else {
                space = true
            }
        }
        return sb.toString()
    }

    /** Splits a title into the text outside brackets and its bracketed parts (in order). */
    private fun split(title: String): Pair<String, List<Part>> {
        val outside = StringBuilder()
        val parts = ArrayList<Part>()
        var i = 0
        while (i < title.length) {
            val c = title[i]
            val close = OPEN_TO_CLOSE[c]
            if (close != null) {
                var depth = 1
                var j = i + 1
                while (j < title.length && depth > 0) {
                    if (title[j] == c && c != close) depth++ else if (title[j] == close) depth--
                    j++
                }
                if (depth == 0) {
                    parts += Part(title.substring(i + 1, j - 1).trim(), bracketed = true, dash = false)
                    outside.append(' ')
                    i = j
                    continue
                }
            }
            outside.append(c)
            i++
        }
        val text = outside.toString()
        val segs = splitDash(text)
        val main = segs.first()
        for (s in segs.drop(1)) parts += Part(s.trim(), bracketed = false, dash = true)
        return main.trim() to parts
    }

    private fun splitDash(text: String): List<String> {
        val out = ArrayList<String>()
        var start = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val isDash = (c == '-' || c == '–' || c == '—' || c == '|') && i > 0 && i < text.length - 1 && text[i - 1] == ' ' && text[i + 1] == ' '
            if (isDash) {
                out += text.substring(start, i)
                start = i + 1
            }
            i++
        }
        out += text.substring(start)
        return out.filter { it.isNotBlank() }.ifEmpty { listOf(text) }
    }

    private fun isFeat(part: String): Boolean {
        val w = part.trim().lowercase()
        return FEAT_WORDS.any { f -> w.startsWith("$f ") }
    }

    private fun isLabel(part: String): Boolean {
        val w = words(part)
        if (w.isEmpty()) return true
        if (LABEL_PHRASES.any { it == w }) return true
        if (LABEL_STARTS.any { w.startsWith(it) }) return true
        if (hasVersionWord(part)) return false
        return w.split(' ').all { it in LABEL_WORDS || it.all(Char::isDigit) || it.dropLast(2).all(Char::isDigit) && it.length > 2 }
    }

    private fun hasVersionWord(part: String): Boolean {
        if (CJK_VERSION.any { it in part }) return true
        val w = " " + words(part) + " "
        if (VERSION_WORDS.any { w.contains(" $it ") }) return true
        val ws = w.trim().split(' ')
        val vi = ws.indexOfFirst { it == "version" || it == "ver" || it == "versi" }
        if (vi > 0 && ws[vi - 1] != "original" && ws[vi - 1] != "album") return true
        if (vi == 0 && ws.size > 1) return true
        return false
    }

    private fun removeLooseFeat(text: String): String {
        val lower = text.lowercase()
        for (f in listOf(" feat. ", " feat ", " ft. ", " ft ", " featuring ")) {
            val at = lower.indexOf(f)
            if (at < 0) continue
            var end = text.length
            for (stop in listOf(" - ", " – ", "(", "[", "（")) {
                val s = text.indexOf(stop, at + f.length)
                if (s in 0 until end) end = s
            }
            return (text.substring(0, at) + " " + text.substring(end)).trim()
        }
        return text
    }

    private fun collapseSpaces(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) if (!(c == ' ' && (sb.isEmpty() || sb.last() == ' '))) sb.append(c)
        return sb.toString().trim()
    }

    /** The title with every bracket removed and label or version " - " parts dropped ("Song (Live)" -> "Song"). */
    private fun bracketless(raw: String): String {
        val t = removeLooseFeat(raw)
        val sb = StringBuilder()
        var i = 0
        while (i < t.length) {
            val c = t[i]
            val close = OPEN_TO_CLOSE[c]
            if (close != null) {
                var depth = 1
                var j = i + 1
                while (j < t.length && depth > 0) {
                    if (t[j] == c && c != close) depth++ else if (t[j] == close) depth--
                    j++
                }
                if (depth == 0) {
                    sb.append(' ')
                    i = j
                    continue
                }
            }
            sb.append(c)
            i++
        }
        val segs = splitDash(sb.toString())
        val kept = listOf(segs.first()) + segs.drop(1).filter { !isLabel(it.trim()) && !hasVersionWord(it.trim()) }
        return collapseSpaces(kept.joinToString(" - ") { it.trim() }).ifEmpty { raw.trim() }
    }

    /** The comparable core of a title: text outside brackets, lower case, letters and digits. */
    fun core(raw: String): String = normalize(bracketless(raw))
}

private data class Part(val text: String, val bracketed: Boolean, val dash: Boolean)

/** Which artists belong together, learned from song radios; here used only for its keys and relation formula. */
class ArtistGraph {
    private val links = HashMap<String, HashMap<String, Float>>()
    private val langVotes = HashMap<String, HashMap<Lang, Float>>()

    fun knows(artist: String): Boolean = links[artist]?.isNotEmpty() == true

    fun noteTitle(artist: String, title: String) {
        val k = key(artist)
        if (k.isEmpty()) return
        val v = LangGuess.votes(title)
        if (v.isEmpty()) return
        val m = langVotes.getOrPut(k) { HashMap() }
        for ((l, n) in v) m.merge(l, n, Float::plus)
    }

    fun langVotesOf(artist: String): Map<Lang, Float> = langVotes[key(artist)].orEmpty()

    /** The languages around [artist]: its 15 strongest links' language votes. */
    fun sceneVotesOf(artist: String): Map<Lang, Float> {
        val m = links[key(artist)] ?: return emptyMap()
        val out = HashMap<Lang, Float>()
        for ((n, w) in m.entries.sortedByDescending { it.value }.take(15)) {
            val v = langVotes[n] ?: continue
            val t = v.values.sum()
            if (t <= 0f) continue
            for ((l, c) in v) out.merge(l, w * c / t, Float::plus)
        }
        return out
    }

    /** How related two artists are, 0..1, or null when neither is known. */
    fun rel(a: String, b: String): Float? {
        val ka = key(a)
        val kb = key(b)
        if (ka == kb) return 1f
        val la = links[ka]
        val lb = links[kb]
        if (la.isNullOrEmpty() && lb.isNullOrEmpty()) return null
        val w = (la?.get(kb) ?: 0f) + (lb?.get(ka) ?: 0f)
        val direct = w / (w + 1.5f)
        if (la.isNullOrEmpty() || lb.isNullOrEmpty()) return direct
        var dot = 0f
        val (small, big) = if (la.size <= lb.size) la to lb else lb to la
        for ((x, v) in small) big[x]?.let { dot += v * it }
        val cos = dot / (norm(la) * norm(lb)).coerceAtLeast(1e-6f)
        return maxOf(direct, 0.85f * cos.coerceIn(0f, 1f))
    }

    /** The n artists most related to [artist] among its direct links. */
    fun neighbours(artist: String, n: Int = 8): List<Pair<String, Float>> {
        val k = key(artist)
        val m = links[k] ?: return emptyList()
        if (n <= 0) return emptyList()
        val out = ArrayList<Pair<String, Float>>(m.size)
        for (other in m.keys) {
            if (other == k || other.isEmpty()) continue
            val r = relOfKeys(k, other)
            if (r > 0f) out += other to r
        }
        out.sortWith(compareByDescending<Pair<String, Float>> { it.second }.thenBy { it.first })
        return if (out.size > n) out.subList(0, n).toList() else out
    }

    private fun relOfKeys(ka: String, kb: String): Float {
        val la = links[ka]
        val lb = links[kb]
        val w = (la?.get(kb) ?: 0f) + (lb?.get(ka) ?: 0f)
        val direct = w / (w + 1.5f)
        if (la.isNullOrEmpty() || lb.isNullOrEmpty()) return direct
        var dot = 0f
        val (small, big) = if (la.size <= lb.size) la to lb else lb to la
        for ((x, v) in small) big[x]?.let { dot += v * it }
        val cos = dot / (norm(la) * norm(lb)).coerceAtLeast(1e-6f)
        return maxOf(direct, 0.85f * cos.coerceIn(0f, 1f))
    }

    private fun norm(m: Map<String, Float>): Float = sqrt(m.values.sumOf { (it * it).toDouble() }).toFloat()

    companion object {
        /** The key of an artist name: lower case, brackets and "featuring ..." tails dropped. */
        fun key(name: String): String {
            val low = name.lowercase().replace(" - topic", "").replace("vevo", "")
            val bare = low
                .replace(Regex("\\s*[(\\[（【][^)\\]）】]*[)\\]）】]"), " ")
                .replace(Regex("\\s+(feat\\.?|ft\\.?|featuring)\\s+.*$"), "")
                .trim().ifEmpty { low }
            return bare.replace(Regex("[\\t;=]"), " ").replace(Regex("\\s+"), " ").trim()
        }
    }
}

/** What shuffle knows about one song (title -> language, kind, energy). */
class MixSong(
    val artists: List<String>,
    val lang: Lang?,
    val energy: Float,
    val kind: MoodText.Kind?,
    val religious: Boolean,
    /** Language mix of the song and its surroundings (unit length), or null when nothing is known. */
    internal val langs: FloatArray? = null,
) {
    val keys: List<String> = artists.map(ArtistGraph::key).filter { it.isNotEmpty() }.take(3)

    companion object {
        fun of(
            title: String?,
            artists: List<String>,
            energy: Float?,
            artistVotes: Map<Lang, Float> = emptyMap(),
            sceneVotes: Map<Lang, Float> = emptyMap(),
        ): MixSong {
            val votes = HashMap(LangGuess.votes(title))
            for (a in artists.take(2)) for ((l, n) in LangGuess.nameVotes(a)) votes.merge(l, n, Float::plus)
            val total = artistVotes.values.sum()
            if (total > 0f) for ((l, n) in artistVotes) votes.merge(l, 1.5f * n / total, Float::plus)
            val lang = LangGuess.best(votes)
            val mix = HashMap(votes)
            val sceneTotal = sceneVotes.values.sum()
            if (sceneTotal > 0f) for ((l, n) in sceneVotes) mix.merge(l, 1.5f * n / sceneTotal, Float::plus)
            val vec = FloatArray(Lang.entries.size)
            for ((l, n) in mix) vec[l.ordinal] += n
            val len = kotlin.math.sqrt(vec.sumOf { (it * it).toDouble() }).toFloat()
            val langs = if (len > 0f) FloatArray(vec.size) { vec[it] / len } else null
            val main = artists.firstOrNull()
            val religious = lang == Lang.ARABIC || LangGuess.arabicLatin(title) || MoodText.religious(title, main)
            return MixSong(artists, lang, energy ?: MoodText.guess(title, main) ?: ORDINARY, MoodText.kind(title, main), religious, langs)
        }

        /** The energy of a song neither measured nor guessed: most such songs are ordinary or calm. */
        const val ORDINARY = 0.35f
    }
}

/** Shuffle order for one day's mix: kinds in runs, artists taking turns. */
object MixOrder {
    private const val SHARP = 13.0
    private const val WEAK = 0.45f
    private const val ROTATE = 0.2

    fun similarity(a: MixSong, b: MixSong, rel: (String, String) -> Float?): Float {
        val artist = artistScore(a, b, rel)
        val lang = langScore(a, b)
        val mood = (1f - abs(a.energy - b.energy) / 0.45f).coerceIn(0f, 1f)
        val partyA = a.kind == MoodText.Kind.PARTY
        val partyB = b.kind == MoodText.Kind.PARTY
        val version =
            when {
                partyA != partyB -> 0f
                partyA -> 1f
                a.religious != b.religious -> 0.1f
                a.kind == MoodText.Kind.SLOWED && b.kind == MoodText.Kind.SLOWED -> 1f
                a.religious -> 1f
                else -> 0.6f
            }
        return 0.35f * artist + 0.25f * lang + 0.25f * mood + 0.15f * version
    }

    private fun langScore(a: MixSong, b: MixSong): Float {
        val x = a.langs
        val y = b.langs
        if (x == null || y == null) return 0.5f
        var dot = 0f
        for (i in x.indices) dot += x[i] * y[i]
        val nus = a.lang != null && b.lang != null && a.lang.nusantara && b.lang.nusantara
        return if (nus) maxOf(dot, 0.45f) else dot.coerceIn(0f, 1f)
    }

    private fun artistScore(a: MixSong, b: MixSong, rel: (String, String) -> Float?): Float {
        if (a.keys.isEmpty() || b.keys.isEmpty()) return 0.35f
        for (x in a.keys) if (x in b.keys) return 1f
        var best: Float? = null
        for (x in a.keys.take(2)) for (y in b.keys.take(2)) {
            val r = rel(x, y) ?: continue
            if (best == null || r > best) best = r
        }
        return best ?: 0.35f
    }

    /**
     * [items] (indices, each once) in a matching random order that follows [from] (the song playing, or null to start
     * anywhere); [song] gives each index's [MixSong], [rel] the artist relation.
     */
    fun order(
        items: List<Int>,
        song: (Int) -> MixSong,
        from: MixSong?,
        rel: (String, String) -> Float?,
        random: kotlin.random.Random,
    ): List<Int> {
        if (items.size <= 1) return items.toList()
        val songs = HashMap<Int, MixSong>(items.size * 2)
        for (i in items) songs[i] = song(i)
        val waiting = ArrayList(items)
        val sim = { a: MixSong, b: MixSong -> similarity(a, b, rel) }
        val out = ArrayList<Int>(items.size)
        var cur = from ?: songs.getValue(waiting[random.nextInt(waiting.size)])
        val lastArtists = ArrayDeque<String>()
        cur.keys.firstOrNull()?.let { lastArtists.addFirst(it) }
        val left = HashMap<String, Int>()
        for (i in items) songs.getValue(i).keys.firstOrNull()?.let { left.merge(it, 1, Int::plus) }
        val position = HashMap<Int, Int>(items.size * 2)
        for ((p, i) in waiting.withIndex()) position[i] = p
        while (waiting.isNotEmpty()) {
            val list = waiting.toList()
            val scores = DoubleArray(list.size)
            var best = Double.NEGATIVE_INFINITY
            for ((n, i) in list.withIndex()) {
                val s = songs.getValue(i)
                var v = sim(cur, s).toDouble()
                val main = s.keys.firstOrNull()
                if (main != null) {
                    val ago = lastArtists.indexOf(main)
                    if (ago == 0) v -= ROTATE
                    if (ago == 1) v -= ROTATE / 2
                    if (ago == 2) v -= ROTATE / 4
                    if (ago == 0 && lastArtists.getOrNull(1) == main) v -= 0.19
                    v += 0.015 * ((left[main] ?: 1) - 1).coerceAtMost(4)
                }
                scores[n] = v
                if (v > best) best = v
            }
            var total = 0.0
            for (n in scores.indices) {
                scores[n] = kotlin.math.exp(SHARP * (scores[n] - best))
                total += scores[n]
            }
            var r = random.nextDouble() * total
            var pick = list.last()
            for (n in scores.indices) {
                r -= scores[n]
                if (r <= 0) {
                    pick = list[n]
                    break
                }
            }
            val p = position.remove(pick)!!
            val last = waiting.removeAt(waiting.size - 1)
            if (last != pick) {
                waiting[p] = last
                position[last] = p
            }
            out += pick
            cur = songs.getValue(pick)
            cur.keys.firstOrNull()?.let { k ->
                lastArtists.addFirst(k)
                while (lastArtists.size > 3) lastArtists.removeLast()
                left.merge(k, -1, Int::plus)
            }
        }
        return out
    }
}
