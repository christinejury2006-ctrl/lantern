package com.crimsonlibrary.app

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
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
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class LibraryJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()
    private fun uri(name: String) = Uri.parse("content://com.crimsonlibrary.app.test.fixtures/$name")
    private fun fixtures(dir: File) {
        val image = Bitmap.createBitmap(120, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(145, 30, 55)) }
        val cover = ByteArrayOutputStream().also { image.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        image.recycle()
        ZipOutputStream(File(dir, "sample.epub").outputStream()).use { zip ->
            fun add(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
            fun xml(name: String, value: String) = add(name, value.toByteArray())
            val mime = "application/epub+zip".toByteArray()
            val crc = java.util.zip.CRC32().apply { update(mime) }
            zip.putNextEntry(ZipEntry("mimetype").apply { method = ZipEntry.STORED; size = mime.size.toLong(); compressedSize = size; this.crc = crc.value })
            zip.write(mime); zip.closeEntry()
            xml("META-INF/container.xml", """<?xml version="1.0"?><container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="OEBPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            xml("OEBPS/book.opf", """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0" unique-identifier="book-id"><metadata><dc:identifier id="book-id">urn:uuid:34b94bbc-8b8e-430d-aa70-00d238680001</dc:identifier><dc:language>en</dc:language><meta property="dcterms:modified">2025-01-01T00:00:00Z</meta><dc:title>Blossom Stories</dc:title><dc:creator>Crimson Author</dc:creator><dc:description>A test collection.</dc:description></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="chapter" href="chapter.xhtml" media-type="application/xhtml+xml"/><item id="cover" href="cover.png" media-type="image/png" properties="cover-image"/></manifest><spine><itemref idref="chapter"/></spine></package>""")
            xml("OEBPS/nav.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol><li><a href="chapter.xhtml">Chapter</a></li></ol></nav></body></html>""")
            xml("OEBPS/chapter.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Chapter</title></head><body><p>A real EPUB chapter.</p></body></html>""")
            add("OEBPS/cover.png", cover)
        }
        // A separate valid EPUB without a creator or cover, to exercise fallback behavior.
        ZipOutputStream(File(dir, "plain.epub").outputStream()).use { zip ->
            fun add(name: String, text: String) { zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() }
            val mime = "application/epub+zip".toByteArray()
            val crc = java.util.zip.CRC32().apply { update(mime) }
            zip.putNextEntry(ZipEntry("mimetype").apply { method = ZipEntry.STORED; size = mime.size.toLong(); compressedSize = size; this.crc = crc.value })
            zip.write(mime); zip.closeEntry()
            add("META-INF/container.xml", """<container xmlns="urn:oasis:names:tc:opendocument:xmlns:container" version="1.0"><rootfiles><rootfile full-path="book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""")
            add("book.opf", """<package xmlns="http://www.idpf.org/2007/opf" xmlns:dc="http://purl.org/dc/elements/1.1/" version="3.0" unique-identifier="id"><metadata><dc:identifier id="id">urn:uuid:34b94bbc-8b8e-430d-aa70-00d238680002</dc:identifier><dc:language>en</dc:language><dc:title>Quiet Book</dc:title><meta property="dcterms:modified">2025-01-01T00:00:00Z</meta></metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/><item id="body" href="body.xhtml" media-type="application/xhtml+xml"/></manifest><spine><itemref idref="body"/></spine></package>""")
            add("nav.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>Contents</title></head><body><nav epub:type="toc"><ol><li><a href="body.xhtml">Chapter</a></li></ol></nav></body></html>""")
            add("body.xhtml", """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>Chapter</title></head><body><p>No cover.</p></body></html>""")
        }
        val pdf = PdfDocument()
        try {
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(300, 400, 1).create())
            page.canvas.drawColor(Color.WHITE)
            page.canvas.drawText("Crimson PDF fixture", 20f, 80f, Paint().apply { color = Color.BLACK; textSize = 22f })
            pdf.finishPage(page)
            File(dir, "sample.pdf").outputStream().use { pdf.writeTo(it) }
        } finally { pdf.close() }
        ZipOutputStream(File(dir, "broken.epub").outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml")); zip.write("<container/>".toByteArray()); zip.closeEntry()
        }
    }
    @Test fun importsBooksEditsSearchesAndRestoresCovers() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext
        fixtures(app.cacheDir)
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val importer = LocalImporter(app, dao)
        val inserted = mutableListOf<ShelfItem>()
        var completed = false
        try {
            runBlocking {
                assertTrue(importer.importFile(uri("sample.epub")).startsWith("Imported:"))
                assertTrue(importer.importFile(uri("sample.pdf")).startsWith("Imported:"))
                assertTrue(importer.importFile(uri("sample.epub")).startsWith("Already in your library:"))
                assertTrue(importer.importFile(uri("broken.epub")).startsWith("Could not import"))
                File(app.cacheDir, "plain.epub").copyTo(File(app.cacheDir, "broken.epub"), overwrite = true)
                assertTrue(importer.importFile(uri("broken.epub")).startsWith("Imported:"))
                inserted += dao.shelf().first().filter { it.title in listOf("Blossom Stories", "sample", "Quiet Book") }
            }
            assertEquals(3, inserted.size)
            val plain = inserted.first { it.title == "Quiet Book" }
            assertEquals("Unknown author", plain.author)
            assertNull(plain.coverPath)
            val epub = inserted.first { it.title == "Blossom Stories" }
            val pdf = inserted.first { it.format == "PDF" }
            assertEquals("Crimson Author", epub.author)
            assertEquals("A test collection.", epub.description)
            assertTrue(File(app.filesDir, epub.coverPath!!).isFile)
            assertTrue(File(app.filesDir, pdf.coverPath!!).isFile)

            // The direct importer calls above seed the database but do not update MainActivity's
            // transient message state. Recreate a failed source and exercise retry through the
            // actual picker UI, rather than waiting for a banner that those calls cannot create.
            ZipOutputStream(File(app.cacheDir, "broken.epub").outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("META-INF/container.xml"))
                zip.write("<container/>".toByteArray())
                zip.closeEntry()
            }
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(15000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                val pickerFilter = IntentFilter(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addDataType("*/*")
                }
                val failedImportMonitor = instrumentation.addMonitor(
                    pickerFilter,
                    Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri("broken.epub"))),
                    true
                )
                try {
                    compose.onNodeWithText("Import books").performScrollTo().performClick()
                    compose.waitUntil(15000) {
                        compose.onAllNodesWithText("Could not import", substring = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    assertEquals(1, failedImportMonitor.hits)
                } finally { instrumentation.removeMonitor(failedImportMonitor) }

                File(app.cacheDir, "plain.epub").copyTo(File(app.cacheDir, "broken.epub"), overwrite = true)
                val retryMonitor = instrumentation.addMonitor(
                    pickerFilter,
                    Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri("broken.epub"))),
                    true
                )
                try {
                    compose.onNodeWithText("Retry: select files").performScrollTo().performClick()
                    compose.waitUntil(15000) {
                        compose.onAllNodesWithText("Already in your library:", substring = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    assertEquals(1, retryMonitor.hits)
                    compose.onNodeWithText("Dismiss").performScrollTo().performClick()
                } finally { instrumentation.removeMonitor(retryMonitor) }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Blossom Stories"))
                compose.onNodeWithText("Blossom Stories").performScrollTo().performClick()
                compose.waitUntil(10000) {
                    compose.onAllNodesWithTag("book-detail-dialog").fetchSemanticsNodes().isNotEmpty()
                }
                compose.onNodeWithTag("book-detail-dialog").assertIsDisplayed()
                compose.onNodeWithText("Read").assertIsDisplayed()
                compose.onNodeWithText("Close").assertIsDisplayed()
                compose.waitForIdle()
                instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment07-detail.png").close()
                compose.onNodeWithText("Edit details").performScrollTo().performClick()
                compose.onNodeWithTag("edit-title").performTextReplacement("Petal Library")
                compose.onNodeWithTag("edit-author").performTextReplacement("Zeta Author")
                compose.onNodeWithText("Save").performClick()
                try {
                    compose.waitUntil(10000) { compose.onAllNodesWithText("Petal Library").fetchSemanticsNodes().isNotEmpty() }
                } catch (failure: Throwable) {
                    // Fixture-only evidence: avoid dumping the complete UI tree or user data.
                    runCatching { instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment07-edit-failure.png").close() }
                    val saved = runCatching { runBlocking { dao.shelf().first().firstOrNull { it.id == epub.id } } }.getOrNull()
                    val dialogVisible = runCatching { compose.onAllNodesWithText("Edit book details").fetchSemanticsNodes().isNotEmpty() }.getOrNull()
                    val expectedVisible = runCatching { compose.onAllNodesWithText("Petal Library").fetchSemanticsNodes().isNotEmpty() }.getOrNull()
                    throw AssertionError("Edited title not observed; expectedTitleSaved=${saved?.title == "Petal Library"}; editDialogVisible=$dialogVisible; expectedTitleVisible=$expectedVisible", failure)
                }
                try {
                    compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Cover of Petal Library").fetchSemanticsNodes().isNotEmpty() }
                } catch (failure: Throwable) {
                    val saved = runBlocking { dao.shelf().first().firstOrNull { it.id == epub.id } }
                    val coverFile = existingOwnedCover(app.filesDir, saved?.coverPath)
                    val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    if (coverFile != null) android.graphics.BitmapFactory.decodeFile(coverFile.path, bounds)
                    val cards = compose.onAllNodesWithTag("book-card-${epub.id}", useUnmergedTree = true).fetchSemanticsNodes().size
                    val card = runCatching { compose.onNodeWithTag("book-card-${epub.id}", useUnmergedTree = true).printToString().take(2200) }
                        .getOrDefault("<card not composed>")
                    val unmergedCovers = compose.onAllNodesWithContentDescription("Cover of Petal Library", useUnmergedTree = true).fetchSemanticsNodes().size
                    val editDialog = compose.onAllNodesWithText("Edit book details").fetchSemanticsNodes().size
                    throw AssertionError("Edited cover not observed; savedTitle=${saved?.title}; savedCover=${saved?.coverPath}; " +
                        "supported=${isSupportedOwnedCoverPath(saved?.coverPath)}; fileExists=${coverFile != null}; " +
                        "imageBounds=${bounds.outWidth}x${bounds.outHeight}; cards=$cards; unmergedCovers=$unmergedCovers; " +
                        "editDialog=$editDialog; card=$card", failure)
                }
                // The edit dialog closes on the save coroutine's resume, which can land after
                // the shelf has already recomposed with the new title. Wait for the close
                // explicitly so later single-node matches cannot race an open dialog (this was
                // the intermittent "Expected exactly 1 node but found 2" edit/save failure).
                try {
                    compose.waitUntil(10000) {
                        compose.onAllNodesWithText("Edit book details").fetchSemanticsNodes().isEmpty()
                    }
                } catch (failure: Throwable) {
                    // Preserve the strict close assertion, but distinguish a save that is still
                    // running/failed from a dismissed window whose semantics root lingers.
                    val saved = runCatching {
                        runBlocking { dao.shelf().first().firstOrNull { it.id == epub.id } }
                    }.getOrNull()
                    val dialogNodes = runCatching {
                        compose.onAllNodesWithText("Edit book details").fetchSemanticsNodes().size
                    }.getOrNull()
                    val titleNodes = runCatching {
                        compose.onAllNodesWithText("Petal Library").fetchSemanticsNodes().size
                    }.getOrNull()
                    val savingLabels = runCatching {
                        compose.onAllNodesWithText("Saving…").fetchSemanticsNodes().size
                    }.getOrNull()
                    val saveErrors = runCatching {
                        compose.onAllNodesWithText("Could not save details. Please try again.").fetchSemanticsNodes().size
                    }.getOrNull()
                    runCatching {
                        instrumentation.uiAutomation.executeShellCommand(
                            "screencap -p /sdcard/assignment07-edit-failure.png"
                        ).close()
                    }
                    throw AssertionError(
                        "Edit dialog did not close after save; savedTitle=${saved?.title}; " +
                            "editDialogNodes=$dialogNodes; petalTitleNodes=$titleNodes; " +
                            "savingLabels=$savingLabels; saveErrors=$saveErrors",
                        failure
                    )
                }
                compose.waitForIdle()
                instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment07-shelf.png").close()
                compose.onNodeWithTag("shelf-search").performTextInput("Blossom Stories")
                compose.onNodeWithTag("shelf-search").performImeAction()
                compose.waitUntil(10000) { compose.onAllNodesWithText("No books match these filters.").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-search").performTextClearance()
                compose.onNodeWithTag("shelf-search").performTextInput("Petal")
                compose.onNodeWithTag("shelf-search").performImeAction()
                compose.waitUntil(10000) { compose.onAllNodesWithText("Petal Library").fetchSemanticsNodes().isNotEmpty() && compose.onAllNodesWithText("sample").fetchSemanticsNodes().isEmpty() }
                compose.onNodeWithTag("shelf-search").performTextClearance()
                compose.onNodeWithTag("shelf-search").performTextInput("Zeta Author")
                compose.onNodeWithTag("shelf-search").performImeAction()
                try {
                    compose.waitUntil(10000) {
                        compose.onAllNodesWithText("Petal Library").fetchSemanticsNodes().isNotEmpty() &&
                            compose.onAllNodesWithText("sample").fetchSemanticsNodes().isEmpty()
                    }
                } catch (e: Throwable) {
                    throw AssertionError(
                        "Author search did not retain the edited book: count=" +
                            compose.onNodeWithTag("shelf-count").fetchSemanticsNode().config +
                            "; Petal Library=" + compose.onAllNodesWithText("Petal Library").fetchSemanticsNodes().size +
                            "; sample=" + compose.onAllNodesWithText("sample").fetchSemanticsNodes().size,
                        e
                    )
                }
                compose.waitForIdle()
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Petal Library"))
                compose.onNodeWithText("Petal Library").performScrollTo().assertIsDisplayed()
                compose.onAllNodesWithText("sample").assertCountEquals(0)
                compose.onNodeWithTag("shelf-search").performTextClearance()
                scenario.recreate()
                compose.waitUntil(15000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Petal Library"))
                compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Cover of Petal Library").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("Cover of Petal Library").assertExists()
                // Lazy grids expose composed items only; verify each cover in its viewport.
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("sample"))
                compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Cover of sample").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("Cover of sample").assertExists()
                // The controls sit in a horizontally scrollable row that overflows the
                // emulator window, so an injected tap on the toggle can land outside the
                // clipped viewport and never reach the button. Invoke the button's click
                // action directly instead of depending on where it was measured.
                compose.onNodeWithText("List")
                    .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                // In list view the layout toggle is labelled "Shelf" (it switches back to the shelf grid).
                // The label flips on recomposition; wait for it instead of asserting immediately.
                try {
                    compose.waitUntil(10000) { compose.onAllNodesWithText("Shelf").fetchSemanticsNodes().isNotEmpty() }
                } catch (e: Throwable) {
                    val listCount = compose.onAllNodesWithText("List").fetchSemanticsNodes().size
                    val shelfCount = compose.onAllNodesWithText("Shelf").fetchSemanticsNodes().size
                    val allTexts = compose.onAllNodes(hasText("", substring = true), useUnmergedTree = true)
                        .fetchSemanticsNodes().joinToString(" | ") { it.config.toString() }.take(8000)
                    throw AssertionError("Shelf toggle did not appear after List click; List=$listCount Shelf=$shelfCount visible=$allTexts", e)
                }
                compose.onNodeWithText("Shelf").assertExists()
                // Open the chooser and wait for its popup before picking: clicking an option
                // that has not been composed yet silently targets something else.
                fun choose(control: String, option: String) {
                    compose.onNodeWithText(control)
                        .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                    compose.waitUntil(10000) {
                        compose.onAllNodesWithText(option, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
                    }
                    compose.onNodeWithText(option, useUnmergedTree = true).performClick()
                }
                choose("Format: All ▾", "EPUB")
                choose("Sort: Recent ▾", "Title")
                // The controls relabel themselves once a choice applies; confirm that
                // happened before relying on the filtered, sorted shelf.
                fun expectControl(label: String) {
                    try {
                        compose.waitUntil(10000) { compose.onAllNodesWithText(label).fetchSemanticsNodes().isNotEmpty() }
                    } catch (e: Throwable) {
                        val active = listOf("Format: All ▾", "Format: EPUB ▾", "Format: PDF ▾", "Format: MOBI ▾",
                            "Format: Comics ▾", "Format: AUDIO ▾", "Sort: Recent ▾", "Sort: Title ▾",
                            "Sort: Author ▾", "Sort: Progress ▾")
                            .filter { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
                            .joinToString(",")
                        throw AssertionError("Shelf chooser did not apply '$label'; active=$active", e)
                    }
                }
                expectControl("Format: EPUB ▾")
                expectControl("Sort: Title ▾")
                // Both cards need not be composed simultaneously in a lazy list. Compare
                // their scroll positions and viewport offsets after bringing each into view.
                fun assertOrder(first: String, second: String) {
                    fun location(title: String): Pair<Float, Float> {
                        compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText(title))
                        // A lazy row can briefly drop the item while it re-measures, so wait
                        // for the title to be present before reading its position.
                        try {
                            compose.waitUntil(10000) { compose.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty() }
                        } catch (e: Throwable) {
                            // GitHub caps annotations near 4k, so report the active shelf
                            // filters and the grid subtree rather than the whole window.
                            val active = listOf("Format: All ▾", "Format: EPUB ▾", "Format: PDF ▾", "Format: MOBI ▾",
                                "Format: Comics ▾", "Format: AUDIO ▾", "Sort: Recent ▾", "Sort: Title ▾",
                                "Sort: Author ▾", "Sort: Progress ▾")
                                .filter { compose.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty() }
                                .joinToString(",")
                            val grid = runCatching { compose.onNodeWithTag("shelf-grid").printToString().take(1800) }
                                .getOrDefault("<no shelf grid>")
                            throw AssertionError("Shelf never showed '$title'; active=$active grid=$grid", e)
                        }
                        val scroll = compose.onNodeWithTag("shelf-grid").fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.VerticalScrollAxisRange].value()
                        return scroll to compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot.top
                    }
                    val a = location(first); val b = location(second)
                    assertTrue("Expected $first before $second: $a versus $b", a.first < b.first || (a.first == b.first && a.second < b.second))
                }
                assertOrder("Petal Library", "Quiet Book")
                choose("Sort: Title ▾", "Author")
                assertOrder("Quiet Book", "Petal Library")
                choose("Format: EPUB ▾", "PDF")
                compose.waitUntil(10000) { compose.onAllNodesWithText("sample").fetchSemanticsNodes().isNotEmpty() && compose.onAllNodesWithText("Petal Library").fetchSemanticsNodes().isEmpty() }
                choose("Format: PDF ▾", "All")
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Petal Library"))
                compose.onNodeWithText("Petal Library").assertExists()
                compose.onNodeWithText("Shelf").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                compose.onNodeWithText("CRIMSON").performScrollTo().assertIsDisplayed()
                compose.waitForIdle()
                instrumentation.uiAutomation.executeShellCommand("screencap -p /sdcard/assignment07-shelf.png").close()
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasTestTag("book-card-${pdf.id}"))
                compose.onNodeWithTag("book-card-${pdf.id}").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(15000) { compose.onAllNodesWithContentDescription("PDF page 1").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("PDF page 1").assertExists()
                compose.revealPdfHud()
                compose.onNodeWithText("← Library").performClick()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(15000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText("Petal Library"))
                try { compose.waitUntil(10000) { compose.onAllNodesWithContentDescription("Cover of Petal Library").fetchSemanticsNodes().isNotEmpty() } }
                catch (e: Throwable) { throw AssertionError("EPUB cover not visible after relaunch; ${compose.shelfDiagnostics()}", e) }
                compose.onNodeWithContentDescription("Cover of Petal Library").assertExists()
            }
            runBlocking {
                val saved = dao.getBook(epub.id)!!
                assertEquals("Petal Library", saved.title)
                assertEquals("Zeta Author", saved.author)
                assertEquals(epub.coverPath, saved.coverPath)
            }
            completed = true
        } finally {
            // Only remove the rows and private files created by this isolated test.
            if (!completed || InstrumentationRegistry.getArguments().getString("retainFixtureForRestart") != "true") inserted.forEach { book ->
                db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
                File(app.filesDir, "originals/${book.relativePath}").delete()
                book.coverPath?.let { File(app.filesDir, it).delete() }
            }
        }
    }
}
