package com.crimsonlibrary.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class SourceVerificationTest {
    private fun copied(s: String) = ImportBytes.copy(ByteArrayInputStream(s.toByteArray()), ByteArrayOutputStream(), 100)
    @Test fun stableLengthAndIndependentRead() {
        assertEquals(copied("abc"), SourceVerification.verify(3, 3, copied("abc"), ByteArrayInputStream("abc".toByteArray()), 100))
    }
    @Test fun refusesUnknownOrChangedSizeAndTruncatedCopy() {
        for ((before, after) in listOf(null to 3L, 3L to null, 3L to 4L, 4L to 4L)) {
            assertThrows(IllegalArgumentException::class.java) {
                SourceVerification.verify(before, after, copied("abc"), ByteArrayInputStream("abc".toByteArray()), 100)
            }
        }
    }
    @Test fun refusesSameLengthChangedContentAndShortSecondRead() {
        for (value in listOf("abd", "ab")) assertThrows(IllegalArgumentException::class.java) {
            SourceVerification.verify(3, 3, copied("abc"), ByteArrayInputStream(value.toByteArray()), 100)
        }
    }
    @Test fun readFailureAndEarlyRejectionCloseSource() {
        var closed = false
        val input = object : java.io.InputStream() {
            override fun read(): Int = throw java.io.IOException("source failed")
            override fun close() { closed = true }
        }
        assertThrows(java.io.IOException::class.java) { SourceVerification.verify(3, 3, copied("abc"), input, 100) }
        org.junit.Assert.assertTrue(closed)
        closed = false
        assertThrows(IllegalArgumentException::class.java) { SourceVerification.verify(null, 3, copied("abc"), input, 100) }
        org.junit.Assert.assertTrue(closed)
    }
}
