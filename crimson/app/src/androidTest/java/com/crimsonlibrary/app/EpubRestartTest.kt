package com.crimsonlibrary.app

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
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
        val book = runBlocking { db.library().shelf().first().first { it.title == "Reader Journey" } }
        val device = UiDevice.getInstance(instrumentation)
        try {
            assertTrue(book.epubLocator?.contains("two.xhtml") == true)
            val quote = org.json.JSONObject(book.epubLocator!!).getJSONObject("text").getString("highlight")
            assertTrue("Saved locator lacks a passage quote", quote.isNotBlank())
            assertTrue(runBlocking { db.library().bookmarks(book.id).first().any { it.locator != null } })
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Reader Journey"))
                compose.onNodeWithText("Reader Journey").performClick()
                compose.onNodeWithText("Read").performClick()
                assertTrue("The saved passage is not visible after force-stop", ReadiumTestProbe.waitForQuote(instrumentation, quote))
                ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment08-restored.png")).use { it.readBytes() }
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
        }
    }
}
