package com.crimsonlibrary.app

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.graphics.asAndroidBitmap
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
    private fun colorFor(page: Int): Int = when (page % 4) {
        1 -> Color.rgb(190, 35, 50)
        2 -> Color.rgb(25, 145, 75)
        3 -> Color.rgb(30, 70, 190)
        else -> Color.rgb(195, 120, 20)
    }
    fun visiblePage(page: Int, screenshot: String? = null) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val target = colorFor(page)
        val description = "PDF page $page"
        val until = SystemClock.uptimeMillis() + 15000
        var matched = false
        while (SystemClock.uptimeMillis() < until && !matched) {
            // Page position semantics update before a newly selected PDF raster is always ready.
            if (compose.onAllNodesWithContentDescription(description).fetchSemanticsNodes().isEmpty()) {
                SystemClock.sleep(100)
                continue
            }
            val frame = compose.onNodeWithContentDescription(description).captureToImage().asAndroidBitmap()
            var count = 0
            for (y in 0 until frame.height step 3) for (x in 0 until frame.width step 3) {
                val pixel = frame.getPixel(x, y)
                if (kotlin.math.abs(Color.red(pixel) - Color.red(target)) < 12 &&
                    kotlin.math.abs(Color.green(pixel) - Color.green(target)) < 12 &&
                    kotlin.math.abs(Color.blue(pixel) - Color.blue(target)) < 12) count++
            }
            matched = count > 40
            frame.recycle()
            if (!matched) SystemClock.sleep(100)
        }
        assertTrue("PDF page $page did not render the expected fixture pixels", matched)
        if (screenshot != null) ParcelFileDescriptor.AutoCloseInputStream(
            inst.uiAutomation.executeShellCommand("screencap -p /sdcard/$screenshot")
        ).use { it.readBytes() } // Drain to EOF: do not close the activity before screencap finishes.
    }
    private fun createPdf(file: File, pages: Int, title: String) {
        val pdf = PdfDocument()
        try {
            for (i in 1..pages) {
                val p = pdf.startPage(PdfDocument.PageInfo.Builder(300, 400, i).create())
                p.canvas.drawColor(Color.WHITE)
                p.canvas.drawRect(20f, 120f, 280f, 310f, Paint().apply { color = colorFor(i) })
                p.canvas.drawText("$title PAGE $i", 20f, 80f, Paint().apply { color = Color.BLACK; textSize = 22f })
                pdf.finishPage(p)
            }
            file.outputStream().use { pdf.writeTo(it) }
        } finally { pdf.close() }
    }
    @Test fun pdfPageJumpBookmarksAndProviderLoss() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val dao = LibraryDatabase.get(app).library()
        if (InstrumentationRegistry.getArguments().getString("retainPdfForRestart") == "true") assertNoInternetNetwork(app)
        val source = File(app.cacheDir, "multipage.pdf")
        createPdf(source, 4, "PDF TEST")
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/multipage.pdf")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "multipage" } }
        try {
            assertTrue(source.delete()) // Simulate loss of the selected provider's original after import.
            assertTrue(File(app.filesDir, "originals/${book.relativePath}").isFile)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("multipage"))
                compose.onNodeWithText("multipage").performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithTag("pdf-viewport").fetchSemanticsNodes().isNotEmpty() }
                // Design Part 3 View 1: the reader must open with the HUD collapsed —
                // no top bar, no bottom controls, only the corner Tools cue.
                assertTrue("PDF top bar must be hidden before the first reveal", compose.onAllNodesWithTag("pdf-topbar").fetchSemanticsNodes().isEmpty())
                assertTrue("PDF bottom HUD must be hidden before the first reveal", compose.onAllNodesWithTag("pdf-hud").fetchSemanticsNodes().isEmpty())
                assertTrue("Collapsed corner Tools cue must be present", compose.onAllNodesWithTag("pdf-hud-show").fetchSemanticsNodes().isNotEmpty())
                assertTrue("The PDF should be inside its decorative reader frame", compose.onAllNodesWithTag("pdf-page-frame").fetchSemanticsNodes().isNotEmpty())
                assertTrue("Save feedback must stay inside the revealed HUD", compose.onAllNodesWithTag("pdf-save-status").fetchSemanticsNodes().isEmpty())
                compose.waitForIdle()
                ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment08g-pdf-collapsed.png")).use { it.readBytes() }
                compose.revealPdfHud()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1 / 4").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("pdf-panel-tab-chapters").assertIsDisplayed()
                compose.onNodeWithTag("pdf-panel-tab-appearance").performScrollTo().performClick()
                compose.onNodeWithTag("pdf-appearance-panel").assertIsDisplayed()
                compose.onNodeWithText("Zoom +").performClick()
                compose.onNodeWithTag("pdf-zoom").assertTextEquals("150%")
                visiblePage(1, "assignment-pdf-zoom.png")
                compose.onNodeWithTag("pdf-viewport").performTouchInput { swipeUp() }
                compose.onNodeWithTag("pdf-viewport").performTouchInput { swipeLeft() }
                compose.onNodeWithText("Zoom −").performClick()
                compose.onNodeWithTag("pdf-zoom").assertTextEquals("100%")
                compose.onNodeWithTag("pdf-panel-tab-navigate").performScrollTo().performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithText("1 / 4").fetchSemanticsNodes().isNotEmpty() }
                visiblePage(1, "assignment08g-pdf-first.png")
                compose.onNodeWithText("Next").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("2 / 4").fetchSemanticsNodes().isNotEmpty() }
                visiblePage(2)
                compose.onNodeWithText("Previous").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1 / 4").fetchSemanticsNodes().isNotEmpty() }
                visiblePage(1)
                compose.onNodeWithText("1 / 4").performClick()
                compose.onNodeWithTag("pdf-page-input").performTextClearance()
                compose.onNodeWithTag("pdf-page-input").performTextInput("3")
                compose.onNodeWithText("Go", useUnmergedTree = true).performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("3 / 4").fetchSemanticsNodes().isNotEmpty() }
                visiblePage(3, "assignment08g-pdf-third.png")
                compose.waitUntil(30000) { compose.onAllNodesWithText("Position saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Bookmark page").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("Bookmark saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Next").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("4 / 4").fetchSemanticsNodes().isNotEmpty() }
                visiblePage(4)
                compose.onNodeWithTag("pdf-panel-tab-bookmark").performScrollTo().performClick()
                compose.onNodeWithTag("pdf-bookmarks-panel").assertIsDisplayed()
                compose.onNodeWithText("Page 3").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("3 / 4").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(30000) { compose.onAllNodesWithText("Position saved").fetchSemanticsNodes().isNotEmpty() }
                visiblePage(3)
                assertEquals(2, runBlocking { dao.getBook(book.id)!! }.position)
                assertEquals(75, runBlocking { dao.getBook(book.id)!! }.progressPercent)
                assertEquals(2, runBlocking { dao.bookmarks(book.id).first().single().position })
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("multipage"))
                compose.onNodeWithText("multipage").performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithTag("pdf-viewport").fetchSemanticsNodes().isNotEmpty() }
                compose.revealPdfHud()
                compose.waitUntil(30000) { compose.onAllNodesWithText("3 / 4").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("PDF page 3").assertIsDisplayed()
                visiblePage(3, "assignment08f-pdf.png")
            }
        } finally {
            if (InstrumentationRegistry.getArguments().getString("retainPdfForRestart") != "true") {
                LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                File(app.filesDir, "originals/${book.relativePath}").delete()
                book.coverPath?.let { File(app.filesDir, it).delete() }
            }
            source.delete()
        }
    }
    @Test fun differentLongPdfHasIndependentPositionAndVisiblePages() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val dao = LibraryDatabase.get(app).library()
        val otherSource = File(app.cacheDir, "multipage.pdf")
        createPdf(otherSource, 4, "PDF TEST")
        val otherResult = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/multipage.pdf")) }
        assertTrue(otherResult, otherResult.startsWith("Imported:"))
        val other = runBlocking { dao.shelf().first().first { it.title == "multipage" } }
        assertEquals(1, runBlocking { dao.savePdfPosition(other.id, 2, 75, System.currentTimeMillis(), PositionClock.next(other.positionRevision)) })
        otherSource.delete()
        val source = File(app.cacheDir, "long.pdf")
        createPdf(source, 40, "LONG PDF")
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/long.pdf")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "long" } }
        try {
            assertTrue(source.delete())
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("long"))
                compose.onNodeWithText("long").performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithTag("pdf-viewport").fetchSemanticsNodes().isNotEmpty() }
                compose.revealPdfHud()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1 / 40").fetchSemanticsNodes().isNotEmpty() }
                visiblePage(1)
                compose.onNodeWithText("1 / 40").performClick()
                compose.onNodeWithTag("pdf-page-input").performTextClearance()
                compose.onNodeWithTag("pdf-page-input").performTextInput("39")
                compose.onNodeWithText("Go", useUnmergedTree = true).performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("39 / 40").fetchSemanticsNodes().isNotEmpty() }
                visiblePage(39, "assignment08g-pdf-long.png")
                compose.onNodeWithText("Next").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("40 / 40").fetchSemanticsNodes().isNotEmpty() }
                visiblePage(40)
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(other.id))
            File(app.filesDir, "originals/${other.relativePath}").delete()
            other.coverPath?.let { File(app.filesDir, it).delete() }
            source.delete()
        }
    }

    @Test fun androidSamplePdfRendersActualDocument() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val dao = LibraryDatabase.get(app).library()
        val source = File(app.cacheDir, "android-sample.pdf")
        inst.context.assets.open("android-pdfrenderer-sample.pdf").use { input -> source.outputStream().use { input.copyTo(it) } }
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/android-sample.pdf")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "android-sample" } }
        try {
            assertTrue(source.delete())
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("android-sample"))
                compose.onNodeWithText("android-sample").performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithTag("pdf-viewport").fetchSemanticsNodes().isNotEmpty() }
                compose.revealPdfHud()
                compose.waitUntil(30000) { compose.onAllNodesWithText("1 / 10").fetchSemanticsNodes().isNotEmpty() }
                // Assert pixels from the displayed Image, not merely its semantics or toolbar.
                compose.waitUntil(15000) {
                    val image = compose.onNodeWithContentDescription("PDF page 1").captureToImage().asAndroidBitmap()
                    var dark = 0
                    for (y in 0 until image.height step 2) for (x in 0 until image.width step 2) {
                        val c = image.getPixel(x, y)
                        if (Color.red(c) < 110 && Color.green(c) < 110 && Color.blue(c) < 110) dark++
                    }
                    dark > 300
                }
                ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment08g-pdf-android.png")).use { it.readBytes() }
                compose.onNodeWithText("Next").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("2 / 10").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(15000) {
                    compose.onAllNodesWithContentDescription("PDF page 2").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithContentDescription("PDF page 2").assertIsDisplayed()
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
            source.delete()
        }
    }

}
