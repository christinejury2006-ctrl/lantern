package com.crimsonlibrary.app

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
class MobiJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun readsRealLegacyMobiOfflineWithPositionAndBookmarks() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assertNoInternetNetwork(app)
        val source = File(app.cacheDir,"real-sample.mobi"); assertTrue("Real upstream fixture was not seeded",source.isFile)
        val dao = LibraryDatabase.get(app).library()
        val result = runBlocking { LocalImporter(app,dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/real-sample.mobi")) }
        assertTrue(result,result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "Libmobi test sample" } }
        try {
            assertEquals("MOBI",book.format); assertEquals("Bartek Fabiszewski",book.author); assertTrue(source.delete())
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Libmobi test sample")); compose.onNodeWithText("Libmobi test sample").performClick(); compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("This is a sample for testing libmobi project.").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("docx-content").performScrollToIndex(5)
                compose.onNodeWithText("Bookmark").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Bookmark saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("← Library").performClick()
                compose.waitUntil(20000) { runBlocking { val saved = dao.getBook(book.id)!!; saved.position > 0 && saved.progressPercent > 0 } }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Libmobi test sample")); compose.onNodeWithText("Libmobi test sample").performClick(); compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithTag("docx-content").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Marks").performClick(); compose.onNodeWithText("Remove").assertExists(); compose.onNodeWithText("Close").performClick()
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?",arrayOf(book.id))
            File(app.filesDir,"originals/${book.relativePath}").delete(); source.delete()
        }
    }
}
