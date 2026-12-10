package com.crimsonlibrary.app.storage

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crimsonlibrary.app.LibraryDatabase
import com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex
import com.crimsonlibrary.app.audiocloud.AudioCloudProgress
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioTrackCloudRestoreTest {
    @Test fun metadataRestoreRemapsAllTracksAndPreservesActiveCheckpoint() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, LibraryDatabase::class.java).build()
        try {
            val hash = "a".repeat(64)
            val index = AudioBundleArchiveIndex.Index(hash, 100, listOf(
                AudioBundleArchiveIndex.Track(0, "01.mp3", 10, "b".repeat(64)),
                AudioBundleArchiveIndex.Track(1, "02.mp3", 20, "c".repeat(64))))
            val states = listOf(AudioCloudProgress(0, 100, 1000, 1.0, true, 5, 10),
                AudioCloudProgress(1, 250, 1000, 1.25, false, 7, 21))
            val manifest = CloudLibraryManifest(schemaVersion = CloudLibraryManifest.BUNDLE_PROGRESS_VERSION,
                bookId = "book", originalObjectKey = "book", originalSha256 = hash, originalSizeBytes = 100,
                displayName = "story.zip", mimeType = "application/zip", format = "AUDIO_BUNDLE", title = "Story", author = "Author",
                audioBundleSnapshot = GroupedAudioCloud.mapping("book", index, states),
                listeningProgress = listOf(ManifestListeningProgress("old-file", 200, 1000, 1.25f, 20, false, 6, 1)), updatedAtEpochMillis = 30)
            val remote = RemoteObject(GoogleDriveStorageProvider.PROVIDER_ID, "remote", "book", "story.zip", "application/zip", 100, hash, true, 30, "AUDIO_BUNDLE")
            assertEquals(1, CloudCatalogueMaterializer(db.library()).materialize(listOf(remote to manifest)).added)
            val file = db.library().audioForBook("book")!!
            val tracks = db.library().audioTrackPositions(file.id)
            assertEquals(listOf(0, 1), tracks.map { it.trackIndex })
            assertEquals(listOf(100L, 250L), tracks.map { it.positionMs })
            assertTrue(tracks[0].completed)
            assertEquals(file.id, tracks[0].fileId)
            assertEquals(250L, db.library().listeningPosition(file.id)!!.positionMs)
            assertEquals(7L, db.library().listeningPosition(file.id)!!.revision)
        } finally { db.close() }
    }
}
