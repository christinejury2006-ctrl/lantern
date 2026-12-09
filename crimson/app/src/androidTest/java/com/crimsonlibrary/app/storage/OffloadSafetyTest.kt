package com.crimsonlibrary.app.storage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crimsonlibrary.app.Book
import com.crimsonlibrary.app.BookFile
import com.crimsonlibrary.app.Bookmark
import com.crimsonlibrary.app.CloudCopy
import com.crimsonlibrary.app.LibraryDatabase
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OffloadSafetyTest {
    @Test fun changedReadingStateRetainsOriginalAndMatchingSnapshotCanOffload() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        val root = File(context.cacheDir, "offload-test-${UUID.randomUUID()}")
        try {
            val original = File(root, "originals/source.pdf")
            original.parentFile!!.mkdirs(); original.writeText("private original")
            val hash = MessageDigest.getInstance("SHA-256").digest(original.readBytes()).joinToString("") { "%02x".format(it) }
            val book = Book("book", "Book", "Author", importedAt = 1)
            val file = BookFile("file", "book", "PDF", "source.pdf", original.length(), hash)
            val copy = CloudCopy("book", "google_drive", "remote", "book", "book.pdf", "application/pdf", original.length(), hash, true, 1)
            val manifest = CloudLibraryManifest(bookId = "book", originalObjectKey = "book", originalSha256 = hash,
                originalSizeBytes = original.length(), displayName = "book.pdf", mimeType = "application/pdf", format = "PDF",
                title = "Book", author = "Author", libraryState = ManifestLibraryState("ACTIVE", 1, null, null),
                readingProgress = ManifestReadingProgress(0, 0, 0, null, "UNREAD", 0, 0), updatedAtEpochMillis = 1)
            val dao = db.library()
            dao.addCloudImportedBook(book, file, copy)
            dao.addBookmark(Bookmark("mark", "book", 1, "Mark", 2))
            assertFalse(dao.deleteVerifiedOriginalIfUnchanged(book, file, copy, manifest, root))
            assertTrue(original.isFile)
            val updated = manifest.copy(bookmarks = listOf(ManifestBookmark("mark", 1, "Mark", 2)))
            original.writeText("changed bytes")
            assertFalse(dao.deleteVerifiedOriginalIfUnchanged(book, file, copy, updated, root))
            original.writeText("private original")
            dao.insertBook(Book("second", "Second", "Author"))
            assertTrue(dao.linkEditions("book", "second"))
            assertFalse(dao.deleteVerifiedOriginalIfUnchanged(book, file, copy, updated, root))
            assertTrue(original.exists())
            val linked = updated.copy(schemaVersion = CloudLibraryManifest.EDITIONS_VERSION, workId = dao.workEditionLink("book")!!.workId)
            assertTrue(dao.deleteVerifiedOriginalIfUnchanged(book, file, copy, linked, root))
            assertFalse(original.exists())
            assertEquals(".cloud-only-book", dao.filesForBook("book").single().relativePath)
            assertEquals(book, dao.getBook("book"))
        } finally { db.close(); root.deleteRecursively() }
    }

    @Test fun readLeaseExcludesOffloadUntilEveryReadCloses() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val id = "offload-lease-${UUID.randomUUID()}"
        val reader = BookAccess.read(context, id)!!
        val pendingWrite = BookAccess.read(context, id)!!
        assertNull(BookAccess.offload(context, id))
        reader.close()
        assertNull(BookAccess.offload(context, id))
        pendingWrite.close()
        val exclusive = BookAccess.offload(context, id)!!
        assertNull(BookAccess.read(context, id))
        exclusive.close()
        BookAccess.read(context, id)!!.close()
    }
}
