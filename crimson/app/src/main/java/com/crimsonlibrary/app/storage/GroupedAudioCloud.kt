package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex
import com.crimsonlibrary.app.audiocloud.AudioCloudBundle
import com.crimsonlibrary.app.audiocloud.AudioCloudSnapshot
import com.crimsonlibrary.app.audiocloud.AudioCloudSnapshotCodec
import com.crimsonlibrary.app.audiocloud.AudioCloudTrack
import com.crimsonlibrary.app.audiocloud.AudioCloudProgress
import java.io.File
import java.util.UUID

/** Archive identity and mapping operations; never extracts tracks or deletes an original. */
internal object GroupedAudioCloud {
    fun mapping(bookId: String, index: AudioBundleArchiveIndex.Index, progress: List<AudioCloudProgress> = emptyList()): String = AudioCloudSnapshotCodec.encode(
        AudioCloudSnapshot(listOf(AudioCloudBundle(bookId, bookId, index.archiveSha256, index.archiveSizeBytes,
            index.tracks.map { AudioCloudTrack(it.index, it.entryName, it.sizeBytes, it.sha256) }, progress)), null)
    )

    fun verifyArchive(manifest: CloudLibraryManifest, archive: File) {
        require(manifest.format.equals("AUDIO_BUNDLE", ignoreCase = true)) { "Not a grouped audiobook manifest." }
        val index = AudioBundleArchiveIndex.build(archive, manifest.originalSha256)
        manifest.validateBundleArchive(index)
    }

    /** Fetch a bounded matching manifest again when restoring a metadata-only catalogue entry. */
    suspend fun fetchManifest(provider: CloudStorageProvider, remote: RemoteObject, cacheDir: File): CloudLibraryManifest {
        val candidates = provider.listManifests().filter { it.objectKey == "manifest:${remote.objectKey}" }
        require(candidates.size == 1) { "A unique audiobook manifest is required to restore its track mapping." }
        val candidate = candidates.single()
        require(candidate.objectType == "manifest" && candidate.sizeBytes in 1L..(2L * 1024L * 1024L) &&
            candidate.sha256?.matches(Regex("(?i)^[a-f0-9]{64}$")) == true) { "Invalid audiobook manifest metadata." }
        val temp = File(cacheDir, "bundle-manifest-${UUID.randomUUID()}.json")
        require(!temp.exists())
        try {
            val downloaded = provider.download(candidate.objectId, temp)
            require(downloaded.verified && downloaded.objectId == candidate.objectId && downloaded.objectKey == candidate.objectKey &&
                downloaded.objectType == "manifest" && downloaded.sizeBytes == candidate.sizeBytes &&
                downloaded.sha256.equals(candidate.sha256, true) && temp.length() == candidate.sizeBytes) {
                "The audiobook manifest changed during restore."
            }
            return CloudLibraryManifest.fromJson(temp.readText(Charsets.UTF_8)).validateFor(remote).also {
                require(it.format.equals("AUDIO_BUNDLE", ignoreCase = true)) { "The audiobook manifest has the wrong format." }
            }
        } finally {
            temp.delete()
        }
    }
}
