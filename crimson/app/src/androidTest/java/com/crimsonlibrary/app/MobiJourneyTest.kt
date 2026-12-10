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
    @org.junit.Before fun requireStagedFixtureHarness() {
        org.junit.Assume.assumeTrue("Runs in its dedicated fixture-seeding workflow", InstrumentationRegistry.getArguments().getString("broadFoundation") != "true")
    }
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
            assertEquals("MOBI",book.format); assertEquals("Bartek Fabiszewski",book.author)
            val document = MobiDocument.read(File(app.filesDir,"originals/${book.relativePath}"))
            val imageIndex = document.paragraphs.indexOfFirst { it.images.any { id -> document.images.containsKey(id) } }
            assertTrue("Upstream image should be reconstructed", imageIndex >= 0)
            assertTrue(source.delete())
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Libmobi test sample")); compose.onNodeWithText("Libmobi test sample").performClick(); compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("This is a sample for testing libmobi project.").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("mobi-content").performScrollToIndex(imageIndex)
                compose.waitUntil(20000) { compose.onAllNodesWithContentDescription("Embedded document image").fetchSemanticsNodes().isNotEmpty() }
                val readableIndex = document.paragraphs.indices.firstOrNull { it >= 5 && document.paragraphs[it].text.isNotBlank() }
                    ?: document.paragraphs.indices.firstOrNull { document.paragraphs[it].text.isNotBlank() }
                    ?: error("Upstream MOBI fixture has no readable text paragraph")
                compose.onNodeWithTag("mobi-content").performScrollToIndex(readableIndex)
                compose.onNodeWithText("Bookmark").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Bookmark saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("← Library").performClick()
                compose.waitUntil(20000) { runBlocking { val saved = dao.getBook(book.id)!!; saved.position == readableIndex && saved.progressPercent > 0 } }
                val saved = runBlocking { dao.getBook(book.id)!!.position }
                val excerpt = document.paragraphs[saved].text.trim().take(25)
                assertTrue("Saved paragraph must contain readable text", excerpt.isNotBlank())
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Libmobi test sample")); compose.onNodeWithText("Libmobi test sample").performClick(); compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText(excerpt, substring = true).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Marks").performClick(); compose.onNodeWithText("Remove").assertExists(); compose.onNodeWithText("Close").performClick()
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?",arrayOf(book.id))
            File(app.filesDir,"originals/${book.relativePath}").delete(); source.delete()
        }
    }
    @Test fun followsLegacyFragmentAndRestoresPosition() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assertNoInternetNetwork(app)
        val source = File(app.cacheDir, "navigation.mobi")
        val body = "<html><body><p><a href='#destination'>Jump to destination</a></p>" +
            (1..30).joinToString("") { "<p>Filler passage $it</p>" } + "<h1 id='destination'>Destination chapter</h1>" +
            (1..20).joinToString("") { "<p>Following passage $it</p>" } + "</body></html>"
        val text = body.toByteArray(Charsets.UTF_8)
        val header = ByteArray(280); val h = java.nio.ByteBuffer.wrap(header).order(java.nio.ByteOrder.BIG_ENDIAN)
        h.putShort(0, 1); h.putInt(4, text.size); h.putShort(8, 1)
        System.arraycopy("MOBI".toByteArray(), 0, header, 16, 4); h.putInt(20, 232); h.putInt(28, 65001); h.putInt(36, 6)
        h.putInt(84, 248); h.putInt(88, 10); System.arraycopy("Navigation".toByteArray(), 0, header, 248, 10); h.putInt(108, -1)
        val offset = 96; val bytes = ByteArray(offset + header.size + text.size); val b = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.BIG_ENDIAN)
        System.arraycopy("BOOKMOBI".toByteArray(), 0, bytes, 60, 8); b.putShort(76, 2); b.putInt(78, offset); b.putInt(86, offset + header.size)
        System.arraycopy(header, 0, bytes, offset, header.size); System.arraycopy(text, 0, bytes, offset + header.size, text.size); source.writeBytes(bytes)
        val db = LibraryDatabase.get(app); val dao = db.library()
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/navigation.mobi")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "Navigation" } }
        try {
            source.delete()
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Navigation"))
                compose.onNodeWithText("Navigation").performClick(); compose.onNodeWithText("Read").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Jump to destination").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Jump to destination").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Destination chapter").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Bookmark").performClick()
                compose.waitUntil(20000) { runBlocking { dao.bookmarks(book.id).first().isNotEmpty() } }
                compose.onNodeWithText("← Library").performClick()
                compose.waitUntil(20000) { runBlocking { dao.getBook(book.id)?.position == 31 } }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Navigation"))
                compose.onNodeWithText("Navigation").performClick(); compose.onNodeWithText("Read").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Destination chapter").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Marks").performClick(); compose.onNodeWithText("Remove").assertExists()
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete(); source.delete()
        }
    }

}
