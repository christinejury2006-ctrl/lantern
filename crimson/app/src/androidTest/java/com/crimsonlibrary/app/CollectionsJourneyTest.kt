package com.crimsonlibrary.app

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
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CollectionsJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun createAssignFilterAndEditSeries() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val db = LibraryDatabase.get(app); val dao = db.library()
        val ids = (1..2).map { UUID.randomUUID().toString() }
        runBlocking {
            ids.forEachIndexed { i, id ->
                val path = File(app.filesDir, "originals/$id"); path.parentFile!!.mkdirs()
                EpubReaderJourneyTest().fixture(path, "Collection Book ${i + 1}", true, false)
                val bytes = path.readBytes()
                val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
                dao.add(Book(id, "Collection Book ${i + 1}", "Test Author"), BookFile(UUID.randomUUID().toString(), id, "EPUB", id, bytes.size.toLong(), hash))
            }
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                // The header scrolls on short screens; bring the action into view before tapping it.
                compose.onNodeWithTag("manage-collections").performScrollTo().performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithTag("collection-name").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("collection-name").performTextInput("Blossom shelf")
                compose.onNodeWithText("Create collection").performClick()
                compose.waitUntil(10000) { runBlocking { dao.collections().first().any { it.name == "Blossom shelf" } } }
                compose.onNodeWithText("Done").performClick()
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Collection Book 1"))
                compose.openBookDetail(ids[0])
                compose.waitForBookAction("Edit details")
                compose.onNodeWithTag("book-detail-collections").performScrollTo().performClick()
                val collection = runBlocking { dao.collections().first().first { it.name == "Blossom shelf" } }
                compose.onNodeWithTag("collection-member-${collection.id}").performClick()
                compose.waitUntil(10000) { runBlocking { dao.collectionMemberships().first().any { it.bookId == ids[0] && it.collectionId == collection.id } } }
                compose.onNodeWithText("Done").performClick()
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Collection Book 1"))
                compose.openBookDetail(ids[0])
                compose.onNodeWithText("Edit details").performScrollTo().performClick()
                compose.onNodeWithTag("edit-series").performTextInput("Moon Cycle")
                compose.onNodeWithTag("edit-series-number").performTextInput("2")
                compose.onNodeWithText("Save").performClick()
                compose.waitUntil(10000) { runBlocking { dao.getBook(ids[0])?.series == "Moon Cycle" } }
                compose.onNodeWithTag("shelf-search").performTextInput("Blossom shelf")
                compose.waitUntil(10000) { compose.onAllNodesWithText("Collection Book 1").fetchSemanticsNodes().isNotEmpty() && compose.onAllNodesWithText("Collection Book 2").fetchSemanticsNodes().isEmpty() }
                compose.onNodeWithTag("shelf-search").performTextClearance()
                compose.onNodeWithTag("collection-filter").performClick()
                compose.onNodeWithText("Blossom shelf").performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithText("Collection Book 1").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Collection Book 2").assertDoesNotExist()
                assertEquals(2, runBlocking { dao.getBook(ids[0])!!.seriesNumber?.toInt() })
            }
        } finally {
            runBlocking { dao.collections().first().firstOrNull { it.name == "Blossom shelf" }?.let { dao.deleteCollection(it.id) } }
            ids.forEach { id -> db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id)); File(app.filesDir, "originals/$id").delete() }
        }
    }
}
