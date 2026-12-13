package dev.trrrst.watch.data

import dev.trrrst.watch.data.StepStats.Best
import dev.trrrst.watch.data.StepStats.Period
import dev.trrrst.watch.data.StepStore.DayEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class StepStatsTest {
    private val sunday = LocalDate.of(2026, 12, 13)
    private fun day(date: String, steps: Int) = DayEntry(date, steps, steps / 2)
    /** One day after another, the last one on [end]. */
    private fun run(end: LocalDate, vararg steps: Int) =
        steps.mapIndexed { i, s -> day(end.minusDays((steps.size - 1 - i).toLong()).toString(), s) }
    private fun stats(h: List<DayEntry>, today: LocalDate = sunday, goal: Int? = 1000) = StepStats.of(h, goal, today)!!

    @Test fun nothingWithoutHistory() {
        assertNull(StepStats.of(emptyList(), 1000, sunday))
        assertNull(StepStats.of(listOf(day("not a date", 5)), 1000, sunday))
    }

    @Test fun weekRunsMondayToSunday() {
        // Sun 6 Dec belongs to the week before; Mon 7 Dec starts this one.
        val h = run(sunday, 9000, 100, 200, 300, 400, 500, 600, 50)
        assertEquals(Period(2150, 350), stats(h).week)   // today is in the total, not the average
        assertEquals(Period(50, null), stats(run(sunday.plusDays(1), 700, 50), sunday.plusDays(1)).week)
    }

    @Test fun monthStartsOnTheFirst() {
        val h = listOf(day("2026-11-30", 5000), day("2026-12-01", 100), day("2026-12-12", 300), day("2026-12-13", 7))
        assertEquals(Period(407, 200), stats(h).month)   // days without data aren't averaged
    }

    @Test fun noDataInThisWeekOrMonth() {
        val s = stats(listOf(day("2026-11-20", 5000)))
        assertNull(s.week)
        assertNull(s.month)
    }

    @Test fun weekAndStreakCrossNewYear() {
        val friday = LocalDate.of(2027, 1, 1)
        val s = stats(run(friday, 1000, 1000, 1000, 1000, 1000), friday)
        assertEquals(5000, s.week!!.total)
        assertEquals(Period(1000, null), s.month)
        assertEquals(5, s.streak)
        assertEquals(Best(LocalDate.of(2026, 12, 28), 5000), s.bestWeek)
    }

    @Test fun todayExtendsButDoesntBreakAStreak() {
        assertEquals(2, stats(run(sunday, 0, 1000, 1500, 10)).streak)
        assertEquals(3, stats(run(sunday, 0, 1000, 1500, 1000)).streak)
    }

    @Test fun missedDayBreaksTheStreak() {
        val s = stats(run(sunday, 1000, 1000, 1000, 999, 1000, 10))
        assertEquals(1, s.streak)
        assertEquals(3, s.bestStreak)
    }

    @Test fun gapBreaksTheStreak() {
        val s = stats(listOf(day("2026-12-09", 2000), day("2026-12-10", 2000), day("2026-12-12", 2000)))
        assertEquals(1, s.streak)
        assertEquals(2, s.bestStreak)
        // ...also right before an unfinished day
        assertEquals(0, stats(listOf(day("2026-12-11", 2000), day("2026-12-13", 10))).streak)
    }

    /** Just after midnight yesterday still has the count from its last sync, e.g. 18:30. */
    @Test fun lastReadDayIsUnfinishedEvenIfItWasYesterday() {
        val s = stats(run(sunday.minusDays(1), 1000, 1000, 400))
        assertEquals(sunday.minusDays(1), s.upTo)
        assertEquals(2, s.streak)
        assertEquals(Period(2400, 1000), s.week)
    }

    @Test fun streakNeedsAGoal() {
        assertNull(stats(run(sunday, 1000), goal = null).streak)
        assertNull(stats(run(sunday, 1000), goal = 0).bestStreak)
    }

    @Test fun bests() {
        val s = stats(run(sunday, 4000, 100, 200, 300, 0, 0, 0, 3000))
        assertEquals(Best(LocalDate.of(2026, 12, 6), 4000), s.bestDay)
        assertEquals(Best(LocalDate.of(2026, 12, 6).minusDays(6), 4000), s.bestWeek)
        assertNull(stats(run(sunday, 0, 0)).bestDay)
        assertNull(stats(run(sunday, 0, 0)).bestWeek)
    }

    @Test fun daysAfterTodayAreIgnored() {
        val s = stats(listOf(day("2026-12-13", 500), day("2027-01-05", 9999)))
        assertEquals(sunday, s.upTo)
        assertEquals(500, s.bestDay!!.steps)
    }

    @Test fun progress() {
        assertEquals(0.5f, StepStatsText.progress(5000, 10000), 0.001f)
        assertEquals(1f, StepStatsText.progress(12000, 10000), 0.001f)
        assertEquals(0f, StepStatsText.progress(5000, 0), 0.001f)
    }

    @Test fun texts() {
        assertEquals("12,345 · 2,469 a day", StepStatsText.period(Period(12345, 2469)))
        assertEquals("50 so far", StepStatsText.period(Period(50, null)))
        assertEquals("no data yet", StepStatsText.period(null))
        assertEquals("1 day · best 8 days", StepStatsText.streak(1, 8))
        assertEquals("4,000 · 6 Dec", StepStatsText.bestDay(Best(LocalDate.of(2026, 12, 6), 4000), sunday))
        assertEquals("4,000 · week of 29 Dec 2025",
            StepStatsText.bestWeek(Best(LocalDate.of(2025, 12, 29), 4000), sunday))
        assertEquals("A streak is days in a row with 10,000 steps or more.", StepStatsText.note(10000, sunday, sunday))
        assertEquals("A streak is days in a row with 10,000 steps or more. " +
            "Steps were last read on 12 Dec; connect to update.",
            StepStatsText.note(10000, sunday.minusDays(1), sunday))
        assertEquals("Connect your watch once to load your step goal. Streaks need it.",
            StepStatsText.note(null, sunday, sunday))
    }
}
