package dev.trrrst.watch.data

import dev.trrrst.watch.data.StepStore.DayEntry
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Step history as a CSV file, the only backup (PLAN Phase 4). Pure, unit-tested.
 *  Columns: `date,steps,distance_m`, dates as 2026-12-13. */
object StepCsv {
    const val HEADER = "date,steps,distance_m"
    /** Far more than any real history (a day is ~25 bytes), so a wrong file can't fill the memory. */
    const val MAX_CHARS = 5_000_000
    private const val MAX_STEPS = 200_000
    private const val MAX_DISTANCE_M = 1_000_000

    class Parsed(val days: List<DayEntry>, val skipped: Int)

    fun fileName(today: LocalDate) = "blunt-watch-steps-$today.csv"

    /** CRLF line endings: the CSV standard, and what Excel expects. */
    fun encode(days: List<DayEntry>): String =
        (listOf(HEADER) + days.sortedBy { it.date }.map { "${it.date},${it.steps},${it.distance}" })
            .joinToString("") { it + "\r\n" }

    /** Reads an export, also after a spreadsheet saved it again (BOM, quotes, `;` or tab
     *  instead of commas, any line ending). Rows that can't be trusted are skipped and
     *  counted: unreadable or impossible numbers, other date styles (13/12/2026 could be
     *  read two ways), and dates after tomorrow ([today] = the phone's date). A day that
     *  appears twice counts once, with the higher steps. */
    fun parse(text: String, today: LocalDate): Parsed {
        val rows = text.removePrefix("\uFEFF").split("\r\n", "\n", "\r").filter { it.isNotBlank() }
        val days = linkedMapOf<String, DayEntry>()
        var skipped = 0
        rows.forEachIndexed { i, row ->
            val cells = row.split(',', ';', '\t').map { it.trim().trim('"').trim() }
            if (i == 0 && cells[0].equals("date", ignoreCase = true)) return@forEachIndexed
            if (cells.all { it.isEmpty() }) return@forEachIndexed   // a spreadsheet's empty row: ",,"
            val day = parseRow(cells, today)
            if (day == null) skipped++
            else days[day.date] = days[day.date]?.let { StepHistory.better(it, day) } ?: day
        }
        return Parsed(days.values.toList(), skipped)
    }

    private fun parseRow(cells: List<String>, today: LocalDate): DayEntry? {
        val date = runCatching { LocalDate.parse(cells[0]) }.getOrNull() ?: return null
        if (date.year < 2000 || date.isAfter(today.plusDays(1))) return null
        val steps = cells.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..MAX_STEPS } ?: return null
        // A missing distance is fine, a wrong one isn't.
        val d = cells.getOrNull(2).orEmpty()
        val distance = if (d.isEmpty()) 0 else d.toIntOrNull()?.takeIf { it in 0..MAX_DISTANCE_M } ?: return null
        return DayEntry(date.toString(), steps, distance)
    }
}

/** Plain-English texts for export and import. Pure, unit-tested. */
object StepBackup {
    const val EXPORT_FAILED = "The file couldn't be saved. Try again, or pick another folder."
    const val IMPORT_FAILED = "The file couldn't be opened. Try again, or pick another file."
    const val NOTHING_FOUND =
        "No step history found in that file, so nothing was changed. Pick a file this app exported. If it " +
            "was changed in a spreadsheet, dates must look like 2026-12-13."
    const val DAMAGED =
        "The saved step history couldn't be read, so the app started a new one. Import your last export to get the older days back."
    const val REMIND_AFTER_DAYS = 30L

    fun exported(days: Int) = "Exported ${count(days, "day")}."

    fun imported(m: StepHistory.Merged, skipped: Int): String {
        val total = m.added + m.updated + m.unchanged
        if (total == 0) return NOTHING_FOUND
        val text = "Imported ${count(total, "day")}: ${m.added} new, ${m.updated} updated, ${m.unchanged} already up to date."
        return if (skipped == 0) text else "$text Skipped ${count(skipped, "row")} that couldn't be read."
    }

    /** "Last export: 3 weeks ago." [at] is in ms, 0 = never. */
    fun lastExportLine(at: Long, now: Long, zone: ZoneId): String {
        if (at <= 0) return "Not exported from this phone yet. Make a copy, so you can't lose your step history."
        val days = daysSince(at, now, zone)
        val ago = when {
            days <= 0 -> "today"
            days == 1L -> "yesterday"
            days < 14 -> "$days days ago"
            days < 60 -> "${days / 7} weeks ago"
            else -> "${days / 30} months ago"
        }
        return "Last export: $ago." + if (days >= REMIND_AFTER_DAYS) " Time for a new one." else ""
    }

    private fun daysSince(at: Long, now: Long, zone: ZoneId) = ChronoUnit.DAYS.between(
        Instant.ofEpochMilli(at).atZone(zone).toLocalDate(), Instant.ofEpochMilli(now).atZone(zone).toLocalDate())

    private fun count(n: Int, what: String) = "$n $what${if (n == 1) "" else "s"}"
}
