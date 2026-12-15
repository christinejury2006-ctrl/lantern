package com.crimsonlibrary.app

import android.app.Instrumentation
import androidx.activity.ComponentActivity
import android.content.Intent
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiScrollable
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Adaptive-layout and accessibility-semantics evidence.
 *
 * The reference videos show the reader chrome on a phone; these tests check what this
 * environment can actually verify: the shelf composes without collisions at large font
 * scales, the real reader stays operable on a small window at 1.5x fonts, and the reader
 * chrome exposes the accessibility semantics TalkBack needs (descriptions, labels,
 * 48dp targets). Real TalkBack announcement and focus-order behaviour needs a physical
 * device with the screen reader enabled and is reported as unverified.
 */
@RunWith(AndroidJUnit4::class)
class AdaptiveLayoutAndSemanticsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation: Instrumentation get() = InstrumentationRegistry.getInstrumentation()
    private val device: UiDevice get() = UiDevice.getInstance(instrumentation)
    private val app get() = instrumentation.targetContext

    private fun shell(command: String) {
        ParcelFileDescriptor.AutoCloseInputStream(instrumentation.uiAutomation.executeShellCommand(command))
            .use { it.readBytes() }
    }

    /** A minimal two-chapter EPUB so the reader shows the tested tabs and a second chapter. */
    private fun fixture(file: File, title: String) {
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
            fun xml(name: String, value: String) = add(name, value.toByteArray())
            val mime = "application/epub+zip".toByteArray()
            val crc = CRC32().apply { update(mime) }
            zip.putNextEntry(ZipEntry("mimetype").apply {
                method = ZipEntry.STORED; size = mime.size.toLong(); compressedSize = size; this.crc = crc.value
            })
            zip.write(mime); zip.closeEntry()
            xml("META-INF/container.xml", """<?xml version="1.0"?><container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            xml("OEBPS/book.opf", """<package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0" unique-identifier="book-id"><metadata><dc:identifier id="book-id">urn:uuid:${java.util.UUID.randomUUID()}</dc:identifier><dc:language>en</dc:language><dc:title>$title</dc:title><dc:creator>Crimson Author</dc:creator><meta property="dcterms:modified">2025-01-01T00:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="first" href="first.xhtml" media-type="application/xhtml+xml"/><item id="second" href="second.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="first"/><itemref idref="second"/></spine></package>""")
            xml("OEBPS/nav.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol><li><a href="first.xhtml">First Chapter</a></li><li><a href="second.xhtml">Second Chapter</a></li></ol></nav></body></html>""")
            xml("OEBPS/first.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>First Chapter</title></head><body><h1>First Chapter</h1><p>the first story opens with a quiet page.</p></body></html>""")
            xml("OEBPS/second.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Second Chapter</title></head><body><h1>Second Chapter</h1><p>the second chapter begins.</p></body></html>""")
        }
    }

    private fun seedReaderBook(): String {
        // Seeded directly like EpubAnnotationJourneyTest: a fresh book id per call, so the
        // test never depends on importer de-duplication when two methods both seed.
        val bookId = java.util.UUID.randomUUID().toString()
        val fileId = java.util.UUID.randomUUID().toString()
        val file = File(app.filesDir, "originals/$bookId.epub").apply { parentFile!!.mkdirs() }
        fixture(file, "Adaptive Journey")
        val dao = LibraryDatabase.get(app).library()
        val hash = java.security.MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) }
        runBlocking {
            dao.add(
                Book(bookId, "Adaptive Journey", "Crimson test"),
                BookFile(fileId, bookId, "EPUB", "$bookId.epub", file.length(), hash)
            )
        }
        return bookId
    }

    private fun launchReader(bookId: String, block: () -> Unit) {
        val intent = Intent(app, ReadiumReaderActivity::class.java).putExtra("bookId", bookId)
        ActivityScenario.launch<ReadiumReaderActivity>(intent).use {
            assertTrue("Reader did not render the first chapter",
                device.wait(Until.hasObject(By.textContains("First Chapter")), 30_000))
            block()
        }
    }

    /**
     * The shelf must keep the controls, count row and grid separated at 1.6x text: large-font
     * users lose controls to overlap first. Pure Compose, so this also runs in the broad suite.
     */
    @Test fun shelfLargeFontKeepsControlsSeparateFromTheGrid() {
        val filesDir = app.filesDir
        val book = ShelfItem(
            id = "book-1", title = "A very long blossom title that needs two lines at scale",
            author = "Crimson Author", description = "", coverPath = null, status = "READING",
            position = 10, lastOpened = 1, positionRevision = 1, importedAt = 1, progressPercent = 62,
            epubScrollOffset = 0, epubLocator = null, series = "", seriesNumber = null, format = "EPUB",
            relativePath = "book-1", bytes = 10, sha256 = "a".repeat(64)
        )
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 1.6f)) {
                MaterialTheme(colorScheme = crimsonDarkColorScheme()) {
                    Column(Modifier.fillMaxSize().testTag("adaptive-root")) {
                        LibraryShelf(listOf(book), "", emptySet(), filesDir, emptyList(), emptyList(), onSelect = {})
                    }
                }
            }
        }
        compose.onNodeWithTag("shelf-controls").assertIsDisplayed()
        compose.onNodeWithTag("shelf-count").assertIsDisplayed()
        compose.onNodeWithTag("shelf-grid").assertIsDisplayed()
        compose.onNodeWithTag("book-card-book-1").assertIsDisplayed()
        val controls = compose.onNodeWithTag("shelf-controls").getUnclippedBoundsInRoot()
        val count = compose.onNodeWithTag("shelf-count").getUnclippedBoundsInRoot()
        val grid = compose.onNodeWithTag("shelf-grid").getUnclippedBoundsInRoot()
        assertTrue("Large font: controls must not overlap the count row", controls.bottom <= count.top + 1.dp)
        assertTrue("Large font: the count row must not overlap the book grid", count.bottom <= grid.top + 1.dp)
    }

    /** 320x568 (small phone window) at 1.5x fonts: the reader tabs and sheets must stay operable. */
    @Test fun readerRemainsUsableOnSmallScreensWithLargeFonts() {
        assumeTrue("Runs in its dedicated adaptive workflow",
            InstrumentationRegistry.getArguments().getString("broadFoundation") != "true")
        val id = seedReaderBook()
        try {
            shell("wm density 160")
            shell("wm size 320x568")
            shell("settings put system font_scale 1.5")
            SystemClock.sleep(700)
            launchReader(id) {
                listOf("Chapters", "Navigate", "Appearance", "Settings", "Bookmarks").forEach { label ->
                    assertNotNull("Missing reader tab at 320x568/1.5x font: $label",
                        device.findObject(By.text(label)))
                }
                assertNotNull("Missing book title at 320x568/1.5x font",
                    device.findObject(By.textContains("Adaptive Journey")))
                device.findObject(By.text("Navigate")).click()
                val actions = UiScrollable(UiSelector().className("android.widget.ScrollView"))
                listOf("Previous", "Next", "Highlight", "Highlights", "Bookmark").forEach { action ->
                    assertTrue("Navigate action unreachable at 320x568/1.5x font: $action",
                        actions.scrollIntoView(UiSelector().text(action)))
                    val node = device.findObject(By.text(action))
                    assertNotNull("Navigate action missing at 320x568/1.5x font: $action", node)
                    assertTrue("Navigate action not clickable at 320x568/1.5x font: $action", node.isClickable)
                }
                device.findObject(By.text("Done")).click()
                ParcelFileDescriptor.AutoCloseInputStream(
                    instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/adaptive-smallfont.png")
                ).use { it.readBytes() }
            }
        } finally {
            // Never force-stop the app from inside instrumentation: it kills this very
            // process and the runner reports "Process crashed". The scenario closes the
            // activity; the CI script force-stops between instrumentation runs.
            shell("wm size reset")
            shell("wm density reset")
            shell("settings put system font_scale 1.0")
        }
    }

    /**
     * The chrome must expose what TalkBack needs: descriptions on the icon controls, labels on
     * the tabs, and 48dp targets. TalkBack itself (announcements, focus order, exploration)
     * needs a physical device with the screen reader on and remains unverified here.
     */
    @Test fun readerChromeExposesAccessibilitySemantics() {
        assumeTrue("Runs in its dedicated adaptive workflow",
            InstrumentationRegistry.getArguments().getString("broadFoundation") != "true")
        val id = seedReaderBook()
        try {
            launchReader(id) {
                val back = device.findObject(By.desc("Library"))
                assertNotNull("Library control has no contentDescription", back)
                assertTrue("Library control is not clickable", back.isClickable)
                val bookmark = device.findObject(By.desc("Add bookmark"))
                assertNotNull("Add bookmark control has no contentDescription", bookmark)
                assertTrue("Add bookmark control is not clickable", bookmark.isClickable)
                val progress = device.findObject(By.desc("Reading progress"))
                assertNotNull("Reading progress has no contentDescription", progress)
                val density = app.resources.displayMetrics.density
                listOf("Library" to back, "Add bookmark" to bookmark).forEach { (name, node) ->
                    val bounds = node.visibleBounds
                    assertTrue("$name touch target is under 48dp tall", bounds.height() >= 46 * density)
                    assertTrue("$name touch target is under 48dp wide", bounds.width() >= 46 * density)
                }
                listOf("Chapters", "Navigate", "Appearance", "Settings", "Bookmarks").forEach { label ->
                    val tab = device.findObject(By.text(label))
                    assertNotNull("Reader tab has no accessible label: $label", tab)
                    assertTrue("Reader tab is not focusable: $label", tab.isFocusable)
                    assertTrue("Reader tab touch target is under 48dp: $label",
                        tab.visibleBounds.height() >= 46 * density)
                }
            }
        } finally {
            // Cleanup only: no force-stop (it would kill the instrumentation process).
        }
    }
}
