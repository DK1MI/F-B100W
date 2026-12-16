package dev.trrrst.watch.widget

import dev.trrrst.watch.data.StepStore.DayEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetContentTest {
    /** Days of December 2026 with their steps. */
    private fun days(vararg d: Pair<Int, Int>) = d.map { (day, steps) -> DayEntry("2026-12-%02d".format(day), steps, 0) }
    private fun read(day: Int, time: String = "06:30:34") = "2026-12-%02d $time".format(day)

    /** 8 to 14 Dec: 7 finished days, averaging 9,000. 15 Dec is today's count so far. */
    private val week = days(
        8 to 6000, 9 to 12000, 10 to 9000, 11 to 9000, 12 to 10000, 13 to 7000, 14 to 10000, 15 to 300)

    @Test fun nothingSavedYet() = assertNull(WidgetContent.of(emptyList(), "", 10000))

    @Test fun averageOfTheLastSevenFinishedDays() {
        val c = WidgetContent.of(week, read(15), 10000)!!
        assertEquals("9,000", c.average)
        assertEquals("daily average", c.unit)
        assertEquals(0.9f, c.progress!!, 0.0001f)
        assertEquals("8–14 Dec", c.period)
    }

    @Test fun todaysCountIsLeftOut() {
        // A huge count so far today changes nothing.
        val c = WidgetContent.of(week.dropLast(1) + days(15 to 50000), read(15, "18:30:34"), 10000)!!
        assertEquals("9,000", c.average)
    }

    @Test fun olderDaysAreLeftOut() {
        val c = WidgetContent.of(days(1 to 99999) + week, read(15), 10000)!!
        assertEquals("9,000", c.average)
    }

    @Test fun streakOfFinishedDaysAtTheGoal() {
        // 12 Dec (10,000) and 14 Dec (10,000) reach it, 13 Dec (7,000) doesn't.
        assertEquals("1 day streak", WidgetContent.of(week, read(15), 10000)!!.streak)
        assertEquals("6 day streak", WidgetContent.of(week, read(15), 7000)!!.streak)
        assertEquals("7 day streak", WidgetContent.of(week, read(15), 6000)!!.streak)
    }

    @Test fun noStreakShowsTheLastFinishedDay() {
        val c = WidgetContent.of(week, read(15), 11000)!!
        assertEquals("Mon 14 Dec: 10,000", c.streak)
        assertEquals("Mon 14 Dec: 10,000", WidgetContent.of(week, read(15), null)!!.streak)
    }

    @Test fun aMissingDayBreaksTheStreak() {
        val c = WidgetContent.of(days(12 to 10000, 14 to 10000, 15 to 0), read(15), 10000)!!
        assertEquals("1 day streak", c.streak)
    }

    @Test fun missingDaysAreLeftOutOfTheAverage() {
        val c = WidgetContent.of(days(10 to 8000, 14 to 10000, 15 to 0), read(15), 10000)!!
        assertEquals("9,000", c.average)
        assertEquals("8–14 Dec", c.period)   // the range stays the same
    }

    @Test fun lastFinishedDayNotSaved() {
        // The watch was last read on 15 Dec, but nothing was saved for 14 Dec.
        val c = WidgetContent.of(days(12 to 8000, 15 to 0), read(15), 8000)!!
        assertEquals("8,000", c.average)
        assertEquals("8–14 Dec", c.period)
        assertEquals("", c.streak)
    }

    @Test fun onlyTodaySoFar() {
        val c = WidgetContent.of(days(15 to 4000), read(15), 10000)!!
        assertEquals("–", c.average)
        assertEquals(0f, c.progress!!, 0f)
        assertEquals(WidgetContent.NOT_YET, c.period)
        assertEquals("", c.streak)
        assertNull(WidgetContent.of(days(15 to 4000), read(15), null)!!.progress)
    }

    @Test fun noGoalAndOverTheGoal() {
        assertNull(WidgetContent.of(week, read(15), null)!!.progress)
        assertEquals(1f, WidgetContent.of(week, read(15), 5000)!!.progress!!, 0f)
    }

    @Test fun afterAnImportTheNewestDayIsUnfinished() {
        // No read time: the newest saved day, 15 Dec, may still be growing.
        val c = WidgetContent.of(week, "", 10000)!!
        assertEquals("9,000", c.average)
        assertEquals("8–14 Dec", c.period)
    }

    @Test fun septemberFitsToo() {
        // Locale.UK would say "Sept", one letter too many for the line.
        val c = WidgetContent.of(listOf(DayEntry("2027-09-29", 5000, 0)), "2027-09-30 06:30:34", 10000)!!
        assertEquals("23–29 Sep", c.period)
    }

    @Test fun rangeOverTwoMonthsAndYears() {
        assertEquals("28 Nov–4 Dec", WidgetContent.of(days(4 to 5000), read(5), 10000)!!.period)
        val newYear = WidgetContent.of(listOf(DayEntry("2027-01-02", 5000, 0)), "2027-01-03 06:30:34", 10000)!!
        assertEquals("27 Dec–2 Jan", newYear.period)
    }

    @Test fun staysTheSameUntilTheNextRead() {
        // The same saved data gives the same texts whenever it's drawn: nothing depends on today.
        assertEquals(WidgetContent.of(week, read(15), 10000), WidgetContent.of(week, read(15), 10000))
    }

    @Test fun neverSaysTodayAndFitsOneLine() {
        val all = listOf(
            WidgetContent.of(week, read(15), 10000)!!, WidgetContent.of(week, read(15), 6000)!!,
            WidgetContent.of(week, read(15), 11000)!!, WidgetContent.of(days(15 to 1), read(15), 1)!!,
        ).flatMap { listOf(it.period, it.streak, it.unit) }
        all.forEach {
            assertTrue(it, !it.contains("today", true) && !it.contains("yesterday", true))
            assertTrue(it, it.length <= 20)
        }
    }

    @Test fun sizesFitTheSpace() {
        assertEquals(100, WidgetSize.of(130, 220, 3).ring)          // limited by the width
        assertEquals(200 - 30 - 45, WidgetSize.of(300, 200, 3).ring) // by the height
        assertEquals(WidgetSize.of(130, 150, 2), WidgetSize.of(0, 0, 2))
        assertEquals(56, WidgetSize.of(40, 40, 3).ring)
        assertEquals(220, WidgetSize.of(900, 900, 3).ring)
        assertEquals(200 - 30 - 58, WidgetSize.of(300, 200, 3, fontScale = 1.3f).ring)
    }

    @Test fun longCountsStayInsideTheRing() {
        // Monospace letters are 0.6 of their height wide; the inside of the ring is 0.86 of it.
        listOf("0", "9,679", "23,456", "123,456").forEach {
            val s = WidgetSize.of(170, 200, 3, chars = it.length)
            assertTrue(it, it.length * 0.6f * s.stepsText < s.ring * 0.8f)
        }
        // "daily average" under it, in ordinary letters (at most about 0.55 of their height wide).
        listOf(56, 100, 220).forEach { ring ->
            val s = WidgetSize.of(ring + 30, 300, 2)
            assertTrue("$ring", WidgetContent.UNIT.length * 0.55f * s.goalText < s.ring * 0.8f)
        }
    }
}
