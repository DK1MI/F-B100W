package dev.trrrst.watch.listen

import dev.trrrst.watch.SavedWatch
import dev.trrrst.watch.SyncJob
import dev.trrrst.watch.ble.Protocol.ConnectReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundSyncTest {
    private val addr = "E5:33:5A:41:F8:03"
    private val saved = SavedWatch(addr, "CASIO F-B100W", null)
    private fun job(
        reason: ConnectReason, hour: Int, address: String? = addr, w: SavedWatch? = saved, differ: Boolean = false,
    ) = BackgroundSync.decide(w, address, reason, hour, differ).job

    @Test fun automaticCallsSplitTimeAndSteps() {
        assertEquals(SyncJob.TIME, job(ConnectReason.AUTO_SYNC, 0))
        assertEquals(SyncJob.STEPS, job(ConnectReason.AUTO_SYNC, 6))
        assertEquals(SyncJob.TIME, job(ConnectReason.AUTO_SYNC, 12))
        assertEquals(SyncJob.STEPS, job(ConnectReason.AUTO_SYNC, 18))
    }

    @Test fun buttonsAlwaysSetTheTime() {
        listOf(0, 6, 12, 18, 23).forEach {
            assertEquals(SyncJob.TIME, job(ConnectReason.D_BUTTON, it))
            assertEquals(SyncJob.TIME, job(ConnectReason.C_BUTTON, it))
        }
    }

    @Test fun unknownOrResetReasonFollowsTheHour() {
        assertEquals(SyncJob.STEPS, job(ConnectReason.UNKNOWN, 6))
        assertEquals(SyncJob.TIME, job(ConnectReason.UNKNOWN, 0))
        assertEquals(SyncJob.TIME, job(ConnectReason.RESET, 12))
    }

    @Test fun addressMatchIgnoresCase() =
        assertEquals(SyncJob.TIME, job(ConnectReason.AUTO_SYNC, 0, address = addr.lowercase()))

    @Test fun neverTouchesAnotherWatch() {
        assertNull(job(ConnectReason.AUTO_SYNC, 0, address = "11:22:33:44:55:66"))
        assertNull(job(ConnectReason.AUTO_SYNC, 0, address = null))
    }

    @Test fun nothingWithoutASavedWatch() = assertNull(job(ConnectReason.AUTO_SYNC, 0, w = null))

    @Test fun findPhoneIsLeftAlone() = assertNull(job(ConnectReason.FIND_PHONE, 0))

    @Test fun timeLineShowsTheMargin() {
        assertTrue(BackgroundSync.timeLine(1_900).startsWith("time written after 1.9 s (about 5.1 s"))
        assertTrue(BackgroundSync.timeLine(8_000).contains("later than the watch usually waits"))
        assertEquals("time not written", BackgroundSync.timeLine(null))
    }

    @Test fun changedClockMeansEveryCallSetsTheTime() {
        listOf(0, 6, 7, 12, 18, 19).forEach {
            assertEquals(SyncJob.TIME, job(ConnectReason.AUTO_SYNC, it, differ = true))
            assertEquals(SyncJob.TIME, job(ConnectReason.UNKNOWN, it, differ = true))
        }
    }

    @Test fun changedClockStillRespectsTheOtherRules() {
        assertNull(job(ConnectReason.FIND_PHONE, 6, differ = true))
        assertNull(job(ConnectReason.AUTO_SYNC, 6, address = "11:22:33:44:55:66", differ = true))
        assertNull(job(ConnectReason.AUTO_SYNC, 6, w = null, differ = true))
    }
}
