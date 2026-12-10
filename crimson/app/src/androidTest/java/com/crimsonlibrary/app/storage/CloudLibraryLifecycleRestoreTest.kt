package com.crimsonlibrary.app.storage

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.crimsonlibrary.app.LibraryDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudLibraryLifecycleRestoreTest {
    @Test fun metadataOnlyRestorePreservesArchiveTrashAndImportTimes() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, LibraryDatabase::class.java).build()
        try {
            val dao = db.library()
            val sha = "a".repeat(64)
            val original = RemoteObject(GoogleDriveStorageProvider.PROVIDER_ID, "remote", "book", "book.epub",
                "application/epub+zip", 42, sha, true, 400, "EPUB")
            val manifest = CloudLibraryManifest(
                bookId = "book", originalObjectKey = "book", originalSha256 = sha,
                originalSizeBytes = 42, displayName = "book.epub", mimeType = "application/epub+zip",
                format = "EPUB", title = "Title", author = "Author", libraryState = ManifestLibraryState("TRASHED", 100, 200, 300),
                readingProgress = ManifestReadingProgress(12, 40, 600, "locator", "READING", 250, 3),
                updatedAtEpochMillis = 400
            )
            CloudCatalogueMaterializer(dao).materialize(listOf(original to CloudLibraryManifest.fromJson(manifest.toJson())))
            val book = requireNotNull(dao.getBook("book"))
            assertEquals("TRASHED", book.libraryState)
            assertEquals(100L, book.importedAt)
            assertEquals(200L, book.archivedAt)
            assertEquals(300L, book.trashedAt)
            assertEquals("locator", book.epubLocator)
            assertTrue(dao.shelf().first().isEmpty())
            assertEquals("book", dao.trashShelf().first().single().id)
            assertEquals(1, dao.restoreTrashedBook("book"))
            assertEquals("ARCHIVED", dao.getBook("book")!!.libraryState)
        } finally {
            db.close()
        }
    }
}
