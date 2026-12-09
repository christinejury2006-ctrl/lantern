package com.crimsonlibrary.app.storage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crimsonlibrary.app.Book
import com.crimsonlibrary.app.BookFile
import com.crimsonlibrary.app.CloudCopy
import com.crimsonlibrary.app.LibraryDatabase
import com.crimsonlibrary.app.audiocloud.PortableAudioQueue
import com.crimsonlibrary.app.audiocloud.PortableQueueTrack
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudQueueSourcesTest {
    private fun sha(file: File) = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Test fun missingCloudSourceIsDownloadedAndVerifiedBeforeQueuePublication() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(app, LibraryDatabase::class.java).build()
        val bookId = UUID.randomUUID().toString(); val source = File(app.cacheDir, "test-audio-$bookId")
        source.writeText("fake-audio-bytes")
        val hash = sha(source)
        val remote = RemoteObject("fake", "remote", bookId, "audio.mp3", "audio/mpeg", source.length(), hash, false, 1, "AUDIO")
        var downloads = 0
        val provider = object : CloudStorageProvider {
            override val providerId = "fake"
            override suspend fun inspect(objectId: String) = remote
            override suspend fun listObjects() = listOf(remote)
            override suspend fun listManifests() = emptyList<RemoteObject>()
            override suspend fun downloadSnapshot(expected: RemoteObject, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject {
                downloads++; source.copyTo(destination); return remote.copy(verified = true)
            }
            override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject = error("Unexpected download")
            override suspend fun upload(localFile: File, objectKey: String, displayName: String, mimeType: String, sha256: String, bookFormat: String?, onProgress: (Long, Long) -> Unit): RemoteObject = error("Unexpected upload")
            override suspend fun uploadManifest(localFile: File, bookId: String, sha256: String): RemoteObject = error("Unexpected upload")
            override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject = error("Unexpected verification")
            override suspend fun delete(objectId: String) = Unit
            override suspend fun openDownload(objectId: String, sink: OutputStream) = Unit
        }
        try {
            val dao = db.library()
            dao.addCloudImportedBook(Book(bookId, "Book", "Author"), BookFile(UUID.randomUUID().toString(), bookId, "AUDIO", ".cloud-only-$bookId", source.length(), hash),
                CloudCopy(bookId, "fake", "remote", bookId, "audio.mp3", "audio/mpeg", source.length(), hash, true, 1))
            val snapshot = PortableAudioQueue(listOf(PortableQueueTrack(bookId, hash, source.length(), "AUDIO", 0)), 0, 10, 1f, 0, false, 1)
            CloudQueueSources.prepare(snapshot, dao, provider, app.filesDir, app.cacheDir) { sha(it) }
            assertEquals(1, downloads)
            assertNotNull(cachedAudioFile(app.cacheDir, bookId, hash, source.length()))
            CloudQueueSources.prepare(snapshot, dao, provider, app.filesDir, app.cacheDir) { sha(it) }
            assertEquals(1, downloads)
            val mismatch = snapshot.copy(tracks = listOf(snapshot.tracks.single().copy(bytes = source.length() + 1)))
            try { CloudQueueSources.prepare(mismatch, dao, provider, app.filesDir, app.cacheDir) { sha(it) }; fail("Expected identity mismatch") }
            catch (_: IllegalArgumentException) { }
            assertEquals(1, downloads)
        } finally {
            discardCloudPayload(app.cacheDir, bookId)
            source.delete(); db.close()
        }
    }
}
