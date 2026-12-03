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
}
