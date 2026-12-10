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
import com.crimsonlibrary.app.ListeningPosition
import com.crimsonlibrary.app.AudioTrackPosition
import com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex
import com.crimsonlibrary.app.audiocloud.AudioCloudProgress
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
            assertFalse(dao.markVerifiedOriginalCloudOnlyIfUnchanged(book, file, copy, manifest, root))
            assertTrue(original.isFile)
            val updated = manifest.copy(bookmarks = listOf(ManifestBookmark("mark", 1, "Mark", 2)))
            original.writeText("changed bytes")
            assertFalse(dao.markVerifiedOriginalCloudOnlyIfUnchanged(book, file, copy, updated, root))
            original.writeText("private original")
            dao.insertBook(Book("second", "Second", "Author"))
            assertTrue(dao.linkEditions("book", "second"))
            assertFalse(dao.markVerifiedOriginalCloudOnlyIfUnchanged(book, file, copy, updated, root))
            assertTrue(original.exists())
            val linked = updated.copy(schemaVersion = CloudLibraryManifest.EDITIONS_VERSION, workId = dao.workEditionLink("book")!!.workId)
            assertTrue(dao.markVerifiedOriginalCloudOnlyIfUnchanged(book, file, copy, linked, root))
            assertTrue(original.exists())
            assertEquals(".cloud-only-book", dao.filesForBook("book").single().relativePath)
            assertTrue(original.delete())
            assertEquals(book, dao.getBook("book"))
        } finally { db.close(); root.deleteRecursively() }
    }

    @Test fun audiobookOffloadRequiresLatestListeningCheckpoint() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        val root = File(context.cacheDir, "audio-offload-test-${UUID.randomUUID()}")
        try {
            val original = File(root, "originals/audio.mp3")
            original.parentFile!!.mkdirs(); original.writeText("audio payload")
            val hash = MessageDigest.getInstance("SHA-256").digest(original.readBytes()).joinToString("") { "%02x".format(it) }
            val book = Book("audio-book", "Audio book", "Author", importedAt = 1)
            val file = BookFile("audio-file", "audio-book", "AUDIO", "audio.mp3", original.length(), hash)
            val copy = CloudCopy("audio-book", "google_drive", "audio-remote", "audio-book", "audio.mp3",
                "audio/mpeg", original.length(), hash, true, 1)
            val dao = db.library()
            dao.addCloudImportedBook(book, file, copy)
            val first = ListeningPosition(file.id, 1_000, 10_000, 1f, 2, false, 1, 0)
            assertTrue(dao.saveListeningPosition(first))
            val manifest = CloudLibraryManifest(
                bookId = book.id, originalObjectKey = book.id, originalSha256 = hash,
                originalSizeBytes = original.length(), displayName = "audio.mp3", mimeType = "audio/mpeg",
                format = "AUDIO", title = book.title, author = book.author,
                libraryState = ManifestLibraryState("ACTIVE", 1, null, null),
                readingProgress = ManifestReadingProgress(0, 0, 0, null, "UNREAD", 0, 0),
                listeningProgress = listOf(ManifestListeningProgress(file.id, first.positionMs, first.durationMs,
                    first.speed, first.lastPlayed, first.completed, first.revision, first.trackIndex)),
                updatedAtEpochMillis = 3
            )
            val latest = first.copy(positionMs = 2_000, lastPlayed = 4, revision = 2)
            assertTrue(dao.saveListeningPosition(latest))
            assertFalse(dao.markVerifiedOriginalCloudOnlyIfUnchanged(book, file, copy, manifest, root))
            assertTrue(original.isFile)
            val currentManifest = manifest.copy(listeningProgress = listOf(ManifestListeningProgress(
                file.id, latest.positionMs, latest.durationMs, latest.speed, latest.lastPlayed,
                latest.completed, latest.revision, latest.trackIndex
            )), updatedAtEpochMillis = 5)
            assertTrue(dao.markVerifiedOriginalCloudOnlyIfUnchanged(book, file, copy, currentManifest, root))
            assertTrue(original.exists())
            assertEquals(".cloud-only-audio-book", dao.filesForBook(book.id).single().relativePath)
            assertTrue(original.delete())
        } finally {
            db.close()
            root.deleteRecursively()
        }
    }

    @Test fun groupedAudiobookOffloadRequiresEveryLatestTrackCheckpoint() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        val root = File(context.cacheDir, "bundle-offload-test-${UUID.randomUUID()}")
        try {
            val original = File(root, "originals/story.zip")
            original.parentFile!!.mkdirs(); original.writeText("grouped audiobook archive")
            val hash = MessageDigest.getInstance("SHA-256").digest(original.readBytes()).joinToString("") { "%02x".format(it) }
            val book = Book("bundle-book", "Story", "Author", importedAt = 1)
            val file = BookFile("bundle-file", book.id, "AUDIO_BUNDLE", "story.zip", original.length(), hash)
            val copy = CloudCopy(book.id, "google_drive", "bundle-remote", book.id, "story.zip",
                "application/zip", original.length(), hash, true, 1)
            val dao = db.library()
            dao.addCloudImportedBook(book, file, copy)
            val index = AudioBundleArchiveIndex.Index(hash, original.length(), listOf(
                AudioBundleArchiveIndex.Track(0, "01.mp3", 10, "b".repeat(64)),
                AudioBundleArchiveIndex.Track(1, "02.m4b", 20, "c".repeat(64))
            ))
            dao.insertAudioTrackPosition(AudioTrackPosition(file.id, 0, 100, 1_000, 1f, 10, true, 5))
            dao.insertAudioTrackPosition(AudioTrackPosition(file.id, 1, 250, 1_000, 1.25f, 21, false, 7))
            val active = ListeningPosition(file.id, 250, 1_000, 1.25f, 21, false, 7, 1)
            assertTrue(dao.saveListeningPosition(active))
            suspend fun progress() = dao.audioTrackPositions(file.id).map {
                AudioCloudProgress(it.trackIndex, it.positionMs, it.durationMs, it.speed.toDouble(),
                    it.completed, it.revision, it.lastPlayed)
            }
            val manifest = CloudLibraryManifest(schemaVersion = CloudLibraryManifest.BUNDLE_PROGRESS_VERSION,
                bookId = book.id, originalObjectKey = book.id, originalSha256 = hash,
                originalSizeBytes = original.length(), displayName = "story.zip", mimeType = "application/zip",
                format = "AUDIO_BUNDLE", title = book.title, author = book.author,
                libraryState = ManifestLibraryState("ACTIVE", 1, null, null),
                readingProgress = ManifestReadingProgress(0, 0, 0, null, "UNREAD", 0, 0),
                listeningProgress = listOf(ManifestListeningProgress(file.id, active.positionMs, active.durationMs,
                    active.speed, active.lastPlayed, active.completed, active.revision, active.trackIndex)),
                audioBundleSnapshot = GroupedAudioCloud.mapping(book.id, index, progress()),
                updatedAtEpochMillis = 30)
            assertEquals(1, dao.updateAudioTrackPosition(file.id, 0, 150, 1_000, 1f, 11, true, 6))
            assertFalse(dao.markVerifiedOriginalCloudOnlyIfUnchanged(book, file, copy, manifest, root))
            assertTrue(original.isFile)
            val latestManifest = manifest.copy(audioBundleSnapshot = GroupedAudioCloud.mapping(book.id, index, progress()),
                updatedAtEpochMillis = 31)
            assertTrue(dao.markVerifiedOriginalCloudOnlyIfUnchanged(book, file, copy, latestManifest, root))
            assertTrue(original.exists())
            assertEquals(".cloud-only-bundle-book", dao.filesForBook(book.id).single().relativePath)
            assertTrue(original.delete())
        } finally {
            db.close()
            root.deleteRecursively()
        }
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
