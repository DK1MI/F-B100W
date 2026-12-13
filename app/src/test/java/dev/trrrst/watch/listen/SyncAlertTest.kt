package dev.trrrst.watch.listen

import dev.trrrst.watch.SyncJob
import dev.trrrst.watch.SyncMessages
import dev.trrrst.watch.SyncResult
import dev.trrrst.watch.SyncTrigger
import dev.trrrst.watch.data.SyncRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class SyncAlertTest {
    private val zone = ZoneId.of("Europe/London")
    private fun at(day: Int, h: Int, m: Int) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone)
    private fun ms(day: Int, h: Int, m: Int) = at(day, h, m).toInstant().toEpochMilli()
    private fun rec(
        time: Long, ok: Boolean = true, steps: Int? = null, job: SyncJob? = null,
        trigger: SyncTrigger = SyncTrigger.BACKGROUND, error: String? = null,
    ) = SyncRecord(time, trigger, ok, steps, error, job)

    @Test fun singleMissesStayQuiet() {
        // 9 Dec: 12:30 worked, 18:30 skipped.
        assertFalse(SyncAlert.shouldNotify(ms(9, 18, 50), ms(9, 12, 30), 0))
    }

    @Test fun aDayWithoutSyncNotifiesOncePerGap() {
        // 6–7 Dec: 06:30 worked, then nothing until 12:30 the next day.
        val lastOk = ms(6, 6, 30)
        assertFalse(SyncAlert.shouldNotify(ms(7, 0, 50), lastOk, 0))
        assertTrue(SyncAlert.shouldNotify(ms(7, 6, 50), lastOk, 0))
        assertFalse(SyncAlert.shouldNotify(ms(7, 12, 50), lastOk, alertedAt = ms(7, 6, 50)))
        // A new gap after a sync that worked notifies again.
        assertTrue(SyncAlert.shouldNotify(ms(10, 12, 50), ms(9, 12, 30), alertedAt = ms(7, 6, 50)))
    }

    @Test fun unknownStartNeverNotifies() {
        assertFalse(SyncAlert.shouldNotify(ms(7, 6, 50), 0, 0))
    }

    @Test fun lastOkIgnoresFailures() {
        assertEquals(5L, SyncAlert.lastOk(listOf(rec(9, ok = false), rec(5), rec(2))))
        assertEquals(0L, SyncAlert.lastOk(listOf(rec(9, ok = false))))
    }

    @Test fun likelyReasonIsTheMostCommonThenTheNewest() {
        val bt = MissReason.BLUETOOTH_OFF
        val no = MissReason.NO_CALL
        assertEquals(bt, SyncAlert.likelyReason(listOf(bt, bt, no), null))
        assertEquals(bt, SyncAlert.likelyReason(listOf(no, no, bt, bt), true))
        assertEquals(no, SyncAlert.likelyReason(emptyList(), true))
        assertEquals(MissReason.WATCH_AUTO_OFF, SyncAlert.likelyReason(listOf(bt), false))
    }

    @Test fun missWithoutCall() {
        val start = ms(7, 6, 20)
        val sync = ms(7, 6, 30)
        assertEquals(MissReason.NO_CALL, SyncAlert.missWithoutCall(start, start, sync, false))
        assertEquals(MissReason.BLUETOOTH_OFF, SyncAlert.missWithoutCall(start, start, sync, true))
        assertEquals(MissReason.PHONE_DELAYED, SyncAlert.missWithoutCall(start, ms(7, 9, 0), sync, false))
        // Planned after the call (phone restarted at 06:40): proves nothing.
        assertNull(SyncAlert.missWithoutCall(ms(7, 6, 40), ms(7, 6, 40), sync, true))
    }

    @Test fun missFromSync() {
        assertNull(SyncAlert.missFromSync(SyncResult(true)))
        assertEquals(MissReason.NO_HOME_CITY,
            SyncAlert.missFromSync(SyncResult(false, error = SyncMessages.NO_HOME_CITY)))
        assertEquals(MissReason.SYNC_FAILED,
            SyncAlert.missFromSync(SyncResult(false, error = SyncMessages.CONNECTION_LOST)))
    }

    @Test fun missesRoundTripAndAreCapped() {
        val l = listOf(MissReason.NO_CALL, MissReason.BLUETOOTH_OFF)
        assertEquals(l, SyncAlert.decodeMisses(SyncAlert.encodeMisses(l)))
        assertEquals(listOf(MissReason.NO_CALL), SyncAlert.decodeMisses("WHAT,NO_CALL"))
        assertTrue(SyncAlert.decodeMisses(null).isEmpty())
        assertEquals(SyncAlert.MAX_MISSES,
            SyncAlert.decodeMisses(SyncAlert.encodeMisses(List(40) { MissReason.NO_CALL })).size)
    }

    @Test fun everyReasonHasPlainAdvice() {
        MissReason.entries.forEach {
            val t = SyncAlert.text(it)
            assertTrue(t, listOf("Connect", "Settings", "World tab").any { w -> t.contains(w) })
            assertFalse(t, t.contains("0x") || t.contains("Exception"))
        }
    }

    @Test fun lastSyncLine() {
        val now = at(13, 16, 0)
        assertEquals("No automatic sync yet.",
            SyncAlert.lastSyncLine(listOf(rec(1, trigger = SyncTrigger.MANUAL)), now))
        assertEquals("Last automatic sync: today 12:30, time set.",
            SyncAlert.lastSyncLine(listOf(rec(ms(13, 12, 30), job = SyncJob.TIME)), now))
        assertEquals("Last automatic sync: yesterday 18:30, steps read (2,676 that day so far).",
            SyncAlert.lastSyncLine(listOf(rec(ms(12, 18, 30), steps = 2676, job = SyncJob.STEPS)), now))
        assertEquals("Last automatic sync: 8 Dec 18:30, the watch had no step data.",
            SyncAlert.lastSyncLine(listOf(rec(ms(8, 18, 30), job = SyncJob.STEPS)), now))
        // Saved before the job was recorded.
        assertEquals("Last automatic sync: today 06:30, steps read (0 that day so far).",
            SyncAlert.lastSyncLine(listOf(rec(ms(13, 6, 30), steps = 0)), now))
        assertEquals("Last automatic sync: today 00:30, didn't work. ${SyncMessages.CONNECTION_LOST}",
            SyncAlert.lastSyncLine(listOf(rec(ms(13, 0, 30), ok = false, error = SyncMessages.CONNECTION_LOST)), now))
    }

    @Test fun setupFoldsOnceSyncWorks() {
        val good = PhoneSetup.State(batteryOptimised = false, exactAlarms = true, isXiaomi = true)
        assertTrue(SyncAlert.showSetup(emptyList(), good))
        assertTrue(SyncAlert.showSetup(listOf(rec(1, trigger = SyncTrigger.MANUAL)), good))
        assertFalse(SyncAlert.showSetup(listOf(rec(1)), good))
        assertTrue(SyncAlert.showSetup(listOf(rec(1)), good.copy(batteryOptimised = true)))
    }
}
