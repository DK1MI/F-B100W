package dev.trrrst.watch.data

import dev.trrrst.watch.data.StepStore.DayEntry
import dev.trrrst.watch.data.StepStore.Snapshot
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Merging days into the history (PLAN Phase 4). Pure, unit-tested. */
object StepHistory {
    data class Merged(val added: Int, val updated: Int, val unchanged: Int)

    /** Steps only go up during a day, so the higher count is the more complete one. With
     *  equal steps, the longer distance wins (a file may have none). */
    fun better(a: DayEntry, b: DayEntry): DayEntry = when {
        a.steps != b.steps -> if (a.steps > b.steps) a else b
        else -> if (a.distance >= b.distance) a else b
    }

    fun merge(days: MutableMap<String, DayEntry>, incoming: List<DayEntry>): Merged {
        var added = 0; var updated = 0; var unchanged = 0
        for (new in incoming) {
            val old = days[new.date]
            val best = if (old == null) new else better(old, new)
            when {
                old == null -> added++
                best != old -> updated++
                else -> unchanged++
            }
            days[new.date] = best
        }
        return Merged(added, updated, unchanged)
    }
}

/** The steps.json format. Pure, unit-tested. */
object StepFile {
    class Saved(val days: List<DayEntry>, val last: Snapshot?)

    /** Throws if the text isn't a history file (e.g. cut off). Single bad days are skipped. */
    fun decode(text: String): Saved {
        val root = JSONObject(text)
        val arr = root.getJSONArray("days")
        val days = (0 until arr.length()).mapNotNull { i ->
            runCatching {
                val o = arr.getJSONObject(i)
                DayEntry(o.getString("date"), o.getInt("steps"), o.getInt("distance"))
            }.getOrNull()
        }
        val last = root.optJSONObject("last")?.let { s ->
            runCatching {
                val hourly = mutableMapOf<Int, Int>()
                s.optJSONObject("hourly")?.let { h -> h.keys().forEach { hourly[it.toInt()] = h.getInt(it) } }
                Snapshot(
                    s.optString("fetchedAt"), s.optString("watchTime"),
                    s.getInt("todaySteps"), s.getInt("todayDistance"), hourly,
                    days.sortedBy { it.date }.takeLast(30),
                )
            }.getOrNull()
        }
        return Saved(days, last)
    }

    fun encode(days: List<DayEntry>, last: Snapshot?): String {
        val arr = JSONArray()
        days.forEach {
            arr.put(JSONObject().put("date", it.date).put("steps", it.steps).put("distance", it.distance))
        }
        val root = JSONObject().put("days", arr)
        last?.let { snap ->
            val hourly = JSONObject()
            snap.hourly.forEach { (hour, steps) -> hourly.put(hour.toString(), steps) }
            root.put("last", JSONObject()
                .put("fetchedAt", snap.fetchedAt)
                .put("watchTime", snap.watchTime)
                .put("todaySteps", snap.todaySteps)
                .put("todayDistance", snap.todayDistance)
                .put("hourly", hourly))
        }
        return root.toString()
    }
}

/** Replaces a file in one step: if the app is killed or the disk is full while writing,
 *  the old file is still there, complete. */
object SafeFile {
    fun write(file: File, text: String) {
        val tmp = File(file.parentFile, file.name + ".tmp")
        FileOutputStream(tmp).use {
            it.write(text.toByteArray())
            it.fd.sync()   // on disk before it takes the old file's place
        }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }
}
