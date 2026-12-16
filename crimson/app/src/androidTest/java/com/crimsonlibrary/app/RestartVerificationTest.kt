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
                compose.onNodeWithText("Petal Library").performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithTag("book-detail-dialog").assertIsDisplayed()
                compose.onNodeWithTag("book-detail-sheet").assertIsDisplayed()
                compose.onNodeWithTag("book-detail-primary-action").assertIsDisplayed()
                compose.onNodeWithTag("book-detail-close").assertIsDisplayed()
                compose.onNodeWithText("Zeta Author").assertIsDisplayed()
                compose.waitForIdle()
                ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment07-restart-detail.png")).use { it.readBytes() }
            }
        } finally {
            listOf(epub, pdf, plain).forEach { book ->
                db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                File(app.filesDir, "originals/${book.relativePath}").delete()
                book.coverPath?.let { File(app.filesDir, it).delete() }
            }
        }
    }
}
