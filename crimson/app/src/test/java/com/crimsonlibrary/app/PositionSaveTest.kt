package com.crimsonlibrary.app

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class PositionSaveTest {
    @Test fun successOnlyAfterWriteReturns() = runTest {
        val gate = CompletableDeferred<Unit>()
        val saver = PositionSaver { _, _, _, _ -> gate.await(); 1 }
        val result = async { saver.save("a", 5, 0, 1) }
        testScheduler.runCurrent()
        assertFalse(result.isCompleted)
        gate.complete(Unit)
        assertTrue(result.await() is PositionSaveResult.Committed)
    }
    @Test fun failedAndStaleWritesAreNotAcknowledged() = runTest {
        assertTrue(PositionSaver { _, _, _, _ -> throw IllegalStateException("disk") }.save("a", 1, 0, 1) is PositionSaveResult.Failed)
        assertTrue(PositionSaver { _, _, _, _ -> 0 }.save("a", 1, 0, 1) is PositionSaveResult.Superseded)
    }
    @Test fun cancellationDoesNotEmitSuccess() = runTest {
        val saver = PositionSaver { _, _, _, _ -> throw CancellationException("cancel") }
        try { saver.save("a", 1, 0, 1); fail("Cancellation must propagate") } catch (_: CancellationException) { }
    }
}
