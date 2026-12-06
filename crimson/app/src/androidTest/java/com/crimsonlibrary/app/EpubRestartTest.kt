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
        assertNoInternetNetwork(app)
        val db = LibraryDatabase.get(app)
        val book = runBlocking { db.library().shelf().first().first { it.title == "Reader Journey" } }
        val device = UiDevice.getInstance(instrumentation)
        try {
            assertTrue(book.epubLocator?.contains("two.xhtml") == true)
            val locator = org.json.JSONObject(book.epubLocator!!)
            val quote = locator.getJSONObject("text").getString("highlight")
            val selector = locator.getJSONObject("locations").getString("cssSelector")
            val baselineFile = File(app.filesDir, "assignment08g-epub-anchor.json")
            if (!baselineFile.exists()) baselineFile.writeText(book.epubLocator!!)
            val baseline = org.json.JSONObject(baselineFile.readText())
            val originalQuote = baseline.getJSONObject("text").getString("highlight")
            val originalSelector = baseline.getJSONObject("locations").getString("cssSelector")
            assertTrue("Saved locator lacks a passage quote", quote.isNotBlank())
            assertTrue(runBlocking { db.library().bookmarks(book.id).first().any { it.locator != null } })
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Reader Journey"))
                compose.onNodeWithText("Reader Journey").performClick()
                compose.onNodeWithText("Read").performClick()
                assertTrue("The saved passage is not visible after force-stop", ReadiumTestProbe.waitForQuote(instrumentation, quote, selector))
                assertTrue("Exact restored passage was not reported", device.wait(Until.hasObject(By.textContains("EXACT: Saved passage is visible")), 15000))
                assertTrue("The original passage drifted across force-stop cycles", ReadiumTestProbe.waitForQuote(instrumentation, originalQuote, originalSelector))
                val passageNumber = selector.removePrefix("#passage-")
                assertTrue("Restored passage is not exposed as visible reader content", device.wait(Until.hasObject(By.textContains("Passage number $passageNumber")), 30000))
                instrumentation.waitForIdleSync()
                android.os.SystemClock.sleep(1000) // Allow the WebView compositor to present the frame before capture.
                ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment08-restored.png")).use { it.readBytes() }
            }
        } finally {
            if (InstrumentationRegistry.getArguments().getString("retainReaderForRestart") != "true") {
                db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                File(app.filesDir, "originals/${book.relativePath}").delete()
                book.coverPath?.let { File(app.filesDir, it).delete() }
                File(app.filesDir, "assignment08g-epub-anchor.json").delete()
            }
        }
    }
}
