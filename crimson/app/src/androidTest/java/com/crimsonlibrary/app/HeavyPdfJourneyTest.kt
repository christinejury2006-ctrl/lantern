package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.graphics.asAndroidBitmap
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

    private fun assertLastPagePixels() {
        val until = SystemClock.uptimeMillis() + 15000
        var matched = false
        while (SystemClock.uptimeMillis() < until && !matched) {
            // The page counter can update before the new PDF raster finishes. Wait for the
            // rendered image semantics instead of treating that normal gap as a test failure.
            if (compose.onAllNodesWithContentDescription("PDF page 1000").fetchSemanticsNodes().isEmpty()) {
                SystemClock.sleep(100)
                continue
            }
            val frame = compose.onNodeWithContentDescription("PDF page 1000").captureToImage().asAndroidBitmap()
            try {
                var count = 0
                for (y in 0 until frame.height step 3) for (x in 0 until frame.width step 3) {
                    val pixel = frame.getPixel(x, y)
                    if (kotlin.math.abs(Color.red(pixel) - 195) < 12 &&
                        kotlin.math.abs(Color.green(pixel) - 120) < 12 &&
                        kotlin.math.abs(Color.blue(pixel) - 20) < 12) count++
                }
                matched = count > 40
            } finally { frame.recycle() }
            if (!matched) SystemClock.sleep(100)
        }
        assertTrue("Page 1000 must contain the generated orange fixture", matched)
    }

    @Test fun thousandPagePdfJumpsAndRestoresAfterReopen() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = LibraryDatabase.get(app).library()
        val source = File(app.cacheDir, "long.pdf")
        val pdf = PdfDocument()
        try {
            for (i in 1..1000) {
                val page = pdf.startPage(PdfDocument.PageInfo.Builder(300, 400, i).create())
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawRect(20f, 120f, 280f, 310f, Paint().apply { color = Color.rgb(195, 120, 20) })
                page.canvas.drawText("PAGE $i", 20f, 80f, Paint().apply { color = Color.BLACK; textSize = 22f })
                pdf.finishPage(page)
            }
            source.outputStream().use(pdf::writeTo)
        } finally { pdf.close() }
        val result = runBlocking { importStressFixture(LocalImporter(app, dao), Uri.parse("content://com.crimsonlibrary.app.test.fixtures/long.pdf")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "long" } }
        try {
            assertTrue("Import must retain an independent original", source.delete())
            fun open() {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("long"))
                compose.onNodeWithText("long").performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                open()
                compose.waitUntil(30000) { compose.onAllNodesWithTag("pdf-viewport").fetchSemanticsNodes().isNotEmpty() }
                compose.revealPdfHud()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1 / 1000").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("1 / 1000").performClick()
                compose.onNodeWithTag("pdf-page-input").performTextClearance()
                compose.onNodeWithTag("pdf-page-input").performTextInput("1000")
                compose.onNodeWithText("Go", substring = false).performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1000 / 1000").fetchSemanticsNodes().isNotEmpty() }
                assertLastPagePixels()
                compose.waitUntil(30000) { runBlocking { dao.getBook(book.id)?.position == 999 } }
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                open()
                compose.waitUntil(30000) { compose.onAllNodesWithTag("pdf-viewport").fetchSemanticsNodes().isNotEmpty() }
                compose.revealPdfHud()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1000 / 1000").fetchSemanticsNodes().isNotEmpty() }
                assertLastPagePixels()
                assertEquals(999, runBlocking { dao.getBook(book.id)!!.position })
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
            source.delete()
        }
    }

    @Test fun imageHeavyScannedPdfOpensWithBoundedPageRasterOffline() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = LibraryDatabase.get(app).library()
        val source = File(app.cacheDir, "image-heavy.pdf")
        val scan = Bitmap.createBitmap(2400, 3600, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(scan)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (band in 0 until 36) {
                paint.color = if (band % 2 == 0) Color.rgb(238, 226, 204) else Color.rgb(215, 202, 181)
                canvas.drawRect(0f, band * 100f, 2400f, (band + 1) * 100f, paint)
                paint.color = Color.rgb(35 + band * 3, 28, 45)
                paint.textSize = 42f
                canvas.drawText("SCANNED PAGE LINE ${band + 1}: ARCHIVE AND READER STRESS FIXTURE", 90f, band * 100f + 65f, paint)
            }
            val document = PdfDocument()
            try {
                val page = document.startPage(PdfDocument.PageInfo.Builder(300, 450, 1).create())
                page.canvas.drawBitmap(scan, null, RectF(0f, 0f, 300f, 450f), Paint(Paint.FILTER_BITMAP_FLAG))
                document.finishPage(page)
                source.outputStream().use(document::writeTo)
            } finally { document.close() }
        } finally { scan.recycle() }

        assertEquals("The scanned page raster must stay within the configured 1000×2000 bound",
            1000 to 1500, PdfPageSizing.rasterSize(300, 450))
        val imported = runBlocking {
            importStressFixture(LocalImporter(app, dao), Uri.parse("content://com.crimsonlibrary.app.test.fixtures/image-heavy.pdf"))
        }
        assertTrue(imported, imported.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "image-heavy" } }
        try {
            assertTrue("The app must retain its own verified PDF copy", source.delete())
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("image-heavy"))
                compose.onNodeWithText("image-heavy").performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) {
                    compose.onAllNodesWithContentDescription("PDF page 1").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithContentDescription("PDF page 1").assertExists()
                compose.revealPdfHud()
                compose.onNodeWithTag("pdf-panel-tab-appearance").performScrollTo().performClick()
                compose.onNodeWithTag("pdf-zoom").assertExists()
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
            source.delete()
        }
    }

}
