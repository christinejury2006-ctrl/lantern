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

/** Generated locally: tests page count, navigation and checkpoint, not scanned-image memory limits. */
@RunWith(AndroidJUnit4::class)
class HeavyPdfJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun thousandPagePdfJumpsAndRestoresAfterReopen() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = LibraryDatabase.get(app).library()
        val source = File(app.cacheDir, "long.pdf")
        PdfDocument().use { pdf ->
            for (i in 1..1000) {
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(300, 400, i).create())
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawRect(20f, 120f, 280f, 310f, Paint().apply { color = Color.rgb(195, 120, 20) })
                page.canvas.drawText("PAGE $i", 20f, 80f, Paint().apply { color = Color.BLACK; textSize = 22f })
                pdf.finishPage(page)
            }
            source.outputStream().use(pdf::writeTo)
        }
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/long.pdf")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "long" } }
        try {
            assertTrue("Import must retain an independent original", source.delete())
            fun open() {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("long"))
                compose.onNodeWithText("long").performClick()
                compose.onNodeWithText("Read").performClick()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                open()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1 / 1000").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("1 / 1000").performClick()
                compose.onNodeWithTag("pdf-page-input").performTextClearance()
                compose.onNodeWithTag("pdf-page-input").performTextInput("1000")
                compose.onNodeWithText("Go", substring = false).performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1000 / 1000").fetchSemanticsNodes().isNotEmpty() }
                PdfJourneyTest().visiblePage(1000)
                compose.waitUntil(30000) { runBlocking { dao.getBook(book.id)?.position == 999 } }
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                open()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1000 / 1000").fetchSemanticsNodes().isNotEmpty() }
                PdfJourneyTest().visiblePage(1000)
                assertEquals(999, runBlocking { dao.getBook(book.id)!!.position })
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
            source.delete()
        }
    }
}
