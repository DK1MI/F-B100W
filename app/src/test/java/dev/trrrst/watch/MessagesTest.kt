package dev.trrrst.watch

import dev.trrrst.watch.ble.ScanCheck
import dev.trrrst.watch.ble.WatchRejected
import dev.trrrst.watch.data.SyncRecord
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** WatchErrors, WatchAction, SyncHistory (PLAN Phase 5). */
class MessagesTest {
    private val timeout: Throwable = runBlocking {
        try { withTimeout(1) { delay(1_000) }; error("no timeout") } catch (e: TimeoutCancellationException) { e }
    }
    private val refused = WatchRejected("watch error 0xFF for 0x09")

    @Test fun causes() {
        assertEquals(WatchErrors.Cause.BLUETOOTH_OFF, WatchErrors.cause(timeout, false, false))
        assertEquals(WatchErrors.Cause.CONNECTION_LOST, WatchErrors.cause(refused, false, true))
        assertEquals(WatchErrors.Cause.CONNECTION_LOST, WatchErrors.cause(timeout, false, null))
        assertEquals(WatchErrors.Cause.NO_ANSWER, WatchErrors.cause(timeout, true, true))
        assertEquals(WatchErrors.Cause.REFUSED, WatchErrors.cause(refused, true, true))
        assertEquals(WatchErrors.Cause.UNKNOWN, WatchErrors.cause(IllegalArgumentException("x"), true, true))
    }

    @Test fun messageSaysWhatWhyAndNext() {
        assertEquals(
            "The alarms may not have been saved because the connection to the watch was lost. " +
                "Bring the watch closer, hold C on it and press Connect, then save them again.",
            WatchErrors.message(WatchAction.ALARMS, WatchErrors.Cause.CONNECTION_LOST))
        assertEquals(
            "The watch's settings couldn't be loaded because the watch stopped answering. " +
                "Press Disconnect on the Watch tab, hold C on the watch and press Connect.",
            WatchErrors.message(WatchAction.LOAD, WatchErrors.Cause.NO_ANSWER))
    }

    @Test fun everyMessageIsPlainAndEveryErrorHasANextStep() {
        val errors = WatchAction.entries.flatMap { a -> WatchErrors.Cause.entries.map { WatchErrors.message(a, it) } }
        errors.forEach { assertTrue(it, it.contains("Connect")) }
        (errors + WatchAction.entries.map { it.done } + ScanCheck.NOT_FOUND + ScanCheck.DISCONNECTED).forEach {
            assertFalse(it, Regex("0x|[0-9a-f]{4,}[0-9]|Exception|null|\\d+ ms").containsMatchIn(it))
            assertTrue(it, it.first().isUpperCase() && it.endsWith("."))
            assertFalse(it, it.contains("..") || it.contains("  "))
        }
    }

    // ---- sync history

    private val now = ZonedDateTime.of(2026, 12, 13, 16, 0, 0, 0, ZoneId.of("Europe/London"))
    private fun rec(
        day: Int, h: Int, ok: Boolean = true, steps: Int? = null, job: SyncJob? = null,
        trigger: SyncTrigger = SyncTrigger.BACKGROUND,
    ) = SyncRecord(now.withDayOfMonth(day).withHour(h).withMinute(30).toInstant().toEpochMilli(), trigger, ok, steps,
        if (ok) null else SyncMessages.CONNECTION_LOST, job)

    @Test fun lastSynced() {
        assertEquals("Not synced yet.", SyncHistory.lastSynced(emptyList(), now))
        assertEquals("Last synced: today 12:30.", SyncHistory.lastSynced(listOf(rec(13, 12), rec(13, 6)), now))
        assertEquals("Last synced: yesterday 18:30. A later try didn't work (see Sync history in Settings).",
            SyncHistory.lastSynced(listOf(rec(13, 0, ok = false), rec(12, 18)), now))
        assertTrue(SyncHistory.lastSynced(listOf(rec(13, 0, ok = false)), now).startsWith("Not synced yet. The last try"))
        // An older failure doesn't matter once a sync has worked.
        assertEquals("Last synced: today 12:30.",
            SyncHistory.lastSynced(listOf(rec(13, 12), rec(13, 0, ok = false)), now))
    }

    @Test fun rows() {
        fun row(r: SyncRecord) = SyncHistory.row(r, now)
        assertEquals("today 12:30 · automatic · time set", row(rec(13, 12, job = SyncJob.TIME)))
        assertEquals("8 Dec 18:30 · automatic · steps read (2,676 that day so far)", row(rec(8, 18, steps = 2676)))
        assertEquals("today 09:30 · from the app · time set, steps read (45 that day so far)",
            row(rec(13, 9, steps = 45, job = SyncJob.TIME_AND_STEPS, trigger = SyncTrigger.MANUAL)))
        assertEquals("today 09:30 · from the app · time set, no new step data",
            row(rec(13, 9, trigger = SyncTrigger.MANUAL)))
        assertEquals("yesterday 00:30 · automatic · didn't work", row(rec(12, 0, ok = false)))
    }
}
