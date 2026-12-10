package com.crimsonlibrary.app.storage

import java.io.File
import java.io.OutputStream

/**
 * Google Drive is Crimson's first remote provider.
 *
 * This adapter deliberately depends on a small gateway rather than Drive SDK
 * classes. The gateway will own OAuth token acquisition and Drive v3 HTTP
 * details; the library, reader and catalogue remain provider-agnostic.
 */
class GoogleDriveStorageProvider(
    private val gateway: GoogleDriveGateway
) : CloudStorageProvider {
    override val providerId: String = PROVIDER_ID

    override suspend fun upload(
        localFile: File,
        objectKey: String,
        displayName: String,
        mimeType: String,
        sha256: String,
        bookFormat: String?,
        onProgress: (bytesSent: Long, totalBytes: Long) -> Unit
    ): RemoteObject {
        require(localFile.isFile) { "The selected local book does not exist." }
        require(localFile.length() > 0L) { "An empty file cannot be uploaded as a book." }
        require(sha256.isNotBlank()) { "A SHA-256 checksum is required before upload." }

        val uploaded = gateway.upload(
            file = localFile,
            objectKey = objectKey,
            displayName = displayName,
            mimeType = mimeType,
            expectedSha256 = sha256,
            bookFormat = bookFormat,
            onProgress = onProgress
        )

        check(uploaded.sizeBytes == localFile.length()) {
            "Google Drive returned a different object size; the upload is not verified."
        }
        check(uploaded.sha256.equals(sha256, ignoreCase = true)) {
            "The uploaded object checksum could not be verified."
        }

        return uploaded.copy(providerId = PROVIDER_ID, verified = true)
    }

    override suspend fun download(
        objectId: String,
        destination: File,
        onProgress: (bytesReceived: Long, totalBytes: Long?) -> Unit
    ): RemoteObject {
        require(objectId.isNotBlank())
        destination.parentFile?.mkdirs()
        try {
            val downloaded = gateway.download(objectId, destination, onProgress)
            check(destination.isFile && destination.length() == downloaded.sizeBytes) {
                "The downloaded file size does not match the remote object."
            }
            val actualSha256 = gateway.sha256(destination)
            check(downloaded.sha256.equals(actualSha256, ignoreCase = true)) {
                "The downloaded file failed its SHA-256 integrity check."
            }
            return downloaded.copy(providerId = PROVIDER_ID, verified = true)
        } catch (failure: Exception) {
            destination.delete()
            throw failure
        }
    }

    override suspend fun downloadSnapshot(
        expected: RemoteObject, destination: File, onProgress: (Long, Long?) -> Unit
    ): RemoteObject {
        require(expected.providerId == PROVIDER_ID && expected.objectType == "original")
        destination.parentFile?.mkdirs()
        try {
            val downloaded = gateway.downloadSnapshot(expected, destination, onProgress)
            check(destination.isFile && destination.length() == expected.sizeBytes) {
                "The downloaded file size does not match the budgeted snapshot."
            }
            val actual = gateway.sha256(destination)
            require(actual.equals(expected.sha256, ignoreCase = true)) { "The cloud payload does not match the saved checksum." }
            val verified = downloaded.copy(providerId = PROVIDER_ID, sha256 = actual, verified = true)
            validateDownloadedOriginal(expected, verified)
            return verified
        } catch (failure: Exception) {
            destination.delete()
            throw failure
        }
    }

    override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject {
        require(expectedSha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
        val verified = gateway.verifyRemote(objectId, expectedSha256)
        check(verified.sha256.equals(expectedSha256, ignoreCase = true)) { "The remote Drive payload failed its catalogue checksum." }
        return verified.copy(providerId = PROVIDER_ID, verified = true)
    }

    override suspend fun inspect(objectId: String): RemoteObject? =
        gateway.inspect(objectId)?.copy(providerId = PROVIDER_ID)

    /** Lists Crimson-owned originals visible to this Drive authorization. */
    override suspend fun listObjects(): List<RemoteObject> =
        gateway.listObjects().map { it.copy(providerId = PROVIDER_ID) }

    override suspend fun uploadManifest(localFile: File, bookId: String, sha256: String): RemoteObject {
        require(bookId.isNotBlank())
        require(localFile.isFile && localFile.length() in 1L..(2L * 1024L * 1024L)) {
            "The manifest is missing or exceeds the 2 MiB metadata limit."
        }
        require(gateway.sha256(localFile).equals(sha256, ignoreCase = true)) { "Manifest changed before upload." }
        val uploaded = gateway.upload(localFile, "manifest:$bookId", "$bookId.crimson.json",
            "application/json", sha256, "manifest-v1", { _, _ -> }, "manifest")
        check(uploaded.objectKey == "manifest:" + bookId && uploaded.objectType == "manifest" &&
            uploaded.sizeBytes == localFile.length() && uploaded.sha256.equals(sha256, true)) {
            "The cloud manifest failed remote identity or integrity verification."
        }
        return uploaded.copy(providerId = PROVIDER_ID, verified = true, objectType = "manifest")
    }

    override suspend fun listManifests(): List<RemoteObject> =
        gateway.listManifests().map { it.copy(providerId = PROVIDER_ID, objectType = "manifest") }

    /** Upload the device-wide library state as a separate, versioned Drive object. */
    suspend fun uploadLibraryState(localFile: File, sha256: String): RemoteObject {
        require(localFile.isFile && localFile.length() in 1L..CloudLibraryState.MAX_BYTES)
        require(gateway.sha256(localFile).equals(sha256, true))
        val uploaded = gateway.upload(localFile, LIBRARY_STATE_KEY, "crimson-library-state.json",
            "application/json", sha256, "library-state-v1", { _, _ -> }, LIBRARY_STATE_TYPE)
        require(uploaded.objectKey == LIBRARY_STATE_KEY && uploaded.objectType == LIBRARY_STATE_TYPE &&
            uploaded.sizeBytes == localFile.length() && uploaded.sha256.equals(sha256, true))
        // Read back the new snapshot before pruning older copies. If verification fails,
        // the previous backup remains available for recovery.
        val verified = gateway.verifyRemote(uploaded.objectId, sha256)
        require(verified.objectId == uploaded.objectId && verified.objectKey == LIBRARY_STATE_KEY &&
            verified.objectType == LIBRARY_STATE_TYPE && verified.sizeBytes == localFile.length() &&
            verified.sha256.equals(sha256, true)) {
            "The global library-state snapshot failed independent remote verification."
        }
        gateway.listLibraryStates().filter {
            it.objectKey == LIBRARY_STATE_KEY && it.objectType == LIBRARY_STATE_TYPE &&
                it.objectId != verified.objectId
        }.forEach { stale -> gateway.delete(stale.objectId) }
        return verified.copy(providerId = PROVIDER_ID, verified = true, objectType = LIBRARY_STATE_TYPE)
    }

    suspend fun listLibraryStates(): List<RemoteObject> =
        gateway.listLibraryStates().map { it.copy(providerId = PROVIDER_ID, objectType = LIBRARY_STATE_TYPE) }

    /** Separate object type keeps queue records out of book-manifest discovery. */
    suspend fun uploadAudioQueue(localFile: File, sha256: String): RemoteObject {
        require(localFile.isFile && localFile.length() in 1L..(2L * 1024 * 1024))
        require(gateway.sha256(localFile).equals(sha256, true))
        val result = gateway.upload(localFile, "audio-queue:current", "crimson-listening-queue.json",
            "application/json", sha256, "queue-v1", { _, _ -> }, "audio_queue")
        require(result.objectKey == "audio-queue:current" && result.objectType == "audio_queue" &&
            result.sizeBytes == localFile.length() && result.sha256.equals(sha256, true))
        return result.copy(providerId = PROVIDER_ID, verified = true)
    }
    suspend fun listAudioQueues(): List<RemoteObject> = gateway.listAudioQueues().map { it.copy(providerId = PROVIDER_ID) }

    suspend fun uploadCover(localFile: File, bookId: String, sha256: String): RemoteObject {
        require(bookId.isNotBlank() && localFile.isFile && localFile.length() in 1L..(8L * 1024L * 1024L)) {
            "The cover is missing or exceeds the 8 MiB cover limit."
        }
        require(gateway.sha256(localFile).equals(sha256, ignoreCase = true)) { "Cover changed before upload." }
        val mime = when (localFile.extension.lowercase()) {
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            else -> "image/jpeg"
        }
        val uploaded = gateway.upload(localFile, "cover:$bookId", "$bookId.cover.${localFile.extension}",
            mime, sha256, "cover-v1", { _, _ -> }, "cover")
        check(uploaded.objectKey == "cover:" + bookId && uploaded.objectType == "cover" &&
            uploaded.sizeBytes == localFile.length() && uploaded.sha256.equals(sha256, true)) {
            "The cover failed remote identity or integrity verification."
        }
        return uploaded.copy(providerId = PROVIDER_ID, verified = true, objectType = "cover")
    }

    suspend fun listCovers(): List<RemoteObject> =
        gateway.listCovers().map { it.copy(providerId = PROVIDER_ID, objectType = "cover") }

    override suspend fun delete(objectId: String) {
        require(objectId.isNotBlank())
        gateway.delete(objectId)
    }

    override suspend fun openDownload(objectId: String, sink: OutputStream) {
        require(objectId.isNotBlank())
        gateway.stream(objectId, sink)
    }

    companion object {
        const val PROVIDER_ID = "google_drive"
        const val LIBRARY_STATE_KEY = "library-state:current"
        const val LIBRARY_STATE_TYPE = "library_state"
    }
}

/**
 * OAuth-aware Drive v3 transport boundary.
 *
 * Implementations must request the least-privilege Drive scope, use resumable
 * uploads for large files, store refresh/access tokens in secure platform
 * storage, and never log bearer tokens or file contents.
 */
interface GoogleDriveGateway {
    suspend fun upload(
        file: File,
        objectKey: String,
        displayName: String,
        mimeType: String,
        expectedSha256: String,
        bookFormat: String?,
        onProgress: (bytesSent: Long, totalBytes: Long) -> Unit,
        objectType: String = "original"
    ): RemoteObject

    suspend fun download(
        objectId: String,
        destination: File,
        onProgress: (bytesReceived: Long, totalBytes: Long?) -> Unit
    ): RemoteObject

    suspend fun downloadSnapshot(
        expected: RemoteObject, destination: File, onProgress: (bytesReceived: Long, totalBytes: Long?) -> Unit
    ): RemoteObject = throw UnsupportedOperationException("Snapshot-bounded Drive downloads are not implemented by this gateway.")

    suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject

    suspend fun inspect(objectId: String): RemoteObject?

    /** Returns every original in the Crimson Drive folder, following all pages. */
    suspend fun listObjects(): List<RemoteObject>

    suspend fun listManifests(): List<RemoteObject> = emptyList()

    suspend fun listLibraryStates(): List<RemoteObject> = emptyList()

    suspend fun listAudioQueues(): List<RemoteObject> = emptyList()

    suspend fun listCovers(): List<RemoteObject> = emptyList()

    suspend fun delete(objectId: String)

    suspend fun stream(objectId: String, sink: OutputStream)

    suspend fun sha256(file: File): String
}
