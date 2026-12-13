package dev.trrrst.watch

import dev.trrrst.watch.data.SyncRecord
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Texts about past syncs: "Last synced" on the home screen and the Sync history list in
 *  Settings (PLAN Phase 5). Records are newest first. Pure, unit-tested. */
object SyncHistory {
    /** Rows in the list. The log keeps more (SyncLog.MAX). */
    const val SHOWN = 10

    fun lastSynced(records: List<SyncRecord>, now: ZonedDateTime): String {
        val failed = records.firstOrNull()?.ok == false
        val ok = records.firstOrNull { it.ok }
            ?: return if (failed) "Not synced yet. The last try didn't work (see Sync history in Settings)." else "Not synced yet."
        return "Last synced: ${whenText(ok.time, now)}." +
            if (failed) " A later try didn't work (see Sync history in Settings)." else ""
    }

    /** "today 12:30 · automatic · time set" */
    fun row(r: SyncRecord, now: ZonedDateTime): String {
        val who = when (r.trigger) {
            SyncTrigger.BACKGROUND -> "automatic"
            SyncTrigger.MANUAL -> "from the app"
        }
        return "${whenText(r.time, now)} · $who · ${if (r.ok) what(r) else "didn't work"}"
    }

    /** What a sync that worked did. */
    fun what(r: SyncRecord): String {
        // Records from before 13 Dec 2026 have no job: one with steps from a call the
        // watch started only read steps; a sync from the app always did both.
        val job = r.job ?: when {
            r.trigger == SyncTrigger.MANUAL -> SyncJob.TIME_AND_STEPS
            r.steps != null -> SyncJob.STEPS
            else -> SyncJob.TIME
        }
        val steps = r.steps?.let { "steps read (${"%,d".format(Locale.UK, it)} that day so far)" }
        return when {
            !job.steps -> "time set"
            job.time -> "time set, " + (steps ?: "no new step data")
            else -> steps ?: "the watch had no step data"
        }
    }

    /** "today 12:30", "yesterday 18:30", "8 Dec 18:30". */
    fun whenText(ms: Long, now: ZonedDateTime): String {
        val t = Instant.ofEpochMilli(ms).atZone(now.zone)
        val day = when (t.toLocalDate()) {
            now.toLocalDate() -> "today"
            now.toLocalDate().minusDays(1) -> "yesterday"
            else -> t.format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))
        }
        return "$day ${t.format(DateTimeFormatter.ofPattern("HH:mm"))}"
    }
}
