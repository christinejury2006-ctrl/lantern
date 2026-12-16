package com.crimsonlibrary.app

import android.os.ParcelFileDescriptor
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
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class PdfRestartTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun pdfRestoresVisiblePageAfterForceStop() {
        if (InstrumentationRegistry.getArguments().getString("verifyPdfAfterStop") != "true") return
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val db = LibraryDatabase.get(app)
        val book = runBlocking { db.library().shelf().first().first { it.title == "multipage" } }
        try {
            assertNoInternetNetwork(app)
            assertFalse("Provider source must be unavailable", File(app.cacheDir, "multipage.pdf").exists())
            val original = File(app.filesDir, "originals/${book.relativePath}")
            assertTrue(original.isFile)
            val hash = MessageDigest.getInstance("SHA-256").digest(original.readBytes()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
            assertEquals("App-owned original changed", book.sha256, hash)
            assertEquals(2, book.position)
            assertEquals(75, book.progressPercent)
            assertEquals(2, runBlocking { db.library().bookmarks(book.id).first().single().position })
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("multipage"))
                compose.onNodeWithText("multipage").performClick()
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithTag("pdf-viewport").fetchSemanticsNodes().isNotEmpty() }
                compose.revealPdfHud()
                compose.waitUntil(30000) { compose.onAllNodesWithText("3 / 4").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("PDF page 3").assertIsDisplayed()
                ParcelFileDescriptor.AutoCloseInputStream(
                    instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment08g-pdf-restored.png")
                ).use { it.readBytes() }
                compose.onNodeWithTag("pdf-panel-tab-bookmark").performScrollTo().performClick()
                compose.onNodeWithText("Page 3").assertIsDisplayed()
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
        }
    }
}
