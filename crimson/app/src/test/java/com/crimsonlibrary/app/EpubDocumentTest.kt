package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EpubDocumentTest {
    @Test fun chapterTextIsNotTruncatedAndResourcesRemainOffline() {
        val file = File.createTempFile("crimson-epub", ".epub")
        try {
            val text = (1..900).joinToString(" ") { "word$it" }
            ZipOutputStream(file.outputStream()).use { zip ->
                fun put(name: String, content: String) { zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray()); zip.closeEntry() }
                put("META-INF/container.xml", "<container><rootfile full-path='book.opf'/></container>")
                put("book.opf", """<package><manifest><item id='one' href='one.xhtml' media-type='application/xhtml+xml'/><item id='two' href='two.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='one'/><itemref idref='two'/></spine></package>""")
                put("one.xhtml", "<html><body><h1>Chapter One</h1><p>$text</p><script>not visible</script><img src='https://example.org/remote.png'/></body></html>")
                put("two.xhtml", "<html><body><h1>Chapter Two</h1><p>End.</p></body></html>")
            }
            val doc = EpubLoader.load(file)
            assertEquals(2, doc.chapters.size)
            val all = doc.chapters[0].pages.joinToString(" ") { it.text }
            assertTrue(all.contains("word1")); assertTrue(all.contains("word900"))
            assertFalse(all.contains("not visible")); assertTrue(doc.chapters[0].pages.none { it.imagePath != null })
            assertEquals(1 to 0, doc.normalize(doc.position(1, 0)))
            assertEquals(100, doc.progress(1, doc.chapters[1].pages.lastIndex))
        } finally { file.delete() }
    }
    @Test fun brokenEpubFailsCleanly() {
        val file = File.createTempFile("crimson-invalid", ".epub")
        try { file.writeText("broken"); assertTrue(runCatching { EpubLoader.load(file) }.isFailure) }
        finally { file.delete() }
    }
    @Test fun epub2UnicodeAndMissingSpineResourceAreHandled() {
        val file = File.createTempFile("crimson-epub2", ".epub")
        try {
            fun make(missing: Boolean) = ZipOutputStream(file.outputStream()).use { zip ->
                fun put(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray(Charsets.UTF_8)); zip.closeEntry() }
                put("META-INF/container.xml", "<container><rootfile full-path='OPS/book.opf'/></container>")
                put("OPS/book.opf", "<package version='2.0'><manifest><item id='a' href='a.xhtml' media-type='application/xhtml+xml'/></manifest><spine><itemref idref='a'/></spine></package>")
                if (!missing) put("OPS/a.xhtml", "<html><body><h1>第一章</h1><p>سلام 世界 🌸 café</p></body></html>")
            }
            make(false)
            val doc = EpubLoader.load(file)
            assertEquals("第一章", doc.chapters.single().title)
            assertTrue(doc.chapters.single().pages.any { it.text.contains("سلام 世界 🌸 café") })
            make(true)
            assertTrue(runCatching { EpubLoader.load(file) }.isFailure)
        } finally { file.delete() }
    }
}
