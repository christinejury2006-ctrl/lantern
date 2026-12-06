package com.crimsonlibrary.app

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
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class DocxJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun importsReadsAndRestoresStructuredDocumentWithoutSource() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assertNoInternetNetwork(app)
        val dao = LibraryDatabase.get(app).library()
        val source = File(app.cacheDir, "structured.docx")
        ZipOutputStream(source.outputStream()).use { zip ->
            fun add(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
            add("[Content_Types].xml", "<Types><Override ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>")
            val paragraphs = (1..30).joinToString("") { "<w:p>${if (it == 15) "<w:bookmarkStart w:id=\"1\" w:name=\"destination\"/>" else ""}<w:r><w:t>Passage number $it with sufficient text for reading.</w:t></w:r></w:p>" }
            val table = "<w:tbl><w:tr><w:tc><w:p><w:r><w:t>Left table cell</w:t></w:r></w:p></w:tc><w:tc><w:p><w:r><w:t>Right table cell</w:t></w:r></w:p></w:tc></w:tr></w:tbl>"
            val image = "<w:p><w:r><w:drawing><a:blip r:embed=\"rImage\"/></w:drawing></w:r></w:p>"
            add("word/document.xml", "<w:document xmlns:w=\"urn:w\" xmlns:a=\"urn:a\" xmlns:r=\"urn:r\"><w:body><w:p><w:pPr><w:pStyle w:val=\"Heading1\"/></w:pPr><w:hyperlink w:anchor=\"destination\"><w:r><w:t>Opening chapter</w:t></w:r></w:hyperlink></w:p>$paragraphs$table$image</w:body></w:document>")
            add("word/_rels/document.xml.rels", "<Relationships><Relationship Id=\"rImage\" Target=\"media/pic.png\"/></Relationships>")
            val bitmap = android.graphics.Bitmap.createBitmap(32, 32, android.graphics.Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.RED); val bytes = java.io.ByteArrayOutputStream(); bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, bytes); bitmap.recycle()
            zip.putNextEntry(ZipEntry("word/media/pic.png")); zip.write(bytes.toByteArray()); zip.closeEntry()
        }
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/structured.docx")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "structured" } }
        try {
            assertEquals("DOCX", book.format)
            assertTrue(source.delete())
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("structured"))
                compose.onNodeWithTag("book-card-${book.id}").performClick()
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Opening chapter").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Opening chapter").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Passage number 15 with sufficient text for reading.").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("docx-content").performScrollToIndex(31)
                compose.onNodeWithTag("docx-table-row").assertIsDisplayed()
                compose.onNodeWithText("Left table cell").assertExists()
                compose.onNodeWithText("Right table cell").assertExists()
                compose.onNodeWithTag("docx-content").performScrollToIndex(32)
                compose.waitUntil(20000) { compose.onAllNodesWithContentDescription("Embedded document image").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Bookmark").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Bookmark saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Marks").performClick()
                compose.onNodeWithText("Remove").assertExists()
                compose.onNodeWithText("Close").performClick()
                compose.onNodeWithText("Contents").performClick()
                compose.onNodeWithText("Opening chapter").performClick()
                compose.onNodeWithTag("docx-content").performScrollToIndex(15)
                compose.onNodeWithText("Passage number 15 with sufficient text for reading.").assertExists()
                compose.onNodeWithText("← Library").performClick()
                compose.waitUntil(20000) { runBlocking { dao.shelf().first().first { it.id == book.id }.position > 0 } }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("structured"))
                compose.onNodeWithTag("book-card-${book.id}").performClick()
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Passage number 15 with sufficient text for reading.").fetchSemanticsNodes().isNotEmpty() }
            }
        } finally { LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id)); File(app.filesDir, "originals/${book.relativePath}").delete() }
    }
}
