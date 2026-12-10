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
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class AudioBundleJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun wav(): ByteArray {
        val rate = 16000; val count = rate * 20; val size = count * 2; val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            fun le32(v: Int) { out.writeByte(v); out.writeByte(v shr 8); out.writeByte(v shr 16); out.writeByte(v shr 24) }
            fun le16(v: Int) { out.writeByte(v); out.writeByte(v shr 8) }
            out.writeBytes("RIFF"); le32(36 + size); out.writeBytes("WAVEfmt "); le32(16); le16(1); le16(1); le32(rate); le32(rate*2); le16(2); le16(16); out.writeBytes("data"); le32(size)
            for (i in 0 until count) le16((kotlin.math.sin(i*2*Math.PI*440/rate)*4000).toInt())
        }
        return bytes.toByteArray()
    }
    @Test fun cacheCleanupRemovesOnlyTheSelectedBooksExtractedTracks() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val id = java.util.UUID.randomUUID().toString()
        val otherId = java.util.UUID.randomUUID().toString()
        val root = File(app.cacheDir, "audiobooks").apply { mkdirs() }
        val own = File(root, "$id-session").apply { mkdirs() }
        val other = File(root, "$otherId-session").apply { mkdirs() }
        File(own, "track.mp3").writeText("own")
        File(other, "track.mp3").writeText("other")
        try {
            assertTrue(AudioBundle.clearCachedTracks(app, id))
            assertFalse(own.exists())
            assertTrue("Another audiobook's cached tracks must remain untouched", other.isDirectory)
        } finally {
            own.deleteRecursively()
            other.deleteRecursively()
        }
    }

    @Test fun groupedTracksSleepAndRestorationSeed() {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext; assertNoInternetNetwork(app)
        val source = File(app.cacheDir,"chapters.zip"); val sound = wav()
        ZipOutputStream(source.outputStream()).use { zip -> listOf("10 Finale.wav","2 Second.wav","1 Opening.wav").forEach { zip.putNextEntry(ZipEntry(it)); zip.write(sound); zip.closeEntry() } }
        val dao = LibraryDatabase.get(app).library(); val result = runBlocking { LocalImporter(app,dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/chapters.zip")) }
        assertTrue(result,result.startsWith("Imported:")); val book = runBlocking { dao.shelf().first().first { it.title == "chapters" } }
        val file = runBlocking { dao.audioForBook(book.id)!! }; var success = false
        try {
            assertEquals("AUDIO_BUNDLE",file.format)
            assertTrue("Validation must remove its bounded temporary track after each import",
                File(app.cacheDir, "audiobook-validation").listFiles().orEmpty().none { it.name.startsWith(book.id + "-") })
            assertTrue(source.delete()); assertEquals(1,runBlocking { dao.shelf().first().count { it.id == book.id } })
            assertEquals(listOf("1 Opening","2 Second","10 Finale"),AudioBundle.listNames(File(app.filesDir,"originals/${file.relativePath}")))
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasTestTag("book-card-${book.id}"))
                compose.onNodeWithTag("book-card-${book.id}").performScrollTo().performClick()
                compose.waitForBookAction("Listen")
                compose.waitUntil(20000) { compose.onAllNodesWithText("Tracks (3)").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Listen").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("Pause").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("Next chapter").performScrollTo().performClick()
                compose.waitUntil(20000) { runBlocking { dao.listeningPosition(file.id)?.trackIndex == 1 } }
                compose.onNodeWithText("Sleep").performScrollTo().performClick(); compose.onNodeWithText("End of chapter").performClick()
                compose.onNodeWithText("+15s").performScrollTo().performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty() && runBlocking { dao.listeningPosition(file.id)?.trackIndex == 2 } }
                compose.onNodeWithText("Previous chapter").performScrollTo().performClick()
                compose.waitUntil(20000) { runBlocking { dao.listeningPosition(file.id)?.trackIndex == 1 } }
                compose.onNodeWithText("Sleep").performScrollTo().performClick(); compose.onNodeWithText("15 minutes").performClick()
                // Simulate a near deadline after exercising the actual 15-minute UI selection.
                app.getSharedPreferences("audio-sleep", 0).edit().putLong("deadline", android.os.SystemClock.elapsedRealtime() + 1500).commit()
                compose.onNodeWithText("Play").performScrollTo().performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty() && !app.getSharedPreferences("audio-sleep",0).contains("mode") }
                compose.onNodeWithText("+15s").performScrollTo().performClick()
                compose.waitUntil(20000) { runBlocking { dao.listeningPosition(file.id)?.let { it.trackIndex == 1 && it.positionMs >= 14000 } == true } }
            }
            success = true
        } finally {
            if (!success || InstrumentationRegistry.getArguments().getString("retainBundle") != "true") {
                app.stopService(android.content.Intent(app, AudioPlaybackService::class.java))
                LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?",arrayOf(book.id)); File(app.filesDir,"originals/${file.relativePath}").delete()
                app.getSharedPreferences("audio-session",0).edit().clear().commit()
            }
            source.delete()
        }
    }
}
