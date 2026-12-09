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

    /** Caller obtains explicit consent to exceed the preferred budget before invoking. */
    suspend fun prepare(queue: PortableAudioQueue, dao: LibraryDao, provider: CloudStorageProvider,
        filesDir: File, cacheDir: File, checksum: suspend (File) -> String) {
        val sources = uniqueSources(queue)
        for (entry in sources) {
            val book = dao.getBook(entry.bookId) ?: error("Discover the cloud library before restoring this queue.")
            val file = dao.audioForBook(book.id) ?: error("A queued audiobook is missing from this library.")
            require(file.format == entry.format && file.bytes == entry.bytes && file.sha256.equals(entry.sha256, true)) {
                "A queued audiobook does not match the backup. The current queue was retained."
            }
            val root = File(filesDir, "originals").canonicalFile
            val original = File(root, file.relativePath).canonicalFile
            require(original.parentFile == root) { "Invalid audiobook path." }
            if (original.isFile) continue // AudioItems checks local size and checksum before queue publication.
            val copy = dao.cloudCopy(book.id) ?: error("A queued audiobook has no verified cloud copy.")
            require(copy.verified && copy.providerId == provider.providerId && copy.objectKey == book.id &&
                copy.sizeBytes == entry.bytes && copy.sha256.equals(entry.sha256, true)) {
                "A queued audiobook's cloud identity does not match the queue backup."
            }
            val cache = CloudPayloadCache(cacheDir, provider, checksum)
            val payload = StorageMutationGate.mutex.withLock {
                val existing = cache.existingVerified(book.id, file.sha256)
                if (existing != null) {
                    require(existing.length() == file.bytes)
                    existing
                } else {
                    val remote = provider.inspect(copy.objectId) ?: error("A queued audiobook is missing from Google Drive.")
                    require(remote.objectType == "original" && remote.objectKey == book.id && remote.sizeBytes == file.bytes &&
                        remote.sha256.equals(file.sha256, true)) { "A queued cloud audiobook no longer matches its saved identity." }
                    val reservation = reserve(filesDir, cacheDir, file.bytes)
                    try { cache.resolve(book.id, copy.objectId, file.sha256, expectedRemote = remote) }
                    finally { reservation.close() }
                }
            }
            if (file.format == "AUDIO_BUNDLE") {
                val valid = withContext(Dispatchers.IO) {
                    runCatching { AudioBundleProof.verify(cacheDir, book.id, file.sha256, file.bytes, payload) }.isSuccess
                }
                if (!valid) {
                    // fetchManifest stages up to 2 MiB while save stages the replacement
                    // proof before publishing it. Both can coexist briefly, so reserve the
                    // combined peak rather than only one manifest's maximum size.
                    val reservation = reserve(filesDir, cacheDir, 4L * 1024 * 1024)
                    try {
                        val remote = provider.inspect(copy.objectId) ?: error("A queued audiobook is missing from Google Drive.")
                        require(remote.objectType == "original" && remote.objectKey == book.id && remote.sizeBytes == file.bytes &&
                            remote.sha256.equals(file.sha256, true)) { "A queued cloud audiobook no longer matches its saved identity." }
                        val manifest = GroupedAudioCloud.fetchManifest(provider, remote, cacheDir)
                        withContext(Dispatchers.IO) { AudioBundleProof.save(cacheDir, manifest, payload) }
                    } finally { reservation.close() }
                }
            }
        }
    }

    private suspend fun reserve(filesDir: File, cacheDir: File, bytes: Long): StorageCoordinator.Reservation = withContext(Dispatchers.IO) {
        val admission = StorageMutationGate.coordinator(filesDir, cacheDir).reserve(bytes, confirmedOverPreferred = true)
        require(admission is StorageCoordinator.Admission.Granted) { "Queue preparation would reach the 1 GiB device protection limit." }
        admission.reservation
    }
}
