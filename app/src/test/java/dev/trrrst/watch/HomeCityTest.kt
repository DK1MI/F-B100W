package dev.trrrst.watch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeCityTest {
    private val london = City(30439, "LONDON", 0, 60, 2, "Europe/London")
    private val paris = City(30300, "PARIS", 60, 60, 2, "Europe/Paris")
    private val lisbon = City(30437, "LISBON", 0, 60, 2, "Europe/Lisbon")
    private val accra = City(30001, "ACCRA", 0, 60, 0, "Africa/Accra")
    private val tokyo = City(30330, "TOKYO", 540, 60, 0, "Asia/Tokyo")
    private val cities = listOf(london, paris, lisbon, accra, tokyo)

    private fun choose(saved: City?, zone: String, follow: Boolean = false, mode: Int = DstMode.AUTO) =
        HomeCity.choose(saved?.no, mode, zone, cities, follow)

    @Test fun savedCityWins() {
        assertEquals(paris, choose(paris, "Europe/London")?.city)
    }

    @Test fun phoneZoneUsedWhenNothingSaved() {
        assertEquals(london, choose(null, "Europe/London")?.city)
    }

    @Test fun unknownSavedCityFallsBackToPhoneZone() {
        assertEquals(london, HomeCity.choose(12345, DstMode.AUTO, "Europe/London", cities, false)?.city)
    }

    @Test fun noMatchMeansAskTheUser() {
        assertNull(choose(null, "Mars/Olympus"))
        assertNull(choose(null, "Mars/Olympus", follow = true))
    }

    @Test fun summerTimeFlag() {
        assertTrue(HomeCity.dstOn(DstMode.AUTO, phoneInDst = true))
        assertFalse(HomeCity.dstOn(DstMode.AUTO, phoneInDst = false))
        assertTrue(HomeCity.dstOn(DstMode.ON, phoneInDst = false))
        assertFalse(HomeCity.dstOn(DstMode.OFF, phoneInDst = true))
    }

    // ---- automatic time zone (PLAN Phase 8)

    @Test fun offKeepsTheSavedCityAndModeEverywhere() {
        assertEquals(HomeCity.Choice(london, DstMode.OFF, false), choose(london, "Asia/Tokyo", mode = DstMode.OFF))
    }

    @Test fun travelAndReturn() {
        assertEquals(HomeCity.Choice(tokyo, DstMode.AUTO, true), choose(london, "Asia/Tokyo", true))
        assertEquals(HomeCity.Choice(paris, DstMode.AUTO, true), choose(london, "Europe/Paris", true))
        assertEquals(HomeCity.Choice(london, DstMode.AUTO, true), choose(london, "Europe/London", true))
    }

    @Test fun savedCityStaysInAZoneWithTheSameRules() {
        assertEquals(lisbon, choose(lisbon, "Europe/London", true)?.city)
        // Same offset, but Accra has no summer time.
        assertEquals(accra, choose(london, "Africa/Accra", true)?.city)
    }

    @Test fun followingUsesAutoSummerTime() =
        assertEquals(DstMode.AUTO, choose(london, "Asia/Tokyo", true, DstMode.ON)?.dstMode)

    @Test fun unknownZoneKeepsTheSavedCityAndMode() {
        assertEquals(HomeCity.Choice(london, DstMode.ON, false), choose(london, "Mars/Olympus", true, DstMode.ON))
    }

    @Test fun followingWithNothingSaved() = assertEquals(tokyo, choose(null, "Asia/Tokyo", true)?.city)

    @Test fun textsNameTheCityThatIsSent() {
        assertEquals("The next time sync sends TOKYO.", HomeCity.settingsLine(choose(london, "Asia/Tokyo", true)))
        assertTrue(HomeCity.settingsLine(choose(london, "Mars/Olympus", true)).contains("your saved home city, LONDON"))
        assertTrue(HomeCity.settingsLine(null).contains("Pick your home city"))
        assertTrue(HomeCity.worldLine(choose(london, "Asia/Tokyo", true)).contains("is kept"))
    }

    /** The real table: every zone once, so the phone's zone gives exactly one city. */
    @Test fun cityTableHasOneCityPerZone() {
        val f = listOf("src/main/assets/cities_ht.json", "app/src/main/assets/cities_ht.json")
            .map { java.io.File(it) }.first { it.exists() }
        val arr = org.json.JSONArray(f.readText())
        val zones = (0 until arr.length()).map { arr.getJSONObject(it).getString("iana") }
        assertEquals(zones.size, zones.toSet().size)
        listOf("Europe/London", "Europe/Paris", "America/New_York", "Asia/Kolkata", "UTC").forEach {
            assertTrue(it, it in zones)
        }
    }
}
