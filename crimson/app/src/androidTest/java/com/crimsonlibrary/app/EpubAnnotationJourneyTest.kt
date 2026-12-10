package com.crimsonlibrary.app

import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class EpubAnnotationJourneyTest {
    private fun hash(file: File): String = MessageDigest.getInstance("SHA-256")
        .digest(file.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) }

    @Test fun selectedPassageCanBeSavedAndFoundAfterReopeningTheEpub() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val bookId = UUID.randomUUID().toString()
        val fileId = UUID.randomUUID().toString()
        val file = File(app.filesDir, "originals/$bookId.epub").apply { parentFile!!.mkdirs() }
        EpubReaderJourneyTest().fixture(file, "Highlight fixture", true, false)
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val device = UiDevice.getInstance(inst)
        val intent = Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", bookId)
        try {
            dao.add(
                Book(bookId, "Highlight fixture", "Crimson test"),
                BookFile(fileId, bookId, "EPUB", "$bookId.epub", file.length(), hash(file))
            )
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                assertTrue("Fixture passage did not render", device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                // The passage text can appear in the accessibility tree before the
                // navigator/WebView is ready for selection. Wait for the reader's
                // ready status so the long-press lands on a live selection surface.
                assertTrue("Reader did not become ready", device.wait(Until.hasObject(By.textContains("Reading")), 30000))
                val passage = device.findObject(By.textContains("first story opens"))
                    ?: error("Fixture passage was not found for selection")
                val bounds = passage.visibleBounds
                assertTrue("Fixture passage has no visible text bounds: $bounds", bounds.width() > 0 && bounds.height() > 0)
                // UiObject2.longClick emits a real accessibility-backed long-press gesture on
                // the matched rendered text. A same-coordinate shell swipe can be interpreted
                // as a move sequence by WebView and fail to produce ACTION_LONG_CLICK.
                // WebView text selection can be slow on cold emulator frames. Hold
                // long enough to cross the platform long-press threshold, then poll
                // Readium's selection API rather than relying on the transient action menu.
                // Retry the physical press: a single press can land before WebView
                // selection handling is ready on cold emulators and never recover.
                var selected = false
                var lastBounds = bounds
                val deadline = android.os.SystemClock.uptimeMillis() + 20000
                while (android.os.SystemClock.uptimeMillis() < deadline && !selected) {
                    val current = device.findObject(By.textContains("first story opens"))
                    if (current != null) {
                        lastBounds = current.visibleBounds
                        current.longClick()
                        device.waitForIdle()
                    }
                    selected = ReadiumTestProbe.waitForSelection(inst, "", timeoutMs = 2000)
                }
                assertTrue(
                    "Physical long press did not create a Readium selection within $lastBounds",
                    selected
                )
                val highlightButton = device.findObject(By.text("Highlight"))
                    ?: error("Highlight action is missing from the reader")
                highlightButton.click()
                assertTrue(
                    "Readium selection was not saved",
                    device.wait(Until.hasObject(By.textContains("Highlight saved")), 10000)
                )
            }
            assertEquals("Highlight must be stored against the exact EPUB file", 1, dao.epubAnnotations(fileId).size)
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                assertTrue("Reopened EPUB did not render", device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                val highlightsButton = device.findObject(By.text("Highlights"))
                    ?: error("Highlights list action is missing")
                highlightsButton.click()
                assertTrue(
                    "Saved highlights dialog did not open after reopening",
                    device.wait(Until.hasObject(By.text("Close")), 5000)
                )
                assertTrue("The reopened highlight quote was not retained", dao.epubAnnotations(fileId).single().quote.isNotBlank())
                assertEquals(1, dao.epubAnnotations(fileId).size)
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(bookId))
            file.delete()
        }
    }
}
