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

@RunWith(AndroidJUnit4::class)
class AudioBundleRestartTest {
    @org.junit.Before fun requireStagedFixtureHarness() {
        org.junit.Assume.assumeTrue("Runs in its dedicated fixture-seeding workflow", InstrumentationRegistry.getArguments().getString("broadFoundation") != "true")
    }
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun restoresTrackAndPositionAfterForceStop() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext; assertNoInternetNetwork(app)
        val dao = LibraryDatabase.get(app).library(); val book = runBlocking { dao.shelf().first().first { it.title == "chapters" } }
        val file = runBlocking { dao.audioForBook(book.id)!! }; val saved = runBlocking { dao.listeningPosition(file.id)!! }
        assertEquals(1,saved.trackIndex); assertTrue(saved.positionMs >= 14000)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(30000) { compose.onAllNodesWithText("chapters", substring = true).fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(30000) { compose.onAllNodesWithText("✿  chapters").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("✿  chapters").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("2 / 3", substring = true).fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("audio-position").assertTextContains("0:1", substring = true)
            }
        } finally {
            app.stopService(android.content.Intent(app,AudioPlaybackService::class.java))
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?",arrayOf(book.id))
            java.io.File(app.filesDir,"originals/${file.relativePath}").delete(); app.getSharedPreferences("audio-session",0).edit().clear().commit()
        }
    }
}
