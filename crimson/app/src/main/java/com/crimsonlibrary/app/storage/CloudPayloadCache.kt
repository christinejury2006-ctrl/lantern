package com.crimsonlibrary.app.storage

import java.io.File
import java.util.UUID
import java.security.MessageDigest
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

// All instances share the same on-disk namespace. Serialize resolution so a failed or
// competing download cannot delete another resolver's just-published payload.
private val cloudPayloadResolutionLock = Mutex()

/**
 * Remove abandoned partials only after in-process restore and cache publication finish.
 * Lock ordering must match cloud open: storage gate, then cache-resolution lock.
 */
suspend fun cleanupInterruptedCloudPayloads(cacheRoot: File): Int =
    StorageMutationGate.mutex.withLock {
        cloudPayloadResolutionLock.withLock {
            val directory = File(cacheRoot, "cloud-payloads")
            if (!directory.isDirectory) 0 else directory.listFiles().orEmpty()
                .filter { it.isFile && it.name.endsWith(".partial") }
                .count { it.delete() }
        }
    }

/** Deletes a cached payload only after any in-flight verification/publication has finished. */
suspend fun discardCloudPayload(cacheRoot: File, bookId: String) {
    cloudPayloadResolutionLock.withLock { cloudPayloadFile(cacheRoot, bookId).delete() }
}

private fun cloudPayloadFile(cacheRoot: File, bookId: String): File {
    require(bookId.isNotBlank())
    val root = File(cacheRoot, "cloud-payloads").canonicalFile
    val key = MessageDigest.getInstance("SHA-256")
        .digest(bookId.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    val cached = File(root, "$key.payload").canonicalFile
    require(cached.parentFile == root) { "Invalid cloud cache path." }
    return cached
}

/**
 * Resolves a cloud-only original into an integrity-checked, disposable local cache file.
 * The catalogue's canonical original path is never rewritten and is never deleted here.
 */
class CloudPayloadCache(
    private val cacheRoot: File,
    private val provider: CloudStorageProvider,
    private val checksum: suspend (File) -> String
) {
    suspend fun resolve(
        bookId: String,
        objectId: String,
        expectedSha256: String,
        expectedRemote: RemoteObject? = null
    ): File = cloudPayloadResolutionLock.withLock {
        require(bookId.isNotBlank() && objectId.isNotBlank())
        require(expectedSha256.matches(Regex("(?i)^[a-f0-9]{64}$"))) {
            "A trusted catalogue checksum is required before opening a cloud-only book."
        }
        if (expectedRemote != null) {
            require(expectedRemote.objectId == objectId && expectedRemote.objectKey == bookId &&
                expectedRemote.objectType == "original" && expectedRemote.sha256.equals(expectedSha256, ignoreCase = true)) {
                "The budgeted cloud snapshot does not match this book."
            }
        }
        // This resolver is specifically for cloud-only recovery. Never return the
        // canonical original path: callers own and may delete the returned cache file.
        val cached = existingVerifiedUnlocked(bookId, expectedSha256)
        if (cached != null) return@withLock cached
        val root = cacheDirectory()
        root.mkdirs()
        val target = cacheFile(bookId)
        target.delete()
        val partial = File(root, "${target.name}.${UUID.randomUUID()}.partial")
        try {
            if (expectedRemote != null) provider.downloadSnapshot(expectedRemote, partial)
            else provider.download(objectId, partial)
            require(partial.isFile && checksum(partial).equals(expectedSha256, ignoreCase = true)) {
                "The downloaded book did not match the catalogue checksum."
            }
            check(partial.renameTo(target)) { "Could not commit the verified cloud cache file." }
            target
        } catch (failure: Exception) {
            partial.delete()
            target.delete()
            throw failure
        }
    }

    /** Returns a reusable cached payload only when it still matches the catalogue checksum. */
    suspend fun existingVerified(bookId: String, expectedSha256: String): File? =
        cloudPayloadResolutionLock.withLock { existingVerifiedUnlocked(bookId, expectedSha256) }

    /** Serialize cache deletion with resolution and verification, not just downloads. */
    suspend fun discard(bookId: String) {
        cloudPayloadResolutionLock.withLock { cacheFile(bookId).delete() }
    }

    private suspend fun existingVerifiedUnlocked(bookId: String, expectedSha256: String): File? {
        require(bookId.isNotBlank())
        require(expectedSha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
        val cached = cacheFile(bookId)
        return cached.takeIf { it.isFile && checksum(it).equals(expectedSha256, ignoreCase = true) }
    }

    private fun cacheDirectory() = File(cacheRoot, "cloud-payloads").canonicalFile

    private fun cacheFile(bookId: String): File = cloudPayloadFile(cacheRoot, bookId)
}
