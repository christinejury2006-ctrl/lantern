package com.crimsonlibrary.app

import android.graphics.Bitmap
import android.graphics.Color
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
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class ComicReaderJourneyTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun writePage(file: File, color: Int) {
        val bitmap = Bitmap.createBitmap(240, 360, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("pages/10.png")); bitmap.compress(Bitmap.CompressFormat.PNG, 100, zip); zip.closeEntry()
                zip.putNextEntry(ZipEntry("pages/2.png")); bitmap.eraseColor(Color.rgb(20, 130, 70)); bitmap.compress(Bitmap.CompressFormat.PNG, 100, zip); zip.closeEntry()
                zip.putNextEntry(ZipEntry("pages/1.png")); bitmap.eraseColor(color); bitmap.compress(Bitmap.CompressFormat.PNG, 100, zip); zip.closeEntry()
            }
        } finally { bitmap.recycle() }
    }

    @Test fun importsReadsBookmarksAndRestoresComicPageOffline() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = LibraryDatabase.get(app).library()
        val fixture = File(app.cacheDir, "sample.cbz")
        writePage(fixture, Color.rgb(170, 40, 60))
        val result = runBlocking {
            LocalImporter(app, dao).importFile(Uri.parse("content://com.crimsonlibrary.app.test.fixtures/sample.cbz"))
        }
        assertTrue(result, result.startsWith("Imported:"))
        val book = runBlocking { dao.shelf().first().first { it.format == ComicArchive.CBZ } }
        try {
            assertTrue("Import must retain an independent private archive", fixture.delete())
            assertEquals(ComicArchive.CBZ, book.format)
            assertTrue(book.coverPath?.let { File(app.filesDir, it).isFile } == true)
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.awaitShelfAfterOnboarding()
                compose.waitUntil(20000) { compose.onAllNodesWithTag("shelf-grid").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText(book.title))
                compose.onNodeWithText(book.title).performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("1 / 3").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(20000) { compose.onAllNodesWithContentDescription("Comic page 1").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("Comic page 1").assertExists()
                compose.onNodeWithText("Next").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("2 / 3").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(20000) { compose.onAllNodesWithContentDescription("Comic page 2").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("Comic page 2").assertExists()
                compose.onNodeWithText("Bookmark").performClick()
                compose.waitUntil(10000) { compose.onAllNodesWithText("Bookmark saved").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithText("← Library").performClick()
                compose.waitUntil(20000) { runBlocking { dao.getBook(book.id)?.position == 1 } }
                assertEquals(1, runBlocking { dao.bookmarks(book.id).first().single().position })
                compose.onNodeWithTag("shelf-grid").performScrollToNode(hasText(book.title))
                compose.onNodeWithText(book.title).performScrollTo().performClick()
                compose.waitForBookAction("Read")
                compose.onNodeWithText("Read").performClick()
                compose.waitUntil(20000) { compose.onAllNodesWithText("2 / 3").fetchSemanticsNodes().isNotEmpty() }
                compose.waitUntil(20000) { compose.onAllNodesWithContentDescription("Comic page 2").fetchSemanticsNodes().isNotEmpty() }
                compose.onNodeWithContentDescription("Comic page 2").assertExists()
            }
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(book.id))
            File(app.filesDir, "originals/${book.relativePath}").delete()
            book.coverPath?.let { File(app.filesDir, it).delete() }
            fixture.delete()
        }
    }
}
