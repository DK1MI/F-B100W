package dev.trrrst.watch.widget

import dev.trrrst.watch.data.StepStatsText
import dev.trrrst.watch.data.StepStore.DayEntry
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the home-screen widget says (PLAN Phase 7). Pure, unit-tested; [StepWidget] draws it.
 *
 *  Only **finished days**: the steps are read at about 06:30 and 18:30, so today's count
 *  is out of date most of the day (user, 2026-12-15). A read on one day brings in the
 *  final totals of the days before it, so everything here stays right until the next
 *  read and depends only on the saved history, never on today's date. Days are dates,
 *  never "today" or "yesterday", because nothing redraws the widget between syncs.
 *
 *  - [average]: steps a day over the last 7 finished days that have steps saved, with
 *    [unit] "daily average" under it.
 *  - [progress]: that average against the goal; null without a goal.
 *  - [period]: the 7 days the average is over, ending with the last finished one: "8–14 Dec",
 *    "28 Nov–4 Dec" (user's choice, 2026-12-16). Days without steps saved are left out of
 *    the average, but the range stays the same.
 *  - [streak]: finished days in a row at the goal ("5 day streak"); without a streak or a
 *    goal, the last finished day's count.
 *  Empty texts aren't shown. */
data class WidgetContent(
    val average: String, val unit: String, val progress: Float?,
    val period: String, val streak: String,
) {
    companion object {
        const val EMPTY = "Open the app and connect your watch"
        /** Lines under the ring are one line of about 20 letters on a 2 x 2 widget. */
        const val NOT_YET = "Needs one full day"
        const val DAYS = 7
        /** Under the number, so a first look says what it is (user, 2026-12-15). */
        const val UNIT = "daily average"

        /** [history] as saved, any order. [lastRead] = when the watch was last read
         *  ("yyyy-MM-dd HH:mm:ss"; empty after an import): that day and later aren't
         *  finished. Without it, the newest saved day counts as unfinished, as in the stats
         *  card. Null = no steps saved yet: show [EMPTY]. */
        fun of(history: List<DayEntry>, lastRead: String, goal: Int?): WidgetContent? {
            val days = history.mapNotNull { d ->
                runCatching { LocalDate.parse(d.date) }.getOrNull()?.let { it to d.steps }
            }.toMap()
            if (days.isEmpty()) return null
            val unfinished = runCatching { LocalDateTime.parse(lastRead, READ_TIME).toLocalDate() }.getOrNull()
                ?: days.keys.max()
            val lastDone = unfinished.minusDays(1)
            val week = (0 until DAYS).mapNotNull { days[lastDone.minusDays(it.toLong())] }
            val g = goal?.takeIf { it > 0 }
            if (week.isEmpty()) return WidgetContent("–", UNIT, g?.let { 0f }, NOT_YET, "")
            val average = week.sum() / week.size
            return WidgetContent(
                average = StepStatsText.number(average),
                unit = UNIT,
                progress = g?.let { StepStatsText.progress(average, it) },
                period = range(lastDone.minusDays(DAYS - 1L), lastDone),
                streak = streak(days, lastDone, g),
            )
        }

        private fun streak(days: Map<LocalDate, Int>, lastDone: LocalDate, goal: Int?): String {
            if (goal != null) {
                var n = 0
                while ((days[lastDone.minusDays(n.toLong())] ?: -1) >= goal) n++
                if (n > 0) return "$n day streak"   // user's wording, 2026-12-15
            }
            // No streak to show: the last finished day, if it has steps saved.
            return days[lastDone]?.let { "${lastDone.format(DAY)}: ${StepStatsText.number(it)}" }.orEmpty()
        }

        private fun range(from: LocalDate, to: LocalDate): String =
            if (from.month == to.month) "${from.dayOfMonth}–${to.format(DAY_MONTH)}"
            else "${from.format(DAY_MONTH)}–${to.format(DAY_MONTH)}"

        private val READ_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)
        /** Locale.US: Locale.UK writes September as "Sept", too long for the line. */
        private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.US)
        private val DAY_MONTH = DateTimeFormatter.ofPattern("d MMM", Locale.US)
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
         *  count: a six-digit one gets smaller letters, so it stays inside the ring. [unitChars]
         *  = length of the text under it, which shrinks to fit a small ring. */
        fun of(
            width: Int, height: Int, lines: Int, chars: Int = 5, fontScale: Float = 1f,
            unitChars: Int = WidgetContent.UNIT.length,
        ): WidgetSize {
            val w = if (width > 0) width else 130
            val h = if (height > 0) height else 150
            val ring = minOf(w - PADDING, h - PADDING - (lines * LINE * fontScale).toInt()).coerceIn(56, 220)
            // Ordinary letters are at most about 0.55 of their height wide; the inside of the ring is 0.86 of it.
            val unitFits = ring * 0.78f / (unitChars.coerceAtLeast(1) * 0.55f)
            return WidgetSize(
                ring, ring * minOf(0.21f, 1.2f / chars.coerceAtLeast(1)),
                minOf((ring * 0.11f).coerceAtLeast(9f), unitFits),
            )
        }
    }
}
