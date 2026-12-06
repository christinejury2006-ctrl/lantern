package com.crimsonlibrary.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class ImportBytesTest {
    @Test fun copiesAndHashesEntireSource() {
        val input = "abc".toByteArray()
        val output = ByteArrayOutputStream()
        val result = ImportBytes.copy(ByteArrayInputStream(input), output, 3)
        assertArrayEquals(input, output.toByteArray())
        assertEquals(3L, result.size)
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", result.sha256)
    }
    @Test fun stopsBeforeWritingBytesBeyondTheConfiguredLimit() {
        val output = ByteArrayOutputStream()
        assertThrows(ImportLimitExceededException::class.java) {
            ImportBytes.copy(ByteArrayInputStream(ByteArray(70_000)), output, 65_536)
        }
        assertEquals(65_536, output.size())
    }
    @Test fun rejectsEmptyAndOverLimit() {
        assertThrows(IllegalArgumentException::class.java) {
            ImportBytes.copy(ByteArrayInputStream(byteArrayOf()), ByteArrayOutputStream(), 10)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ImportBytes.copy(ByteArrayInputStream(ByteArray(12)), ByteArrayOutputStream(), 10)
        }
    }
}
