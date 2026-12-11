package com.crimsonlibrary.app

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry

/** Complete the real first-run dialog when present; these journeys exercise the shelf, not discovery. */
internal fun ComposeTestRule.awaitShelfAfterOnboarding() {
    // These journeys exercise the shelf, not the decorative launch animation.
    waitUntil(45000) {
        onAllNodesWithTag("skip-splash").fetchSemanticsNodes().isNotEmpty() ||
            onAllNodesWithTag("shelf-count").fetchSemanticsNodes().isNotEmpty() ||
            onAllNodesWithText("Library recovery failed", substring = true).fetchSemanticsNodes().isNotEmpty()
    }
    // The splash finishes on its own when the clip ends, so the skip control can disappear
    // between the readiness check and the click. Either outcome is a valid first run.
    runCatching { onNodeWithTag("skip-splash").performClick() }
    try {
        // shelf-count exists for both empty and populated libraries. shelf-grid does not.
        waitUntil(45000) {
            onAllNodesWithTag("shelf-count").fetchSemanticsNodes().isNotEmpty() ||
                onAllNodesWithText("Library recovery failed", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        if (onAllNodesWithTag("shelf-count").fetchSemanticsNodes().isEmpty()) {
            throw AssertionError("Library recovery surfaced an error before the shelf became interactive.")
        }
    } catch (failure: Throwable) {
        val visible = onAllNodesWithTag("shelf-count").fetchSemanticsNodes().size
        val splash = onAllNodesWithTag("crimson-splash").fetchSemanticsNodes().size
        val checking = onAllNodesWithText("Checking library and retained imports", substring = true).fetchSemanticsNodes().size
        val tree = runCatching {
            onAllNodes(hasText("", substring = true), useUnmergedTree = true)
                .fetchSemanticsNodes().joinToString(" | ") { it.config.toString() }.take(3500)
        }.getOrElse { "unavailable: ${it.javaClass.simpleName}" }
        throw AssertionError(
            "Shelf did not become interactive after recovery; shelfCount=$visible; splash=$splash; checking=$checking; genreHeading=" +
                onAllNodesWithText("What do you love to read?").fetchSemanticsNodes().size +
                "; readingNook=" + onAllNodesWithTag("reading-nook-dialog").fetchSemanticsNodes().size + "; semantics=$tree",
            failure
        )
    }

    // The shelf is composed behind the full-screen discovery dialog. Do not infer that
    // discovery is absent from a single early semantics snapshot: the dialog can attach
    // after the shelf is ready, allowing tests to interact only after onboarding.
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
        // The library header scrolls on short windows, so the notice can sit below the fold.
        onNodeWithText("Dismiss").performScrollTo().performClick()
        waitUntil(5000) { onAllNodesWithText(warning, substring = true).fetchSemanticsNodes().isEmpty() }
    }
    waitForIdle()
}

/**
 * Open a book card's detail dialog.
 *
 * A tap issued while the previous dialog window is still animating out is swallowed by that
 * window, so the first tap on a freshly closed dialog can do nothing. Journeys that open a card
 * right after dismissing a dialog use this instead of a single blind tap.
 */
internal fun ComposeTestRule.openBookDetail(id: String) {
    repeat(3) { attempt ->
        runCatching { onNodeWithTag("book-card-$id").performScrollTo().performClick() }
        val opened = runCatching {
            waitUntil(4000) { onAllNodesWithTag("book-detail-dialog").fetchSemanticsNodes().isNotEmpty() }
        }.isSuccess
        if (opened) return
    }
    throw AssertionError("Book detail did not open for $id after 3 taps; ${shelfDiagnostics()}")
}

/** Compact description of what the shelf area is showing when a journey step times out. */
internal fun ComposeTestRule.shelfDiagnostics(): String = runCatching {
    val tags = listOf(
        "shelf-count", "shelf-controls", "shelf-grid", "book-detail-dialog",
        "collections-dialog", "reading-nook-dialog", "crimson-splash", "skip-splash"
    ).joinToString(",") { tag -> "$tag=${onAllNodesWithTag(tag).fetchSemanticsNodes().size}" }
    val texts = onAllNodes(hasText("", substring = true)).fetchSemanticsNodes()
        .mapNotNull { node ->
            runCatching { node.config[androidx.compose.ui.semantics.SemanticsProperties.Text] }
                .getOrNull()?.joinToString(" ")
        }
        .filter { it.isNotBlank() }.take(40).joinToString(" | ")
    "tags[$tags] texts[$texts]".take(3000)
}.getOrElse { "<diagnostics unavailable: ${it.javaClass.simpleName}: ${it.message}>" }

/** Wait for the selected book detail dialog to finish entering the semantics tree. */
internal fun ComposeTestRule.waitForBookAction(action: String = "Read") {
    try {
        waitUntil(10000) { onAllNodesWithTag("book-detail-dialog").fetchSemanticsNodes().isNotEmpty() }
    } catch (failure: Throwable) {
        throw AssertionError("Book detail dialog never appeared for '$action'; ${shelfDiagnostics()}", failure)
    }
    if (action == "Read" || action == "Listen") {
        waitUntil(10000) {
            onAllNodesWithTag("book-detail-primary-action").fetchSemanticsNodes().isNotEmpty()
        }
        onNodeWithTag("book-detail-primary-action").assertTextContains(action)
    } else {
        // Some journeys wait for a secondary dialog action such as Edit details.
        try {
            waitUntil(10000) { onAllNodesWithText(action).fetchSemanticsNodes().isNotEmpty() }
        } catch (failure: Throwable) {
            throw AssertionError("Book detail dialog never offered '$action'; ${shelfDiagnostics()}", failure)
        }
    }
}
