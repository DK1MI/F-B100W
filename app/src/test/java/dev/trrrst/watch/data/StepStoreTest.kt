package dev.trrrst.watch.data

import dev.trrrst.watch.ble.Protocol.StepRecord
import dev.trrrst.watch.data.StepStore.DayEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Calendar
import java.util.GregorianCalendar

class StepStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val file get() = File(tmp.root, "steps.json")
    private fun store() = StepStore(tmp.root)

    /** What the watch sends on 13 Dec at [hour]: today, and [yesterday] (null = no data). */
    private fun record(today: Int, yesterday: Int?, hour: Int = 18) = StepRecord(
        GregorianCalendar(2026, Calendar.DECEMBER, 13, hour, 30, 0), today, today / 3,
        listOf(StepRecord.Hour(17, today, today / 3)), emptyList(),
        listOf(StepRecord.Day(1, yesterday, yesterday?.let { it / 3 })),
    )

    @Test fun syncIsSavedAndLoadedAgain() {
        store().ingest(record(900, 1403))
        val s = store()
        assertEquals(listOf(DayEntry("2026-12-12", 1403, 467), DayEntry("2026-12-13", 900, 300)), s.history())
        assertEquals(900, s.last!!.todaySteps)
        assertEquals(mapOf(17 to 900), s.last!!.hourly)
        assertFalse(File(tmp.root, "steps.json.tmp").exists())
    }

    @Test fun laterSyncRaisesButNeverLowersADay() {
        val s = store()
        s.ingest(record(900, 1403))
        s.ingest(record(2000, 1500))
        assertEquals(listOf(1500, 2000), s.history().map { it.steps })
        s.ingest(record(0, 0))   // e.g. the watch was reset
        assertEquals(listOf(1500, 2000), s.history().map { it.steps })
        assertEquals(0, s.last!!.todaySteps)   // the live count still shows what the watch says
    }

    @Test fun importKeepsTheHigherCount() {
        val s = store()
        s.ingest(record(900, 1403))
        val m = s.importDays(listOf(
            DayEntry("2026-11-29", 21443, 7319), DayEntry("2026-12-12", 1000, 900), DayEntry("2026-12-13", 950, 310)))
        assertEquals(StepHistory.Merged(added = 1, updated = 1, unchanged = 1), m)
        assertEquals(listOf(21443, 1403, 950), store().history().map { it.steps })
        assertEquals(900, s.last!!.todaySteps)
    }

    @Test fun importIntoAnEmptyAppThenAgain() {
        val s = store()
        val days = listOf(DayEntry("2026-12-11", 4487, 1603), DayEntry("2026-12-12", 1403, 510))
        assertEquals(StepHistory.Merged(2, 0, 0), s.importDays(days))
        assertNotNull(s.last)
        assertEquals(StepHistory.Merged(0, 0, 2), s.importDays(days))   // no duplicates
        assertEquals(days, store().history())
    }

    @Test fun damagedFileIsKeptAside() {
        val cut = """{"days":[{"date":"2026-11-29","steps":21443,"dist"""
        file.writeText(cut)
        val s = store()
        assertTrue(s.history().isEmpty())
        assertNotNull(s.damagedAt())
        s.ingest(record(900, null))
        val aside = tmp.root.listFiles()!!.single { it.name.startsWith("steps-damaged-") }
        assertEquals(cut, aside.readText())
        assertEquals(1, store().history().size)
    }

    @Test fun emptyFileCountsAsDamaged() {
        file.writeText("")
        assertNotNull(store().damagedAt())
    }

    @Test fun oneBadDayDoesntLoseTheRest() {
        file.writeText("""{"days":[{"date":"2026-11-29","steps":21443,"distance":7319},{"date":"2026-11-30"}]}""")
        val s = store()
        assertEquals(1, s.history().size)
        assertNull(s.damagedAt())
        assertEquals(21443, s.last!!.todaySteps)   // days only, as older versions wrote
    }

    @Test fun interruptedSaveLeavesTheOldHistory() {
        store().ingest(record(900, 1403))
        File(tmp.root, "steps.json.tmp").writeText("""{"days":[{"da""")   // killed mid-write
        val s = store()
        assertEquals(2, s.history().size)
        s.ingest(record(1000, 1403))
        assertEquals(listOf(1403, 1000), store().history().map { it.steps })
    }
}
