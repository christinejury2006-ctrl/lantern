package com.crimsonlibrary.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class FileInspectorTest {
    private fun file(bytes: ByteArray): File = File.createTempFile("crimson-test", ".bin").apply { writeBytes(bytes); deleteOnExit() }
    @Test fun pdfDetectedFromBytesNotName() {
        assertEquals("PDF", FileInspector.detect(file("%PDF-1.7\n".toByteArray()), "renamed.txt"))
    }
    @Test fun textAndHtmlAllowed() {
        val f = file("hello".toByteArray())
        assertEquals("TXT", FileInspector.detect(f, "BOOK.TXT"))
        assertEquals("HTML", FileInspector.detect(f, "book.html"))
    }
    @Test fun utf16BomTextIsDetectedBeforeBinaryNullByteRejection() {
        val littleEndian = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "Hello".toByteArray(Charsets.UTF_16LE)
        val bigEndian = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + "World".toByteArray(Charsets.UTF_16BE)
        assertEquals("TXT", FileInspector.detect(file(littleEndian), "little-endian.txt"))
        assertEquals("TXT", FileInspector.detect(file(bigEndian), "big-endian.txt"))
    }
    @Test fun unsupportedBinaryAndEmptyAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { FileInspector.detect(file(byteArrayOf(0, 1)), "x.txt") }
        assertThrows(IllegalArgumentException::class.java) { FileInspector.detect(file(byteArrayOf()), "x.txt") }
        assertThrows(IllegalArgumentException::class.java) { FileInspector.detect(file("hello".toByteArray()), "x.mobi") }
    }
    @Test fun zipRequiresEpubMarker() {
        val f = File.createTempFile("crimson-zip", ".zip").apply { deleteOnExit() }
        ZipOutputStream(f.outputStream()).use { zip -> zip.putNextEntry(ZipEntry("test")); zip.write(65); zip.closeEntry() }
        assertThrows(IllegalArgumentException::class.java) { FileInspector.detect(f, "fake.epub") }
        ZipOutputStream(f.outputStream()).use { zip -> zip.putNextEntry(ZipEntry("META-INF/container.xml")); zip.write(65); zip.closeEntry() }
        // This tests only marker classification, not EPUB validity or safe rendering.
        assertEquals("EPUB", FileInspector.detect(f, "x.epub"))
    }
    @Test fun audioExtensionsAreCandidatesNotPlaybackValidation() {
        val fake = file(byteArrayOf(0, 1, 2, 3))
        listOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "wav").forEach { ext ->
            assertEquals("AUDIO", FileInspector.detect(fake, "sample.$ext"))
        }
        assertThrows(IllegalArgumentException::class.java) { FileInspector.detect(fake, "sample.xyz") }
    }

}
