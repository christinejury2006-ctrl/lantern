package com.crimsonlibrary.app.storage

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class StorageMutationGateTest {
    @Test fun participatingWritersCannotBothCheckAnOldSnapshot() = runBlocking {
        val mib = 1024L * 1024L
        var onDisk = 900L * mib
        val firstInside = CompletableDeferred<Unit>()
        val finishFirst = CompletableDeferred<Unit>()
        val first = async {
            StorageMutationGate.mutex.withLock {
                val decision = StorageBudgetPolicy.evaluate(onDisk, 70L * mib)
                firstInside.complete(Unit)
                finishFirst.await()
                if (decision != StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD) onDisk += 70L * mib
                decision
            }
        }
        firstInside.await()
        val second = async {
            StorageMutationGate.mutex.withLock {
                StorageBudgetPolicy.evaluate(onDisk, 70L * mib)
            }
        }
        yield()
        assertFalse("Second writer must not check the stale snapshot", second.isCompleted)
        finishFirst.complete(Unit)
        assertEquals(StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION, first.await())
        assertEquals(StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD, second.await())
    }

    @Test fun lockIsReleasedWhenAParticipantFails() = runBlocking {
        try {
            StorageMutationGate.mutex.withLock { error("transfer failed") }
            fail("Expected failure")
        } catch (expected: IllegalStateException) {
            assertEquals("transfer failed", expected.message)
        }
        var reacquired = false
        StorageMutationGate.mutex.withLock { reacquired = true }
        assertTrue("A later participant must acquire the lock after failure.", reacquired)
    }
}
