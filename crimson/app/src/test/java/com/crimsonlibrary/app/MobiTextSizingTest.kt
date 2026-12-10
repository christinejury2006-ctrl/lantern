package com.crimsonlibrary.app

import org.junit.Assert.assertEquals
import org.junit.Test

class MobiTextSizingTest {
    @Test fun clampsPersistedValuesAndScalesText() {
        assertEquals(80, MobiTextSizing.clamp(-1))
        assertEquals(160, MobiTextSizing.clamp(Int.MAX_VALUE))
        assertEquals(18f, MobiTextSizing.scaled(18f, 100), 0.001f)
        assertEquals(27f, MobiTextSizing.scaled(18f, 150), 0.001f)
    }
}
