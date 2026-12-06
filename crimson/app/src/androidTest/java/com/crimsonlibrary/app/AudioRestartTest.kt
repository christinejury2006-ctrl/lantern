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
import org.json.JSONObject

@RunWith(AndroidJUnit4::class)
class AudioRestartTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun restoresListeningStateAfterForceStop() {
        if (InstrumentationRegistry.getArguments().getString("verifyAudioAfterStop") != "true") return
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        assertNoInternetNetwork(app)
        val db = LibraryDatabase.get(app); val dao = db.library()
        val book = runBlocking { dao.shelf().first().first { it.title == "audiobook" } }
        val file = runBlocking { dao.audioForBook(book.id)!! }
        try {
            val saved = runBlocking { dao.listeningPosition(file.id)!! }
            assertTrue(saved.positionMs >= 14000); assertTrue(saved.speed > 1f)
            assertEquals(0, book.position); assertNull(book.epubLocator)
            // Model a force-stop window where Room's final checkpoint is newer than the
            // independently persisted queue snapshot. Restore must not rewind to the queue.
            app.getSharedPreferences("audio-session", 0).getString("queue", null)?.let { raw ->
                val queue = JSONObject(raw)
                queue.put("position", (saved.positionMs - 5_000).coerceAtLeast(0))
                queue.put("updatedAt", (saved.lastPlayed - 1).coerceAtLeast(0))
                app.getSharedPreferences("audio-session", 0).edit().putString("queue", queue.toString()).commit()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(30000) { compose.onAllNodesWithText("✿  audiobook").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("✿  audiobook").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Speed 1.25×").fetchSemanticsNodes().isNotEmpty() }
                val seconds = saved.positionMs / 1000
                val expectedTime = "%d:%02d".format(seconds / 60, seconds % 60)
                try { compose.waitUntil(20000) { compose.onAllNodes(hasTestTag("audio-position") and hasText(expectedTime)).fetchSemanticsNodes().isNotEmpty() } }
                catch (e: Throwable) { throw AssertionError("Expected $expectedTime from ${saved.positionMs}; UI=" + compose.onAllNodesWithTag("audio-position").fetchSemanticsNodes().joinToString { it.config.toString() } + "; database=" + runBlocking { dao.listeningPosition(file.id) }, e) }
                compose.onNodeWithText("Play").performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithText("Pause").fetchSemanticsNodes().isNotEmpty() }
            }
        } finally {
            app.stopService(android.content.Intent(app, AudioPlaybackService::class.java))
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${file.relativePath}").delete()
            app.getSharedPreferences("audio-session", 0).edit().clear().commit()
        }
    }
}
