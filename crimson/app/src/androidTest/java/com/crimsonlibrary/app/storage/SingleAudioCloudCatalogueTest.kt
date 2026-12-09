package com.crimsonlibrary.app.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.crimsonlibrary.app.LibraryDatabase
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SingleAudioCloudCatalogueTest {
    @Test fun discoveryRestoresCheckpointToTheNewLocalFileIdentityWithoutDownloadingAudio() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val id = UUID.randomUUID().toString()
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }
        val remote = RemoteObject(GoogleDriveStorageProvider.PROVIDER_ID, "remote-$id", id, "story.m4b", "audio/mp4", 123,
            sha, true, 3000, "AUDIO")
        val manifest = CloudLibraryManifest(bookId = id, originalObjectKey = id, originalSha256 = sha,
            originalSizeBytes = 123, displayName = "story.m4b", mimeType = "audio/mp4", format = "AUDIO",
            title = "Story", author = "Author", listeningProgress = listOf(
                ManifestListeningProgress("original-file-id", 12000, 50000, 1.25f, 2000, false, 42, 0)
            ), updatedAtEpochMillis = 3000)
        try {
            assertEquals(1, CloudCatalogueMaterializer(dao).materialize(listOf(remote to manifest)).added)
            val file = dao.audioForBook(id)!!
            assertNotEquals("original-file-id", file.id)
            assertFalse(File(app.filesDir, "originals/${file.relativePath}").exists())
            val state = dao.listeningPosition(file.id)
            assertNotNull(state)
            assertEquals(12000L, state!!.positionMs)
            assertEquals(0, state.trackIndex)
            assertEquals(42L, state.revision)
            assertEquals(1.25f, state.speed, 0.001f)
            assertEquals(1, CloudCatalogueMaterializer(dao).materialize(listOf(remote to manifest)).alreadyPresent)
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(id))
        }
    }
}
