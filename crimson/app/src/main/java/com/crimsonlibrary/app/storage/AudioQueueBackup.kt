package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.audiocloud.PortableAudioQueue
import com.crimsonlibrary.app.audiocloud.PortableAudioQueueCodec
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Explicit snapshots do not contain local paths, credentials, or book payloads. */
internal object AudioQueueBackup {
    suspend fun upload(provider: GoogleDriveStorageProvider, filesDir: File, cacheDir: File, snapshot: PortableAudioQueue) {
        val bytes = PortableAudioQueueCodec.encode(snapshot).toByteArray(Charsets.UTF_8)
        val file = File(cacheDir, "queue-upload-${UUID.randomUUID()}.json")
        val reservation = reserve(filesDir, cacheDir, bytes.size.toLong())
        try {
            withContext(Dispatchers.IO) { file.outputStream().use { it.write(bytes); it.fd.sync() } }
            val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
            val uploaded = provider.uploadAudioQueue(file, hash)
            val verifiedUpload = provider.uploadAudioQueue(file, hash)
            validateAudioQueueUploadIdentity(verifiedUpload, bytes.size.toLong(), hash)
            val independentlyVerified = provider.verifyRemote(verifiedUpload.objectId, hash)
            validateAudioQueueRemoteVerification(verifiedUpload, independentlyVerified, bytes.size.toLong(), hash)
        } finally { file.delete(); reservation.close() }
    }

    suspend fun download(provider: GoogleDriveStorageProvider, filesDir: File, cacheDir: File): PortableAudioQueue {
        val candidates = provider.listAudioQueues().filter { it.objectKey == "audio-queue:current" && it.objectType == "audio_queue" }
        require(candidates.size == 1) { "A unique queue backup was not found. Your current queue was retained." }
        val expected = candidates.single()
        require(expected.sizeBytes in 1L..PortableAudioQueueCodec.MAX_BYTES.toLong() &&
            expected.sha256?.matches(Regex("(?i)^[a-f0-9]{64}$")) == true) { "Invalid queue backup metadata." }
        val temp = File(cacheDir, "queue-download-${UUID.randomUUID()}.json")
        val reservation = reserve(filesDir, cacheDir, expected.sizeBytes)
        try {
            val actual = provider.download(expected.objectId, temp)
            require(actual.verified && actual.objectId == expected.objectId && actual.objectKey == expected.objectKey &&
                actual.objectType == expected.objectType && actual.sizeBytes == expected.sizeBytes &&
                actual.sha256.equals(expected.sha256, true) && temp.length() == expected.sizeBytes) { "The queue backup changed during download." }
            return withContext(Dispatchers.IO) { PortableAudioQueueCodec.decode(temp.readText(Charsets.UTF_8)) }
        } finally { temp.delete(); reservation.close() }
    }

    private suspend fun reserve(filesDir: File, cacheDir: File, bytes: Long): StorageCoordinator.Reservation = withContext(Dispatchers.IO) {
        val result = StorageMutationGate.coordinator(filesDir, cacheDir).reserve(bytes, confirmedOverPreferred = true)
        require(result is StorageCoordinator.Admission.Granted) { "Queue transfer would reach the 1 GiB storage protection limit." }
        result.reservation
    }
}


/** Keep queue uploads out of the "verified" state unless both upload and read-back agree. */
internal fun validateAudioQueueUploadIdentity(uploaded: RemoteObject, expectedBytes: Long, expectedHash: String) {
    require(uploaded.verified && uploaded.objectType == "audio_queue" &&
        uploaded.objectKey == "audio-queue:current" && uploaded.sizeBytes == expectedBytes &&
        uploaded.sha256.equals(expectedHash, true) && uploaded.objectId.isNotBlank()) {
        "The listening queue upload did not return the expected remote identity."
    }
}

internal fun validateAudioQueueRemoteVerification(uploaded: RemoteObject, verified: RemoteObject,
    expectedBytes: Long, expectedHash: String) {
    require(verified.verified && verified.objectId == uploaded.objectId &&
        verified.objectType == "audio_queue" && verified.objectKey == "audio-queue:current" &&
        verified.sizeBytes == expectedBytes && verified.sha256.equals(expectedHash, true)) {
        "The listening queue could not be independently verified on Drive."
    }
}
