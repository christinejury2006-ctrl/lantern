package com.crimsonlibrary.app.storage

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.crimsonlibrary.app.Book
import com.crimsonlibrary.app.BookFile
import com.crimsonlibrary.app.Bookmark
import com.crimsonlibrary.app.EpubAnnotation
import com.crimsonlibrary.app.LibraryDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudRestoreIdentityCollisionTest {
    @Test fun anotherBooksBookmarkAndAnnotationIdsDoNotEraseEitherRecord() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        try {
            val dao = db.library()
            dao.add(Book("local", "Local", "Author"), BookFile("local-file", "local", "EPUB", "local.epub", 12, "b".repeat(64)))
            dao.addBookmark(Bookmark("bookmark-collision", "local", 1, "local note", 10))
            dao.upsertEpubAnnotation(EpubAnnotation("annotation-collision", "local-file", "{}", "local quote", 1, 1, 10, 10))
            val sha = "a".repeat(64)
            val manifest = CloudLibraryManifest(
                bookId = "cloud", originalObjectKey = "cloud", originalSha256 = sha,
                originalSizeBytes = 42, displayName = "book.epub", mimeType = "application/epub+zip",
                format = "EPUB", title = "Cloud", author = "Author",
                bookmarks = listOf(ManifestBookmark("bookmark-collision", 7, "cloud note", 20, "locator")),
                annotations = listOf(ManifestAnnotation("annotation-collision", "{}", "cloud quote", 1, 1, 20, 20)),
                updatedAtEpochMillis = 30
            )
            val remote = RemoteObject(GoogleDriveStorageProvider.PROVIDER_ID, "remote", "cloud", "book.epub",
                "application/epub+zip", 42, sha, true, 30, "EPUB")
            CloudCatalogueMaterializer(dao).materialize(listOf(remote to manifest))
            assertEquals("local note", dao.bookmarkById("bookmark-collision")!!.label)
            val restoredBookmark = dao.manifestBookmarks("cloud").single()
            assertEquals("cloud note", restoredBookmark.label)
            assertNotEquals("bookmark-collision", restoredBookmark.id)
            assertEquals("local quote", dao.epubAnnotationById("annotation-collision")!!.quote)
            val restored = dao.epubAnnotations(dao.filesForBook("cloud").single().id).single()
            assertEquals("cloud quote", restored.quote)
            assertNotEquals("annotation-collision", restored.id)
        } finally {
            db.close()
        }
    }
}
