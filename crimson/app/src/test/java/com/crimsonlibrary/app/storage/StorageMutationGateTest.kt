package com.crimsonlibrary.app.storage

import java.io.File
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class StorageMutationGateTest {
    private fun newGate(root: File): CrossProcessStorageMutex =
        CrossProcessStorageMutex().apply { configure(File(root, "no-backup/storage.lock")) }

    @Test fun participatingWritersCannotBothCheckAnOldSnapshot() = runBlocking {
        val root = kotlin.io.path.createTempDirectory("crimson-storage-gate").toFile()
        try {
            val gate = newGate(root)
            val mib = 1024L * 1024L
            var onDisk = 900L * mib
            val firstInside = CompletableDeferred<Unit>()
            val finishFirst = CompletableDeferred<Unit>()
            val first = async {
                gate.withLock {
                    val decision = StorageBudgetPolicy.evaluate(onDisk, 70L * mib)
                    firstInside.complete(Unit)
                    finishFirst.await()
                    if (decision != StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD) onDisk += 70L * mib
                    decision
                }
            }
            firstInside.await()
            val second = async {
                gate.withLock {
                    StorageBudgetPolicy.evaluate(onDisk, 70L * mib)
                }
            }
            yield()
            assertFalse("Second writer must not check the stale snapshot", second.isCompleted)
            finishFirst.complete(Unit)
            assertEquals(StorageBudgetPolicy.Decision.REQUIRE_USER_CONFIRMATION, first.await())
            assertEquals(StorageBudgetPolicy.Decision.BLOCK_AUTOMATIC_DOWNLOAD, second.await())
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun lockIsReleasedWhenAParticipantFails() = runBlocking {
        val root = kotlin.io.path.createTempDirectory("crimson-storage-gate").toFile()
        try {
            val gate = newGate(root)
            try {
                gate.withLock { error("transfer failed") }
                fail("Expected failure")
            } catch (expected: IllegalStateException) {
                assertEquals("transfer failed", expected.message)
            }
            var reacquired = false
            gate.withLock { reacquired = true }
            assertTrue("A later participant must acquire the lock after failure.", reacquired)
        } finally {
            root.deleteRecursively()
        }
    }
}
