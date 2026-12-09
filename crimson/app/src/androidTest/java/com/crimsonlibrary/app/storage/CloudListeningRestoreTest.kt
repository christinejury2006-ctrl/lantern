package com.crimsonlibrary.app.storage

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.crimsonlibrary.app.LibraryDatabase
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudListeningRestoreTest {
    @Test fun metadataOnlyAudioRestoresListeningStateToTheNewLocalFile() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        try {
            val dao = db.library()
            val sha = "a".repeat(64)
            val manifest = CloudLibraryManifest(
                bookId = "audio-test", originalObjectKey = "audio-test", originalSha256 = sha,
                originalSizeBytes = 42, displayName = "book.mp3", mimeType = "audio/mpeg",
                format = "AUDIO", title = "Book", author = "Author",
                listeningProgress = listOf(ManifestListeningProgress(
                    "old-device-file-id", 1234, 8000, 1.25f, 100, false, 9, trackIndex = 0
                )), updatedAtEpochMillis = 200
            )
            val remote = RemoteObject(GoogleDriveStorageProvider.PROVIDER_ID, "drive-id", "audio-test",
                "book.mp3", "audio/mpeg", 42, sha, true, 200, "AUDIO")
            CloudCatalogueMaterializer(dao).materialize(listOf(remote to CloudLibraryManifest.fromJson(manifest.toJson())))
            val file = dao.filesForBook("audio-test").single()
            val state = requireNotNull(dao.listeningPosition(file.id))
            assertEquals(file.id, state.fileId)
            assertEquals(0, state.trackIndex)
            assertEquals(1234L, state.positionMs)
            assertEquals(1.25f, state.speed, 0f)
            assertEquals(9L, state.revision)
        } finally {
            db.close()
        }
    }
}
