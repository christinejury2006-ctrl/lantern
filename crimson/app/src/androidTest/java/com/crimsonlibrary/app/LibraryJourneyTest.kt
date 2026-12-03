package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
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
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class LibraryJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun uri(name: String) = Uri.parse("content://com.crimsonlibrary.app.test.fixtures/$name")
    private fun fixtures(dir: File) {
        val image = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(145, 30, 55)) }
        val cover = ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        image.recycle()
        ZipOutputStream(File(dir, "sample.epub").outputStream()).use { zip ->
            fun add(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            fun xml(name: String, value: String) = add(name, value.toByteArray())
            xml("mimetype", "application/epub+zip")
            xml("META-INF/container.xml", """<?xml version="1.0"?><container><rootfiles><rootfile full-path="OEBPS/book.opf"/></rootfiles></container>""")
            xml("OEBPS/book.opf", """<?xml version="1.0"?><package xmlns:dc="http://purl.org/dc/elements/1.1/"><metadata><dc:title>Blossom Stories</dc:title><dc:creator>Crimson Author</dc:creator><dc:description>A test collection.</dc:description></metadata><manifest><item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/><item id="cover" href="cover.png" media-type="image/png" properties="cover-image"/></manifest><spine><itemref idref="chapter"/></spine></package>""")
            xml("OEBPS/chapter.xhtml", "<html><body><p>A real EPUB chapter.</p></body></html>")
            add("OEBPS/cover.png", cover)
        }
        val pdf = PdfDocument()
        try {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(300, 400, 1).create())
            page.canvas.drawColor(Color.WHITE)
            page.canvas.drawText("Crimson PDF fixture", 20f, 80f, Paint().apply { color = Color.BLACK; textSize = 22f })
            pdf.finishPage(page)
            File(dir, "sample.pdf").outputStream().use { pdf.writeTo(it) }
        } finally { pdf.close() }
        ZipOutputStream(File(dir, "broken.epub").outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml")); zip.write("<container/>".toByteArray()); zip.closeEntry()
        }
    }
    @Test fun importsBooksEditsSearchesAndRestoresCovers() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        fixtures(app.cacheDir)
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val importer = LocalImporter(app, dao)
        val inserted = mutableListOf<ShelfItem>()
        try {
            runBlocking {
                assertTrue(importer.importFile(uri("sample.epub")).startsWith("Imported:"))
                assertTrue(importer.importFile(uri("sample.pdf")).startsWith("Imported:"))
                assertTrue(importer.importFile(uri("sample.epub")).startsWith("Already in your library:"))
                assertTrue(importer.importFile(uri("broken.epub")).startsWith("Could not import"))
                inserted += dao.shelf().first().filter { it.title == "Blossom Stories" || it.title == "sample" }
            }
            assertEquals(2, inserted.size)
            val epub = inserted.first { it.format == "EPUB" }
            val pdf = inserted.first { it.format == "PDF" }
            assertEquals("Crimson Author", epub.author)
            assertEquals("A test collection.", epub.description)
            assertTrue(File(app.filesDir, epub.coverPath!!).isFile)
            assertTrue(File(app.filesDir, pdf.coverPath!!).isFile)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(15000) { compose.onAllNodesWithText("Blossom Stories").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Blossom Stories").performClick()
                compose.onNodeWithText("Edit details").performClick()
                compose.onNodeWithTag("edit-title").performTextReplacement("Petal Library")
                compose.onNodeWithTag("edit-author").performTextReplacement("New Author")
                compose.onNodeWithText("Save").performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithText("Petal Library").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Cover of Petal Library").fetchSemanticsNodes().isNotEmpty() }
                compose.waitForIdle()
                instrumentation.uiAutomation.takeScreenshot().let { image ->
                    File(app.filesDir, "assignment07-shelf.png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    image.recycle()
                }
                compose.onNodeWithTag("shelf-search").performTextInput("New Author")
                compose.onNodeWithTag("shelf-search").performImeAction()
                try { compose.waitUntil(10000) { compose.onAllNodesWithText("sample").fetchSemanticsNodes().isEmpty() } }
                catch (e: Throwable) { throw AssertionError("Search did not hide PDF: " + compose.onAllNodesWithText("sample").fetchSemanticsNodes().joinToString { it.config.toString().replace("\n", " | ") }, e) }
                compose.onNodeWithText("Petal Library").assertExists()
                compose.onAllNodesWithText("sample").assertCountEquals(0)
                compose.onNodeWithTag("shelf-search").performTextClearance()
                scenario.recreate()
                compose.waitUntil(15000) { compose.onAllNodesWithText("Petal Library").fetchSemanticsNodes().isNotEmpty() }
                try { compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Cover of Petal Library").fetchSemanticsNodes().isNotEmpty() && compose.onAllNodesWithContentDescription("Cover of sample").fetchSemanticsNodes().isNotEmpty() } }
                catch (e: Throwable) { throw AssertionError("Both covers not visible after recreation", e) }
                compose.onNodeWithContentDescription("Cover of Petal Library").assertExists()
                compose.onNodeWithContentDescription("Cover of sample").assertExists()
                compose.onNodeWithText("List").performClick()
                compose.onNodeWithText("Grid").assertExists()
                compose.onNodeWithText("Grid").performClick()
                compose.waitForIdle()
                val screenshot = instrumentation.uiAutomation.takeScreenshot()
                File(app.filesDir, "assignment07-shelf.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
                screenshot.recycle()
                compose.onNodeWithText("sample").performClick()
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithContentDescription("PDF page 1").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("PDF page 1").assertExists()
                compose.onNodeWithText("← Library").performClick()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(15000) { compose.onAllNodesWithText("Petal Library").fetchSemanticsNodes().isNotEmpty() }
                try { compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Cover of Petal Library").fetchSemanticsNodes().isNotEmpty() } }
                catch (e: Throwable) { throw AssertionError("EPUB cover not visible after relaunch", e) }
                compose.onNodeWithContentDescription("Cover of Petal Library").assertExists()
            }
            runBlocking {
                val saved = dao.getBook(epub.id)!!
                assertEquals("Petal Library", saved.title)
                assertEquals("New Author", saved.author)
                assertEquals(epub.coverPath, saved.coverPath)
            }
        } finally {
            // Only remove the rows and private files created by this isolated test.
            inserted.forEach { book ->
                db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                File(app.filesDir, "originals/${book.relativePath}").delete()
                book.coverPath?.let { File(app.filesDir, it).delete() }
            }
        }
    }
}
