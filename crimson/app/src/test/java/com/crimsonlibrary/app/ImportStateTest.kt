package com.crimsonlibrary.app
import org.junit.Assert.*
import org.junit.Test
class ImportStateTest {
    @Test fun onlyExpectedTransitionsAreAllowed() {
        assertTrue(ImportStateLog.valid(ImportState.PENDING, ImportState.COPYING))
        assertTrue(ImportStateLog.valid(ImportState.COPYING, ImportState.VERIFYING))
        assertTrue(ImportStateLog.valid(ImportState.VERIFYING, ImportState.COMMITTED))
        assertTrue(ImportStateLog.valid(ImportState.VERIFYING, ImportState.RECOVERABLE))
        assertFalse(ImportStateLog.valid(ImportState.PENDING, ImportState.COMMITTED))
        assertFalse(ImportStateLog.valid(ImportState.COMMITTED, ImportState.COPYING))
    }
    @Test fun invalidDurableTransitionIsRejected() {
        val dir = java.nio.file.Files.createTempDirectory("state-test").toFile()
        val id = java.util.UUID.randomUUID().toString()
        ImportStateLog.write(dir, id, ImportState.PENDING)
        assertThrows(IllegalArgumentException::class.java) { ImportStateLog.write(dir, id, ImportState.COMMITTED) }
        ImportStateLog.write(dir, id, ImportState.COPYING)
        ImportStateLog.write(dir, id, ImportState.VERIFYING)
        ImportStateLog.write(dir, id, ImportState.COMMITTED)
        assertThrows(IllegalArgumentException::class.java) { ImportStateLog.write(dir, id, ImportState.FAILED) }
    }
}
