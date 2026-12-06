package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class HtmlBundleTest {
    private fun archive(vararg entries: Pair<String, String>): File {
        val file = File.createTempFile("html-bundle", ".zip").apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { zip -> entries.forEach { (name, value) -> zip.putNextEntry(ZipEntry(name)); zip.write(value.toByteArray()); zip.closeEntry() } }
        return file
    }
    @Test fun detectsAndExtractsResources() {
        val zip = archive("site/index.html" to "<title>A book</title><img src='img/a.png'>", "site/img/a.png" to "pixels", "site/style.css" to "body {color:red}")
        assertEquals("HTML_BUNDLE", FileInspector.detect(zip, "book.zip"))
        val dest = File(zip.parentFile, "extracted-${System.nanoTime()}")
        try { val info = HtmlBundle.extract(zip, dest); assertEquals("site/index.html", info.entry); assertEquals("A book", info.title); assertEquals("pixels", File(dest, "site/img/a.png").readText()) }
        finally { dest.deleteRecursively() }
    }
    @Test fun rejectsTraversalDuplicatesConflictsAndAmbiguity() {
        listOf(archive("../index.html" to "x"), archive("/index.html" to "x"), archive("a\\index.html" to "x"), archive("index.html" to "x", "INDEX.HTML" to "y"), archive("index.html" to "x", "a" to "x", "a/b" to "y"), archive("a.html" to "a", "b.html" to "b")).forEach { file -> assertThrows(Exception::class.java) { HtmlBundle.inspect(file) } }
    }
    @Test fun rejectsSymlinkAndCorruption() {
        val link = archive("index.html" to "hello")
        val bytes = link.readBytes(); val central = bytes.indices.first { i -> i + 46 < bytes.size && bytes[i] == 0x50.toByte() && bytes[i+1] == 0x4b.toByte() && bytes[i+2] == 1.toByte() && bytes[i+3] == 2.toByte() }
        bytes[central+5] = 3 // made by Unix
        bytes[central+40] = 0xff.toByte(); bytes[central+41] = 0xa1.toByte() // symlink mode
        link.writeBytes(bytes)
        assertThrows(Exception::class.java) { HtmlBundle.inspect(link) }
        val broken = archive("index.html" to "hello")
        broken.writeBytes(broken.readBytes().dropLast(10).toByteArray())
        assertThrows(Exception::class.java) { HtmlBundle.inspect(broken) }
    }
    @Test fun rejectsTooManyEntriesAndOversizeFile() {
        val many = File.createTempFile("html-count", ".zip").apply { deleteOnExit() }
        ZipOutputStream(many.outputStream()).use { zip ->
            repeat(1025) { index -> zip.putNextEntry(ZipEntry("entry$index")); zip.closeEntry() }
        }
        assertThrows(Exception::class.java) { HtmlBundle.inspect(many) }
        val large = File.createTempFile("html-size", ".zip").apply { deleteOnExit() }
        ZipOutputStream(large.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("index.html")); val block = ByteArray(8192)
            repeat(2049) { zip.write(block) }; zip.closeEntry()
        }
        assertThrows(Exception::class.java) { HtmlBundle.inspect(large) }
    }
}
