package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Full-screen shelf evidence for the real library activity.
 *
 * The isolated ShelfPhoneLayoutTest fixture only proves the composed shelf component; this
 * journey seeds real imported books and captures the complete screen — header, hero, tree and
 * petal artwork, book grid — so the layout can be compared against the approved reference
 * before any column or spacing change is decided. It is evidence, not an assertion about the
 * number of shelf columns.
 */
@RunWith(AndroidJUnit4::class)
class FullScreenShelfEvidenceTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun uri(name: String) = Uri.parse("content://com.crimsonlibrary.app.test.fixtures/$name")

    /** A minimal valid EPUB with a real cover, one per book, so the shelf shows illustrated cards. */
    private fun fixture(file: File, title: String) {
        val image = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(150, 40, 65)) }
        val cover = ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        image.recycle()
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            fun xml(name: String, value: String) = add(name, value.toByteArray())
            val mime = "application/epub+zip".toByteArray()
            val crc = CRC32().apply { update(mime) }
            zip.putNextEntry(ZipEntry("mimetype").apply { method = ZipEntry.STORED; size = mime.size.toLong(); compressedSize = size; this.crc = crc.value })
            zip.write(mime); zip.closeEntry()
            xml("META-INF/container.xml", """<?xml version="1.0"?><container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            xml("OEBPS/book.opf", """<package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0" unique-identifier="book-id"><metadata><dc:identifier id="book-id">urn:uuid:${java.util.UUID.randomUUID()}</dc:identifier><dc:language>en</dc:language><dc:title>$title</dc:title><dc:creator>Crimson Author</dc:creator><meta property="dcterms:modified">2025-01-01T00:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/><item id="cover" href="cover.png" media-type="image/png" properties="cover-image"/></manifest><spine><itemref idref="chapter"/></spine></package>""")
            xml("OEBPS/nav.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol><li><a href="chapter.xhtml">Chapter</a></li></ol></nav></body></html>""")
            xml("OEBPS/chapter.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Chapter</title></head><body><p>A real EPUB chapter.</p></body></html>""")
            add("OEBPS/cover.png", cover)
        }
    }

    @Test fun captureFullScreenShelfAgainstTheReferenceFrame() {
        assumeTrue("Runs in its dedicated shelf workflow", InstrumentationRegistry.getArguments().getString("broadFoundation") != "true")
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        val titles = listOf("The Blossom Almanac", "Crimson Evening Tales", "A Quiet Garden")
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val importer = LocalImporter(app, dao)
        val created = mutableListOf<ShelfItem>()
        try {
            titles.forEachIndexed { index, title ->
                val fixtureFile = File(app.cacheDir, "shelf-full-$index.epub")
                fixture(fixtureFile, title)
                val result = runBlocking { importer.importFile(uri("shelf-full-$index.epub")) }
                assertTrue("Fixture import failed for $title: $result", result.startsWith("Imported:"))
            }
            created += runBlocking { dao.shelf().first() }.filter { it.title in titles }
            assertTrue("Seeded shelf books are missing", created.size == titles.size)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithText("The Blossom Almanac").fetchSemanticsNodes().isNotEmpty() }
                // Let cover decoding settle so the capture shows the real cards.
                android.os.SystemClock.sleep(1200)
                val dir = File(checkNotNull(app.getExternalFilesDir(null)), "shelf-evidence").apply { mkdirs() }
                val out = File(dir, "fullscreen-shelf.png")
                ParcelFileDescriptor.AutoCloseInputStream(
                    instrumentation.uiAutomation.executeShellCommand("screencap -p ${out.absolutePath}")
                ).use { it.readBytes() }
                assertTrue("Full-screen shelf capture is empty", out.length() > 10000)
            }
        } finally {
            for (item in created) {
                runCatching {
                    db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(item.id))
                    File(app.filesDir, "originals/${item.relativePath}").delete()
                    item.coverPath?.let { File(app.filesDir, it).delete() }
                }
            }
        }
    }
}
