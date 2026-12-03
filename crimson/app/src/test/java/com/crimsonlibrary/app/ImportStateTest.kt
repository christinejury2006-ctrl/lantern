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
}
