package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex
import com.crimsonlibrary.app.audiocloud.AudioCloudProgress
import org.junit.Assert.*
import org.junit.Test

class AudioTrackCloudManifestTest {
    private val hash = "a".repeat(64)
    private val index = AudioBundleArchiveIndex.Index(hash, 100, listOf(
        AudioBundleArchiveIndex.Track(0, "01.mp3", 10, "b".repeat(64)),
        AudioBundleArchiveIndex.Track(1, "02.mp3", 20, "c".repeat(64))))
    private val progress = listOf(AudioCloudProgress(0, 100, 1000, 1.0, true, 5, 10),
        AudioCloudProgress(1, 200, 1000, 1.25, false, 6, 20))
    private fun manifest() = CloudLibraryManifest(schemaVersion = CloudLibraryManifest.BUNDLE_PROGRESS_VERSION,
        bookId = "book", originalObjectKey = "book", originalSha256 = hash, originalSizeBytes = 100,
        displayName = "story.zip", mimeType = "application/zip", format = "AUDIO_BUNDLE", title = "Story", author = "Author",
        audioBundleSnapshot = GroupedAudioCloud.mapping("book", index, progress),
        listeningProgress = listOf(ManifestListeningProgress("old-file", 200, 1000, 1.25f, 20, false, 6, 1)),
        updatedAtEpochMillis = 30)

    @Test fun versionFiveRoundTripsIndependentTrackStateAndBindsArchive() {
        val parsed = CloudLibraryManifest.fromJson(manifest().toJson())
        assertEquals(progress, parsed.bundleMapping()!!.progress)
        parsed.validateBundleArchive(index)
        assertThrows(IllegalArgumentException::class.java) { parsed.validateBundleArchive(index.copy(archiveSha256 = "f".repeat(64))) }
        assertThrows(IllegalArgumentException::class.java) { manifest().copy(schemaVersion = CloudLibraryManifest.BUNDLE_VERSION) }
    }

    @Test fun rejectsStateForMissingTracksAndInvalidSpeed() {
        assertThrows(IllegalArgumentException::class.java) { GroupedAudioCloud.mapping("book", index, listOf(progress[0].copy(trackIndex = 2))) }
        assertThrows(IllegalArgumentException::class.java) {
            manifest().copy(audioBundleSnapshot = GroupedAudioCloud.mapping("book", index, listOf(progress[0].copy(speed = 9.0))))
        }
    }
}
