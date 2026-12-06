package com.crimsonlibrary.app

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class ReaderCaptureGuardTest {
    private data class Location(val session: String, val publication: String, val chapter: String, val progression: Int)

    @Test fun delayedCallbackFromEarlierChapterPublicationOrPositionIsDiscarded() = runTest {
        val initial = Location("session-a", "book-a", "chapter-a", 1)
        for (later in listOf(
            initial.copy(chapter = "chapter-b"), initial.copy(publication = "book-b"),
            initial.copy(session = "session-b"), initial.copy(progression = 2)
        )) {
            var current = initial
            val gate = CompletableDeferred<Unit>()
            val result = async { captureIfCurrent(initial, { current }) { gate.await(); "old quote" } }
            testScheduler.runCurrent()
            current = later
            gate.complete(Unit)
            assertNull("Stale result must not reach a checkpoint", result.await())
        }
    }

    @Test fun cancelledSessionDiscardsEvenANonCancellableLateCallback() = runTest {
        val gate = CompletableDeferred<Unit>()
        val result = async { captureIfCurrent("old", { "old" }) {
            withContext(NonCancellable) { gate.await(); "old quote" }
        } }
        testScheduler.runCurrent()
        result.cancel()
        gate.complete(Unit)
        try { result.await(); fail("Cancellation must not produce an accepted result") }
        catch (_: kotlinx.coroutines.CancellationException) { }
    }

    @Test fun delayedCaptureFromOldLocationOrSessionCannotReachCheckpointSink() = runTest {
        val initial = Location("session-a", "book-a", "chapter-a", 1)
        for (later in listOf(initial.copy(chapter = "chapter-b"), initial.copy(session = "session-b"))) {
            var current = initial
            var stored = "acknowledged newer checkpoint"
            val gate = CompletableDeferred<Unit>()
            val capture = async {
                captureIfCurrent(initial, { current }) { gate.await(); "old capture" }
                    ?.let { stored = it }
            }
            testScheduler.runCurrent()
            current = later
            gate.complete(Unit)
            capture.await()
            assertEquals("acknowledged newer checkpoint", stored)
        }
    }

    @Test fun staleRestoreConfirmationCannotUnlockCheckpoint() = runTest {
        val initial = Location("session-a", "book-a", "chapter-a", 1)
        var current = initial
        var restoreLocked = true
        var writes = 0
        val gate = CompletableDeferred<Unit>()
        val oldConfirmation = async {
            val confirmed = captureIfCurrent(initial, { current }) { gate.await(); true } == true
            if (confirmed) restoreLocked = false
            if (!restoreLocked) writes++
        }
        testScheduler.runCurrent()
        current = initial.copy(chapter = "chapter-b")
        gate.complete(Unit)
        oldConfirmation.await()
        assertTrue("An old confirmation must not unlock restore", restoreLocked)
        assertEquals("No checkpoint may be written", 0, writes)
    }

    @Test fun currentCallbackIsReturned() = runTest {
        assertEquals("quote", captureIfCurrent("one", { "one" }) { "quote" })
    }
}
