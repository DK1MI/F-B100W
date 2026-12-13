package dev.trrrst.watch.ble

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class SaveThenAnswerTest {
    private val events = mutableListOf<String>()
    private fun run(commit: Boolean, answerFails: Boolean = false, save: () -> Int): Int = runBlocking {
        SaveThenAnswer.run(commit, save) { received ->
            events += if (received) "received" else "cancel"
            if (answerFails) error("connection lost")
        }
    }

    @Test fun savesBeforeSayingReceived() {
        assertEquals(900, run(commit = true) { events += "saved"; 900 })
        assertEquals(listOf("saved", "received"), events)
    }

    @Test fun automaticSyncSavesAndNeverClears() {
        run(commit = false) { events += "saved"; 900 }
        assertEquals(listOf("saved", "cancel"), events)
    }

    @Test fun failedSaveCancelsSoTheWatchKeepsItsSteps() {
        val full = IOException("disk full")
        assertSame(full, assertThrows(IOException::class.java) { run(commit = true) { throw full } })
        assertEquals(listOf("cancel"), events)
    }

    @Test fun unreadableStepsAreNotConfirmed() {
        assertThrows(IllegalArgumentException::class.java) {
            run(commit = true) { Protocol.decodeStepRecord(ByteArray(10)).todaySteps }
        }
        assertEquals(listOf("cancel"), events)
    }

    @Test fun saveErrorIsReportedEvenIfCancellingFailsToo() {
        val full = IOException("disk full")
        assertSame(full, assertThrows(IOException::class.java) {
            run(commit = true, answerFails = true) { throw full }
        })
        assertEquals(listOf("cancel"), events)
    }
}
