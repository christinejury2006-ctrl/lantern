package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex
import com.crimsonlibrary.app.audiocloud.AudioCloudBundle
import com.crimsonlibrary.app.audiocloud.AudioCloudSnapshot
import com.crimsonlibrary.app.audiocloud.AudioCloudSnapshotCodec
import com.crimsonlibrary.app.audiocloud.AudioCloudTrack
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class AudioBundleManifestTest {
    private val archiveHash = "a".repeat(64)
    private val tracks = listOf(AudioCloudTrack(0, "part01.mp3", 10, "b".repeat(64)),
        AudioCloudTrack(1, "part02.mp3", 20, "c".repeat(64)))
    private fun snapshot(bundle: AudioCloudBundle = AudioCloudBundle("book-1", "book-1", archiveHash, 100, tracks, emptyList())) =
        AudioCloudSnapshotCodec.encode(AudioCloudSnapshot(listOf(bundle), null))
    private fun manifest() = CloudLibraryManifest(
        schemaVersion = CloudLibraryManifest.BUNDLE_VERSION, bookId = "book-1", originalObjectKey = "book-1",
        originalSha256 = archiveHash, originalSizeBytes = 100, displayName = "book.zip", mimeType = "application/zip",
        format = "AUDIO_BUNDLE", title = "Book", author = "Author", audioBundleSnapshot = snapshot(),
        listeningProgress = listOf(ManifestListeningProgress("file-1", 100, 1000, 1.25f, 200, false, 8, 1)),
        updatedAtEpochMillis = 500
    )
    private fun index() = AudioBundleArchiveIndex.Index(archiveHash, 100,
        tracks.map { AudioBundleArchiveIndex.Track(it.index, it.entryName, it.sizeBytes, it.sha256) })

    @Test fun roundTripsAndValidatesVerifiedArchiveMapping() {
        val original = manifest()
        val decoded = CloudLibraryManifest.fromJson(original.toJson())
        assertEquals(original, decoded)
        decoded.validateBundleArchive(index())
        assertThrows(IllegalArgumentException::class.java) { decoded.validateBundleArchive(index().copy(tracks = index().tracks.reversed())) }
        assertThrows(IllegalArgumentException::class.java) { decoded.validateBundleArchive(index().copy(archiveSha256 = "f".repeat(64))) }
    }

    @Test fun missingOrMismatchedMappingAndInvalidCheckpointsFail() {
        val original = manifest()
        assertThrows(IllegalArgumentException::class.java) { original.copy(audioBundleSnapshot = null) }
        assertThrows(IllegalArgumentException::class.java) { original.copy(schemaVersion = 3) }
        assertThrows(IllegalArgumentException::class.java) { original.copy(originalSha256 = "d".repeat(64)) }
        assertThrows(IllegalArgumentException::class.java) { original.copy(listeningProgress = listOf(original.listeningProgress.single().copy(trackIndex = 2))) }
        val json = JSONObject(original.toJson())
        json.getJSONArray("listeningProgress").getJSONObject(0).put("trackIndex", 4294967296L)
        assertThrows(IllegalArgumentException::class.java) { CloudLibraryManifest.fromJson(json.toString()) }
    }

    @Test fun ordinaryFormatsKeepVersionThreeAndBundleManifestBindsRemote() {
        val ordinary = manifest().copy(format = "PDF", schemaVersion = CloudLibraryManifest.DEFAULT_VERSION,
            audioBundleSnapshot = null, listeningProgress = emptyList())
        assertEquals(3, ordinary.schemaVersion)
        val remote = RemoteObject("google-drive", "id", "book-1", "book.zip", "application/zip", 100, archiveHash, true, 500, "AUDIO_BUNDLE")
        assertEquals(manifest(), manifest().validateFor(remote))
        assertThrows(IllegalArgumentException::class.java) { manifest().validateFor(remote.copy(sha256 = "f".repeat(64))) }
    }
}
