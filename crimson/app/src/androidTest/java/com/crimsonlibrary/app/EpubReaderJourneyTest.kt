package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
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
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class EpubReaderJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun uri(name: String) = Uri.parse("content://com.crimsonlibrary.app.test.fixtures/$name")
    fun fixture(file: File, title: String, author: Boolean, image: Boolean, useIds: Boolean = true) {
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(name: String, data: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry() }
            fun xml(name: String, content: String) = add(name, content.toByteArray())
            val mime = "application/epub+zip".toByteArray()
            val checksum = CRC32().apply { update(mime) }
            zip.putNextEntry(ZipEntry("mimetype").apply { method = ZipEntry.STORED; size = mime.size.toLong(); compressedSize = size; crc = checksum.value })
            zip.write(mime); zip.closeEntry()
            xml("META-INF/container.xml", """<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            xml("OEBPS/book.opf", """<package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0" unique-identifier="id"><metadata><dc:identifier id="id">urn:uuid:ab9b9e8e-7777-4444-aaaa-000000000001</dc:identifier><dc:title>$title</dc:title><dc:language>en</dc:language>${if (author) "<dc:creator>Reader Author</dc:creator>" else ""}<meta property="dcterms:modified">2025-01-01T00:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="one" href="one.xhtml" media-type="application/xhtml+xml"/><item id="two" href="two.xhtml" media-type="application/xhtml+xml"/>${if (image) "<item id=\"art\" href=\"art.png\" media-type=\"image/png\"/>" else ""}</manifest><spine><itemref idref="one"/><itemref idref="two"/></spine></package>""")
            xml("OEBPS/nav.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol><li><a href="one.xhtml">First Chapter</a></li><li><a href="two.xhtml">Second Chapter</a></li></ol></nav></body></html>""")
            xml("OEBPS/one.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>First</title></head><body><h1>First Chapter</h1><p>The first story opens beneath the blossoms.</p>${if (image) "<img src=\"art.png\" alt=\"Illustration\"/>" else ""}<p>A second passage follows the illustration.</p></body></html>""")
            xml("OEBPS/two.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Second</title></head><body><h1>Second Chapter</h1><p>The second chapter begins here.</p><h2>Illustrated collection</h2><ul><li>Blossom list item</li><li>A second list item</li></ul><table><tr><th>Season</th><th>Colour</th></tr><tr><td>Spring</td><td>Crimson</td></tr></table><p><a href="one.xhtml">Return to first chapter</a> and <em>varied typography</em>.</p>${(1..80).joinToString("") { n -> "<p${if (useIds) " id=\"passage-$n\"" else ""}>Passage number $n: the storyteller wandered beneath the crimson blossoms, reflecting on the journey through this unique chapter. The birds sang softly as the evening light fell across the garden.</p>" }}<p>Another paragraph closes the book.</p></body></html>""")
            if (image) {
                val bitmap = Bitmap.createBitmap(100, 140, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(180, 50, 70)) }
                val data = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                bitmap.recycle(); add("OEBPS/art.png", data)
            }
        }
    }
    @Test fun opensNavigatesBookmarksAndRestoresImportedEpub() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        if (InstrumentationRegistry.getArguments().getString("animationEvidence") == "true") {
            assertTrue("Animation capture requires enabled animators", android.animation.ValueAnimator.areAnimatorsEnabled())
            File(checkNotNull(app.getExternalFilesDir(null)), "crimson-transition-marker.txt").delete()
        }
        if (InstrumentationRegistry.getArguments().getString("retainReaderForRestart") == "true") assertNoInternetNetwork(app)
        File(app.filesDir, "assignment08g-epub-anchor.json").delete()
        val device = androidx.test.uiautomator.UiDevice.getInstance(instrumentation)
        fun click(text: String) {
            val target = device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text(text)), 15000)
            assertNotNull("Missing control: $text", target)
            if (text == "Next" && InstrumentationRegistry.getArguments().getString("animationEvidence") == "true") {
                val time = android.os.SystemClock.elapsedRealtime()
                File(checkNotNull(app.getExternalFilesDir(null)), "crimson-transition-marker.txt").writeText(time.toString())
            }
            target.click()
        }
        fun scrollToAppearance(text: String) {
            val list = androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().className("android.widget.ScrollView"))
            assertTrue("Missing appearance setting: $text", list.scrollIntoView(androidx.test.uiautomator.UiSelector().text(text)))
        }
        fixture(File(app.cacheDir, "reader.epub"), "Reader Journey", true, true)
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val importer = LocalImporter(app, dao)
        assertTrue(runBlocking { importer.importFile(uri("reader.epub")) }.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "Reader Journey" } }
        var completed = false
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Reader Journey"))
                compose.onNodeWithTag("book-card-${book.id}").performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
                assertTrue("First chapter did not render", device.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.textContains("First Chapter")), 30000))
                assertTrue("Embedded illustration did not decode in the reader", ReadiumTestProbe.waitForScript(instrumentation, "(() => { const i=document.querySelector('img[alt=Illustration]'); return !!i && i.complete && i.naturalWidth === 100 && i.naturalHeight === 140; })()"))
                ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment08-reader.png")).use { it.readBytes() }
                listOf("Chapters", "Navigate", "Appearance", "Settings", "Bookmarks").forEach { label ->
                    assertNotNull("Missing reader tab: $label", device.findObject(androidx.test.uiautomator.By.text(label)))
                }
                if (InstrumentationRegistry.getArguments().getString("retainReaderForRestart") == "true") {
                    ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/crimson-reader-page.png")).use { it.readBytes() }
                    click("Chapters")
                    assertNotNull("Chapter sheet is missing", device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text("Second Chapter")), 15000))
                    // Let window enter animation settle before evidence is captured.
                    android.os.SystemClock.sleep(600)
                    ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/crimson-reader-chapters.png")).use { it.readBytes() }
                    click("Done")
                    click("Settings")
                    assertNotNull("Settings sheet is missing", device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text("A+")), 15000))
                    android.os.SystemClock.sleep(600)
                    ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/crimson-reader-settings.png")).use { it.readBytes() }
                    click("Done")
                }
                click("Navigate")
                if (InstrumentationRegistry.getArguments().getString("retainReaderForRestart") == "true") {
                    android.os.SystemClock.sleep(600)
                    ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/crimson-reader-navigate.png")).use { it.readBytes() }
                }
                val navigationList = androidx.test.uiautomator.UiScrollable(androidx.test.uiautomator.UiSelector().className("android.widget.ScrollView"))
                listOf("Previous", "Next", "Highlight", "Highlights", "Bookmark").forEach { action ->
                    assertTrue("Navigate action is not reachable: $action", navigationList.scrollIntoView(androidx.test.uiautomator.UiSelector().text(action)))
                    val node = device.findObject(androidx.test.uiautomator.By.text(action))
                    assertNotNull("Navigate action missing: $action", node)
                    assertTrue("Navigate action is not clickable: $action", node.isClickable)
                    assertTrue("Navigate action is not focusable: $action", node.isFocusable)
                }
                click("Done")
                click("Navigate"); click("Next")
                assertTrue("Next spine item did not render", device.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.textContains("second chapter begins")), 30000))
                assertTrue("Table, list, link or headings missing", ReadiumTestProbe.waitForScript(instrumentation, "(() => !!document.querySelector('table td') && !!document.querySelector('ul li') && !!document.querySelector('h2') && !!document.querySelector('a[href]') && !!document.querySelector('em'))()"))
                click("Navigate"); click("Previous")
                assertTrue("Previous spine item did not render", device.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.textContains("first story opens")), 30000))
                click("Chapters")
                click("Second Chapter")
                assertTrue("TOC chapter did not render", device.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.textContains("second chapter begins")), 30000))
                repeat(4) { device.swipe(device.displayWidth / 2, device.displayHeight * 3 / 4, device.displayWidth / 2, device.displayHeight / 4, 25) }
                try { compose.waitUntil(15000) {
                    val raw = runBlocking { dao.getBook(book.id)?.epubLocator }
                    raw != null && runCatching {
                        val locator = org.json.JSONObject(raw)
                        locator.getJSONObject("locations").optString("cssSelector").startsWith("#passage-") &&
                            locator.getJSONObject("locations").optDouble("progression") > 0.01 &&
                            locator.getJSONObject("text").optString("highlight").isNotBlank()
                    }.getOrDefault(false)
                } } catch (e: Throwable) {
                    runCatching { instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/crimson-reader-scroll-failure.png").close() }
                    throw AssertionError("No expected passage quote after scrolling; saved=" + runBlocking { dao.getBook(book.id)?.epubLocator }, e)
                }
                val savedLocator = org.json.JSONObject(runBlocking { dao.getBook(book.id)!!.epubLocator!! })
                val savedQuote = savedLocator.getJSONObject("text").getString("highlight")
                val savedSelector = savedLocator.getJSONObject("locations").getString("cssSelector")
                assertTrue("Position quote not visible", ReadiumTestProbe.waitForQuote(instrumentation, savedQuote, savedSelector))
                click("Navigate"); click("Bookmark")
                compose.waitUntil(15000) { runBlocking { dao.bookmarks(book.id).first().any { it.locator != null } } }
                click("Settings"); click("A+")
                compose.waitUntil(15000) { app.getSharedPreferences("epub-reader-settings", 0).getInt("fontSize", 20) > 20 }
                assertTrue("Passage moved out of view after font change", ReadiumTestProbe.waitForQuote(instrumentation, savedQuote, savedSelector))
                click("Appearance"); scrollToAppearance("Wider margins"); click("Wider margins")
                assertTrue("Passage moved out of view after margin change", ReadiumTestProbe.waitForQuote(instrumentation, savedQuote, savedSelector))
                click("Appearance"); click("Dark")
                assertTrue("Passage moved out of view after theme change", ReadiumTestProbe.waitForQuote(instrumentation, savedQuote, savedSelector))
                click("Chapters"); click("First Chapter")
                click("Bookmarks")
                val mark = runBlocking { dao.bookmarks(book.id).first().first() }
                click(mark.label)
                val bookmarkLocator = org.json.JSONObject(mark.locator!!)
                val bookmarkQuote = bookmarkLocator.getJSONObject("text").getString("highlight")
                val bookmarkSelector = bookmarkLocator.getJSONObject("locations").getString("cssSelector")
                assertTrue("Bookmark did not return to its passage", ReadiumTestProbe.waitForQuote(instrumentation, bookmarkQuote, bookmarkSelector))
                compose.waitUntil(15000) {
                    val raw = runBlocking { dao.getBook(book.id)?.epubLocator }
                    raw != null && runCatching { org.json.JSONObject(raw).getJSONObject("locations").getString("cssSelector") == bookmarkSelector }.getOrDefault(false)
                }
                compose.waitUntil(15000) { device.hasObject(androidx.test.uiautomator.By.textContains("Position saved")) }
            }
            completed = true
        } finally {
            if (!completed || InstrumentationRegistry.getArguments().getString("retainReaderForRestart") != "true") {
                db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                File(app.filesDir, "originals/${book.relativePath}").delete()
                book.coverPath?.let { File(app.filesDir, it).delete() }
            }
        }
    }
}
