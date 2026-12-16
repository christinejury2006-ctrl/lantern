package com.crimsonlibrary.app

import android.graphics.Bitmap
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
import kotlin.math.abs

/** CI invokes this separately after force-stopping the app; the regular suite leaves it inactive. */
@RunWith(AndroidJUnit4::class)
class RestartVerificationTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun verifyEditedBooksAndCoversAfterForceStop() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        if (InstrumentationRegistry.getArguments().getString("verifyAfterForceStop") != "true") return
        val app = instrumentation.targetContext
        val db = LibraryDatabase.get(app)
        val books = runBlocking { db.library().shelf().first() }
        val epub = books.first { it.title == "Petal Library" }
        val pdf = books.first { it.title == "sample" }
        val plain = books.first { it.title == "Quiet Book" }
        try {
            assertEquals("Zeta Author", epub.author)
            assertTrue(File(app.filesDir, epub.coverPath!!).isFile)
            assertTrue(File(app.filesDir, pdf.coverPath!!).isFile)
            assertNull(plain.coverPath)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(15000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Petal Library"))
                compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Cover of Petal Library").fetchSemanticsNodes().isNotEmpty() }
                compose.waitForIdle()
                val shelfFrame = requireNotNull(instrumentation.uiAutomation.takeScreenshot()) { "Shelf screenshot unavailable" }
                compose.onNodeWithText("Petal Library").performClick()
                compose.waitForBookAction("Read")
                compose.waitForIdle()
                compose.onNodeWithTag("book-detail-dialog").assertIsDisplayed()
                compose.onNodeWithTag("book-detail-sheet").assertIsDisplayed()
                compose.onNodeWithTag("book-detail-primary-action").assertIsDisplayed()
                compose.onNodeWithTag("book-detail-close").assertIsDisplayed()
                compose.onNodeWithText("Zeta Author").assertIsDisplayed()
                val detailFrame = requireNotNull(instrumentation.uiAutomation.takeScreenshot()) { "Detail screenshot unavailable" }
                val changedFraction = changedPixelFraction(shelfFrame, detailFrame)
                assertTrue("Restart detail screenshot still matches the shelf; changedFraction=$changedFraction", changedFraction >= 0.12f)
                val screenshotFile = File(app.cacheDir, "assignment07-restart-detail.png")
                val encoded = screenshotFile.outputStream().use {
                    detailFrame.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
                shelfFrame.recycle()
                detailFrame.recycle()
                assertTrue("Could not encode the post-restart detail screenshot", encoded && screenshotFile.isFile)
            }
        } finally {
            listOf(epub, pdf, plain).forEach { book ->
                db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                File(app.filesDir, "originals/${book.relativePath}").delete()
                book.coverPath?.let { File(app.filesDir, it).delete() }
            }
        }
    }

    private fun changedPixelFraction(before: Bitmap, after: Bitmap): Float {
        if (before.width != after.width || before.height != after.height) return 0f
        val stepPx = 24
        val left = before.width / 8
        val right = before.width * 7 / 8
        val top = before.height / 4
        val bottom = before.height * 19 / 20
        var samples = 0
        var changed = 0
        for (y in top until bottom step stepPx) {
            for (x in left until right step stepPx) {
                val a = before.getPixel(x, y)
                val b = after.getPixel(x, y)
                val delta = abs(android.graphics.Color.red(a) - android.graphics.Color.red(b)) +
                    abs(android.graphics.Color.green(a) - android.graphics.Color.green(b)) +
                    abs(android.graphics.Color.blue(a) - android.graphics.Color.blue(b))
                if (delta >= 12) changed++
                samples++
            }
        }
        return if (samples == 0) 0f else changed.toFloat() / samples
    }
}
