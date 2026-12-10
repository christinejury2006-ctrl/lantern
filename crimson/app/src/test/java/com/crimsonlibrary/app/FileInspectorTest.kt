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
    @Test fun docxTextAndHtmlAreNotSupported() {
        val plain = file("hello".toByteArray())
        assertThrows(IllegalArgumentException::class.java) { FileInspector.detect(plain, "BOOK.TXT") }
        assertThrows(IllegalArgumentException::class.java) { FileInspector.detect(plain, "book.html") }
        val docx = File.createTempFile("crimson-docx-retired", ".docx").apply {
            ZipOutputStream(outputStream()).use { zip -> zip.putNextEntry(ZipEntry("[Content_Types].xml")); zip.write("<Types/>".toByteArray()); zip.closeEntry() }
        }
        assertThrows(IllegalArgumentException::class.java) { FileInspector.detect(docx, "book.docx") }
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
    @Test fun cbzIsDetectedAndPagesUseNaturalNumericOrder() {
        val archive = File.createTempFile("crimson-comic", ".cbz").apply { deleteOnExit() }
        ZipOutputStream(archive.outputStream()).use { zip ->
            listOf("pages/10.jpg", "pages/2.jpg", "pages/1.jpg").forEach { name ->
                zip.putNextEntry(ZipEntry(name)); zip.write(byteArrayOf(1, 2, 3)); zip.closeEntry()
            }
        }
        assertEquals(ComicArchive.CBZ, FileInspector.detect(archive, "sample.cbz"))
        assertEquals(listOf("pages/1.jpg", "pages/2.jpg", "pages/10.jpg"),
            ComicArchive.pages(archive, ComicArchive.CBZ).map { it.name })
    }

    @Test fun rarSignatureIdentifiesCbrContainer() {
        assertEquals(true, ComicArchive.isRarSignature(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x00)))
        assertEquals(true, ComicArchive.isRarSignature(byteArrayOf(0x52, 0x61, 0x72, 0x21, 0x1A, 0x07, 0x01, 0x00)))
        assertEquals(false, ComicArchive.isRarSignature(byteArrayOf(0x50, 0x4B, 0x03, 0x04)))
    }

    @Test fun audioExtensionsAreCandidatesNotPlaybackValidation() {
        val fake = file(byteArrayOf(0, 1, 2, 3))
        listOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "wav").forEach { ext ->
            assertEquals("AUDIO", FileInspector.detect(fake, "sample.$ext"))
        }
        assertThrows(IllegalArgumentException::class.java) { FileInspector.detect(fake, "sample.xyz") }
    }

}
