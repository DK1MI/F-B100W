package dev.trrrst.watch.widget

import dev.trrrst.watch.SyncJob
import dev.trrrst.watch.SyncTrigger
import dev.trrrst.watch.data.StepStore.DayEntry
import dev.trrrst.watch.data.StepStore.Snapshot
import dev.trrrst.watch.data.SyncRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class WidgetContentTest {
    private val london = ZoneId.of("Europe/London")
    private fun ms(d: Int, h: Int, m: Int) = ZonedDateTime.of(2026, 12, d, h, m, 35, 0, london).toInstant().toEpochMilli()
    private fun snap(steps: Int = 9679, time: String = "2026-12-13 18:30:34") =
        Snapshot(time, time, steps, 7000, emptyMap(), listOf(DayEntry("2026-12-13", steps, 7000)))
    private fun steps(d: Int, h: Int, ok: Boolean = true) =
        SyncRecord(ms(d, h, 30), SyncTrigger.BACKGROUND, ok, steps = 1, job = SyncJob.STEPS)
    private fun time(d: Int, h: Int, ok: Boolean = true) =
        SyncRecord(ms(d, h, 30), SyncTrigger.BACKGROUND, ok, job = SyncJob.TIME)
    private fun of(s: Snapshot?, goal: Int? = 10000, vararg r: SyncRecord) =
        WidgetContent.of(s, goal, r.toList(), london)

    @Test fun nothingSavedYet() = assertNull(of(null))

    @Test fun stepsJustRead() {
        val c = of(snap(), 10000, steps(13, 18), time(13, 12))!!
        assertEquals("9,679", c.steps)
        assertEquals("of 10,000", c.goal)
        assertEquals(0.9679f, c.progress!!, 0.0001f)
        assertEquals("Sun 13 Dec", c.day)
        assertEquals("Steps at 18:30", c.read)
        assertEquals("", c.synced)
    }

    @Test fun laterTimeSyncIsShownSeparately() {
        val c = of(snap(2000, "2026-12-13 06:30:34"), 10000, time(13, 12), steps(13, 6))!!
        assertEquals("Steps at 06:30", c.read)
        assertEquals("Synced 12:30", c.synced)
    }

    @Test fun afterMidnightTheCountKeepsItsOwnDay() {
        val c = of(snap(), 10000, time(14, 0), steps(13, 18))!!
        assertEquals("Sun 13 Dec", c.day)
        assertEquals("Synced 14 Dec 00:30", c.synced)
    }

    @Test fun failedSyncsAreSkipped() {
        assertEquals("Synced 12:30",
            of(snap(time = "2026-12-13 06:30:34"), 1, steps(13, 18, ok = false).copy(steps = null), time(13, 12), steps(13, 6))!!.synced)
    }

    @Test fun stepsReadWhenSettingTheTimeFailed() {
        // Not a sync that worked, but the steps are newer than the last one that did.
        assertEquals("", of(snap(), 10000, steps(13, 18, ok = false), time(13, 12))!!.synced)
    }

    @Test fun noGoalAndOverTheGoal() {
        val none = of(snap(), null)!!
        assertNull(none.progress)
        assertEquals("steps", none.goal)
        assertEquals(1f, of(snap(23456))!!.progress!!, 0f)
        assertEquals("23,456", of(snap(23456))!!.steps)
    }

    @Test fun importedHistoryHasADayButNoReadTime() {
        val c = of(snap(time = ""))!!
        assertEquals("Sun 13 Dec", c.day)
        assertEquals("", c.read)
        assertEquals("", of(snap(time = "").copy(daily = emptyList()))!!.day)
    }

    @Test fun neverSaysToday() {
        val c = of(snap(), 10000, time(14, 0), steps(13, 18))!!
        listOf(c.day, c.read, c.synced, c.goal).forEach { assertTrue(it, !it.contains("today", true)) }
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
    }
}
