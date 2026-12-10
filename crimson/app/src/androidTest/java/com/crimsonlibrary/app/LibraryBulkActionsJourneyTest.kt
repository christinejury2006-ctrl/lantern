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
class LibraryBulkActionsJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun selectMultipleBooksAndArchiveThemWithoutDeletingFiles() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val ids = (1..2).map { UUID.randomUUID().toString() }
        val files = ids.mapIndexed { index, id ->
            val original = File(app.filesDir, "originals/$id.epub").apply { parentFile!!.mkdirs() }
            EpubReaderJourneyTest().fixture(original, "Bulk Shelf Book ${index + 1}", true, false)
            val bytes = original.readBytes()
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
            runBlocking {
                dao.add(
                    Book(id, "Bulk Shelf Book ${index + 1}", "Bulk Test Author"),
                    BookFile(UUID.randomUUID().toString(), id, "EPUB", original.name, bytes.size.toLong(), hash)
                )
            }
            original
        }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) {
                    compose.onAllNodesWithText("Bulk Shelf Book 1").fetchSemanticsNodes().isNotEmpty()
                }
                compose.waitForIdle()
                // Bring the selection toggle into view before clicking. The shelf
                // controls sit above a lazy grid; on cold emulators the first click
                // can land before the button is laid out and never toggle.
                compose.onNodeWithTag("shelf-select-mode").performScrollTo().assertIsDisplayed()
                compose.onNodeWithTag("shelf-select-mode").assertTextEquals("Select")
                compose.onNodeWithTag("shelf-select-mode").performClick()
                // Wait for the toggle itself (not any "Done" text) to flip to Done.
                // 5s was too tight for a cold-emulator recomposition; use the same
                // 20s budget as the shelf-readiness wait above.
                compose.waitUntil(20000) {
                    runCatching {
                        compose.onNodeWithTag("shelf-select-mode").assertTextEquals("Done")
                        true
                    }.getOrDefault(false)
                }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasTestTag("book-card-${ids[0]}"))
                compose.onNodeWithTag("book-card-${ids[0]}").performScrollTo().performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithText("1 selected", substring = true).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasTestTag("book-card-${ids[1]}"))
                compose.onNodeWithTag("book-card-${ids[1]}").performScrollTo().performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithText("2 selected", substring = true).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("bulk-selected-count").assertTextEquals("2 selected")
                compose.onNodeWithTag("bulk-archive").performClick()
                compose.waitUntil(10000) {
                    runBlocking { dao.archivedShelf().first().count { it.id in ids } == 2 }
                }
                assertTrue(files.all { it.isFile })
                assertEquals(2, runBlocking { dao.archivedShelf().first().count { it.id in ids } })
            }
        } finally {
            runBlocking {
                ids.forEach { id -> db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id)) }
            }
            files.forEach { it.delete() }
        }
    }
}
