package com.utako.app.data

import java.time.LocalDate

const val STREAK_RECOVERY_LIMIT = 5

data class ListeningStreak(
    /** Listened and actually recovered days; pending missing days never count. */
    val count: Int,
    val recoveriesUsed: Int,
    /** Unrecovered past days, oldest first. Today is never missing until tomorrow. */
    val recoverableDates: List<LocalDate>,
    /** Only this streak's valid recoveries. Add to the persisted spent-date ledger; keep old spent dates too. */
    val recoveredDates: Set<LocalDate>,
) {
    val canRecover: Boolean get() = recoverableDates.isNotEmpty()
}

/**
 * [listenedDays] already qualify for at least 30 seconds of listening per day.
 * A recoverable gap preserves earned days, including any listening since the gap.
 * A gap exceeding the remaining budget starts a new streak at the next listened day.
 * Work is bounded by supplied dates, not the calendar distance between them.
 */
fun listeningStreak(
    listenedDays: Set<LocalDate>,
    recoveredDates: Set<LocalDate>,
    today: LocalDate,
): ListeningStreak {
    val listened = listenedDays.filterTo(mutableSetOf()) { !it.isAfter(today) }
    val recovered = recoveredDates.filterTo(mutableSetOf()) { it.isBefore(today) && it !in listened }
    val active = (listened + recovered).sorted()
    val currentRecovered = linkedSetOf<LocalDate>()
    val missing = mutableListOf<LocalDate>()
    var count = 0
    var previous: LocalDate? = null

    for (day in active) {
        val isRecovered = day !in listened
        val last = previous
        if (last == null) {
            // A recovery cannot seed a streak without a qualifying listen.
            if (isRecovered) continue
        } else {
            val gap = day.toEpochDay() - last.toEpochDay() - 1
            val budgetNeeded = gap + missing.size + currentRecovered.size + if (isRecovered) 1 else 0
            if (budgetNeeded > STREAK_RECOVERY_LIMIT) {
                count = 0
                currentRecovered.clear()
                missing.clear()
                previous = null
                if (isRecovered) continue
            } else {
                // At most five dates, even when input spans centuries.
                repeat(gap.toInt()) { missing += last.plusDays(it.toLong() + 1) }
            }
        }
        count++
        if (isRecovered) currentRecovered += day
        previous = day
    }

    previous?.let { last ->
        val gap = (today.toEpochDay() - last.toEpochDay() - 1).coerceAtLeast(0)
        if (gap + missing.size + currentRecovered.size > STREAK_RECOVERY_LIMIT) {
            return ListeningStreak(0, 0, emptyList(), emptySet())
        }
        repeat(gap.toInt()) { missing += last.plusDays(it.toLong() + 1) }
    }
    return ListeningStreak(count, currentRecovered.size, missing.toList(), currentRecovered.toSet())
}

/** Spend one recovery on the earliest missing day, or return the unchanged normalized state. */
fun recoverListeningStreak(
    listenedDays: Set<LocalDate>,
    recoveredDates: Set<LocalDate>,
    today: LocalDate,
): ListeningStreak {
    val streak = listeningStreak(listenedDays, recoveredDates, today)
    val next = streak.recoverableDates.firstOrNull() ?: return streak
    return listeningStreak(listenedDays, recoveredDates + next, today)
}

/** 0 below 10, 1 at 10–49, then a new milestone every 50 days. */
fun streakMilestoneIndex(days: Int): Int = if (days < 10) 0 else days / 50 + 1
