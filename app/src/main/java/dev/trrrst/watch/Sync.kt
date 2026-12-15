package dev.trrrst.watch

import kotlinx.coroutines.TimeoutCancellationException

/** Who started a sync. Connecting from the app counts as MANUAL. */
enum class SyncTrigger { MANUAL, BACKGROUND }

/** A finished part of [WatchRepository.sync], reported for timing (background sync must
 *  write the time within about 7 s of the watch calling). */
enum class SyncStep { APP_INFO, TIME, STEPS }

/** What a sync does. Manual syncs do both; a call the watch started does one (PLAN
 *  Phase 3 proper, see listen/BackgroundSync). */
enum class SyncJob(val time: Boolean, val steps: Boolean) {
    TIME_AND_STEPS(true, true), TIME(true, false), STEPS(false, true),
}

/** Outcome of [WatchRepository.sync]. [steps] is today's count from this sync (null if
 *  the watch had no step data or the sync failed). [error] is plain English for the user.
 *  Without a known home city the steps are still downloaded but the result is not ok. */
data class SyncResult(
    val ok: Boolean, val steps: Int? = null, val error: String? = null,
    val job: SyncJob = SyncJob.TIME_AND_STEPS,
)

/** Plain-English sync failure messages, each with a next step (PLAN #7). No hex,
 *  no exception text. */
object SyncMessages {
    const val NOT_CONNECTED =
        "The watch isn't connected. Hold the C button on the watch, then press Connect."
    const val CONNECTION_LOST =
        "The connection to the watch was lost. Bring the watch closer, hold C and press Connect again."
    const val NO_ANSWER =
        "The watch stopped answering. Hold C on the watch and press Connect again."
    const val NO_HOME_CITY =
        "The watch time wasn't set because no home city is known. Pick your home city in the World tab and save it."
    const val TIME_NOT_SET =
        "Steps downloaded, but the watch time couldn't be set. Press Sync time to try again."
    const val TIME_NOT_SET_BY_CALL =
        "The watch called, but its time couldn't be set. The app tries again when the watch next calls. To do it now, hold C on the watch and press Connect."
    const val DIDNT_FINISH =
        "The sync didn't finish. Hold C on the watch and press Connect to try again."

    /** One line for the screen after a sync that worked. Says only what the sync did. */
    fun done(r: SyncResult): String = when {
        !r.job.steps -> "Time set."
        r.steps == null -> if (r.job.time) "Time set, no new step data." else "The watch had no step data."
        r.job.time -> "Time set, steps downloaded."
        else -> "Steps read (kept on the watch)."
    }

    /** Setting the time failed but the watch is still connected. Only claims the steps
     *  were downloaded when [job] includes them. */
    fun timeNotSet(job: SyncJob): String = if (job.steps) TIME_NOT_SET else TIME_NOT_SET_BY_CALL

    fun forFailure(e: Throwable, stillConnected: Boolean): String = when {
        !stillConnected -> CONNECTION_LOST
        e is TimeoutCancellationException -> NO_ANSWER
        else -> DIDNT_FINISH
    }
}
