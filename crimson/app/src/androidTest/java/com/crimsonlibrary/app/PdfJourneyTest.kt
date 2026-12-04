package com.crimsonlibrary.app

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
import java.io.File

@RunWith(AndroidJUnit4::class)
class PdfJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun pdfPageJumpBookmarksAndProviderLoss() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val dao = LibraryDatabase.get(app).library()
        val source = File(app.cacheDir, "multipage.pdf")
        val pdf = PdfDocument()
        try {
            for (i in 1..4) {
                val p = pdf.startPage(PdfDocument.PageInfo.Builder(300, 400, i).create())
                p.canvas.drawColor(Color.WHITE)
                p.canvas.drawText("PDF TEST PAGE $i", 20f, 80f, Paint().apply { color = Color.BLACK; textSize = 22f })
                pdf.finishPage(p)
            }
            source.outputStream().use { pdf.writeTo(it) }
        } finally { pdf.close() }
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/multipage.pdf")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "multipage" } }
        try {
            assertTrue(source.delete()) // Simulate loss of the selected provider's original after import.
            assertTrue(File(app.filesDir, "originals/${book.relativePath}").isFile)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("multipage"))
                compose.onNodeWithText("multipage").performClick()
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1 / 4").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("1 / 4").performClick()
                compose.onNodeWithTag("pdf-page-input").performTextClearance()
                compose.onNodeWithTag("pdf-page-input").performTextInput("3")
                compose.onNodeWithText("Go", useUnmergedTree = true).performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("3 / 4").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(30000) { compose.onAllNodesWithText("Position saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Bookmark page").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("Bookmark saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Next").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("4 / 4").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Marks").performClick()
                compose.onNodeWithText("Page 3").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("3 / 4").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(30000) { compose.onAllNodesWithText("Position saved").fetchSemanticsNodes().isNotEmpty() }
                assertEquals(2, runBlocking { dao.getBook(book.id)!! }.position)
                assertEquals(75, runBlocking { dao.getBook(book.id)!! }.progressPercent)
                assertEquals(2, runBlocking { dao.bookmarks(book.id).first().single().position })
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("multipage"))
                compose.onNodeWithText("multipage").performClick()
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("3 / 4").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("PDF page 3").assertIsDisplayed()
                inst.waitForIdleSync()
                android.os.SystemClock.sleep(1500) // Allow the rendered page to reach the compositor.
                inst.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment08f-pdf.png").close()
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
            source.delete()
        }
    }
}
