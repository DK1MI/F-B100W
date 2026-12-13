package dev.trrrst.watch

/** A watch city from assets/cities_*.json. [iana] is set for home cities only. */
data class City(
    val no: Int, val name: String, val tzMin: Int, val dstMin: Int, val rule: Int,
    val iana: String? = null,
)

/** Summer-time modes as used by the World screen and the watch. */
object DstMode {
    const val AUTO = 0
    const val ON = 1
    const val OFF = 2
}

/**
 * The F-B100W forgets its home city when a connection ends, and ignores a time write
 * unless a home city was written just before it (seen on the watch, 2026-11-17). So
 * every sync re-sends a home city, chosen here.
 */
object HomeCity {
    /** The home city and summer-time mode to send. [forPhoneZone] = chosen by automatic
     *  time zone (PLAN Phase 8) because it matches the phone's zone. */
    data class Choice(val city: City, val dstMode: Int, val forPhoneZone: Boolean)

    /** What a sync sends, or null (the user has to pick a city in the World tab).
     *
     *  [followPhone] off: the user's saved city if it still exists, else the city matching
     *  the phone's time zone. On: the city for the phone's zone with summer time on auto,
     *  but the saved city when it has the same time zone and summer-time rule (so it comes
     *  back after a trip), or when the table doesn't know the phone's zone. */
    fun choose(
        savedNo: Int?, savedDstMode: Int, phoneZone: String, cities: List<City>, followPhone: Boolean,
    ): Choice? {
        val saved = savedNo?.let { no -> cities.find { it.no == no } }
        val here = cities.find { it.iana == phoneZone }
        if (!followPhone || here == null) return (saved ?: here)?.let { Choice(it, savedDstMode, false) }
        return Choice(saved?.takeIf { sameZone(it, here) } ?: here, DstMode.AUTO, true)
    }

    private fun sameZone(a: City, b: City) = a.tzMin == b.tzMin && a.dstMin == b.dstMin && a.rule == b.rule

    /** Settings, while automatic time zone is on: which city goes to the watch. */
    fun settingsLine(choice: Choice?): String = when {
        choice == null ->
            "The watch has no city for your phone's time zone. Pick your home city in the World tab and save it."
        choice.forPhoneZone -> "The next time sync sends ${choice.city.name}."
        else -> "The watch has no city for your phone's time zone, so the next time sync sends " +
            "your saved home city, ${choice.city.name}."
    }

    /** World tab, while automatic time zone is on. */
    fun worldLine(choice: Choice?): String = settingsLine(choice) +
        if (choice?.forPhoneZone == true)
            " Automatic time zone is on in Settings, so the city follows your phone and summer time is on " +
                "auto. The home city you save here is kept for when you're back in its time zone."
        else ""

    /** Summer-time flag to send. In auto mode it follows the phone, which knows
     *  whether summer time is in effect right now. */
    fun dstOn(mode: Int, phoneInDst: Boolean): Boolean = when (mode) {
        DstMode.ON -> true
        DstMode.OFF -> false
        else -> phoneInDst
    }
}
