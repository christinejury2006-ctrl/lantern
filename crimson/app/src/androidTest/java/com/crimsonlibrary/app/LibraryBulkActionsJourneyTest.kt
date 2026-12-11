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
                // The selection toggle lives in a plain (non-scrollable) row, so it is
                // already visible; scrollTo would throw "no parent layout with Scroll action".
                compose.onNodeWithTag("shelf-select-mode").assertIsDisplayed()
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

                // Tapping a card in the curved shelf can miss: the card is taller than the
                // lazy grid viewport, so its geometric centre may sit outside the clipped
                // area where the injected tap is delivered. Tap the visible overlap of card
                // and viewport instead, and retry if the tap was swallowed mid-scroll.
                fun selectBook(id: String, expected: String) {
                    compose.onNodeWithTag("shelf-grid").performScrollToNode(hasTestTag("book-card-$id"))
                    compose.waitForIdle()
                    repeat(3) { attempt ->
                        val already = runCatching {
                            compose.onAllNodesWithText(expected, substring = true).fetchSemanticsNodes().isNotEmpty()
                        }.getOrDefault(false)
                        if (already) return
                        val card = compose.onNodeWithTag("book-card-$id").fetchSemanticsNode().boundsInRoot
                        val grid = compose.onNodeWithTag("shelf-grid").fetchSemanticsNode().boundsInRoot
                        val left = maxOf(card.left, grid.left)
                        val top = maxOf(card.top, grid.top)
                        val right = minOf(card.right, grid.right)
                        val bottom = minOf(card.bottom, grid.bottom)
                        require(right > left && bottom > top) {
                            "Book card $id is not inside the shelf viewport: card=$card grid=$grid"
                        }
                        compose.onNodeWithTag("book-card-$id").performTouchInput {
                            click(androidx.compose.ui.geometry.Offset(
                                (left + right) / 2f - card.left,
                                (top + bottom) / 2f - card.top
                            ))
                        }
                        val counted = runCatching {
                            compose.waitUntil(8000) {
                                compose.onAllNodesWithText(expected, substring = true).fetchSemanticsNodes().isNotEmpty()
                            }
                        }.isSuccess
                        if (counted) return
                        if (attempt == 2) {
                            val texts = compose.onAllNodes(hasText("", substring = true), useUnmergedTree = true)
                                .fetchSemanticsNodes().joinToString(" | ") { it.config.toString() }.take(4000)
                            throw AssertionError("Selection never showed '$expected' after tapping $id; visible=$texts")
                        }
                    }
                }
                selectBook(ids[0], "1 selected")
                selectBook(ids[1], "2 selected")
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
