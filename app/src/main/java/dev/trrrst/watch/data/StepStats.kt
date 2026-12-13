package dev.trrrst.watch.data

import dev.trrrst.watch.data.StepStore.DayEntry
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/** Totals, streaks and bests from the step history (PLAN Phase 6). Pure, unit-tested.
 *
 *  The newest day in the history ([Stats.upTo]) is unfinished: the watch was last read
 *  during that day, so its count is only "so far", even when that day was yesterday. It
 *  counts towards totals and bests and can extend a streak, but it can't break a streak
 *  and is left out of averages. */
object StepStats {
    /** [average] is per finished day with data; null if there is none yet. */
    data class Period(val total: Int, val average: Int?)
    data class Best(val from: LocalDate, val steps: Int)
    data class Stats(
        val upTo: LocalDate,
        /** Null = no data for this week / month yet. */
        val week: Period?, val month: Period?,
        /** Days in a row at or over the goal; null = goal unknown. */
        val streak: Int?, val bestStreak: Int?,
        /** Null = no steps at all. [bestWeek] starts on its Monday. */
        val bestDay: Best?, val bestWeek: Best?,
    )

    /** Null if there is no history. Past days are compared with the current [goal]: older
     *  goals aren't recorded anywhere. */
    fun of(history: List<DayEntry>, goal: Int?, today: LocalDate): Stats? {
        val days = history.mapNotNull { d ->
            runCatching { LocalDate.parse(d.date) }.getOrNull()?.let { it to d.steps }
        }.filter { it.first <= today }.toMap().toSortedMap()
        if (days.isEmpty()) return null
        val upTo = days.lastKey()

        fun period(from: LocalDate): Period? {
            val inside = days.filterKeys { it >= from }
            if (inside.isEmpty()) return null
            val finished = inside.filterKeys { it < upTo }.values
            return Period(inside.values.sum(), if (finished.isEmpty()) null else finished.sum() / finished.size)
        }

        fun best(m: Map<LocalDate, Int>) =
            m.maxByOrNull { it.value }?.takeIf { it.value > 0 }?.let { Best(it.key, it.value) }

        val streaks = goal?.takeIf { it > 0 }?.let { streaks(days, it, upTo) }
        return Stats(
            upTo, period(monday(today)), period(today.withDayOfMonth(1)),
            streaks?.first, streaks?.second,
            best(days), best(days.entries.groupBy({ monday(it.key) }, { it.value }).mapValues { it.value.sum() }),
        )
    }

    /** Current and best. A day that isn't in the history breaks a streak. */
    private fun streaks(days: Map<LocalDate, Int>, goal: Int, upTo: LocalDate): Pair<Int, Int> {
        var run = 0
        var best = 0
        var previous: LocalDate? = null
        for ((date, steps) in days) {
            if (previous != null && previous.plusDays(1) != date) run = 0
            if (steps >= goal) run++ else if (date != upTo) run = 0
            best = maxOf(best, run)
            previous = date
        }
        return run to best
    }

    private fun monday(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
}

/** The texts of the stats card and the goal ring. Pure, unit-tested. */
object StepStatsText {
    const val NO_GOAL = "Connect your watch once to load your step goal."

    fun number(n: Int): String = "%,d".format(Locale.UK, n)

    /** How much of the ring is filled, 0..1. */
    fun progress(steps: Int, goal: Int): Float =
        if (goal <= 0) 0f else (steps.toFloat() / goal).coerceIn(0f, 1f)

    fun period(p: StepStats.Period?): String = when {
        p == null -> "no data yet"
        p.average == null -> "${number(p.total)} so far"
        else -> "${number(p.total)} · ${number(p.average)} a day"
    }

    fun streak(current: Int, best: Int): String = "${days(current)} · best ${days(best)}"

    fun bestDay(b: StepStats.Best?, today: LocalDate): String =
        b?.let { "${number(it.steps)} · ${date(it.from, today)}" } ?: "no steps yet"

    fun bestWeek(b: StepStats.Best?, today: LocalDate): String =
        b?.let { "${number(it.steps)} · week of ${date(it.from, today)}" } ?: "no steps yet"

    fun note(goal: Int?, upTo: LocalDate, today: LocalDate): String {
        val streak = if (goal == null) "$NO_GOAL Streaks need it."
            else "A streak is days in a row with ${number(goal)} steps or more."
        return if (upTo == today) streak
            else "$streak Steps were last read on ${date(upTo, today)}; connect to update."
    }

    private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

    private fun date(d: LocalDate, today: LocalDate): String =
        d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "d MMM" else "d MMM yyyy", Locale.UK))
}
