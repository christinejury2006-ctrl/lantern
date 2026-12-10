package com.crimsonlibrary.app

import android.net.Uri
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

/** Real-world Readium/Project Gutenberg fixture; see docs/crimson/assignment-08e-report.md. */
@RunWith(AndroidJUnit4::class)
class RealEpubJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun opensRealLongEpubWithCoverAndNestedNavigation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val file = File(app.cacheDir, "gutenberg.epub")
        instrumentation.context.assets.open("readium-gutenberg-25545.epub").use { input -> file.outputStream().use { input.copyTo(it) } }
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/gutenberg.epub")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "Children's Literature" } }
        val device = UiDevice.getInstance(instrumentation)
        try {
            assertTrue("Metadata cover missing", book.coverPath?.let { File(app.filesDir, it).isFile } == true)
            assertTrue(book.author.contains("Curry"))
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Children's Literature"))
                compose.onNodeWithText("Children's Literature").performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
                assertTrue("Real EPUB cover did not render", ReadiumTestProbe.waitForScript(instrumentation, "(() => { let i=document.querySelector('img'); return !!i && i.complete && i.naturalWidth > 0; })()"))
                val contents = device.wait(Until.findObject(By.text("Contents")), 15000)
                assertNotNull(contents); contents.click()
                val toc = device.wait(Until.findObject(By.textContains("FAIRY STORIES")), 15000)
                assertNotNull("Nested book TOC entry missing", toc); toc.click()
                assertTrue("Long publication chapter or bibliography did not render", ReadiumTestProbe.waitForScript(instrumentation, "(() => !!document.querySelector('#pgepubid00492') && document.body.textContent.includes('BIBLIOGRAPHY') && document.querySelectorAll('li').length > 10)()"))
                val saved = device.wait(Until.hasObject(By.textContains("Position saved")), 30000)
                if (!saved) {
                    val row = runBlocking { dao.getBook(book.id) }
                    val status = device.findObjects(By.clazz("android.widget.TextView")).map { it.text }.joinToString(" | ")
                    fail("Offline reader did not commit real book location; status=$status; stored=${row?.epubLocator}; revision=${row?.positionRevision}")
                }
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
            file.delete()
        }
    }
}
