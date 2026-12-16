package dev.trrrst.watch.data

import dev.trrrst.watch.data.StepStore.DayEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class StepCsvTest {
    private val today = LocalDate.of(2026, 12, 13)
    private val days = listOf(
        DayEntry("2026-11-29", 21443, 7319), DayEntry("2026-12-05", 0, 0), DayEntry("2026-12-12", 1403, 510),
    )

    private fun check(text: String, expected: List<DayEntry>, skipped: Int = 0) {
        val p = StepCsv.parse(text, today)
        assertEquals(expected, p.days)
        assertEquals(skipped, p.skipped)
    }

    @Test fun roundTrip() = check(StepCsv.encode(days), days)

    @Test fun exportFormat() = assertEquals(
        "date,steps,distance_m\r\n2026-12-12,1403,510\r\n", StepCsv.encode(days.takeLast(1)))

    @Test fun spreadsheetQuirks() {
        val one = listOf(DayEntry("2026-12-12", 1403, 510))
        check("﻿date,steps,distance_m\r\n2026-12-12,1403,510\r\n", one)
        check("date;steps;distance_m\n2026-12-12;1403;510\n;;\n", one)
        check("\"date\",\"steps\",\"distance_m\"\r\"2026-12-12\",\"1403\",\"510\"", one)
        check("date\tsteps\tdistance_m\n\n2026-12-12\t1403\t510", one)
        check("2026-12-12,1403,510", one)   // no header
        check("date,steps\n2026-12-12,1403", listOf(DayEntry("2026-12-12", 1403, 0)))
    }

    @Test fun badRowsAreSkippedAndCounted() = check(
        """date,steps,distance_m
            |2026-12-12,1403,510
            |13/12/2026,5,5
            |2026-02-30,5,5
            |2027-01-01,5,5
            |2026-12-01,-5,5
            |2026-12-01,many,5
            |2026-12-01,9999999,5
            |2026-12-01,5,far
            |hello""".trimMargin(),
        listOf(DayEntry("2026-12-12", 1403, 510)), skipped = 8)

    @Test fun repeatedDayCountsOnceWithTheHigherSteps() =
        check("2026-12-12,900,300\n2026-12-12,1403,510\n2026-12-12,7,1", listOf(DayEntry("2026-12-12", 1403, 510)))

    @Test fun otherFilesGiveNothing() {
        assertTrue(StepCsv.parse("", today).days.isEmpty())
        assertTrue(StepCsv.parse("%PDF-1.4\nname,price\nTea,3", today).days.isEmpty())
    }

    @Test fun fileName() = assertEquals("blunt-watch-steps-2026-12-13.csv", StepCsv.fileName(today))

    @Test fun importSummary() {
        assertEquals("Imported 120 days: 100 new, 8 updated, 12 already up to date. Skipped 2 rows that couldn't be read.",
            StepBackup.imported(StepHistory.Merged(100, 8, 12), 2))
        assertEquals("Imported 1 day: 1 new, 0 updated, 0 already up to date.",
            StepBackup.imported(StepHistory.Merged(1, 0, 0), 0))
        assertEquals(StepBackup.NOTHING_FOUND, StepBackup.imported(StepHistory.Merged(0, 0, 0), 4))
    }

    @Test fun lastExportLine() {
        val day = 24 * 60 * 60_000L
        val now = today.atTime(16, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        fun line(daysAgo: Long) = StepBackup.lastExportLine(now - daysAgo * day, now, ZoneOffset.UTC)
        assertTrue(StepBackup.lastExportLine(0, now, ZoneOffset.UTC).startsWith("Not exported from this phone yet."))
        assertEquals("Last export: today.", line(0))
        assertEquals("Last export: yesterday.", line(1))
        assertEquals("Last export: 13 days ago.", line(13))
        assertEquals("Last export: 3 weeks ago.", line(21))
        assertEquals("Last export: 4 weeks ago. Time for a new one.", line(30))
        assertEquals("Last export: 2 months ago. Time for a new one.", line(60))
    }
}
