package com.crimsonlibrary.app

import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.DataOutputStream
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class AudioJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun writeWav(file: File) {
        val rate = 16000; val count = rate * 90; val bytes = count * 2
        DataOutputStream(file.outputStream()).use { out ->
            fun le32(v: Int) { out.writeByte(v); out.writeByte(v shr 8); out.writeByte(v shr 16); out.writeByte(v shr 24) }
            fun le16(v: Int) { out.writeByte(v); out.writeByte(v shr 8) }
            out.writeBytes("RIFF"); le32(36 + bytes); out.writeBytes("WAVEfmt "); le32(16); le16(1); le16(1)
            le32(rate); le32(rate * 2); le16(2); le16(16); out.writeBytes("data"); le32(bytes)
            for (i in 0 until count) le16((sin(i * 2 * Math.PI * 440 / rate) * 4000).toInt())
        }
    }
    @Test fun importsAndPlaysWavInBackground() {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext
        if (InstrumentationRegistry.getArguments().getString("retainAudioForRestart") == "true") assertNoInternetNetwork(app)
        val source = File(app.cacheDir, "audiobook.wav"); writeWav(source)
        val bad = File(app.cacheDir, "bad-audio.wav"); bad.writeText("not a playable audio file")
        val db = LibraryDatabase.get(app); val dao = db.library(); val importer = LocalImporter(app, dao)
        val badResult = runBlocking { importer.importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/bad-audio.wav")) }
        assertTrue(badResult, badResult.startsWith("Could not import"))
        val uri = Uri.parse("content://com.crimsonlibrary.app.test.fixtures/audiobook.wav")
        val result = runBlocking { importer.importFile(uri) }; assertTrue(result, result.startsWith("Imported:"))
        val duplicate = runBlocking { importer.importFile(uri) }; assertTrue(duplicate, duplicate.startsWith("Already in your library:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "audiobook" } }
        assertEquals("Imported WAV must be classified as an audiobook", "AUDIO", book.format)
        val file = runBlocking { dao.audioForBook(book.id)!! }
        var completed = false
        try {
            assertTrue(source.delete()); assertTrue(File(app.filesDir, "originals/${file.relativePath}").isFile)
            app.stopService(android.content.Intent(app, AudioPlaybackService::class.java))
            app.getSharedPreferences("audio-session", 0).edit().clear().commit()
            app.getSharedPreferences("audio-sleep", 0).edit().clear().commit()
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-select-mode").assertTextEquals("Select")
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasTestTag("book-card-${book.id}"))
                compose.onNodeWithTag("book-card-${book.id}").assertIsDisplayed().performClick()
                compose.waitForIdle()
                try {
                    compose.waitForBookAction("Listen")
                } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
                    val texts = compose.onAllNodes(hasText("", substring = true), useUnmergedTree = true)
                        .fetchSemanticsNodes().joinToString(" | ") { it.config.toString() }.take(10000)
                    throw AssertionError("Audio detail did not open (API ${android.os.Build.VERSION.SDK_INT}; " +
                        "notification permission=${androidx.core.content.ContextCompat.checkSelfPermission(app, "android.permission.POST_NOTIFICATIONS")}; " +
                        "visible semantics=$texts)", e)
                }
                compose.onNodeWithText("Listen").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithText("Pause").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("+15s").performClick()
                compose.waitUntil(15000) { runBlocking { (dao.listeningPosition(file.id)?.positionMs ?: 0) >= 14000 } }
                compose.onNodeWithText("−15s").performClick()
                compose.waitUntil(15000) { runBlocking { (dao.listeningPosition(file.id)?.positionMs ?: Long.MAX_VALUE) < 5000 } }
                compose.onNodeWithText("+15s").performClick()
                compose.onNodeWithText("Speed 1.0×").performScrollTo().performClick()
                compose.waitUntil(15000) { runBlocking { dao.listeningPosition(file.id)?.let { it.positionMs >= 14000 && it.speed > 1f } == true } }
                compose.onNodeWithText("Pause").performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithText("Play").fetchSemanticsNodes().isNotEmpty() }
                assertEquals(0, runBlocking { dao.getBook(book.id)!!.position })
                assertNull(runBlocking { dao.getBook(book.id)!!.epubLocator })
                compose.onNodeWithText("Play").performClick()
                android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment08i-audio.png")).use { it.readBytes() }
                UiDevice.getInstance(inst).pressHome()
                val before = runBlocking { dao.listeningPosition(file.id)?.positionMs ?: 0 }
                compose.waitUntil(25000) { runBlocking { (dao.listeningPosition(file.id)?.positionMs ?: 0) > before + 2000 } }
                val device = UiDevice.getInstance(inst)
                val beforeScreenOff = runBlocking { dao.listeningPosition(file.id)?.positionMs ?: 0 }
                device.sleep()
                try { compose.waitUntil(25000) { runBlocking { (dao.listeningPosition(file.id)?.positionMs ?: 0) > beforeScreenOff + 2000 } } }
                finally { device.wakeUp(); device.pressMenu() }
                assertTrue(device.openNotification())
                assertTrue("Media notification missing", device.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.textContains("audiobook")), 10000))
                val pause = device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.descContains("Pause")), 10000)
                assertNotNull("Notification pause control missing", pause)
                pause.click()
                val play = device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.descContains("Play")), 10000)
                assertNotNull("Notification play control missing", play)
                play.click()
                device.pressHome()
            }
            completed = true
        } finally {
            if (!completed || InstrumentationRegistry.getArguments().getString("retainAudioForRestart") != "true") {
                app.stopService(android.content.Intent(app, AudioPlaybackService::class.java))
                db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                File(app.filesDir, "originals/${file.relativePath}").delete()
                app.getSharedPreferences("audio-session", 0).edit().clear().commit()
            }
            source.delete(); bad.delete()
        }
    }
}
