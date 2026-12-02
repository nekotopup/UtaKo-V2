package com.utako.app.player

import com.utako.app.data.LyricLine

/** Same song clock as Now playing: clipping start plus the listener's per-song shift. */
internal fun lockScreenLyricIndex(lines: List<LyricLine>, positionMs: Long, trimStartMs: Long, shiftMs: Int): Int {
    val sung = positionMs + trimStartMs + shiftMs
    var low = 0
    var high = lines.lastIndex
    while (low <= high) {
        val middle = (low + high).ushr(1)
        if (lines[middle].atMs <= sung) low = middle + 1 else high = middle - 1
    }
    return high
}

internal fun showLockScreenLyrics(
    enabled: Boolean, permission: Boolean, playing: Boolean, interactive: Boolean, locked: Boolean,
    unlockedSinceScreenOff: Boolean = false,
): Boolean = enabled && permission && playing && interactive && locked && !unlockedSinceScreenOff
