package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Synthetic stress fixture: many spine resources, one long XHTML resource and a large decoded
 * illustration. It verifies that Readium can open and navigate the publication offline; it is
 * not a benchmark or a claim about peak memory.
 */
@RunWith(AndroidJUnit4::class)
class HeavyEpubJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()

    /**
     * This fixture decodes a 2000x3000 illustration and a 120-item spine. It already allows
     * 60s, but inside the broad suite the shared emulator can still miss that deadline
     * (run 48810730429), while the same test passes in its dedicated job in the same commit
     * (epub-location, run 48810730429). It therefore runs where it has the emulator to
     * itself — the same arrangement the audio and MOBI restart suites already use — rather
     * than having its deadline relaxed until it passes under any load.
     */
    private fun requireDedicatedJob() {
        org.junit.Assume.assumeTrue(
            "Runs in its dedicated epub-location workflow",
            InstrumentationRegistry.getArguments().getString("broadFoundation") != "true"
        )
    }

    private fun writeHeavyEpub(file: File) {
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
            fun xml(name: String, value: String) = add(name, value.toByteArray(Charsets.UTF_8))

            val mime = "application/epub+zip".toByteArray()
            val crc = CRC32().apply { update(mime) }
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mime.size.toLong()
                compressedSize = size
                this.crc = crc.value
            })
            zip.write(mime)
            zip.closeEntry()

            xml("META-INF/container.xml", """<?xml version="1.0"?><container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")

            val manifest = (1..120).joinToString("") { n ->
                """<item id="chapter$n" href="chapter-$n.xhtml" media-type="application/xhtml+xml"/>"""
            }
            val spine = (1..120).joinToString("") { n -> """<itemref idref="chapter$n"/>""" }
            xml("OEBPS/book.opf", """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0" unique-identifier="id"><metadata><dc:identifier id="id">urn:uuid:3a21a9e4-5512-4e90-a010-120000000001</dc:identifier><dc:title>Heavy Reader Stress Fixture</dc:title><dc:creator>Crimson Test</dc:creator><dc:language>en</dc:language><meta property="dcterms:modified">2025-01-01T00:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="art" href="art.png" media-type="image/png"/>$manifest</manifest><spine>$spine</spine></package>""")

            val toc = (1..120).joinToString("") { n -> """<li><a href="chapter-$n.xhtml">Chapter $n</a></li>""" }
            xml("OEBPS/nav.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol>$toc</ol></nav></body></html>""")

            val longBody = (1..4000).joinToString("") { n ->
                """<p>Long chapter passage $n. This independently generated paragraph keeps the document resource substantial while remaining deterministic for repeatable offline reader tests.</p>"""
            }
            for (n in 1..120) {
                val body = if (n == 1) {
                    """<img src="art.png" alt="Large illustration"/>$longBody"""
                } else {
                    """<p>Chapter $n contains a short independently addressable spine resource.</p>"""
                }
                xml("OEBPS/chapter-$n.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Chapter $n</title></head><body><h1>HEAVY CHAPTER $n</h1>$body</body></html>""")
            }

            val image = Bitmap.createBitmap(2000, 3000, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(image)
                val paint = Paint()
                for (band in 0 until 60) {
                    paint.color = if (band % 2 == 0) Color.rgb(170, 45, 75) else Color.rgb(35, 95, 115)
                    canvas.drawRect(0f, band * 50f, 2000f, (band + 1) * 50f, paint)
                }
                val bytes = java.io.ByteArrayOutputStream().use { output ->
                    image.compress(Bitmap.CompressFormat.PNG, 100, output)
                    output.toByteArray()
                }
                add("OEBPS/art.png", bytes)
            } finally {
                image.recycle()
            }
        }
    }

    @Test fun opensLongChapterLargeIllustrationAndManySpineItemsOffline() {
        requireDedicatedJob()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val device = UiDevice.getInstance(instrumentation)
        val dao = LibraryDatabase.get(app).library()
        val source = File(app.cacheDir, "heavy-reader-stress.epub")
        writeHeavyEpub(source)
        val imported = runBlocking {
            importStressFixture(LocalImporter(app, dao), Uri.parse("content://com.crimsonlibrary.app.test.fixtures/heavy-reader-stress.epub"))
        }
        assertTrue(imported, imported.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.title == "Heavy Reader Stress Fixture" } }

        try {
            assertTrue("Import must retain its own verified EPUB", source.delete())
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText(book.title))
                compose.onNodeWithText(book.title).performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()

                val heavyChapterReady = ReadiumTestProbe.waitForScript(
                    instrumentation,
                    """(() => document.body.innerText.includes('HEAVY CHAPTER 1') && (() => { const i=document.querySelector('img[alt="Large illustration"]'); return !!i && i.complete && i.naturalWidth === 2000 && i.naturalHeight === 3000; })())()""",
                    // A 2000x3000 illustration plus 120 spine items can exceed the
                    // default 30s probe deadline on a cold CI emulator.
                    timeoutMs = 60000
                )
                if (!heavyChapterReady) {
                    throw AssertionError("Long first chapter and large embedded image did not finish loading; " +
                        ReadiumTestProbe.heavyChapterDiagnostics(instrumentation))
                }

                val contents = device.wait(Until.findObject(By.text("Contents")), 15000)
                assertNotNull("Contents navigation is unavailable", contents)
                contents.click()
                val tocList = UiScrollable(UiSelector().scrollable(true))
                assertTrue("Could not scroll the table of contents to its last item", tocList.scrollTextIntoView("Chapter 120"))
                val lastChapter = device.wait(Until.findObject(By.text("Chapter 120")), 20000)
                assertNotNull("Last spine item is missing from the table of contents", lastChapter)
                lastChapter.click()
                assertTrue(
                    "Reader did not navigate to the last spine resource",
                    ReadiumTestProbe.waitForScript(instrumentation, "document.body.innerText.includes('HEAVY CHAPTER 120')")
                )
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
            source.delete()
        }
    }
}
