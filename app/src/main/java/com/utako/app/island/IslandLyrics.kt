package com.utako.app.island

import com.utako.app.data.LyricLine
import com.utako.app.data.LyricWord
import com.utako.app.data.Lyrics
import kotlin.math.max
import kotlin.math.min

class IslandLine(val text: String, val startMs: Long, endMs: Long, words: List<LyricWord>) {
    class Piece(val startMs: Long, val endMs: Long, val charStart: Int, val charEnd: Int)

    val endMs: Long = endMs
    val hasPieces: Boolean = words.isNotEmpty() && words.any { it.text.isNotBlank() }
    val pieces: List<Piece> = buildList {
        var pos = 0
        for (w in words) {
            val len = w.text.length
            val at = text.indexOf(w.text, pos).let { if (it >= 0) it else pos }
            val start = w.startMs
            val end = w.endMs.coerceAtLeast(start + 1)
            add(Piece(start, end, at, at + len))
            pos = at + len
        }
    }
}

/** Display timing of a UtaKo timed lyric document, for the island's pill and card lyric page. */
class IslandTimeline(val lines: List<IslandLine>) {
    private val n = lines.size
    private val nextMainStart = LongArray(n)
    val sweepEnd = LongArray(n)
    val mainLines: IntArray

    init {
        var next = Long.MAX_VALUE
        for (i in n - 1 downTo 0) {
            nextMainStart[i] = next
            val l = lines[i]
            if (l.startMs >= 0) next = l.startMs
        }
        for (i in 0 until n) {
            val l = lines[i]
            val nm = nextMainStart[i]
            sweepEnd[i] =
                when {
                    l.startMs < 0 -> -1
                    l.hasPieces -> l.endMs
                    else -> {
                        val natural = l.startMs + max(1600L, 95L * l.text.length)
                        min(if (nm == Long.MAX_VALUE) l.startMs + 4000 else nm, natural)
                    }
                }
        }
        mainLines = (0 until n).filter { lines[it].text.isNotBlank() && lines[it].startMs >= 0 }.toIntArray()
    }

    fun filledChars(i: Int, t: Long): Float {
        val l = lines[i]
        val len = l.text.length
        if (l.startMs < 0 || (!l.hasPieces && t <= l.startMs)) return 0f
        if (l.hasPieces) {
            val ps = l.pieces
            if (ps.isEmpty() || t <= ps[0].startMs) return 0f
            var lo = 0
            var hi = ps.size - 1
            while (lo < hi) {
                val mid = (lo + hi + 1) ushr 1
                if (ps[mid].startMs <= t) lo = mid else hi = mid - 1
            }
            val p = ps[lo]
            if (t >= p.endMs) return if (lo == ps.size - 1) len.toFloat() else p.charEnd.toFloat()
            val f = (t - p.startMs).toFloat() / (p.endMs - p.startMs).coerceAtLeast(1)
            return p.charStart + (p.charEnd - p.charStart) * f
        }
        val end = sweepEnd[i]
        if (t >= end) return len.toFloat()
        return len * ((t - l.startMs).toFloat() / (end - l.startMs).coerceAtLeast(1))
    }

    fun singleLineAt(t: Long, leadMs: Long = 120): Int {
        val m = mainLines
        if (m.isEmpty() || lines[m[0]].startMs > t + leadMs) return -1
        val tt = t + leadMs
        var lo = 0
        var hi = m.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (lines[m[mid]].startMs <= tt) lo = mid else hi = mid - 1
        }
        val i = m[lo]
        return if (t <= singleLineEnd(i)) i else -1
    }

    fun singleLineEnd(i: Int): Long {
        val l = lines[i]
        val nm = nextMainStart[i]
        return when {
            l.hasPieces -> l.endMs
            nm == Long.MAX_VALUE -> l.startMs + 4000
            else -> min(nm, l.startMs + max(1600L, 95L * l.text.length))
        }
    }

    fun latestStarted(t: Long): Int {
        val m = mainLines
        if (m.isEmpty() || lines[m[0]].startMs > t) return -1
        var lo = 0
        var hi = m.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (lines[m[mid]].startMs <= t) lo = mid else hi = mid - 1
        }
        return m[lo]
    }
}

/** Synced lyrics ready for the island, with the listener's own lyric shift. */
class IslandLyrics(val timeline: IslandTimeline, val offsetMs: Long = 0L) {
    val synced: Boolean get() = true

    companion object {
        fun from(lyrics: Lyrics?, shiftMs: Long = 0L): IslandLyrics? {
            val timed = lyrics as? Lyrics.Timed ?: return null
            val src: List<LyricLine> = timed.lines.sortedBy { it.atMs }.filter { it.text.isNotBlank() }
            if (src.isEmpty()) return null
            val lines = src.mapIndexed { i, l ->
                val end = if (l.words.isNotEmpty()) l.words.maxOf { it.endMs } else {
                    val next = src.getOrNull(i + 1)?.atMs
                    if (next != null && next > l.atMs) next else l.atMs + max(1600L, 95L * l.text.length)
                }
                IslandLine(l.text, l.atMs, max(end, l.atMs + 1), l.words)
            }
            return IslandLyrics(IslandTimeline(lines), shiftMs)
        }
    }
}
