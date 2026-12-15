package dev.trrrst.watch.data

import dev.trrrst.watch.ble.Protocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** Step history and latest snapshot persisted locally (offline, no account) as
 *  [dir]/steps.json. A day only ever goes up: neither a sync nor an import can replace
 *  it with a lower count (PLAN Phase 4). */
class StepStore(private val dir: File) {
    private val file = File(dir, "steps.json")
    private val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val tf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)

    data class DayEntry(val date: String, val steps: Int, val distance: Int)
    data class Snapshot(
        val fetchedAt: String, val watchTime: String,
        val todaySteps: Int, val todayDistance: Int,
        val hourly: Map<Int, Int>, val daily: List<DayEntry>
    )

    var last: Snapshot? = null
        private set
    private val days = linkedMapOf<String, DayEntry>()

    private val _changes = MutableStateFlow(0)
    /** Bumps after every save, so screens (and later the widget) can reload. */
    val changes: StateFlow<Int> = _changes

    init {
        load()
    }

    private fun load() {
        if (!file.exists()) return
        try {
            val saved = StepFile.decode(file.readText())
            saved.days.forEach { days[it.date] = it }
            last = saved.last ?: lastFromHistory()
        } catch (e: Exception) {
            // Unreadable: keep it aside, or the next sync would write over it.
            days.clear()
            file.renameTo(File(dir, "$DAMAGED_PREFIX${System.currentTimeMillis()}.json"))
        }
    }

    /** When the history file was last found damaged and set aside (ms), or null. */
    fun damagedAt(): Long? = dir.list().orEmpty()
        .filter { it.startsWith(DAMAGED_PREFIX) }
        .mapNotNull { it.removePrefix(DAMAGED_PREFIX).removeSuffix(".json").toLongOrNull() }
        .maxOrNull()

    /** For files from older versions and imports, which have only days. */
    private fun lastFromHistory(): Snapshot? = recent().let { h ->
        h.lastOrNull()?.let { Snapshot("", "", it.steps, it.distance, emptyMap(), h) }
    }

    private fun recent() = days.values.sortedBy { it.date }.takeLast(30)

    @Synchronized
    fun ingest(rec: Protocol.StepRecord) {
        val fromWatch = mutableListOf(DayEntry(df.format(rec.timestamp.time), rec.todaySteps, rec.todayDistance))
        rec.daily.forEach { d ->
            if (d.steps != null) {
                val c = rec.timestamp.clone() as Calendar
                c.add(Calendar.DAY_OF_YEAR, -d.daysAgo)
                fromWatch += DayEntry(df.format(c.time), d.steps, d.distance ?: 0)
            }
        }
        StepHistory.merge(days, fromWatch)
        val hourly = rec.hourly.associate { it.hourOfDay to it.steps }
        last = Snapshot(
            tf.format(Calendar.getInstance().time), tf.format(rec.timestamp.time),
            rec.todaySteps, rec.todayDistance, hourly, recent()
        )
        save()
        _changes.value++
    }

    /** Add days from an exported file, keeping the higher count of each day. */
    @Synchronized
    fun importDays(incoming: List<DayEntry>): StepHistory.Merged {
        val result = StepHistory.merge(days, incoming)
        if (result.added + result.updated > 0) {
            // A snapshot made from history (no watch time) follows the history.
            last = last?.takeIf { it.watchTime.isNotEmpty() }?.copy(daily = recent()) ?: lastFromHistory()
            save()
            _changes.value++
        }
        return result
    }

    @Synchronized
    fun history(): List<DayEntry> = days.values.sortedBy { it.date }

    private fun save() = SafeFile.write(file, StepFile.encode(history(), last))

    private companion object {
        const val DAMAGED_PREFIX = "steps-damaged-"
    }
}
