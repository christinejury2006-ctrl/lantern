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
                val passage = device.findObject(By.textContains("first story opens"))
                    ?: error("Fixture passage was not found for selection")
                val bounds = passage.visibleBounds
                assertTrue("Fixture passage has no visible text bounds: $bounds", bounds.width() > 0 && bounds.height() > 0)
                // A long press must land on rendered text: WebView selects the word under the
                // finger and creates no selection over padding, margins or the gap between
                // wrapped lines. An accessibility node's bounds cover the whole span, so its
                // geometric centre can miss the text. Probe several points inside the bounds
                // instead of trusting the node centre.
                fun pressAt(pressX: Int, pressY: Int, holdMs: Long) {
                    val down = android.os.SystemClock.uptimeMillis()
                    val pointer = arrayOf(android.view.MotionEvent.PointerProperties().apply {
                        id = 0
                        toolType = android.view.MotionEvent.TOOL_TYPE_FINGER
                    })
                    val coords = arrayOf(android.view.MotionEvent.PointerCoords().apply {
                        x = pressX.toFloat()
                        y = pressY.toFloat()
                        pressure = 1f
                        size = 1f
                    })
                    fun event(action: Int, at: Long) = android.view.MotionEvent.obtain(
                        down, at, action, 1, pointer, coords, 0, 0, 1f, 1f, 0, 0,
                        android.view.InputDevice.SOURCE_TOUCHSCREEN, 0
                    )
                    inst.sendPointerSync(event(android.view.MotionEvent.ACTION_DOWN, down))
                    android.os.SystemClock.sleep(holdMs)
                    inst.sendPointerSync(event(android.view.MotionEvent.ACTION_UP, android.os.SystemClock.uptimeMillis()))
                    device.waitForIdle()
                }
                fun longPressAt(pressX: Int, pressY: Int) {
                    // A cold WebView commonly spends the first touch giving itself focus,
                    // so tap once before the press that is meant to select text.
                    pressAt(pressX, pressY, holdMs = 40)
                    android.os.SystemClock.sleep(200)
                    pressAt(pressX, pressY, holdMs = 1200)
                }
                var selected = false
                var lastAttempt = "none"
                val deadline = android.os.SystemClock.uptimeMillis() + 75000
                // Probe a grid of points across the passage: the first and last line
                // bands plus the centre, at three horizontal positions.
                val lineYs = listOf(bounds.top + 10, bounds.centerY(), bounds.bottom - 10)
                val xs = listOf(bounds.left + bounds.width() / 6, bounds.centerX(), bounds.right - bounds.width() / 6)
                val attempts = buildList<Pair<Int, Int>> {
                    lineYs.forEach { y -> xs.forEach { x -> add(x to y) } }
                }
                for ((x, y) in attempts) {
                    if (android.os.SystemClock.uptimeMillis() > deadline) break
                    longPressAt(x, y)
                    lastAttempt = "($x,$y)"
                    selected = ReadiumTestProbe.waitForSelection(inst, "", timeoutMs = 1500)
                    if (selected) break
                }
                if (!selected) {
                    // Distinguish "WebView never created a DOM selection" from "Readium
                    // did not surface the selection it created".
                    val domSelection = ReadiumTestProbe.waitForScript(
                        inst, "String(String(window.getSelection().toString()).length > 0)"
                    )
                    val texts = device.findObjects(By.clazz("android.widget.TextView")).mapNotNull { it.text }
                    throw AssertionError(
                        "Physical long press did not create a Readium selection within $bounds; " +
                            "lastAttempt=$lastAttempt domSelection=$domSelection texts=$texts"
                    )
                }
                val highlightButton = device.findObject(By.text("Highlight"))
                    ?: error("Highlight action is missing from the reader")
                highlightButton.click()
                assertTrue(
                    "Readium selection was not saved",
                    device.wait(Until.hasObject(By.textContains("Highlight saved")), 10000)
                )
            }
            // The save is asynchronous; wait for the row to land before asserting.
            var stored = dao.epubAnnotations(fileId)
            val saveDeadline = android.os.SystemClock.uptimeMillis() + 10000
            while (stored.isEmpty() && android.os.SystemClock.uptimeMillis() < saveDeadline) {
                kotlinx.coroutines.delay(200)
                stored = dao.epubAnnotations(fileId)
            }
            assertEquals("Highlight must be stored against the exact EPUB file", 1, stored.size)
            // The dialog lists the stored quotes, so match the saved quote itself. The
            // "Close" button this used to wait for only exists in the empty-state dialog.
            // Same normalisation showHighlights() applies to the list rows.
            val storedQuote = stored.single().quote.replace(Regex("\\s+"), " ").take(100)
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                assertTrue("Reopened EPUB did not render", device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                val navigate = device.wait(Until.findObject(By.text("Navigate")), 15000)
                    ?: error("Navigate action is missing")
                navigate.click()
                val highlightsButton = device.wait(Until.findObject(By.text("Highlights")), 15000)
                    ?: error("Highlights list action is missing")
                highlightsButton.click()
                assertTrue(
                    "Saved highlights dialog did not list the saved quote '$storedQuote' after reopening",
                    device.wait(Until.hasObject(By.text(storedQuote)), 5000)
                )
                assertTrue("The reopened highlight quote was not retained", dao.epubAnnotations(fileId).single().quote.isNotBlank())
                assertEquals(1, dao.epubAnnotations(fileId).size)
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(bookId))
            file.delete()
        }
    }

    /**
     * A selected passage must still be savable after the Navigate sheet has taken over the
     * screen: the journey selects a passage, opens Navigate, presses its Highlight action and
     * requires the very same passage to be stored, with the reading position untouched. The
     * saved quote must still be listed after the reader is reopened.
     */
    @Test fun selectedPassageSurvivesOpeningNavigateAndUsingHighlight() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val bookId = UUID.randomUUID().toString()
        val fileId = UUID.randomUUID().toString()
        val file = File(app.filesDir, "originals/$bookId.epub").apply { parentFile!!.mkdirs() }
        EpubReaderJourneyTest().fixture(file, "Navigate highlight fixture", true, false)
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val device = UiDevice.getInstance(inst)
        val intent = Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", bookId)
        val fixtureLine = "The first story opens beneath the blossoms."
        try {
            dao.add(
                Book(bookId, "Navigate highlight fixture", "Crimson test"),
                BookFile(fileId, bookId, "EPUB", "$bookId.epub", file.length(), hash(file))
            )
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                assertTrue("Fixture passage did not render", device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                val passage = device.findObject(By.textContains("first story opens"))
                    ?: error("Fixture passage was not found for selection")
                val bounds = passage.visibleBounds
                fun pressAt(pressX: Int, pressY: Int, holdMs: Long) {
                    val down = android.os.SystemClock.uptimeMillis()
                    val pointer = arrayOf(android.view.MotionEvent.PointerProperties().apply {
                        id = 0
                        toolType = android.view.MotionEvent.TOOL_TYPE_FINGER
                    })
                    val coords = arrayOf(android.view.MotionEvent.PointerCoords().apply {
                        x = pressX.toFloat()
                        y = pressY.toFloat()
                        pressure = 1f
                        size = 1f
                    })
                    fun event(action: Int, at: Long) = android.view.MotionEvent.obtain(
                        down, at, action, 1, pointer, coords, 0, 0, 1f, 1f, 0, 0,
                        android.view.InputDevice.SOURCE_TOUCHSCREEN, 0
                    )
                    inst.sendPointerSync(event(android.view.MotionEvent.ACTION_DOWN, down))
                    android.os.SystemClock.sleep(holdMs)
                    inst.sendPointerSync(event(android.view.MotionEvent.ACTION_UP, android.os.SystemClock.uptimeMillis()))
                    device.waitForIdle()
                }
                fun longPressAt(pressX: Int, pressY: Int) {
                    pressAt(pressX, pressY, holdMs = 40)
                    android.os.SystemClock.sleep(200)
                    pressAt(pressX, pressY, holdMs = 1200)
                }
                var selected = false
                val lineYs = listOf(bounds.top + 10, bounds.centerY(), bounds.bottom - 10)
                val xs = listOf(bounds.left + bounds.width() / 6, bounds.centerX(), bounds.right - bounds.width() / 6)
                for (y in lineYs) {
                    for (x in xs) {
                        if (selected) break
                        longPressAt(x, y)
                        selected = ReadiumTestProbe.waitForSelection(inst, "", timeoutMs = 1500)
                    }
                }
                assertTrue("Could not create a passage selection for the Navigate flow", selected)
                // The reading position checkpoint must already be durable before the flow.
                var positionBefore: String? = null
                val positionDeadline = android.os.SystemClock.uptimeMillis() + 30000
                while (positionBefore == null && android.os.SystemClock.uptimeMillis() < positionDeadline) {
                    positionBefore = runBlocking { dao.getBook(bookId)?.epubLocator }
                    if (positionBefore == null) kotlinx.coroutines.delay(200)
                }
                assertTrue("Reading position was not checkpointed before opening Navigate", positionBefore != null)
                val selectorBefore = org.json.JSONObject(positionBefore!!).getJSONObject("locations").optString("cssSelector")
                val quoteBefore = org.json.JSONObject(positionBefore).getJSONObject("text").optString("highlight")
                // Open Navigate over the live selection and use its Highlight action.
                val navigateTab = device.wait(Until.findObject(By.text("Navigate")), 15000)
                    ?: error("Navigate tab is missing")
                navigateTab.click()
                val sheetList = androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().className("android.widget.ScrollView"))
                assertTrue("Navigate sheet does not expose Highlight", sheetList.scrollIntoView(androidx.test.uiautomator.UiSelector().text("Highlight")))
                // The selection action mode can still be showing its own Highlight entry; the
                // sheet's pill lives lower on the screen.
                val highlightViews = device.findObjects(By.text("Highlight"))
                assertTrue("Highlight control is missing", highlightViews.isNotEmpty())
                val sheetHighlight = highlightViews.maxByOrNull { it.visibleBounds.centerY() }
                    ?: error("Highlight control is missing")
                sheetHighlight.click()
                assertTrue(
                    "The selected passage was not saved through the Navigate sheet",
                    device.wait(Until.hasObject(By.textContains("Highlight saved")), 15000)
                )
                var stored = dao.epubAnnotations(fileId)
                val saveDeadline = android.os.SystemClock.uptimeMillis() + 10000
                while (stored.isEmpty() && android.os.SystemClock.uptimeMillis() < saveDeadline) {
                    kotlinx.coroutines.delay(200)
                    stored = dao.epubAnnotations(fileId)
                }
                assertEquals("Navigate Highlight must store exactly one record", 1, stored.size)
                val savedQuote = stored.single().quote.replace(Regex("\\s+"), " ").trim()
                assertTrue(
                    "The saved quote is not the selected fixture passage: '$savedQuote'",
                    fixtureLine.contains(savedQuote) || savedQuote.contains("first story opens")
                )
                // The interaction must not disturb the saved reading position.
                val positionAfter = runBlocking { dao.getBook(bookId)?.epubLocator }
                assertTrue("Reading position disappeared after the Navigate flow", positionAfter != null)
                val selectorAfter = org.json.JSONObject(positionAfter!!).getJSONObject("locations").optString("cssSelector")
                val quoteAfter = org.json.JSONObject(positionAfter).getJSONObject("text").optString("highlight")
                assertEquals("Reading position moved while using Navigate", selectorBefore, selectorAfter)
                assertEquals("Reading passage moved while using Navigate", quoteBefore, quoteAfter)
            }
            // Reopen: the saved highlight must survive, and so must the position.
            val storedQuote = runBlocking { dao.epubAnnotations(fileId).single() }.quote.replace(Regex("\\s+"), " ").take(100)
            ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
                assertTrue("Reopened EPUB did not render", device.wait(Until.hasObject(By.textContains("first story opens")), 30000))
                val navigate = device.wait(Until.findObject(By.text("Navigate")), 15000)
                    ?: error("Navigate action is missing")
                navigate.click()
                val highlightsButton = device.wait(Until.findObject(By.text("Highlights")), 15000)
                    ?: error("Highlights list action is missing")
                highlightsButton.click()
                assertTrue(
                    "Saved highlight was lost after reopening: '$storedQuote'",
                    device.wait(Until.hasObject(By.text(storedQuote)), 5000)
                )
                assertEquals(1, dao.epubAnnotations(fileId).size)
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(bookId))
            file.delete()
        }
    }
}
