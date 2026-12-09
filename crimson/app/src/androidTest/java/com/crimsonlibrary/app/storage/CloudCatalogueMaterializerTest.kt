package com.crimsonlibrary.app.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.crimsonlibrary.app.Book
import com.crimsonlibrary.app.BookFile
import com.crimsonlibrary.app.LibraryDatabase
import com.crimsonlibrary.app.LocalImporter
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudCatalogueMaterializerTest {
    private fun fixture(bookId: String, sha: String) = CloudLibraryManifest(
        bookId = bookId,
        originalObjectKey = bookId,
        originalSha256 = sha,
        originalSizeBytes = 4096L,
        displayName = "cloud-copy.epub",
        mimeType = "application/epub+zip",
        format = "EPUB",
        title = "A Cloud Book",
        author = "Crimson Test",
        description = "Manifest description",
        series = "Cloud series",
        seriesNumber = 2,
        collections = listOf(ManifestCollection("collection-cloud-test", "Cloud shelf")),
        bookmarks = listOf(ManifestBookmark("bookmark-cloud-test", 17, "Saved passage", 100L, "{\"href\":\"chapter.xhtml\"}")),
        annotations = listOf(ManifestAnnotation(
            id = "annotation-cloud-test",
            locatorJson = "{\"href\":\"chapter.xhtml\"}",
            quote = "A selected passage",
            tintArgb = 0x66ff0000,
            anchorVersion = 1,
            createdAtEpochMillis = 120L,
            updatedAtEpochMillis = 130L
        )),
        readingProgress = ManifestReadingProgress(
            position = 23, progressPercent = 41, epubScrollOffset = 700,
            epubLocator = "{\"href\":\"chapter.xhtml\"}", status = "READING",
            lastOpenedEpochMillis = 140L, revision = 9L
        ),
        updatedAtEpochMillis = 150L
    )

    private fun remote(bookId: String, sha: String) = RemoteObject(
        providerId = GoogleDriveStorageProvider.PROVIDER_ID,
        objectId = "drive-object-$bookId",
        objectKey = bookId,
        displayName = "cloud-copy.epub",
        mimeType = "application/epub+zip",
        sizeBytes = 4096L,
        sha256 = sha,
        verified = true,
        createdAtEpochMillis = 150L,
        bookFormat = "EPUB"
    )

    @Test fun verifiedManifestCreatesMetadataOnlyShelfEntryAndRestoresState() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = LibraryDatabase.get(app).library()
        val bookId = UUID.randomUUID().toString()
        val sha = "a".repeat(64)
        val file = File(app.filesDir, "originals/.cloud-only-$bookId.epub")
        try {
            val result = CloudCatalogueMaterializer(dao).materialize(listOf(remote(bookId, sha) to fixture(bookId, sha)))
            assertEquals(1, result.added)
            assertEquals(0, result.alreadyPresent)
            assertEquals(0, result.duplicatePayloads)

            val book = dao.getBook(bookId)
            assertNotNull(book)
            assertEquals("A Cloud Book", book!!.title)
            assertEquals("READING", book.status)
            assertEquals(41, book.progressPercent)
            assertEquals(23, book.position)
            assertEquals(9L, book.positionRevision)

            val storedFile = dao.filesForBook(bookId).single()
            assertEquals(sha, storedFile.sha256)
            assertTrue("Metadata-only records use the LocalImporter cloud-only sentinel", storedFile.relativePath.startsWith(".cloud-only-"))
            assertFalse("Cloud-only placeholders must not be reported as damaged local originals", bookId in LocalImporter(app, dao).auditFiles())
            assertFalse("Discovery must not download the original payload", file.exists())
            assertEquals("drive-object-$bookId", dao.cloudCopy(bookId)!!.objectId)
            assertEquals(1, dao.epubAnnotations(storedFile.id).size)

            val repeated = CloudCatalogueMaterializer(dao).materialize(listOf(remote(bookId, sha) to fixture(bookId, sha)))
            assertEquals(0, repeated.added)
            assertEquals(1, repeated.alreadyPresent)
            assertEquals(1, dao.filesForBook(bookId).size)
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(bookId))
            file.delete()
        }
    }

    @Test fun editionLinksRestoreForNewBooksButNeverOverrideExistingDecisions() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = LibraryDatabase.get(app).library()
        val first = UUID.randomUUID().toString(); val second = UUID.randomUUID().toString()
        val work = UUID.randomUUID().toString(); val oneHash = "c".repeat(64); val twoHash = "d".repeat(64)
        val one = fixture(first, oneHash).copy(schemaVersion = CloudLibraryManifest.EDITIONS_VERSION, workId = work)
        val two = fixture(second, twoHash).copy(schemaVersion = CloudLibraryManifest.EDITIONS_VERSION, workId = work)
        try {
            val entries = listOf(remote(first, oneHash) to one, remote(second, twoHash) to two)
            assertEquals(2, CloudCatalogueMaterializer(dao).materialize(entries).added)
            assertEquals(work, dao.workEditionLink(first)?.workId)
            assertEquals(work, dao.workEditionLink(second)?.workId)
            assertTrue(dao.unlinkEditions(first, second))
            CloudCatalogueMaterializer(dao).materialize(entries)
            assertEquals(work, dao.workEditionLink(first)?.workId)
            assertNull(dao.workEditionLink(second))
            assertEquals(23, dao.getBook(first)?.position)
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id IN (?, ?)", arrayOf(first, second))
        }
    }

    @Test fun duplicateLocalPayloadIsNotInsertedAsASecondBook() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = LibraryDatabase.get(app).library()
        val localBookId = UUID.randomUUID().toString()
        val cloudBookId = UUID.randomUUID().toString()
        val sha = "b".repeat(64)
        try {
            dao.add(
                Book(localBookId, "Already local", "Crimson Test"),
                BookFile(UUID.randomUUID().toString(), localBookId, "EPUB", "already-local.epub", 4096L, sha)
            )
            val result = CloudCatalogueMaterializer(dao).materialize(listOf(remote(cloudBookId, sha) to fixture(cloudBookId, sha)))
            assertEquals(0, result.added)
            assertEquals(0, result.alreadyPresent)
            assertEquals(1, result.duplicatePayloads)
            assertNull(dao.getBook(cloudBookId))
        } finally {
            LibraryDatabase.get(app).openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id IN (?, ?)", arrayOf(localBookId, cloudBookId))
        }
    }
}
