package com.crimsonlibrary.app.storage

import android.content.Context
import android.graphics.Bitmap
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crimsonlibrary.app.Book
import com.crimsonlibrary.app.BookFile
import com.crimsonlibrary.app.LibraryDatabase
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudCoverRestorerTest {
    private class FakeProvider(private val bytes: ByteArray, private val remote: RemoteObject) : CloudStorageProvider {
        override val providerId = "google_drive"
        override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject {
            destination.writeBytes(bytes)
            return remote.copy(verified = true)
        }
        override suspend fun upload(localFile: File, objectKey: String, displayName: String, mimeType: String, sha256: String, bookFormat: String?, onProgress: (Long, Long) -> Unit): RemoteObject = error("unexpected upload")
        override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject = error("unexpected verify")
        override suspend fun inspect(objectId: String): RemoteObject? = null
        override suspend fun listObjects(): List<RemoteObject> = emptyList()
        override suspend fun uploadManifest(localFile: File, bookId: String, sha256: String): RemoteObject = error("unexpected upload")
        override suspend fun listManifests(): List<RemoteObject> = emptyList()
        override suspend fun delete(objectId: String) = Unit
        override suspend fun openDownload(objectId: String, sink: OutputStream) = Unit
    }

    @Test fun restoresVerifiedCoverWithoutOverwritingExistingCover() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        var restored: File? = null
        try {
            val bitmap = Bitmap.createBitmap(4, 5, Bitmap.Config.ARGB_8888)
            val bytes = try { ByteArrayOutputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out); out.toByteArray() } } finally { bitmap.recycle() }
            val coverHash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val originalHash = "a".repeat(64)
            val manifest = CloudLibraryManifest(bookId = "book", originalObjectKey = "book", originalSha256 = originalHash,
                originalSizeBytes = 100, displayName = "book.epub", mimeType = "application/epub+zip", format = "EPUB",
                title = "Book", author = "Author", coverObjectKey = "cover:book", coverSha256 = coverHash, updatedAtEpochMillis = 10)
            val cover = RemoteObject("google_drive", "cover-id", "cover:book", "cover.png", "image/png", bytes.size.toLong(), coverHash, false, null, objectType = "cover")
            val dao = db.library()
            dao.add(Book("book", "Book", "Author"), BookFile("file", "book", "EPUB", ".cloud-only-book", 100, originalHash))
            val restorer = CloudCoverRestorer(context, dao, FakeProvider(bytes, cover))
            assertFalse(restorer.restoreMissing(manifest, listOf(cover, cover.copy(objectId = "other"))))
            assertFalse(restorer.restoreMissing(manifest, listOf(cover.copy(sha256 = "b".repeat(64)))))
            assertNull(dao.getBook("book")!!.coverPath)
            assertTrue(restorer.restoreMissing(manifest, listOf(cover)))
            val path = dao.getBook("book")!!.coverPath!!
            restored = File(context.filesDir, path)
            assertArrayEquals(bytes, restored.readBytes())
            assertFalse(restorer.restoreMissing(manifest, listOf(cover)))
            assertEquals(path, dao.getBook("book")!!.coverPath)
        } finally { restored?.delete(); db.close() }
    }
    @Test fun repairsOnlyMissingOwnedCoverPointersWithoutReplacingARealLocalCover() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        var restored: File? = null
        try {
            val bitmap = Bitmap.createBitmap(3, 4, Bitmap.Config.ARGB_8888)
            val bytes = try { ByteArrayOutputStream().use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out); out.toByteArray() } } finally { bitmap.recycle() }
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            val originalHash = "c".repeat(64)
            val manifest = CloudLibraryManifest(bookId = "stale-cover-book", originalObjectKey = "stale-cover-book",
                originalSha256 = originalHash, originalSizeBytes = 100, displayName = "book.epub",
                mimeType = "application/epub+zip", format = "EPUB", title = "Book", author = "Author",
                coverObjectKey = "cover:stale-cover-book", coverSha256 = hash, updatedAtEpochMillis = 10)
            val remote = RemoteObject("google_drive", "cover-id", "cover:stale-cover-book", "cover.png",
                "image/png", bytes.size.toLong(), hash, false, null, objectType = "cover")
            val dao = db.library()
            val brokenCover = File(context.filesDir, "covers/00000000-0000-0000-0000-000000000001.png")
            brokenCover.parentFile?.mkdirs()
            brokenCover.writeText("not an image")
            dao.add(Book("stale-cover-book", "Book", "Author", coverPath = "covers/00000000-0000-0000-0000-000000000001.png"),
                BookFile("stale-cover-file", "stale-cover-book", "EPUB", ".cloud-only-book", 100, originalHash))
            assertTrue(CloudCoverRestorer(context, dao, FakeProvider(bytes, remote)).restoreMissing(manifest, listOf(remote)))
            val updated = dao.getBook("stale-cover-book")!!.coverPath!!
            restored = File(context.filesDir, updated)
            assertTrue(restored!!.isFile)
            assertFalse(updated.endsWith("00000000-0000-0000-0000-000000000001.png"))
            assertFalse("The replaced corrupt cover should be cleaned after the new pointer commits", brokenCover.exists())
        } finally {
            restored?.delete()
            db.close()
        }
    }

}
