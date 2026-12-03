package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class EpubReaderJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun uri(name: String) = Uri.parse("content://com.crimsonlibrary.app.test.fixtures/$name")
    private fun fixture(file: File, title: String, author: Boolean, image: Boolean) {
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(name: String, data: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry() }
            fun xml(name: String, content: String) = add(name, content.toByteArray())
            val mime = "application/epub+zip".toByteArray()
            val checksum = CRC32().apply { update(mime) }
            zip.putNextEntry(ZipEntry("mimetype").apply { method = ZipEntry.STORED; size = mime.size.toLong(); compressedSize = size; crc = checksum.value })
            zip.write(mime); zip.closeEntry()
            xml("META-INF/container.xml", """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            xml("OEBPS/book.opf", """<package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0" unique-identifier="id"><metadata><dc:identifier id="id">urn:uuid:ab9b9e8e-7777-4444-aaaa-000000000001</dc:identifier><dc:title>$title</dc:title><dc:language>en</dc:language>${if (author) "<dc:creator>Reader Author</dc:creator>" else ""}<meta property="dcterms:modified">2025-01-01T00:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="one" href="one.xhtml" media-type="application/xhtml+xml"/><item id="two" href="two.xhtml" media-type="application/xhtml+xml"/>${if (image) "<item id=\"art\" href=\"art.png\" media-type=\"image/png\"/>" else ""}</manifest><spine><itemref idref="one"/><itemref idref="two"/></spine></package>""")
            xml("OEBPS/nav.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol><li><a href="one.xhtml">First Chapter</a></li><li><a href="two.xhtml">Second Chapter</a></li></ol></nav></body></html>""")
            xml("OEBPS/one.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>First</title></head><body><h1>First Chapter</h1><p>The first story opens beneath the blossoms.</p>${if (image) "<img src=\"art.png\" alt=\"Illustration\"/>" else ""}<p>A second passage follows the illustration.</p></body></html>""")
            xml("OEBPS/two.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Second</title></head><body><h1>Second Chapter</h1><p>The second chapter begins here. ${"A longer passage of quiet reading under the trees. ".repeat(18)}</p><p>Another paragraph closes the book.</p></body></html>""")
            if (image) {
                val bitmap = Bitmap.createBitmap(100, 140, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(180, 50, 70)) }
                val data = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                bitmap.recycle(); add("OEBPS/art.png", data)
            }
        }
    }
    @Test fun opensNavigatesBookmarksAndRestoresImportedEpub() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        fixture(File(app.cacheDir, "reader.epub"), "Reader Journey", true, true)
        fixture(File(app.cacheDir, "reader2.epub"), "Second Reader", false, false)
        File(app.cacheDir, "invalid-reader.epub").writeText("not an epub")
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val importer = LocalImporter(app, dao)
        val inserted = mutableListOf<ShelfItem>()
        var completed = false
        try {
            runBlocking {
                assertTrue(importer.importFile(uri("reader.epub")).startsWith("Imported:"))
                assertTrue(importer.importFile(uri("reader2.epub")).startsWith("Imported:"))
                assertTrue(importer.importFile(uri("invalid-reader.epub")).startsWith("Could not import"))
                inserted += dao.shelf().first().filter { it.title in listOf("Reader Journey", "Second Reader") }
            }
            assertEquals(2, inserted.size)
            val first = inserted.first { it.title == "Reader Journey" }
            val second = inserted.first { it.title == "Second Reader" }
            assertEquals("Unknown author", second.author)
            val parsed = EpubLoader.load(File(app.filesDir, "originals/${first.relativePath}"))
            assertEquals(2, parsed.chapters.size)
            assertTrue(parsed.chapters[0].pages.any { it.imagePath != null })
            assertTrue(runCatching { EpubLoader.load(File(app.cacheDir, "invalid-reader.epub")) }.isFailure)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(15000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Reader Journey"))
                compose.onNodeWithText("Reader Journey").performClick()
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithTag("epub-content").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("epub-chapter").assertTextEquals("First Chapter")
                ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment08-reader.png")).use { it.readBytes() }
                compose.onNodeWithText("Aa").performClick()
                compose.onNodeWithText("A+").performClick()
                compose.onNodeWithText("Font size: 22").assertExists()
                compose.onNodeWithText("Wider").performClick()
                compose.onNodeWithText("Line spacing: 1.6").assertExists()
                compose.onNodeWithText("Dark").performClick()
                compose.onNodeWithText("Theme: Dark").assertExists()
                compose.onNodeWithText("Light").performClick()
                compose.onNodeWithText("Theme: Light").assertExists()
                compose.onNodeWithText("Sepia").performClick()
                compose.onNodeWithText("Theme: Sepia").assertExists()
                compose.onNodeWithText("Close").performClick()
                compose.onNodeWithText("Next").performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithText("Position saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Next").performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Book illustration").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Previous").performClick()
                compose.onNodeWithText("Bookmark").performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithText("Bookmark saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Contents").performClick()
                compose.onNodeWithText("2. Second Chapter").performClick()
                compose.onNodeWithTag("epub-chapter").assertTextEquals("Second Chapter")
                compose.waitUntil(10000) { compose.onAllNodesWithText("Position saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Bookmarks").performClick()
                compose.onNodeWithText("First Chapter · 2").performClick()
                compose.onNodeWithTag("epub-chapter").assertTextEquals("First Chapter")
                compose.onNodeWithText("Contents").performClick()
                compose.onNodeWithText("2. Second Chapter").performClick()
                compose.onNodeWithText("Next").performClick()
                compose.onNodeWithTag("epub-scroll").performTouchInput { swipeUp() }
                compose.waitUntil(10000) { runBlocking { (dao.getBook(first.id)?.epubScrollOffset ?: 0) > 0 } }
                compose.waitUntil(10000) { compose.onAllNodesWithText("Position saved").fetchSemanticsNodes().isNotEmpty() }
                scenario.moveToState(Lifecycle.State.CREATED)
                scenario.moveToState(Lifecycle.State.RESUMED)
                compose.onNodeWithTag("epub-chapter").assertTextEquals("Second Chapter")
                compose.onNodeWithText("← Library").performClick()
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Second Reader"))
                compose.onNodeWithText("Second Reader").performClick()
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithTag("epub-chapter").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("epub-chapter").assertTextEquals("First Chapter")
                compose.onNodeWithText("Bookmarks").performClick()
                compose.onNodeWithText("No bookmarks yet.").assertExists()
                compose.onNodeWithText("Close").performClick()
                compose.onNodeWithText("← Library").performClick()
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Reader Journey"))
                compose.onNodeWithText("Reader Journey").performClick()
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithTag("epub-chapter").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("epub-chapter").assertTextEquals("Second Chapter")
            }
            runBlocking {
                assertEquals(10001, dao.getBook(first.id)!!.position)
                assertTrue(dao.getBook(first.id)!!.epubScrollOffset > 0)
                assertTrue(dao.getBook(first.id)!!.progressPercent > 0)
                assertEquals(0, dao.getBook(second.id)!!.position)
                assertEquals(1, dao.bookmarks(first.id).first().size)
                assertEquals(0, dao.bookmarks(second.id).first().size)
            }
            completed = true
        } finally {
            if (!completed || InstrumentationRegistry.getArguments().getString("retainReaderForRestart") != "true") inserted.forEach { book ->
                db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                File(app.filesDir, "originals/${book.relativePath}").delete()
                book.coverPath?.let { File(app.filesDir, it).delete() }
            }
        }
    }
}
