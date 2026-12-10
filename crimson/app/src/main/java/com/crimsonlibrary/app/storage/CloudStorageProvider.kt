package com.crimsonlibrary.app.storage

import java.io.File
import java.io.OutputStream

/**
 * Provider-neutral contract for remote originals.
 *
 * Implementations must not report an upload as complete until the remote object
 * is committed and its integrity metadata is available. Provider credentials
 * must never be stored in Room or included in logs.
 */
interface CloudStorageProvider {
    val providerId: String

    suspend fun upload(
        localFile: File,
        objectKey: String,
        displayName: String,
        mimeType: String,
        sha256: String,
        bookFormat: String? = null,
        onProgress: (bytesSent: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): RemoteObject

    suspend fun download(
        objectId: String,
        destination: File,
        onProgress: (bytesReceived: Long, totalBytes: Long?) -> Unit = { _, _ -> }
    ): RemoteObject

    /** Download exactly the object snapshot that was budgeted, or fail before writing. */
    suspend fun downloadSnapshot(
        expected: RemoteObject,
        destination: File,
        onProgress: (bytesReceived: Long, totalBytes: Long?) -> Unit = { _, _ -> }
    ): RemoteObject = throw UnsupportedOperationException("Snapshot-bounded downloads are not supported by this provider.")

    /** Re-hashes a remote payload without writing a second local copy. */
    suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject

    suspend fun inspect(objectId: String): RemoteObject?

    /** Lists remote originals without downloading their payloads. */
    suspend fun listObjects(): List<RemoteObject>

    /** Uploads a small JSON catalogue manifest as a separate Drive object. */
    suspend fun uploadManifest(
        localFile: File,
        bookId: String,
        sha256: String
    ): RemoteObject

    /** Discovers manifest records without treating them as book payloads. */
    suspend fun listManifests(): List<RemoteObject>

    suspend fun delete(objectId: String)

    suspend fun openDownload(objectId: String, sink: OutputStream)
}

data class RemoteObject(
    val providerId: String,
    val objectId: String,
    val objectKey: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String?,
    val verified: Boolean,
    val createdAtEpochMillis: Long?,
    val bookFormat: String? = null,
    val objectType: String = "original"
)

enum class RemoteCopyState {
    NOT_UPLOADED,
    UPLOADING,
    VERIFYING,
    AVAILABLE,
    DOWNLOAD_REQUIRED,
    DOWNLOAD_IN_PROGRESS,
    UPLOAD_FAILED,
    REMOTE_MISSING
}
