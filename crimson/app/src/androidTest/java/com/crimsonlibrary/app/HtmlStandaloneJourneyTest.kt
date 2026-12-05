package com.crimsonlibrary.app

import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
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

@RunWith(AndroidJUnit4::class)
class HtmlStandaloneJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    @Test fun importsHtmKeepsEmbeddedStylesAndDisablesScripts() {
        val inst = InstrumentationRegistry.getInstrumentation(); val app = inst.targetContext; assertNoInternetNetwork(app)
        val source = File(app.cacheDir, "standalone.htm")
        source.writeText("""<html><head><title>Standalone garden</title><style>body { color: rgb(33, 55, 77); } .long {height: 2000px}</style></head><body><h1>Standalone garden</h1><img src="missing.png"><p>Select this passage</p><div class="long">Offline text</div><script>document.body.innerHTML='unsafe'</script></body></html>""")
        val dao = LibraryDatabase.get(app).library(); val result = runBlocking { LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/standalone.htm")) }
        assertTrue(result,result.startsWith("Imported:")); val book = runBlocking { dao.shelf().first().first { it.title == "Standalone garden" } }
        fun find(v: View): WebView? { if (v is WebView) return v; if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }; return null }
        try {
            assertTrue(source.delete()); assertEquals("HTML",book.format)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Standalone garden")); compose.onNodeWithText("Standalone garden").performClick(); compose.onNodeWithText("Read").performClick()
                compose.waitUntil(30000) { compose.onAllNodesWithTag("html-reader-webview").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(30000) { var loaded = false; scenario.onActivity { loaded = find(it.window.decorView)?.contentHeight?.let { height -> height > 1000 } == true }; loaded }
                scenario.onActivity { val web = find(it.window.decorView)!!; assertFalse(web.settings.javaScriptEnabled); assertTrue(web.settings.blockNetworkLoads) }
                val device = androidx.test.uiautomator.UiDevice.getInstance(inst)
                val text = device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text("Select this passage")), 10000)
                assertNotNull("HTML text was not exposed for selection", text)
                val bounds = text.visibleBounds
                // WebView exposes a block-sized accessibility node; its center can be whitespace.
                // Press on the left-aligned glyphs rather than the center of the whole block.
                val x = bounds.left + 12; val y = bounds.centerY()
                device.swipe(x, y, x, y, 120)
                val copy = device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text("Copy")), 10000)
                if (copy == null) {
                    val dump = File(app.cacheDir, "selection-window.xml"); device.dumpWindowHierarchy(dump)
                    fail("Selection did not expose Copy; bounds=${text.visibleBounds}; hierarchy=${dump.readText().take(1800)}")
                }
                copy.click()
                val clipboard = app.getSystemService(android.content.ClipboardManager::class.java)
                assertTrue("Copy did not put selected text on the clipboard", clipboard.primaryClip?.getItemAt(0)?.coerceToText(app)?.isNotBlank() == true)
                scenario.onActivity { find(it.window.decorView)!!.scrollTo(0,600) }
                compose.waitUntil(20000) { runBlocking { (dao.getBook(book.id)?.position ?: 0) >= 400 } }
                compose.onNodeWithText("Bookmark").performClick(); compose.waitUntil(10000) { runBlocking { dao.bookmarks(book.id).first().isNotEmpty() } }
                compose.onNodeWithText("A+").performClick()
                compose.waitUntil(10000) { var zoom = 0; scenario.onActivity { zoom = find(it.window.decorView)?.settings?.textZoom ?: 0 }; zoom == 110 }
                compose.onNodeWithText("Theme: Light").performClick()
                compose.onNodeWithText("Theme: Dark").assertExists()
                compose.waitUntil(20000) {
                    val image = inst.uiAutomation.takeScreenshot(); var darkPixels = 0
                    if (image != null) {
                        for (y in 0 until image.height step 8) for (x in 0 until image.width step 8) {
                            val color = image.getPixel(x,y)
                            if (kotlin.math.abs(android.graphics.Color.red(color)-25) < 5 && kotlin.math.abs(android.graphics.Color.green(color)-23) < 5 && kotlin.math.abs(android.graphics.Color.blue(color)-26) < 5) darkPixels++
                        }
                        image.recycle()
                    }
                    darkPixels > 100
                }
                compose.onNodeWithText("Theme: Dark").performClick(); compose.onNodeWithText("Theme: System").assertExists()
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir,"originals/${book.relativePath}").delete(); source.delete(); app.getSharedPreferences("html-reader",0).edit().clear().commit()
        }
    }
}
