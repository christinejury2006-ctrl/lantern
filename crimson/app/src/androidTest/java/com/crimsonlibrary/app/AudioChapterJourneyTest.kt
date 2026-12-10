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

@androidx.media3.common.util.UnstableApi
@RunWith(AndroidJUnit4::class)
class AudioChapterJourneyTest {
    @org.junit.Before fun requireStagedFixtureHarness() {
        org.junit.Assume.assumeTrue("Runs in its dedicated fixture-seeding workflow", InstrumentationRegistry.getArguments().getString("broadFoundation") != "true")
    }
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun readsId3ChaptersNavigatesAndSleepsAtBoundary() {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext; assertNoInternetNetwork(app)
        val name = InstrumentationRegistry.getArguments().getString("chapterFixture") ?: "chaptered.mp3"
        require(name in listOf("chaptered.mp3", "chaptered.m4b", "chaptered.flac"))
        val source = File(app.cacheDir, name); assertTrue(source.isFile)
        val chapters = AudioChapters.read(source)
        assertEquals(listOf("First chapter", "Second chapter"), chapters.map { it.title })
        assertEquals(listOf(0L, 4000L), chapters.map { it.startMs })
        val dao = LibraryDatabase.get(app).library(); val result = runBlocking { LocalImporter(app,dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/$name")) }
        assertTrue(result,result.startsWith("Imported:")); val book = runBlocking { dao.shelf().first().first { it.title == "chaptered" } }; val file = runBlocking { dao.audioForBook(book.id)!! }
        assertEquals("Imported chapter fixture must remain a single-file audiobook", "AUDIO", file.format)
        val storedOriginal = File(app.filesDir, "originals/${file.relativePath}")
        assertTrue("Imported audiobook original is missing", storedOriginal.isFile)
        assertEquals("Chapter metadata must survive import byte-for-byte", chapters, AudioChapters.read(storedOriginal))
        try {
            assertTrue(source.delete())
            // Clear any prior test's player state so the mini-player cannot cover the shelf.
            app.stopService(android.content.Intent(app, AudioPlaybackService::class.java))
            app.getSharedPreferences("audio-session", 0).edit().clear().commit()
            app.getSharedPreferences("audio-sleep", 0).edit().clear().commit()
            ActivityScenario.launch(MainActivity::class.java).use {
                // The shelf is composed behind first-run Google Books onboarding. Complete
                // that real flow before interacting with the audiobook card.
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                val cardTag = "book-card-${book.id}"
                compose.onNodeWithTag("shelf-select-mode").assertTextEquals("Select")
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasTestTag(cardTag))
                compose.waitForIdle()
                // Lazy-grid semantics can expose an item before its placement has reached
                // the viewport. Wait for actual visible bounds before interacting, matching
                // the established passing audiobook journey.
                try {
                    compose.onNodeWithTag(cardTag).assertIsDisplayed().performClick()
                } catch (failure: Throwable) {
                    val visible = compose.onAllNodes(hasText("", substring = true), useUnmergedTree = true)
                        .fetchSemanticsNodes().joinToString(" | ") { it.config.toString() }.take(8000)
                    throw AssertionError("Audiobook shelf card was not visible after clearing prior playback state; card=$cardTag; visible=$visible", failure)
                }
                compose.waitForIdle()
                try {
                    compose.waitForBookAction("Listen")
                } catch (failure: Throwable) {
                    val visible = compose.onAllNodes(hasText("", substring = true), useUnmergedTree = true)
                        .fetchSemanticsNodes().joinToString(" | ") { it.config.toString() }.take(8000)
                    throw AssertionError("Audio detail did not open after a displayed card click; card=$cardTag; visible=$visible", failure)
                }
                try {
                    compose.waitUntil(20000) { compose.onAllNodesWithText("Chapters (2)").fetchSemanticsNodes().isNotEmpty() }
                } catch (failure: Throwable) {
                    val visible = compose.onAllNodes(hasText("", substring = true), useUnmergedTree = true)
                        .fetchSemanticsNodes().joinToString(" | ") { it.config.toString() }.take(8000)
                    throw AssertionError("Chapter details were not rendered; format=${file.format}; stored=${storedOriginal.isFile}; parsed=${AudioChapters.read(storedOriginal)}; visible=$visible", failure)
                }
                compose.onNodeWithText("Listen").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("Pause").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Pause").performScrollTo().performClick()
                compose.onNodeWithText("Next chapter").performScrollTo().performClick()
                compose.waitUntil(15000) { runBlocking { (dao.listeningPosition(file.id)?.positionMs ?: 0) >= 3900 } }
                compose.onNodeWithText("Previous chapter").performScrollTo().performClick()
                compose.waitUntil(15000) { runBlocking { (dao.listeningPosition(file.id)?.positionMs ?: Long.MAX_VALUE) < 1000 } }
                compose.onNodeWithText("Sleep").performScrollTo().performClick(); compose.onNodeWithText("End of chapter").performClick()
                compose.onNodeWithText("Play").performScrollTo().performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty() && !app.getSharedPreferences("audio-sleep",0).contains("mode") }
                val saved = runBlocking { dao.listeningPosition(file.id)!! }
                assertTrue("Sleep paused at ${saved.positionMs}", saved.positionMs in 3800..5500)
            }
        } finally {
            app.stopService(android.content.Intent(app,AudioPlaybackService::class.java))
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?",arrayOf(book.id))
            File(app.filesDir,"originals/${file.relativePath}").delete(); app.getSharedPreferences("audio-session",0).edit().clear().commit(); app.getSharedPreferences("audio-sleep",0).edit().clear().commit(); source.delete()
        }
    }
}
