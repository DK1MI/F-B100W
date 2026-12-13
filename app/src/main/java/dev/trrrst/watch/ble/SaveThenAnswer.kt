package dev.trrrst.watch.ble

/** The end of a download from the watch: save first, answer after. "Received" lets the
 *  watch clear its data, so it's only sent once the data is safe on the phone. Pure,
 *  unit-tested. */
object SaveThenAnswer {
    /** Runs [save], then calls [answer] with true = "received" or false = "cancel" (the
     *  watch keeps its data). With [commit] off the answer is always "cancel". If saving
     *  fails, cancels and throws that error, even if the cancel doesn't get through. */
    suspend fun <T> run(commit: Boolean, save: () -> T, answer: suspend (received: Boolean) -> Unit): T {
        val result = try {
            save()
        } catch (e: Exception) {
            try {
                answer(false)
            } catch (e2: Exception) {
                e.addSuppressed(e2)
            }
            throw e
        }
        answer(commit)
        return result
    }
}
