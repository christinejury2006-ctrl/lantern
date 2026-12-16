package com.crimsonlibrary.app.storage

import java.io.InputStream
import java.io.OutputStream

/** Per-object transfer limits; these do not reserve or account for all device storage. */
internal object BoundedCloudDownload {
    private const val MIB = 1024L * 1024L

    fun validatedSize(type: String, size: Long): Long {
        val limit = when (type) {
            "manifest", "audio_queue", GoogleDriveStorageProvider.LIBRARY_STATE_TYPE -> 2L * MIB
            "cover" -> 8L * MIB
            "original" -> StorageBudgetPolicy.PROTECTION_THRESHOLD_BYTES - 1L
            else -> error("Unsupported cloud object type: $type")
        }
        require(size in 1L..limit) { "The cloud object has an invalid or excessive size." }
        return size
    }

    /** Refuse extra bytes before writing them; truncated streams also fail. */
    fun copy(input: InputStream, output: OutputStream, expectedSize: Long, progress: (Long) -> Unit = {}): Long {
        require(expectedSize > 0)
        val buffer = ByteArray(64 * 1024)
        var received = 0L
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (count == 0) continue
            check(count.toLong() <= expectedSize - received) { "Cloud payload exceeded its declared size." }
            output.write(buffer, 0, count)
            received += count
            progress(received)
        }
        check(received == expectedSize) { "Cloud payload ended before its declared size." }
        return received
    }
}
