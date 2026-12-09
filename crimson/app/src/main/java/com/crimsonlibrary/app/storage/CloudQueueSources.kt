package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.LibraryDao
import com.crimsonlibrary.app.audiocloud.PortableAudioQueue
import com.crimsonlibrary.app.audiocloud.PortableQueueTrack
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Prepares missing, verified cloud audiobook bytes before a queue is changed. */
internal object CloudQueueSources {
    private data class Source(
        val bookId: String,
        val format: String,
        val bytes: Long,
        val sha256: String,
        val localOriginal: Boolean,
        val cache: CloudPayloadCache,
        val cloudObjectId: String?,
        val remote: RemoteObject?
    )

    internal fun uniqueSources(queue: PortableAudioQueue): List<PortableQueueTrack> {
        val groups = queue.tracks.groupBy { it.bookId }
        return groups.values.map { group ->
            val first = group.first()
            require(group.all { it.format == first.format && it.bytes == first.bytes && it.sha256.equals(first.sha256, true) }) {
                "The backup contains conflicting identities for an audiobook."
            }
            first
        }
    }

    /**
     * Caller obtains explicit consent to exceed the preferred budget before invoking.
     * Validate every catalogue/cloud identity before downloading the first source. This
     * prevents a later missing or conflicting queue entry from causing avoidable partial
     * cache population. Complete verified payloads remain reusable if a later I/O step fails.
     */
    suspend fun prepare(queue: PortableAudioQueue, dao: LibraryDao, provider: CloudStorageProvider,
        filesDir: File, cacheDir: File, checksum: suspend (File) -> String) {
        val cache = CloudPayloadCache(cacheDir, provider, checksum)
        val root = File(filesDir, "originals").canonicalFile

        val prepared = uniqueSources(queue).map { entry ->
            val book = dao.getBook(entry.bookId)
                ?: error("Discover the cloud library before restoring this queue.")
            val file = dao.audioForBook(book.id)
                ?: error("A queued audiobook is missing from this library.")
            require(file.format == entry.format && file.bytes == entry.bytes &&
                file.sha256.equals(entry.sha256, true)) {
                "A queued audiobook does not match the backup. The current queue was retained."
            }
            val original = File(root, file.relativePath).canonicalFile
            require(original.parentFile == root) { "Invalid audiobook path." }
            if (original.isFile) {
                // A local file is not trusted merely because its path exists. Verify it in
                // preflight so an invalid later local entry cannot be discovered only after
                // earlier cloud-only queue entries have already been downloaded.
                require(original.length() == file.bytes && checksum(original).equals(file.sha256, true)) {
                    "A queued local audiobook failed verification; the current queue was retained."
                }
                Source(book.id, file.format, file.bytes, file.sha256, true, cache, null, null)
            } else {
                val copy = dao.cloudCopy(book.id)
                    ?: error("A queued audiobook has no verified cloud copy.")
                require(copy.verified && copy.providerId == provider.providerId &&
                    copy.objectKey == book.id && copy.sizeBytes == entry.bytes &&
                    copy.sha256.equals(entry.sha256, true)) {
                    "A queued audiobook's cloud identity does not match the queue backup."
                }
                val existing = cache.existingVerified(book.id, file.sha256)
                    ?.also { require(it.length() == file.bytes) { "Cached audiobook size does not match the catalogue." } }
                val remote = if (existing == null) {
                    provider.inspect(copy.objectId)
                        ?: error("A queued audiobook is missing from Google Drive.")
                } else null
                if (remote != null) {
                    require(remote.objectType == "original" && remote.objectId == copy.objectId &&
                        remote.objectKey == book.id && remote.sizeBytes == file.bytes &&
                        remote.sha256.equals(file.sha256, true)) {
                        "A queued cloud audiobook no longer matches its saved identity."
                    }
                }
                Source(book.id, file.format, file.bytes, file.sha256, false, cache, copy.objectId, remote)
            }
        }

        for (source in prepared) {
            if (source.localOriginal) continue
            val payload = StorageMutationGate.mutex.withLock {
                val existing = source.cache.existingVerified(source.bookId, source.sha256)
                if (existing != null) {
                    require(existing.length() == source.bytes) { "Cached audiobook size does not match the catalogue." }
                    existing
                } else {
                    val remote = requireNotNull(source.remote) {
                        "The cloud audiobook changed during queue preparation. Try again."
                    }
                    val reservation = reserve(filesDir, cacheDir, source.bytes)
                    try {
                        source.cache.resolve(source.bookId, remote.objectId, source.sha256, expectedRemote = remote)
                    } finally { reservation.close() }
                }
            }
            if (source.format == "AUDIO_BUNDLE") {
                val valid = withContext(Dispatchers.IO) {
                    runCatching {
                        AudioBundleProof.verify(cacheDir, source.bookId, source.sha256, source.bytes, payload)
                    }.isSuccess
                }
                if (!valid) {
                    // fetchManifest stages up to 2 MiB while save stages the replacement
                    // proof before publishing it. Both can coexist briefly, so reserve the
                    // combined peak rather than only one manifest's maximum size.
                    val reservation = reserve(filesDir, cacheDir, 4L * 1024 * 1024)
                    try {
                        val remote = source.remote ?: provider.inspect(requireNotNull(source.cloudObjectId))
                            ?: error("A queued audiobook is missing from Google Drive.")
                        require(remote.objectId == source.cloudObjectId && remote.objectType == "original" && remote.objectKey == source.bookId &&
                            remote.sizeBytes == source.bytes && remote.sha256.equals(source.sha256, true)) {
                            "A queued cloud audiobook no longer matches its saved identity."
                        }
                        val manifest = GroupedAudioCloud.fetchManifest(provider, remote, cacheDir)
                        withContext(Dispatchers.IO) { AudioBundleProof.save(cacheDir, manifest, payload) }
                    } finally { reservation.close() }
                }
            }
        }
    }

    private suspend fun reserve(filesDir: File, cacheDir: File, bytes: Long): StorageCoordinator.Reservation =
        withContext(Dispatchers.IO) {
            val admission = StorageMutationGate.coordinator(filesDir, cacheDir)
                .reserve(bytes, confirmedOverPreferred = true)
            require(admission is StorageCoordinator.Admission.Granted) {
                "Queue preparation would reach the 1 GiB device protection limit."
            }
            admission.reservation
        }
}
