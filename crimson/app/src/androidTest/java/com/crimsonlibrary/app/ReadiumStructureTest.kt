package com.crimsonlibrary.app

import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ReadiumStructureTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun idlessPassageLocatorSurvivesFontReflow() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val app = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val source = File(app.cacheDir, "reader2.epub")
        EpubReaderJourneyTest().fixture(source, "Idless Story", true, false, useIds = false)
        val db = LibraryDatabase.get(app); val dao = db.library()
        val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/reader2.epub")) }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "Idless Story" } }
        fun click(label: String) { val button = device.wait(Until.findObject(By.text(label)), 15000); assertNotNull(label, button); button.click() }
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Idless Story"))
                compose.onNodeWithText("Idless Story").performScrollTo().performClick(); compose.waitForBookAction("Read"); compose.onNodeWithText("Read").performClick()
                click("Navigate"); click("Next")
                assertTrue(device.wait(Until.hasObject(By.textContains("second chapter begins")), 30000))
                repeat(4) { device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 25) }
                compose.waitUntil(20000) {
                    val raw = runBlocking { dao.getBook(book.id)?.epubLocator }
                    raw != null && runCatching {
                        val json = JSONObject(raw)
                        json.getJSONObject("locations").getString("cssSelector").contains("nth-of-type") &&
                            json.getJSONObject("locations").optDouble("progression") > 0.01 &&
                            json.getJSONObject("text").getString("highlight").trim().length >= 10
                    }.getOrDefault(false)
                }
                val loc = JSONObject(runBlocking { dao.getBook(book.id)!!.epubLocator!! })
                val selector = loc.getJSONObject("locations").getString("cssSelector")
                val quote = loc.getJSONObject("text").getString("highlight")
                assertTrue(ReadiumTestProbe.waitForQuote(inst, quote, selector))
                click("Settings"); click("A+")
                assertTrue("Idless passage lost after reflow", ReadiumTestProbe.waitForQuote(inst, quote, selector))
            }
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete(); source.delete()
        }
    }
}
