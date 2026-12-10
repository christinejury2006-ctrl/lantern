package com.crimsonlibrary.app.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.crimsonlibrary.app.LibraryDatabase
import com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GroupedAudioCloudCatalogueTest {
    @Test fun discoveryKeepsArchiveCloudOnlyAndRemapsCurrentTrackCheckpoint() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val id = UUID.randomUUID().toString()
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
        val index = AudioBundleArchiveIndex.Index(sha, 123, listOf(
            AudioBundleArchiveIndex.Track(0, "1.mp3", 10, "a".repeat(64)),
            AudioBundleArchiveIndex.Track(1, "2.mp3", 20, "b".repeat(64))
        ))
        val manifest = CloudLibraryManifest(schemaVersion = CloudLibraryManifest.BUNDLE_PROGRESS_VERSION, bookId = id,
            originalObjectKey = id, originalSha256 = sha, originalSizeBytes = 123, displayName = "story.zip",
            mimeType = "application/zip", format = "AUDIO_BUNDLE", title = "Story", author = "Author",
            audioBundleSnapshot = GroupedAudioCloud.mapping(id, index, listOf(
                com.crimsonlibrary.app.audiocloud.AudioCloudProgress(0, 5000, 30000, 1.0, true, 11, 1000),
                com.crimsonlibrary.app.audiocloud.AudioCloudProgress(1, 9000, 50000, 1.25, false, 40, 1800)
            )),
            listeningProgress = listOf(ManifestListeningProgress("old-file-id", 12000, 50000, 1.25f, 2000, false, 42, 1)),
            updatedAtEpochMillis = 3000)
        val remote = RemoteObject(GoogleDriveStorageProvider.PROVIDER_ID, "remote-$id", id, "story.zip", "application/zip",
            123, sha, true, 3000, "AUDIO_BUNDLE")
        try {
            assertEquals(1, CloudCatalogueMaterializer(dao).materialize(listOf(remote to manifest)).added)
            val file = dao.audioForBook(id)!!
            assertEquals("AUDIO_BUNDLE", file.format)
            assertFalse(File(app.filesDir, "originals/${file.relativePath}").exists())
            val state = dao.listeningPosition(file.id)!!
            assertEquals(12000L, state.positionMs)
            assertEquals(1, state.trackIndex)
            assertEquals(42L, state.revision)
            val tracks = dao.audioTrackPositions(file.id).associateBy { it.trackIndex }
            assertEquals(setOf(0, 1), tracks.keys)
            assertEquals(5000L, tracks.getValue(0).positionMs)
            assertEquals(11L, tracks.getValue(0).revision)
            // The active checkpoint is newer than the bundle's per-track snapshot.
            assertEquals(12000L, tracks.getValue(1).positionMs)
            assertEquals(42L, tracks.getValue(1).revision)
            assertEquals(false, tracks.getValue(1).completed)
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
        }
    }
}
