package com.crimsonlibrary.app

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsProperties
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
class EpubRestartTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun restoreAcknowledgedEpubPositionAfterForceStop() {
        if (InstrumentationRegistry.getArguments().getString("verifyReaderAfterStop") != "true") return
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val db = LibraryDatabase.get(app)
        val books = runBlocking { db.library().shelf().first() }.filter { it.title in listOf("Reader Journey", "Second Reader") }
        val book = books.first { it.title == "Reader Journey" }
        try {
            assertEquals(10001, book.position)
            assertTrue(book.epubScrollOffset > 0)
            assertEquals(1, runBlocking { db.library().bookmarks(book.id).first().size })
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(15000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Reader Journey"))
                compose.onNodeWithText("Reader Journey").performClick()
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithTag("epub-chapter").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("epub-chapter").assertTextEquals("Second Chapter")
                compose.waitUntil(10000) { compose.onAllNodesWithText("The second chapter begins here.", substring = true).fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(10000) {
                    val nodes = compose.onAllNodesWithTag("epub-scroll").fetchSemanticsNodes()
                    nodes.isNotEmpty() && kotlin.math.abs(nodes.first().config[SemanticsProperties.VerticalScrollAxisRange].value() - book.epubScrollOffset) < 2f
                }
                compose.onNodeWithTag("epub-scroll").assertExists()
                compose.onNodeWithText("Aa").performClick()
                compose.onNodeWithText("Font size: 22").assertExists()
                compose.onNodeWithText("Line spacing: 1.6").assertExists()
                compose.onNodeWithText("Theme: Sepia").assertExists()
                compose.onNodeWithText("Close").performClick()
                compose.onNodeWithText("Bookmarks").performClick()
                compose.onNodeWithText("First Chapter · 2").assertExists()
                compose.onNodeWithText("Close").performClick()
                ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment08-restored.png")).use { it.readBytes() }
            }
        } finally {
            books.forEach { item ->
                db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(item.id))
                File(app.filesDir, "originals/${item.relativePath}").delete()
                item.coverPath?.let { File(app.filesDir, it).delete() }
            }
        }
    }
}
