package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test

class QueueRecoveryGuardTest {
    @Test fun missingEntriesDoNotOverwriteSavedSnapshotBeforeUserContinues() {
        val guard = QueueRecoveryGuard()
        guard.restored(missing = true, adoptedSnapshot = true)
        assertFalse(guard.mayPersist())
        guard.userContinued()
        assertTrue(guard.mayPersist())
    }
    @Test fun completeOrSupersededRestoresDoNotBlockNewQueue() {
        val guard = QueueRecoveryGuard()
        guard.restored(missing = false, adoptedSnapshot = true)
        assertTrue(guard.mayPersist())
        guard.restored(missing = true, adoptedSnapshot = false)
        assertTrue(guard.mayPersist())
    }
}
