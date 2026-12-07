package com.utako.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ListeningStreakTest {
    private val today = LocalDate.of(2026, 12, 7)
    private fun ago(days: Long): LocalDate = today.minusDays(days)
    private fun dates(vararg daysAgo: Long): Set<LocalDate> = daysAgo.map(::ago).toSet()
    private fun state(listened: Set<LocalDate>, recovered: Set<LocalDate> = emptySet()) =
        listeningStreak(listened, recovered, today)

    @Test fun noHistoryHasNoStreakOrRecovery() {
        val streak = state(emptySet())
        assertEquals(0, streak.count)
        assertEquals(0, streak.recoveriesUsed)
        assertFalse(streak.canRecover)
        assertTrue(streak.recoveredDates.isEmpty())
    }

    @Test fun todayStartsAtOne() {
        val streak = state(dates(0))
        assertEquals(1, streak.count)
        assertFalse(streak.canRecover)
    }

    @Test fun yesterdayKeepsStreakUntilTodayEnds() {
        val streak = state(dates(3, 2, 1))
        assertEquals(3, streak.count)
        assertEquals(0, streak.recoveriesUsed)
        assertTrue(streak.recoverableDates.isEmpty())
    }

    @Test fun todayExtendsYesterdayWithoutRecovery() {
        val streak = state(dates(2, 1, 0))
        assertEquals(3, streak.count)
        assertFalse(streak.canRecover)
    }

    @Test fun missedDayKeepsEarnedLengthButDoesNotCountPendingDay() {
        val streak = state(dates(4, 3, 2))
        assertEquals(3, streak.count)
        assertEquals(listOf(ago(1)), streak.recoverableDates)
        assertTrue(streak.canRecover)
        assertEquals(0, streak.recoveriesUsed)
        assertTrue(streak.recoveredDates.isEmpty())
    }

    @Test fun recoveryCountsExactlyOneDayAndPersistsOnlyThatDate() {
        val streak = recoverListeningStreak(dates(4, 3, 2), emptySet(), today)
        assertEquals(4, streak.count)
        assertEquals(1, streak.recoveriesUsed)
        assertEquals(dates(1), streak.recoveredDates)
        assertFalse(streak.canRecover)
    }

    @Test fun allFiveRecoveriesAreManualAndChronological() {
        val listened = dates(7, 6)
        var streak = state(listened)
        assertEquals(2, streak.count)
        assertEquals((5L downTo 1L).map(::ago), streak.recoverableDates)
        repeat(STREAK_RECOVERY_LIMIT) { index ->
            streak = recoverListeningStreak(listened, streak.recoveredDates, today)
            assertEquals(3 + index, streak.count)
            assertEquals(index + 1, streak.recoveriesUsed)
            assertEquals((5L downTo (5L - index)).map(::ago).toSet(), streak.recoveredDates)
            assertEquals(index < 4, streak.canRecover)
        }
        assertEquals(streak, recoverListeningStreak(listened, streak.recoveredDates, today))
    }

    @Test fun todayListenedStillAllowsConnectingPreviousStreak() {
        val listened = dates(5, 4, 0)
        var streak = state(listened)
        assertEquals(3, streak.count)
        assertEquals(listOf(ago(3), ago(2), ago(1)), streak.recoverableDates)
        repeat(3) { index ->
            streak = recoverListeningStreak(listened, streak.recoveredDates, today)
            assertEquals(4 + index, streak.count)
            assertEquals(index + 1, streak.recoveriesUsed)
            assertEquals(index < 2, streak.canRecover)
        }
        assertEquals(dates(3, 2, 1), streak.recoveredDates)
    }

    @Test fun sixMissingDaysCannotBeRecovered() {
        val streak = state(dates(8, 7))
        assertEquals(0, streak.count)
        assertFalse(streak.canRecover)
        assertTrue(streak.recoverableDates.isEmpty())
        assertEquals(streak, recoverListeningStreak(dates(8, 7), emptySet(), today))
    }

    @Test fun sixMissingDaysStartNewStreakWhenTodayListened() {
        val streak = state(dates(8, 7, 0))
        assertEquals(1, streak.count)
        assertEquals(0, streak.recoveriesUsed)
        assertFalse(streak.canRecover)
    }

    @Test fun fiveUsedRecoveriesLeaveNoSixthAndResetBudget() {
        val listened = dates(7)
        val recovered = dates(6, 5, 4, 3, 2)
        val streak = state(listened, recovered)
        assertEquals(0, streak.count)
        assertEquals(0, streak.recoveriesUsed)
        assertFalse(streak.canRecover)
        assertTrue(streak.recoveredDates.isEmpty())
        assertEquals(streak, recoverListeningStreak(listened, recovered, today))
    }

    @Test fun persistedSixthRecoveryCannotExtendAnExhaustedStreak() {
        val streak = state(dates(7, 0), dates(6, 5, 4, 3, 2, 1))
        assertEquals(1, streak.count)
        assertEquals(0, streak.recoveriesUsed)
        assertTrue(streak.recoveredDates.isEmpty())
        assertFalse(streak.canRecover)
    }

    @Test fun fiveUsedRecoveriesAreStillValidWhenYesterdayActive() {
        val streak = state(dates(6), dates(5, 4, 3, 2, 1))
        assertEquals(6, streak.count)
        assertEquals(5, streak.recoveriesUsed)
        assertFalse(streak.canRecover)
    }

    @Test fun previousRecoveriesReduceRemainingGapBudget() {
        val recoverable = state(dates(7, 4), dates(6, 5))
        assertEquals(4, recoverable.count)
        assertEquals(2, recoverable.recoveriesUsed)
        assertEquals(listOf(ago(3), ago(2), ago(1)), recoverable.recoverableDates)

        val expired = state(dates(8, 5), dates(7, 6))
        assertEquals(0, expired.count)
        assertEquals(0, expired.recoveriesUsed)
        assertFalse(expired.canRecover)
        assertTrue(expired.recoveredDates.isEmpty())
    }

    @Test fun newStreakDoesNotBorrowOldRecoveriesAndGetsFiveMore() {
        val listened = dates(20, 6, 0)
        var streak = state(listened, dates(19, 18, 17, 16, 15))
        assertEquals(2, streak.count)
        assertEquals(0, streak.recoveriesUsed)
        assertTrue(streak.recoveredDates.isEmpty())
        assertEquals((5L downTo 1L).map(::ago), streak.recoverableDates)
        repeat(STREAK_RECOVERY_LIMIT) { index ->
            streak = recoverListeningStreak(listened, streak.recoveredDates, today)
            assertEquals(3 + index, streak.count)
            assertEquals(index + 1, streak.recoveriesUsed)
        }
        assertEquals(dates(5, 4, 3, 2, 1), streak.recoveredDates)
        assertFalse(streak.canRecover)
    }

    @Test fun insufficientOldBudgetDoesNotBlockNewStreaksRecoveryBudget() {
        val streak = state(dates(11, 4, 3), dates(10, 9, 8, 7, 6))
        assertEquals(2, streak.count)
        assertEquals(0, streak.recoveriesUsed)
        assertTrue(streak.recoveredDates.isEmpty())
        assertEquals(listOf(ago(2), ago(1)), streak.recoverableDates)
    }

    @Test fun oldSpentDatesCannotReconnectAfterRestartOrAnotherRecovery() {
        val listened = dates(11, 4, 3)
        val spent = dates(10, 9, 8, 7, 6)
        val before = state(listened, spent)
        val after = recoverListeningStreak(listened, spent, today)
        assertEquals(2, before.count)
        assertEquals(3, after.count)
        assertEquals(1, after.recoveriesUsed)
        assertEquals(after, state(listened, spent + after.recoveredDates))
    }

    @Test fun futureDatesNeverCountOrRemainPersisted() {
        val streak = state(dates(1, 0, -1), dates(-2, 0))
        assertEquals(2, streak.count)
        assertEquals(0, streak.recoveriesUsed)
        assertTrue(streak.recoveredDates.isEmpty())
        assertFalse(streak.canRecover)
        assertEquals(0, state(dates(-1), dates(-2)).count)
    }

    @Test fun recoveriesWithoutAListenedAnchorAndDuplicatesAreRemoved() {
        assertEquals(0, state(emptySet(), dates(2, 1)).count)
        val streak = state(dates(3, 2, 0), dates(4, 2, 1))
        assertEquals(4, streak.count)
        assertEquals(1, streak.recoveriesUsed)
        assertEquals(dates(1), streak.recoveredDates)
    }

    @Test fun separatePendingGapsShareOneBudget() {
        val streak = state(dates(7, 5, 3, 0), dates(6))
        assertEquals(5, streak.count)
        assertEquals(1, streak.recoveriesUsed)
        assertEquals(listOf(ago(4), ago(2), ago(1)), streak.recoverableDates)
    }

    @Test fun resetDropsEarlierPendingGapsAsWellAsRecoveries() {
        val streak = state(dates(12, 9, 1, 0), dates(11))
        assertEquals(2, streak.count)
        assertEquals(0, streak.recoveriesUsed)
        assertTrue(streak.recoveredDates.isEmpty())
        assertFalse(streak.canRecover)
    }

    @Test fun leapDayAndYearBoundariesUseCalendarDates() {
        val leap = listeningStreak(
            setOf(LocalDate.of(2024, 2, 28), LocalDate.of(2024, 3, 1)),
            emptySet(), LocalDate.of(2024, 3, 1),
        )
        assertEquals(2, leap.count)
        assertEquals(listOf(LocalDate.of(2024, 2, 29)), leap.recoverableDates)
        val newYear = listeningStreak(
            setOf(LocalDate.of(2025, 12, 31)), emptySet(), LocalDate.of(2026, 1, 1),
        )
        assertEquals(1, newYear.count)
        assertFalse(newYear.canRecover)
    }

    @Test fun hugeGapsAndLocalDateBoundsDoNotEnumerateCalendarHistory() {
        assertEquals(0, listeningStreak(setOf(LocalDate.MIN), emptySet(), LocalDate.MAX).count)
        val streak = listeningStreak(setOf(LocalDate.MIN, LocalDate.MAX), emptySet(), LocalDate.MAX)
        assertEquals(1, streak.count)
        assertFalse(streak.canRecover)
        assertEquals(1, listeningStreak(setOf(LocalDate.MIN), emptySet(), LocalDate.MIN).count)
    }

    @Test fun milestonesUseExactBoundariesWithoutColorDependencies() {
        val cases = mapOf(
            -1 to 0, 0 to 0, 9 to 0, 10 to 1, 49 to 1,
            50 to 2, 99 to 2, 100 to 3, 149 to 3, 150 to 4, 199 to 4, 200 to 5,
            Int.MAX_VALUE to (Int.MAX_VALUE / 50 + 1),
        )
        cases.forEach { (days, index) -> assertEquals("days=$days", index, streakMilestoneIndex(days)) }
    }
}
