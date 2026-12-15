package dev.trrrst.watch.listen

import dev.trrrst.watch.SyncJob
import dev.trrrst.watch.SyncMessages
import dev.trrrst.watch.SyncResult
import dev.trrrst.watch.SyncTrigger
import dev.trrrst.watch.data.SyncRecord
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Why a listening window ended without a sync. Stored by name in prefs. */
enum class MissReason { BLUETOOTH_OFF, NO_CALL, SYNC_FAILED, NO_HOME_CITY, NO_WATCH, PHONE_DELAYED, WATCH_AUTO_OFF }

/** When automatic sync needs the user's attention, and what to say (PLAN Phase 3, user
 *  choice 2026-12-13: notify only then, never after a normal sync). Pure, unit-tested.
 *  The Android side is [SyncAlerts]. */
object SyncAlert {
    /** The watch skips single calls by itself (9 of 50, Nov–Dec 2026), so one miss says
     *  nothing. A whole day without any sync does. */
    const val OVERDUE_MS = 24 * 60 * 60_000L
    const val MAX_MISSES = 12
    /** The watch calls about 30 s after its sync time. */
    const val CALL_GRACE_MS = 60_000L

    const val TITLE = "Your watch hasn't synced for a day"

    /** [since] = the last sync that worked, or when automatic sync was switched on if
     *  that's later. 0 = not known. */
    fun overdue(now: Long, since: Long): Boolean = since > 0 && now - since >= OVERDUE_MS

    /** One notification per gap: [alertedAt] is when the last one was shown (0 = never). */
    fun shouldNotify(now: Long, since: Long, alertedAt: Long): Boolean =
        overdue(now, since) && alertedAt < since

    fun lastOk(records: List<SyncRecord>): Long = records.filter { it.ok }.maxOfOrNull { it.time } ?: 0L

    /** The likely reason: the most common miss since the last sync, the newest one if
     *  it's a tie. [misses] is oldest first. */
    fun likelyReason(misses: List<MissReason>, watchAutoSyncOn: Boolean?): MissReason {
        if (watchAutoSyncOn == false) return MissReason.WATCH_AUTO_OFF
        val counts = misses.groupingBy { it }.eachCount()
        val most = counts.values.maxOrNull() ?: return MissReason.NO_CALL
        return misses.last { counts[it] == most }
    }

    /** Why a window in which the watch never connected was missed. Null = it says nothing
     *  (the window only began after the call, e.g. the phone had just restarted). */
    fun missWithoutCall(plannedStart: Long, startedAt: Long, syncAt: Long, bluetoothWasOff: Boolean): MissReason? = when {
        startedAt <= syncAt + CALL_GRACE_MS -> if (bluetoothWasOff) MissReason.BLUETOOTH_OFF else MissReason.NO_CALL
        plannedStart <= syncAt -> MissReason.PHONE_DELAYED
        else -> null
    }

    /** Why a sync that did start counts as missed; null if it worked. */
    fun missFromSync(result: SyncResult): MissReason? = when {
        result.ok -> null
        result.error == SyncMessages.NO_HOME_CITY -> MissReason.NO_HOME_CITY
        else -> MissReason.SYNC_FAILED
    }

    fun text(reason: MissReason): String = when (reason) {
        MissReason.BLUETOOTH_OFF ->
            "The phone's Bluetooth was off at the sync times. Keep it on, or hold C on the watch and press Connect to sync now."
        MissReason.NO_CALL ->
            "The watch didn't call. Keep it near the phone, or hold C on the watch and press Connect to sync now."
        MissReason.SYNC_FAILED ->
            "The watch called, but the sync didn't finish. Hold C on the watch and press Connect to sync now."
        MissReason.NO_HOME_CITY -> SyncMessages.NO_HOME_CITY
        MissReason.NO_WATCH ->
            "No watch is saved. Hold C on the watch and press Connect once to save it."
        MissReason.PHONE_DELAYED ->
            "The phone woke the app too late. Follow the steps in the app under Settings → Phone setup."
        MissReason.WATCH_AUTO_OFF ->
            "Auto time sync is off on the watch, so it doesn't call. Connect, then switch it on in Settings."
    }

    fun encodeMisses(misses: List<MissReason>): String = misses.takeLast(MAX_MISSES).joinToString(",") { it.name }

    /** Never throws: unknown names are skipped. */
    fun decodeMisses(s: String?): List<MissReason> =
        s.orEmpty().split(",").mapNotNull { n -> MissReason.entries.find { it.name == n } }

    /** "Last automatic sync: today 12:30, time set." for Settings. [records] newest first. */
    fun lastSyncLine(records: List<SyncRecord>, now: ZonedDateTime): String {
        val r = records.firstOrNull { it.trigger == SyncTrigger.BACKGROUND } ?: return "No automatic sync yet."
        val t = whenText(r.time, now)
        if (!r.ok) return "Last automatic sync: $t, didn't work. ${r.error ?: SyncMessages.DIDNT_FINISH}"
        val readSteps = r.job?.steps ?: (r.steps != null)   // older records have no job
        val what = when {
            r.job == SyncJob.TIME_AND_STEPS -> "time set and steps read"
            readSteps && r.steps != null -> "steps read (${"%,d".format(Locale.UK, r.steps)} that day so far)"
            readSteps -> "the watch had no step data"
            else -> "time set"
        }
        return "Last automatic sync: $t, $what."
    }

    private fun whenText(ms: Long, now: ZonedDateTime): String {
        val t = Instant.ofEpochMilli(ms).atZone(now.zone)
        val day = when (t.toLocalDate()) {
            now.toLocalDate() -> "today"
            now.toLocalDate().minusDays(1) -> "yesterday"
            else -> t.format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))
        }
        return "$day ${t.format(DateTimeFormatter.ofPattern("HH:mm"))}"
    }

    /** Phone setup starts folded once automatic sync has worked, unless the phone is
     *  still set to hold the app back. */
    fun showSetup(records: List<SyncRecord>, s: PhoneSetup.State): Boolean =
        s.batteryOptimised == true || records.none { it.trigger == SyncTrigger.BACKGROUND && it.ok }
}
