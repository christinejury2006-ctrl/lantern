package com.crimsonlibrary.app

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry

/** Complete the real first-run dialog when present; these journeys exercise the shelf, not discovery. */
internal fun ComposeTestRule.awaitShelfAfterOnboarding() {
    try {
        waitUntil(45000) {
            onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() ||
                onAllNodesWithText("Library recovery failed", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        if (onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isEmpty()) {
            throw AssertionError("Library recovery surfaced an error before the shelf became interactive.")
        }
    } catch (failure: Throwable) {
        val visible = onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().size
        val tree = runCatching { onRoot().printToString() }.getOrDefault("Semantics tree unavailable")
        throw AssertionError(
            "Shelf did not become interactive after recovery; shelfGrid=$visible; genreHeading=" +
                onAllNodesWithText("What do you love to read?").fetchSemanticsNodes().size +
                "; readingNook=" + onAllNodesWithTag("reading-nook-dialog").fetchSemanticsNodes().size +
                "; semanticsTree=$tree",
            failure
        )
    }

    // The shelf is composed behind the full-screen discovery dialog. Do not infer that
    // discovery is absent from a single early semantics snapshot: the dialog can attach
    // after the shelf grid, allowing tests to click a card underneath it.
    val prefs = InstrumentationRegistry.getInstrumentation().targetContext
        .getSharedPreferences("crimson_google_books_discovery", 0)
    val needsGenreOnboarding = prefs.getStringSet("genre_ids", emptySet()).isNullOrEmpty()
    if (needsGenreOnboarding) {
        waitUntil(30000) {
            onAllNodesWithText("What do you love to read?").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Fantasy").performScrollTo().performClick()
        onNodeWithText("Show me my books").performScrollTo().performClick()
        waitUntil(30000) {
            onAllNodesWithTag("reading-nook-dialog").fetchSemanticsNodes().isNotEmpty() &&
                onAllNodesWithText("Reading Nook").fetchSemanticsNodes().isNotEmpty() &&
                onAllNodesWithText("Close").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithText("Close").performClick()
        waitUntil(20000) {
            onAllNodesWithTag("reading-nook-dialog").fetchSemanticsNodes().isEmpty()
        }
    }
    waitForIdle()
    dismissRetainedImportNoticeIfPresent()
}

/** Dismiss only the non-blocking recovery notice; retained private stages remain untouched. */
internal fun ComposeTestRule.dismissRetainedImportNoticeIfPresent() {
    val warning = "incomplete private copy/copies retained"
    if (onAllNodesWithText(warning, substring = true).fetchSemanticsNodes().isNotEmpty()) {
        onNodeWithText("Dismiss").performClick()
        waitUntil(5000) { onAllNodesWithText(warning, substring = true).fetchSemanticsNodes().isEmpty() }
    }
    waitForIdle()
}

/** Wait for the selected book detail dialog to finish entering the semantics tree. */
internal fun ComposeTestRule.waitForBookAction(action: String = "Read") {
    waitUntil(10000) { onAllNodesWithTag("book-detail-dialog").fetchSemanticsNodes().isNotEmpty() }
    if (action == "Read" || action == "Listen") {
        waitUntil(10000) {
            onAllNodesWithTag("book-detail-primary-action").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("book-detail-primary-action").assertTextContains(action)
    } else {
        // Some journeys wait for a secondary dialog action such as Edit details.
        waitUntil(10000) { onAllNodesWithText(action).fetchSemanticsNodes().isNotEmpty() }
    }
}
