package com.crimsonlibrary.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/**
 * Permanent deletion must be fail-safe: remote payloads and the per-book catalogue manifest
 * and the book's metadata objects (manifest, cover) are removed before anything local, and any
 * remote failure aborts with the library intact.
 */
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

    private suspend fun seedCloudCopy(seeded: Seeded, objectId: String) = db.library().saveCloudCopy(
        CloudCopy(seeded.id, "drive", objectId, "originals/${seeded.id}.epub", "book.epub",
            "application/epub+zip", seeded.original.length(), sha256(seeded.original), verified = true)
    )

    @Test fun purgeRemovesCloudPayloadManifestRowAndOwnedFilesInOrder() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        seedCloudCopy(seeded, "object-1")
        val order = mutableListOf<String>()
        val result = LibraryPurge.purge(
            app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
            deleteRemote = { order += "payload:${it.objectId}" },
            deleteAuxiliary = { bookId ->
                assertEquals("The auxiliary cleanup must target this book", seeded.id, bookId)
                order += "manifest+cover"
            }
        )

        // Cloud payload first, then the catalogue manifest, then local removal.
        assertEquals(listOf("payload:object-1", "manifest+cover"), order)
        assertEquals(2, result.removedFiles)
        assertEquals(0, result.leftoverFiles)
        assertFalse("Original must be removed", seeded.original.exists())
        assertFalse("Owned cover must be removed", seeded.cover.exists())
        assertEquals(0, dao.countBook(seeded.id))
        assertNull(dao.libraryStateOf(seeded.id))
        assertTrue(dao.filesForBook(seeded.id).isEmpty())
    }

    @Test fun failedCloudDeleteLeavesEverythingIntact() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        seedCloudCopy(seeded, "object-2")
        var auxiliaryAttempted = false
        val failure = runCatching {
            LibraryPurge.purge(
                app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
                deleteRemote = { throw IllegalStateException("network down") },
                deleteAuxiliary = { auxiliaryAttempted = true }
            )
        }.exceptionOrNull()

        assertTrue("Expected a purge refusal, got $failure", failure is LibraryPurge.PurgeException)
        assertFalse("Metadata objects must not be touched when the payload delete failed", auxiliaryAttempted)
        assertTrue("Local original must survive a failed cloud delete", seeded.original.exists())
        assertTrue("Owned cover must survive a failed cloud delete", seeded.cover.exists())
        assertEquals(1, dao.countBook(seeded.id))
    }

    @Test fun failedMetadataDeleteLeavesEverythingIntact() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        seedCloudCopy(seeded, "object-3")
        val failure = runCatching {
            LibraryPurge.purge(
                app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
                deleteRemote = { },
                deleteAuxiliary = { throw IllegalStateException("metadata delete failed") }
            )
        }.exceptionOrNull()

        assertTrue("Expected a purge refusal, got $failure", failure is LibraryPurge.PurgeException)
        assertTrue(seeded.original.exists())
        assertTrue(seeded.cover.exists())
        assertEquals(1, dao.countBook(seeded.id))
    }

    @Test fun purgeOfALocalOnlyBookNeverTouchesTheCloud() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        var remoteTouched = false
        val result = LibraryPurge.purge(
            app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
            deleteRemote = { remoteTouched = true },
            deleteAuxiliary = { remoteTouched = true }
        )

        assertFalse("A book with no cloud copy must not call the provider", remoteTouched)
        assertEquals(2, result.removedFiles)
        assertEquals(0, dao.countBook(seeded.id))
        assertFalse(seeded.original.exists())
    }

    /**
     * The payload is deleted first, so a later metadata failure leaves a mixed account:
     * the Drive file is gone while the manifest/cover and every local artefact remain.
     * The user must be told that retrying finishes the job, and the retry must complete.
     */
    @Test fun payloadDeletedThenMetadataFailureIsRetryable() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        seedCloudCopy(seeded, "object-4")
        val attempts = mutableListOf<String>()
        val first = runCatching {
            LibraryPurge.purge(
                app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
                deleteRemote = { attempts += "payload" },
                deleteAuxiliary = { attempts += "metadata"; throw IllegalStateException("manifest locked") }
            )
        }.exceptionOrNull()

        val refusal = first as? LibraryPurge.PurgeException
        assertTrue("Expected a purge refusal, got $first", refusal != null)
        assertTrue("A partially completed remote cleanup must be reported as such", refusal!!.remoteCleanupStarted)
        assertTrue(
            "The message must not claim that nothing was removed: ${refusal.message}",
            refusal.message!!.contains("still in Trash") && refusal.message!!.contains("delete it again")
        )
        // Everything local is still there, including the copy record the retry needs.
        assertEquals(1, dao.countBook(seeded.id))
        assertEquals("TRASHED", dao.libraryStateOf(seeded.id))
        assertEquals(1, dao.cloudCopiesForBook(seeded.id).size)
        assertTrue(seeded.original.exists())
        assertTrue(seeded.cover.exists())

        // Retrying re-runs the idempotent payload delete and finishes the purge.
        val second = LibraryPurge.purge(
            app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
            deleteRemote = { attempts += "payload-again" },
            deleteAuxiliary = { attempts += "metadata-again" }
        )
        assertEquals(
            listOf("payload", "metadata", "payload-again", "metadata-again"),
            attempts
        )
        assertEquals(0, second.leftoverFiles)
        assertEquals(0, dao.countBook(seeded.id))
        assertNull(dao.libraryStateOf(seeded.id))
        assertTrue(dao.cloudCopiesForBook(seeded.id).isEmpty())
        assertFalse(seeded.original.exists())
        assertFalse(seeded.cover.exists())
    }

    @Test fun payloadFailureOnlyClaimsTheDeviceIsUnchanged() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        seedCloudCopy(seeded, "object-5")
        val failure = runCatching {
            LibraryPurge.purge(
                app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
                deleteRemote = { throw IllegalStateException("offline") },
                deleteAuxiliary = { throw AssertionError("metadata must not be attempted") }
            )
        }.exceptionOrNull()

        val refusal = failure as? LibraryPurge.PurgeException
        assertTrue("Expected a purge refusal, got $failure", refusal != null)
        assertFalse("No remote deletion was confirmed", refusal!!.remoteCleanupStarted)
        // A DELETE whose response never arrived may still have been applied, so the message
        // must scope its certainty to the device and invite a safe retry.
        assertTrue(refusal.message!!.contains("could not be confirmed deleted"))
        assertTrue(refusal.message!!.contains("Nothing on this device was removed"))
        assertTrue(refusal.message!!.contains("counts as deleted"))
        assertEquals(1, dao.countBook(seeded.id))
        assertTrue(seeded.original.exists())
        assertTrue(seeded.cover.exists())
    }

    /**
     * The ambiguous case: the provider applied the DELETE but the response was lost. The local
     * library must stay untouched and a retry must treat the already-deleted object as done.
     */
    @Test fun deleteAppliedButResponseLostIsRetryable() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        seedCloudCopy(seeded, "object-7")
        var payloadAttempts = 0
        val failure = runCatching {
            LibraryPurge.purge(
                app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
                deleteRemote = {
                    payloadAttempts++
                    // The request reached Drive; the response never came back.
                    throw IOException("connection reset after request")
                }
            )
        }.exceptionOrNull()

        val refusal = failure as? LibraryPurge.PurgeException
        assertTrue("Expected a purge refusal, got $failure", refusal != null)
        assertFalse(refusal!!.remoteCleanupStarted)
        assertEquals(1, payloadAttempts)
        assertEquals(1, dao.countBook(seeded.id))
        assertEquals("TRASHED", dao.libraryStateOf(seeded.id))
        assertEquals(1, dao.cloudCopiesForBook(seeded.id).size)
        assertTrue(seeded.original.exists())
        assertTrue(seeded.cover.exists())

        // The object may already be gone; the retry tolerates that and finishes the purge.
        val second = LibraryPurge.purge(
            app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
            deleteRemote = { },
            deleteAuxiliary = { }
        )
        assertEquals(0, second.leftoverFiles)
        assertEquals(0, dao.countBook(seeded.id))
        assertTrue(dao.cloudCopiesForBook(seeded.id).isEmpty())
        assertFalse(seeded.original.exists())
        assertFalse(seeded.cover.exists())
    }

    @Test fun cancellationDuringPayloadDeletePropagatesAndLeavesTheBookIntact() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        seedCloudCopy(seeded, "object-8")
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.IO) {
            LibraryPurge.purge(
                app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
                deleteRemote = { started.complete(Unit); gate.await() }
            )
        }
        started.await()
        job.cancelAndJoin()

        assertTrue("Cancellation must propagate, not become a purge failure", job.isCancelled)
        assertEquals(1, dao.countBook(seeded.id))
        assertEquals("TRASHED", dao.libraryStateOf(seeded.id))
        assertEquals(1, dao.cloudCopiesForBook(seeded.id).size)
        assertTrue(seeded.original.exists())
        assertTrue(seeded.cover.exists())

        // The cancelled attempt released its exclusive lease, so a retry can still run.
        val second = LibraryPurge.purge(
            app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
            deleteRemote = { },
            deleteAuxiliary = { }
        )
        assertEquals(0, second.leftoverFiles)
        assertEquals(0, dao.countBook(seeded.id))
    }

    @Test fun cancellationDuringMetadataDeletePropagatesAndLeavesTheBookIntact() = runBlocking {
        val seeded = seed("TRASHED")
        val dao = db.library()
        seedCloudCopy(seeded, "object-9")
        val started = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val job = launch(Dispatchers.IO) {
            LibraryPurge.purge(
                app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
                deleteRemote = { },
                deleteAuxiliary = { started.complete(Unit); gate.await() }
            )
        }
        started.await()
        job.cancelAndJoin()

        assertTrue("Cancellation must propagate, not become a purge failure", job.isCancelled)
        assertEquals(1, dao.countBook(seeded.id))
        assertEquals(1, dao.cloudCopiesForBook(seeded.id).size)
        assertTrue(seeded.original.exists())
        assertTrue(seeded.cover.exists())

        val second = LibraryPurge.purge(
            app, dao, trashedItem(seeded.id), app.filesDir, app.cacheDir,
            deleteRemote = { },
            deleteAuxiliary = { }
        )
        assertEquals(0, second.leftoverFiles)
        assertEquals(0, dao.countBook(seeded.id))
        assertFalse(seeded.original.exists())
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
