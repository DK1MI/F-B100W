package dev.trrrst.watch.widget

import dev.trrrst.watch.data.StepStatsText
import dev.trrrst.watch.data.StepStore.Snapshot
import dev.trrrst.watch.data.SyncRecord
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the home-screen widget says (PLAN Phase 7). Pure, unit-tested; [StepWidget] draws it.
 *
 *  Nothing redraws the widget between syncs, so no text may go stale by itself: days are
 *  dates, never "today". Empty texts aren't shown. [progress] is null without a goal. */
data class WidgetContent(
    val steps: String, val goal: String, val progress: Float?,
    val day: String, val read: String, val synced: String,
) {
    companion object {
        const val EMPTY = "Open the app and connect your watch"

        /** [records] newest first. Null = no steps saved yet: show [EMPTY]. */
        fun of(last: Snapshot?, goal: Int?, records: List<SyncRecord>, zone: ZoneId): WidgetContent? {
            if (last == null) return null
            // Steps from an import or an old file have a day, but no time they were read.
            val readAt = runCatching { LocalDateTime.parse(last.watchTime, WATCH_TIME) }.getOrNull()
            val day = readAt?.toLocalDate()
                ?: last.daily.lastOrNull()?.let { d -> runCatching { LocalDate.parse(d.date) }.getOrNull() }
            return WidgetContent(
                steps = StepStatsText.number(last.todaySteps),
                goal = goal?.let { "of ${StepStatsText.number(it)}" } ?: "steps",
                progress = goal?.let { StepStatsText.progress(last.todaySteps, it) },
                day = day?.format(DAY).orEmpty(),
                read = readAt?.let { "Steps at ${it.format(TIME)}" }.orEmpty(),
                synced = synced(records, day, zone),
            )
        }

        /** The last sync that worked, if it came after the step read. The 00:30 and 12:30
         *  calls only set the time, so without both times an old count would look fresh. */
        private fun synced(records: List<SyncRecord>, day: LocalDate?, zone: ZoneId): String {
            val ok = records.firstOrNull { it.ok } ?: return ""
            val read = records.firstOrNull { it.steps != null }
            if (read != null && read.time >= ok.time) return ""
            val t = Instant.ofEpochMilli(ok.time).atZone(zone)
            return if (t.toLocalDate() == day) "Synced ${t.format(TIME)}" else "Synced ${t.format(DAY_TIME)}"
        }

        private val WATCH_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
        private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
        private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
        private val DAY_TIME = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.UK)
    }
}

/** Sizes in dp for the space the launcher gives the widget. Pure, unit-tested. */
data class WidgetSize(val ring: Int, val stepsText: Float, val goalText: Float) {
    companion object {
        private const val PADDING = 30
        /** One line of text under the ring. */
        private const val LINE = 15

        /** [width], [height]: 0 when the launcher doesn't say. [lines] = texts under the ring,
         *  which grow with the phone's font size ([fontScale]). [chars] = length of the step
         *  count: a six-digit one gets smaller letters, so it stays inside the ring. */
        fun of(width: Int, height: Int, lines: Int, chars: Int = 5, fontScale: Float = 1f): WidgetSize {
            val w = if (width > 0) width else 130
            val h = if (height > 0) height else 150
            val ring = minOf(w - PADDING, h - PADDING - (lines * LINE * fontScale).toInt()).coerceIn(56, 220)
            return WidgetSize(ring, ring * minOf(0.21f, 1.2f / chars.coerceAtLeast(1)), (ring * 0.11f).coerceAtLeast(9f))
        }
    }
}
