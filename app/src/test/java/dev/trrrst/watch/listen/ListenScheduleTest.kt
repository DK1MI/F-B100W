package dev.trrrst.watch.listen

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ListenScheduleTest {
    private val london = ZoneId.of("Europe/London")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0) =
        ZonedDateTime.of(y, mo, d, h, mi, s, 0, london)
    private val manual = ListenSchedule.MANUAL_TIMES
    private fun eight() = listOf(LocalTime.of(8, 0))

    @Test fun laterTodayStartsTenMinutesEarly() {
        val w = ListenSchedule.next(at(2026, 11, 18, 6, 0), eight())
        assertEquals(at(2026, 11, 18, 7, 50), w.start)
        assertEquals(at(2026, 11, 18, 8, 0), w.syncAt)
        assertEquals(at(2026, 11, 18, 8, 20), w.end)
        assertEquals("08:00", w.label)
    }

    @Test fun passedWindowMeansTomorrow() {
        val w = ListenSchedule.next(at(2026, 11, 18, 9, 0), eight())
        assertEquals(at(2026, 11, 19, 7, 50), w.start)
        assertEquals(at(2026, 11, 19, 8, 0), w.syncAt)
    }

    @Test fun insideWindowStartsNow() {
        val now = at(2026, 11, 18, 8, 5)
        val w = ListenSchedule.next(now, eight())
        assertEquals(now, w.start)
        assertEquals(at(2026, 11, 18, 8, 20), w.end)
    }

    @Test fun windowEndMeansNextOne() {
        val w = ListenSchedule.next(at(2026, 11, 18, 8, 20), eight())
        assertEquals(at(2026, 11, 19, 7, 50), w.start)
    }

    @Test fun manualTimesInOrder() {
        val w = ListenSchedule.next(at(2026, 11, 18, 2, 6), manual)
        assertEquals(at(2026, 11, 18, 6, 20), w.start)
        assertEquals(at(2026, 11, 18, 6, 30), w.syncAt)
        val evening = ListenSchedule.next(at(2026, 11, 18, 13, 0), manual)
        assertEquals(at(2026, 11, 18, 18, 20), evening.start)
    }

    @Test fun windowAroundMidnight() {
        // 00:20 to 00:50 for the 00:30 sync; at 00:40 it's still running.
        val w = ListenSchedule.next(at(2026, 11, 18, 0, 40), manual)
        assertEquals(at(2026, 11, 18, 0, 40), w.start)
        assertEquals(at(2026, 11, 18, 0, 50), w.end)
        val late = ListenSchedule.next(at(2026, 11, 18, 23, 0), manual)
        assertEquals(at(2026, 11, 19, 0, 20), late.start)
    }

    @Test fun nearbyTimesAreMerged() {
        val times = manual + LocalTime.of(6, 45)
        val w = ListenSchedule.next(at(2026, 11, 18, 2, 0), times)
        assertEquals(at(2026, 11, 18, 6, 20), w.start)
        assertEquals(at(2026, 11, 18, 6, 30), w.syncAt)
        assertEquals(at(2026, 11, 18, 7, 5), w.end)
        assertEquals("06:30, 06:45", w.label)
    }

    @Test fun summerTimeStartKeepsWallClock() {
        // UK clocks go forward on 29 March 2026 at 01:00.
        val w = ListenSchedule.next(at(2026, 3, 28, 20, 0), eight())
        assertEquals(at(2026, 3, 29, 8, 0), w.syncAt)
        assertEquals(1, w.syncAt.offset.totalSeconds / 3600)
    }

    @Test fun wakeTestStartsInOneMinuteForFive() {
        val w = ListenSchedule.wakeTest(ZonedDateTime.of(2026, 11, 21, 14, 0, 12, 345_000_000, london))
        assertEquals(at(2026, 11, 21, 14, 1, 12), w.start)
        assertEquals(w.start, w.syncAt)
        assertEquals(at(2026, 11, 21, 14, 6, 12), w.end)
        assertEquals("wake-up test", w.label)
    }

    @Test fun wakeTestCrossesMidnight() {
        val w = ListenSchedule.wakeTest(at(2026, 11, 21, 23, 59, 30))
        assertEquals(at(2026, 11, 22, 0, 0, 30), w.start)
        assertEquals(at(2026, 11, 22, 0, 5, 30), w.end)
    }

    private fun ms(z: ZonedDateTime) = z.toInstant().toEpochMilli()
    private fun zoned(t: Long) = java.time.Instant.ofEpochMilli(t).atZone(london)

    @Test fun finishedWindowIsNotRestarted() {
        // 25 Nov: the 12:30 window ended at 12:30:40 (watch called), saved as done until
        // 12:50. Opening the app at 12:42 must plan 18:20, not restart 12:30.
        val now = ms(at(2026, 11, 25, 12, 42, 55))
        val from = ListenSchedule.planFrom(now, 0L, ms(at(2026, 11, 25, 12, 50)))
        val w = ListenSchedule.next(zoned(from), manual)
        assertEquals(at(2026, 11, 25, 18, 20), w.start)
        assertEquals(at(2026, 11, 25, 18, 30), w.syncAt)
    }

    @Test fun oldDoneUntilHasNoEffect() {
        val now = ms(at(2026, 11, 25, 12, 25))
        assertEquals(now, ListenSchedule.planFrom(now, 0L, ms(at(2026, 11, 25, 6, 50))))
        assertEquals(now, ListenSchedule.planFrom(now, 0L, 0L))
    }

    @Test fun notBeforeStillWins() {
        val now = ms(at(2026, 11, 25, 12, 30, 40))
        val end = ms(at(2026, 11, 25, 12, 50))
        assertEquals(end, ListenSchedule.planFrom(now, end, 0L))
    }

    @Test fun doneUntilFarAheadIsIgnored() {
        // Clock set back by two days: a saved end that far ahead must not block listening.
        val now = ms(at(2026, 11, 25, 12, 25))
        assertEquals(now, ListenSchedule.planFrom(now, 0L, ms(at(2026, 11, 27, 12, 50))))
    }

    // ---- the watch on another clock than the phone (PLAN Phase 8)

    private fun inZone(zone: String, y: Int, mo: Int, d: Int, h: Int, mi: Int, s: Int = 0) =
        ZonedDateTime.of(y, mo, d, h, mi, s, 0, ZoneId.of(zone))

    /** The start of each window when every one runs to its end, as "dd HH:mm". */
    private fun starts(from: ZonedDateTime, offsetMin: Int?, n: Int): List<String> {
        var now = from
        val f = java.time.format.DateTimeFormatter.ofPattern("dd HH:mm")
        return (1..n).map {
            val w = ListenSchedule.next(now, manual, offsetMin)
            now = w.end
            w.start.format(f)
        }
    }

    @Test fun sameClockPlansNothingExtra() {
        val now = at(2026, 12, 14, 1, 0)
        assertEquals(ListenSchedule.next(now, manual), ListenSchedule.next(now, manual, 0))
        assertEquals(starts(now, null, 8), starts(now, 0, 8))
    }

    @Test fun afterTravelBothClocksAreCovered() {
        // Watch still on London time, phone in Paris: it calls at 07:30, 13:30… Paris time.
        assertEquals(
            listOf("14 06:20", "14 07:20", "14 12:20", "14 13:20", "14 18:20"),
            starts(inZone("Europe/Paris", 2026, 12, 14, 2, 0), 0, 5))
        // Phone in New York: five hours behind, on another date at first.
        assertEquals(
            listOf("13 19:20", "14 00:20", "14 01:20", "14 06:20"),
            starts(inZone("America/New_York", 2026, 12, 13, 19, 0), 0, 4))
    }

    @Test fun sixHoursApartIsTheSameSetOfTimes() {
        val now = inZone("Asia/Dhaka", 2026, 12, 14, 1, 0)
        assertEquals(starts(now, null, 6), starts(now, 0, 6))
    }

    @Test fun halfHourApartIsOneWindow() {
        val w = ListenSchedule.next(inZone("Asia/Kolkata", 2026, 12, 14, 3, 0), manual, 0)
        assertEquals(inZone("Asia/Kolkata", 2026, 12, 14, 5, 50), w.start)
        assertEquals(inZone("Asia/Kolkata", 2026, 12, 14, 6, 50), w.end)
        assertEquals("06:00, 06:30", w.label)
    }

    @Test fun summerTimeStart() {
        // 28 Mar 2027, 01:00 -> 02:00. The watch stays on winter time, or switches itself.
        assertEquals(
            listOf("28 00:20", "28 06:20", "28 07:20", "28 12:20", "28 13:20"),
            starts(at(2027, 3, 27, 20, 0), 0, 5))
    }

    @Test fun summerTimeEndIsPlannedBeforeTheChange() {
        // 31 Oct 2027, 02:00 -> 01:00. After the 00:30 window both clocks still agree, but
        // a watch that stays on summer time calls at 05:30 winter time.
        assertEquals(
            listOf("31 00:20", "31 05:20", "31 06:20", "31 11:20"),
            starts(at(2027, 10, 30, 20, 0), 60, 4))
    }

    @Test fun clocksDifferOnlyWhenKnown() {
        assertEquals(false, ListenSchedule.clocksDiffer(null, 60))
        assertEquals(false, ListenSchedule.clocksDiffer(60, 60))
        assertEquals(true, ListenSchedule.clocksDiffer(0, 60))
    }

    @Test fun doneUntilIsNormallyTheEnd() {
        val end = at(2026, 12, 14, 12, 50)
        assertEquals(end, ListenSchedule.doneUntil(at(2026, 12, 14, 12, 30, 40), end, false, manual))
        assertEquals(end, ListenSchedule.doneUntil(at(2026, 12, 14, 12, 30, 40), end, true, manual))
        // D pressed before the call, same clock: unchanged.
        assertEquals(end, ListenSchedule.doneUntil(at(2026, 12, 14, 12, 24), end, false, manual))
    }

    @Test fun correctedWatchCallsAgainInsideTheMergedWindow() {
        // London watch in Kolkata calls at 06:00 and gets the time, so it calls at 06:30 too.
        val k = "Asia/Kolkata"
        val end = inZone(k, 2026, 12, 14, 6, 50)
        val from = ListenSchedule.doneUntil(inZone(k, 2026, 12, 14, 6, 0, 40), end, true, manual)
        assertEquals(inZone(k, 2026, 12, 14, 6, 20), from)
        val w = ListenSchedule.next(from, manual, 330)
        assertEquals(from, w.start)
        assertEquals(inZone(k, 2026, 12, 14, 6, 30), w.syncAt)
    }

    @Test fun doneUntilLeavesTimeForTheServiceToStop() {
        val now = at(2026, 12, 14, 12, 25)
        assertEquals(now.plusMinutes(1), ListenSchedule.doneUntil(now, at(2026, 12, 14, 12, 50), true, manual))
    }
}
