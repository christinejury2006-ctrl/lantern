package com.crimsonlibrary.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.MessageDigest
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class LibraryPurgeTest {
    private lateinit var app: Context
    private lateinit var db: LibraryDatabase
    private val created = mutableListOf<File>()

    @Before fun setup() {
        app = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(app, LibraryDatabase::class.java).build()
    }

    @After fun close() {
        created.forEach { it.delete() }
        db.close()
    }

    private fun sha256(file: File) = MessageDigest.getInstance("SHA-256")
        .digest(file.readBytes()).joinToString("") { "%02x".format(it.toInt() and 255) }

    private data class Seeded(val id: String, val original: File, val coverName: String, val cover: File)

    private suspend fun seed(state: String): Seeded {
        val id = UUID.randomUUID().toString()
        val original = File(app.filesDir, "originals/$id.epub").apply {
            parentFile!!.mkdirs()
            writeBytes(ByteArray(48) { it.toByte() })
        }
        val coverName = "covers/${UUID.randomUUID()}.png"
        val cover = File(app.filesDir, coverName).apply {
            parentFile!!.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        created += original
        created += cover
        db.library().add(
            Book(id, "Purge me", "Author", coverPath = coverName, libraryState = state,
                trashedAt = if (state == "TRASHED") System.currentTimeMillis() else null),
            BookFile(UUID.randomUUID().toString(), id, "EPUB", "$id.epub", original.length(), sha256(original))
        )
        return Seeded(id, original, coverName, cover)
    }

    private suspend fun trashedItem(id: String) = db.library().trashShelf().first().single { it.id == id }

    @Test fun purgeRemovesRowOwnedFilesAndCloudBackupFirst() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        dao.saveCloudCopy(
            CloudCopy(seeded.id, "drive", "object-1", "originals/$seeded.id.epub", "book.epub",
                "application/epub+zip", seeded.original.length(), sha256(seeded.original), verified = true)
        )
        val deleted = mutableListOf<String>()
        val result = LibraryPurge.purge(app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir) { deleted += it.objectId }

        // The cloud backup is removed before anything local, then the row and owned files.
        assertEquals(listOf("object-1"), deleted)
        assertEquals(2, result.removedFiles)
        assertEquals(0, result.leftoverFiles)
        assertFalse("Original must be removed", seeded.original.exists())
        assertFalse("Owned cover must be removed", seeded.cover.exists())
        assertEquals(0, dao.countBook(seeded.id))
        assertNull(dao.libraryStateOf(seeded.id))
        assertTrue(dao.filesForBook(seeded.id).isEmpty())
    }

    @Test fun purgeRefusesBooksThatAreNotInTrash() = runBlocking {
        val seeded = seed("ACTIVE")
        val dao = db.library()
        val item = dao.shelf().first().single { it.id == seeded.id }
        val failure = runCatching {
            LibraryPurge.purge(app, dao, item, app.filesDir, app.cacheDir)
        }.exceptionOrNull()

        assertTrue("Expected a purge refusal, got $failure", failure is LibraryPurge.PurgeException)
        assertTrue(seeded.original.exists())
        assertTrue(seeded.cover.exists())
        assertEquals(1, dao.countBook(seeded.id))
    }

    @Test fun failedCloudDeleteLeavesEverythingIntact() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        dao.saveCloudCopy(
            CloudCopy(seeded.id, "drive", "object-2", "originals/$seeded.id.epub", "book.epub",
                "application/epub+zip", seeded.original.length(), sha256(seeded.original), verified = true)
        )
        val failure = runCatching {
            LibraryPurge.purge(app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir) {
                throw IllegalStateException("network down")
            }
        }.exceptionOrNull()

        assertTrue("Expected a purge refusal, got $failure", failure is LibraryPurge.PurgeException)
        assertTrue("Local original must survive a failed cloud delete", seeded.original.exists())
        assertTrue("Owned cover must survive a failed cloud delete", seeded.cover.exists())
        assertEquals(1, dao.countBook(seeded.id))
    }

    @Test fun purgeRefusesWhileTheBookIsOpen() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        val lease = com.crimsonlibrary.app.storage.BookAccess.read(app, seeded.id)
        try {
            assertTrue("Expected a reader lease", lease != null)
            val failure = runCatching {
                LibraryPurge.purge(app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir)
            }.exceptionOrNull()
            assertTrue("Expected a purge refusal, got $failure", failure is LibraryPurge.PurgeException)
            assertTrue(seeded.original.exists())
            assertEquals(1, dao.countBook(seeded.id))
        } finally {
            lease?.close()
        }
    }
}
