package com.crimsonlibrary.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TextDocumentTest {
    private fun file(bytes: ByteArray): File = File.createTempFile("crimson-text-", ".txt").apply {
        writeBytes(bytes)
        deleteOnExit()
    }

    @Test fun decodesUtf8BomAndNormalizesLineEndings() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "First\r\nSecond\rThird".toByteArray(Charsets.UTF_8)
        assertEquals("First\nSecond\nThird", TextDocument.read(file(bytes)))
    }

    @Test fun decodesUtf16LittleAndBigEndianBom() {
        val little = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hello".toByteArray(Charsets.UTF_16LE)
        val big = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "World".toByteArray(Charsets.UTF_16BE)
        assertEquals("Hello", TextDocument.read(file(little)))
        assertEquals("World", TextDocument.read(file(big)))
    }

    @Test fun legacyWindowsTextRemainsReadable() {
        assertEquals("“Crimson”", TextDocument.read(file(byteArrayOf(0x93.toByte()) + "Crimson".toByteArray() + byteArrayOf(0x94.toByte()))))
    }

    @Test fun rejectsEmptyAndOversizedDocuments() {
        val empty = file(byteArrayOf())
        assertTrue(runCatching { TextDocument.read(empty) }.isFailure)
        val oversized = File.createTempFile("crimson-large-", ".txt").apply {
            java.io.RandomAccessFile(this, "rw").use { it.setLength(TextDocument.MAX_BYTES + 1) }
            deleteOnExit()
        }
        assertTrue(runCatching { TextDocument.read(oversized) }.isFailure)
    }
}
