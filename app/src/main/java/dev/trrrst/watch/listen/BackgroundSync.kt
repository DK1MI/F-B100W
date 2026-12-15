package dev.trrrst.watch.listen

import dev.trrrst.watch.SavedWatch
import dev.trrrst.watch.SyncJob
import dev.trrrst.watch.WatchMatcher
import dev.trrrst.watch.ble.Protocol.ConnectReason

/** Decisions for "Phase 3 proper": what to do when the watch calls the phone during a
 *  listening window (PLAN Phase 3). Pure, unit-tested.
 *
 *  User choices (2026-11-25): each automatic call does one job (time at 00:30/12:30,
 *  steps at 06:30/18:30), steps are read *without* clearing them on the watch
 *  (commit = false), and it's only logged (no notification yet). */
object BackgroundSync {
    /** The watch hangs up about 7 s after connecting if no time arrives (seen 21–25 Nov). */
    const val WATCH_PATIENCE_MS = 7_000L

    /** After the sync, how long to wait for the watch to hang up by itself before the
     *  phone does. Long enough to see whether the watch ends the call once it has the time. */
    const val HANG_UP_WAIT_MS = 10_000L

    /** Automatic calls in these hours read the steps instead of setting the time
     *  (user choice 2026-11-25: time at 00:30 and 12:30, steps at 06:30 and 18:30). The
     *  watch can't do both: it hangs up about 1 s after it gets the time. */
    val STEPS_HOURS = setOf(6, 18)

    /** [job] null = write nothing and read nothing. */
    data class Decision(val job: SyncJob?, val why: String)

    /** Only the saved watch, and never on a "find phone" call (the watch wants the phone
     *  to ring, which the app doesn't do). D (and C) always set the time: that's what
     *  the user asked for. An automatic call (or an unread reason, e.g. the read failed)
     *  in [STEPS_HOURS] reads the steps; any other sets the time. [hour] = 0–23, the
     *  phone's local hour when the watch called. [clocksDiffer]: the phone changed time
     *  zone or summer time since it last set the watch; then every call sets the time
     *  (PLAN Phase 8), because the watch shows the wrong one. */
    fun decide(
        saved: SavedWatch?, connectedAddress: String?, reason: ConnectReason, hour: Int, clocksDiffer: Boolean,
    ): Decision = when {
        saved == null ->
            Decision(null, "no saved watch any more, nothing written")
        connectedAddress == null || !WatchMatcher.sameAddress(connectedAddress, saved.address) ->
            Decision(null, "connected to a different watch than the saved one, nothing written")
        reason == ConnectReason.FIND_PHONE ->
            Decision(null, "the watch is looking for the phone (find phone), nothing written")
        reason == ConnectReason.D_BUTTON || reason == ConnectReason.C_BUTTON ->
            Decision(SyncJob.TIME, "setting the time (reason: ${reason.label})")
        clocksDiffer ->
            Decision(SyncJob.TIME, "setting the time, because the phone's clock has changed since the last " +
                "time sync (reason: ${reason.label})")
        hour in STEPS_HOURS ->
            Decision(SyncJob.STEPS, "reading the steps, kept on the watch; the time is set at the next call " +
                "(reason: ${reason.label})")
        else ->
            Decision(SyncJob.TIME, "setting the time (reason: ${reason.label})")
    }

    /** "time written after 1.9 s (5.1 s to spare)", or why it wasn't. */
    fun timeLine(timeWrittenAfterMs: Long?): String =
        if (timeWrittenAfterMs == null) "time not written"
        else {
            val spare = WATCH_PATIENCE_MS - timeWrittenAfterMs
            "time written after ${secs(timeWrittenAfterMs)} " +
                if (spare >= 0) "(about ${secs(spare)} before the watch usually gives up)"
                else "(later than the watch usually waits)"
        }

    fun secs(ms: Long): String = "%.1f s".format(java.util.Locale.US, ms / 1000.0)
}
