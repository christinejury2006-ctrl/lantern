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
import androidx.compose.ui.test.performSemanticsAction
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
                onAllNodesWithText("Library recovery failed", substring = true).fetchSemanticsNodes().isNotEmpty() ||
                // The genre onboarding dialog is full screen and the count row lives in the lazy
                // grid behind it, so the row can legitimately fail to mount until the dialog is
                // answered. Accept the dialog as "the shelf is up" and ask again after onboarding.
                onAllNodesWithText("What do you love to read?").fetchSemanticsNodes().isNotEmpty()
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
    // Onboarding is finished: the shelf must now be genuinely interactive, not merely composed.
    waitUntil(30000) { onAllNodesWithTag("shelf-count").fetchSemanticsNodes().isNotEmpty() }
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
 * A tap issued while the previous dialog window is still animating out can be swallowed, and a
 * tap can also miss when the grid re-lays out underneath it. Try a touch first, then the
 * semantics OnClick action, so a failure says whether the handler or the touch delivery is at
 * fault instead of only that nothing happened.
 */
internal fun ComposeTestRule.openBookDetail(id: String) {
    val log = mutableListOf<String>()
    fun dialogVisible() = onAllNodesWithTag("book-detail-dialog").fetchSemanticsNodes().isNotEmpty()
    fun awaitDialog(): Boolean =
        runCatching { waitUntil(4000) { dialogVisible() } }.isSuccess || dialogVisible()
    repeat(2) { round ->
        runCatching { onNodeWithTag("book-card-$id").performScrollTo().performClick() }
            .onFailure { log += "tap${round + 1}=threw:${it.javaClass.simpleName}" }
        if (awaitDialog()) return
        log += "tap${round + 1}=no-dialog"
        runCatching {
            onNodeWithTag("book-card-$id")
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        }.onFailure { log += "action${round + 1}=threw:${it.javaClass.simpleName}" }
        if (awaitDialog()) return
        log += "action${round + 1}=no-dialog"
        waitForIdle()
    }
    throw AssertionError("Book detail did not open for $id (${log.joinToString()}); ${shelfDiagnostics()}")
}

/** Recent app-side breadcrumbs, so a stuck journey shows whether the handler ran. */
private fun crimsonLogTail(): String = runCatching {
    val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
    val stream = automation.executeShellCommand("logcat -d -t 400 -s CrimsonShelf:I AndroidRuntime:E")
    val text = java.io.FileInputStream(stream.fileDescriptor).bufferedReader().use { it.readText() }
    stream.close()
    text.lines().filter { it.isNotBlank() && !it.startsWith("---------") }
        .takeLast(12).joinToString(" / ").take(1200)
}.getOrElse { "<log unavailable: ${it.javaClass.simpleName}>" }

/** Compact description of what the shelf area is showing when a journey step times out. */
internal fun ComposeTestRule.shelfDiagnostics(): String = runCatching {
    val dialogs = onAllNodes(androidx.compose.ui.test.isDialog()).fetchSemanticsNodes().size
    val collectionsOpen = onAllNodesWithText("Your collections").fetchSemanticsNodes().size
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
    "tags[$tags] dialogs=$dialogs collections=$collectionsOpen texts[$texts] log[${crimsonLogTail()}]".take(3500)
}.getOrElse { "<diagnostics unavailable: ${it.javaClass.simpleName}: ${it.message}>" }

/**
 * Reading Room Part 3: the PDF reader opens immersive with all controls collapsed.
 * Reveal the HUD via the corner Tools cue (or a center tap on the page) before a journey
 * clicks any reader control, then wait for the top bar so the controls are really mounted.
 */
internal fun ComposeTestRule.revealPdfHud() {
    // The corner "✿ Tools" cue is a real button, so a semantics click reliably reveals the HUD
    // (a raw center-tap gesture needs performTouchInput symbols that vary across ui-test versions).
    if (onAllNodesWithTag("pdf-topbar").fetchSemanticsNodes().isEmpty()) {
        waitUntil(10000) { onAllNodesWithTag("pdf-hud-show").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag("pdf-hud-show").performClick()
        waitUntil(10000) { onAllNodesWithTag("pdf-topbar").fetchSemanticsNodes().isNotEmpty() }
    }
    waitForIdle()
}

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
