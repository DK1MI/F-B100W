package dev.trrrst.watch.listen

import java.time.Duration
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** When the background listening test (PLAN Phase 3, step 1) runs. Pure, unit-tested.
 *
 *  Casio's manual (module 3589, "Auto Time Correction") says the watch connects to the
 *  phone four times a day at around [MANUAL_TIMES]; with auto time sync on, the user's
 *  watch called at about :30:30 (2026-11-23). The phone listens from [LEAD] before each
 *  time until [AFTER] after it. */
object ListenSchedule {
    val LEAD: Duration = Duration.ofMinutes(10)
    val AFTER: Duration = Duration.ofMinutes(20)
    val MANUAL_TIMES: List<LocalTime> = listOf(
        LocalTime.of(0, 30), LocalTime.of(6, 30), LocalTime.of(12, 30), LocalTime.of(18, 30),
    )

    /** One listening window: listen from [start] to [end]; the watch should sync at
     *  [syncAt] (the first of the times in [label], if windows were merged). */
    data class Window(val start: ZonedDateTime, val syncAt: ZonedDateTime, val end: ZonedDateTime, val label: String)

    /** The next window that hasn't ended yet. If it has already begun, listening starts
     *  [now]. Windows that overlap are merged into one.
     *
     *  The watch calls at [times] on its *own* clock, which keeps the UTC offset it was
     *  last set with ([watchOffsetMin], null = not known) until the next sync. So windows
     *  are planned for that clock as well as the phone's (PLAN Phase 8): both, because the
     *  watch may have switched to summer time by itself. Normally they're the same moments.
     *  Not only while the two differ *now*: the window planned the evening before summer
     *  time ends already has to be right for the morning after. */
    fun next(now: ZonedDateTime, times: List<LocalTime>, watchOffsetMin: Int? = null): Window {
        require(times.isNotEmpty()) { "no sync times" }
        val clocks = listOfNotNull(now.zone, watchOffsetMin?.let { ZoneOffset.ofTotalSeconds(it * 60) })
        val syncs = clocks
            .flatMap { zone ->
                val today = now.withZoneSameInstant(zone).toLocalDate()
                (-1L..2L).flatMap { d -> times.map { today.plusDays(d).atTime(it).atZone(zone) } }
            }
            .map { it.withZoneSameInstant(now.zone) }   // shown in the phone's time
            .distinct()
            .sorted()
            .filter { it.plus(AFTER).isAfter(now) }
        val first = syncs.first()
        var end = first.plus(AFTER)
        val inWindow = mutableListOf(first)
        for (s in syncs.drop(1)) {
            if (s.minus(LEAD).isAfter(end)) break
            inWindow += s
            end = maxOf(end, s.plus(AFTER))
        }
        val lead = first.minus(LEAD)
        val hm = DateTimeFormatter.ofPattern("HH:mm")
        return Window(
            if (lead.isAfter(now)) lead else now, first, end,
            inWindow.joinToString(", ") { it.format(hm) },
        )
    }

    /** Has the phone's UTC offset changed since the watch was last set? */
    fun clocksDiffer(watchOffsetMin: Int?, phoneOffsetMin: Int): Boolean =
        watchOffsetMin != null && watchOffsetMin != phoneOffsetMin

    /** Until when a listening run that ended at [now] counts as done: normally the [end]
     *  of its window. But if it just moved the watch to the phone's changed clock
     *  ([clockCorrected]), the watch calls again at the phone's next sync time, which can
     *  still be inside this (merged) window: then only until shortly before that. */
    fun doneUntil(
        now: ZonedDateTime, end: ZonedDateTime, clockCorrected: Boolean, times: List<LocalTime>,
    ): ZonedDateTime {
        if (!clockCorrected) return end
        val today = now.toLocalDate()
        val nextCall = listOf(today, today.plusDays(1))
            .flatMap { d -> times.map { d.atTime(it).atZone(now.zone) } }
            .filter { it.isAfter(now) }
            .min()
        if (!nextCall.isBefore(end)) return end
        // At least a minute from now, so this run's service has stopped before the next starts.
        return maxOf(nextCall.minus(LEAD), now.plusMinutes(1))
    }

    /** "Test the wake-up" (PLAN Phase 3, Part 2): starts [WAKE_TEST_LEAD] from now, so the
     *  user has time to swipe the app away and lock the phone, and lasts [WAKE_TEST_LENGTH]. */
    val WAKE_TEST_LEAD: Duration = Duration.ofMinutes(1)
    val WAKE_TEST_LENGTH: Duration = Duration.ofMinutes(5)
    const val WAKE_TEST_LABEL = "wake-up test"

    fun wakeTest(now: ZonedDateTime): Window {
        val start = now.plus(WAKE_TEST_LEAD).withNano(0)
        return Window(start, start, start.plus(WAKE_TEST_LENGTH), WAKE_TEST_LABEL)
    }

    /** A saved "done until" further ahead than this is ignored (e.g. the phone's clock
     *  was set back), so it can never block listening for long. */
    val DONE_UNTIL_MAX_AHEAD: Duration = Duration.ofDays(1)

    /** When to plan the next window from (ms): now, but never inside a window that has
     *  already run. [doneUntil] is the end of the last window that finished (0 = none).
     *
     *  On 25 Nov the watch's 12:30 call ended that window at 12:30:40; opening the app at
     *  12:42 planned from "now", restarted the 12:30 window until 12:50, and the wake-up
     *  test set at 12:43 was ignored as "already listening". */
    fun planFrom(now: Long, notBefore: Long, doneUntil: Long): Long {
        val done = if (doneUntil - now > DONE_UNTIL_MAX_AHEAD.toMillis()) 0L else doneUntil
        return maxOf(now, notBefore, done)
    }
}
