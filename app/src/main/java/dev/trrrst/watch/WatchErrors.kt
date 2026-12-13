package dev.trrrst.watch

import dev.trrrst.watch.ble.WatchRejected
import kotlinx.coroutines.TimeoutCancellationException

/** What the user asked the watch to do, in words: [done] when it worked, [failed] when it
 *  didn't, and [again] = how to retry (null: connecting again does it by itself).
 *
 *  Saves say "may not": the answer can get lost after the watch has already saved. */
enum class WatchAction(val done: String, val failed: String, val again: String?) {
    LOAD("Watch settings loaded.", "The watch's settings couldn't be loaded", null),
    TIME("Time set.", "The time may not have been set", "press Sync time again"),
    STEPS("Steps downloaded.", "The steps couldn't be downloaded", "press Download again"),
    ALARMS("Alarms saved.", "The alarms may not have been saved", "save them again"),
    SETTINGS("Setting saved.", "The setting may not have been saved", "change it again"),
    AUTO_SYNC("Auto time sync saved.", "Auto time sync may not have been saved", "change it again"),
    CONNECTION_TIME("Connection time saved.", "The connection time may not have been saved", "choose it again"),
    PROFILE("Profile and goal saved.", "The profile and goal may not have been saved", "save them again"),
    TIMER("Timer saved.", "The timer may not have been saved", "save it again"),
    HOME_CITY("Home city saved, time set.", "The home city may not have been saved", "save it again"),
    WORLD_CITY("World city saved.", "The world city may not have been saved", "save it again"),
    SUMMER_TIME("Summer time saved.", "Summer time may not have been saved", "choose it again"),
    SWAP("Home and world city swapped.", "The cities may not have been swapped", "check them in the World tab"),
}

/** Plain-English reasons when the watch doesn't do what was asked, each with a next step
 *  (PLAN Phase 5). No hex, no exception text: those only go to logcat. Unit-tested. */
object WatchErrors {
    enum class Cause { BLUETOOTH_OFF, CONNECTION_LOST, NO_ANSWER, REFUSED, UNKNOWN }

    fun cause(e: Throwable, stillConnected: Boolean, bluetoothOn: Boolean?): Cause = when {
        bluetoothOn == false -> Cause.BLUETOOTH_OFF
        !stillConnected -> Cause.CONNECTION_LOST
        e is TimeoutCancellationException -> Cause.NO_ANSWER
        e is WatchRejected -> Cause.REFUSED
        else -> Cause.UNKNOWN
    }

    fun message(action: WatchAction, cause: Cause): String {
        val why = when (cause) {
            Cause.BLUETOOTH_OFF -> " because Bluetooth is off."
            Cause.CONNECTION_LOST -> " because the connection to the watch was lost."
            Cause.NO_ANSWER -> " because the watch stopped answering."
            Cause.REFUSED -> " because the watch didn't accept it."
            Cause.UNKNOWN -> "."
        }
        val then = action.again?.let { ", then $it" }.orEmpty()
        val next = when (cause) {
            Cause.BLUETOOTH_OFF -> "Turn it on, hold C on the watch and press Connect$then."
            Cause.CONNECTION_LOST -> "Bring the watch closer, hold C on it and press Connect$then."
            // Still connected: the Watch tab shows Disconnect instead of Connect.
            Cause.NO_ANSWER, Cause.REFUSED, Cause.UNKNOWN ->
                "Press Disconnect on the Watch tab, hold C on the watch and press Connect$then."
        }
        return action.failed + why + " " + next
    }
}
