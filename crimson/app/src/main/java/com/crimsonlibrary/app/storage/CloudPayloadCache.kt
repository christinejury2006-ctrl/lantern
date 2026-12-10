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
    cleanupInterruptedCloudPayloads(cacheRoot, StorageMutationGate.mutex)

internal suspend fun cleanupInterruptedCloudPayloads(
    cacheRoot: File,
    mutationGate: CrossProcessStorageMutex
): Int = mutationGate.withLock {
    cloudPayloadResolutionLock.withLock {
        val directory = File(cacheRoot, "cloud-payloads")
        if (!directory.isDirectory) 0 else directory.listFiles().orEmpty()
            .filter { it.isFile && it.name.endsWith(".partial") }
            .count { it.delete() }
    }
}

/** Deletes a cached payload only after any in-flight verification/publication has finished. */
suspend fun discardCloudPayload(cacheRoot: File, bookId: String) {
    cloudPayloadResolutionLock.withLock { discardCloudPayloadUnlocked(cacheRoot, bookId) }
}

private fun cloudPayloadFile(cacheRoot: File, bookId: String, sha256: String? = null): File {
    require(bookId.isNotBlank())
    val root = File(cacheRoot, "cloud-payloads").canonicalFile
    val key = MessageDigest.getInstance("SHA-256")
        .digest(bookId.toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
    val suffix = if (sha256 == null) "" else {
        require(sha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
        "." + sha256.lowercase()
    }
    val cached = File(root, "$key$suffix.payload").canonicalFile
    require(cached.parentFile == root) { "Invalid cloud cache path." }
    return cached
}

/** Offline lookup used by the background audio session; never downloads or deletes. */
internal fun cachedAudioFile(cacheRoot: File, bookId: String, sha256: String, size: Long): File? {
    if (size <= 0) return null
    return listOf(cloudPayloadFile(cacheRoot, bookId, sha256), cloudPayloadFile(cacheRoot, bookId)).firstOrNull { file ->
        if (!file.isFile || file.length() != size) return@firstOrNull false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val bytes = ByteArray(64 * 1024)
            while (true) { val n = input.read(bytes); if (n < 0) break; if (n > 0) digest.update(bytes, 0, n) }
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        hash.equals(sha256, true)
    }
}

private fun discardCloudPayloadUnlocked(cacheRoot: File, bookId: String) {
    val legacy = cloudPayloadFile(cacheRoot, bookId)
    val prefix = legacy.name.removeSuffix(".payload") + "."
    legacy.parentFile.listFiles().orEmpty().filter {
        it.name == legacy.name || (it.name.startsWith(prefix) && it.name.endsWith(".payload"))
    }.forEach { cached ->
        check(cached.delete() || !cached.exists()) { "Could not remove the disposable cloud payload cache." }
    }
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
        // canonical original path. Different digests get different cache paths, so a new
        // revision cannot replace bytes that an existing reader still has open.
        val cached = existingVerifiedUnlocked(bookId, expectedSha256)
        if (cached != null) return@withLock cached
        val root = cacheDirectory()
        root.mkdirs()
        val target = cacheFile(bookId, expectedSha256)
        check(!target.exists()) {
            "A cached payload failed verification and was retained to avoid disrupting an open reader."
        }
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
            throw failure
        }
    }

    /** Returns a reusable cached payload only when it still matches the catalogue checksum. */
    suspend fun existingVerified(bookId: String, expectedSha256: String): File? =
        cloudPayloadResolutionLock.withLock { existingVerifiedUnlocked(bookId, expectedSha256) }

    /** Serialize cache deletion with resolution and verification, not just downloads. */
    suspend fun discard(bookId: String) {
        cloudPayloadResolutionLock.withLock { discardCloudPayloadUnlocked(cacheRoot, bookId) }
    }

    private suspend fun existingVerifiedUnlocked(bookId: String, expectedSha256: String): File? {
        require(bookId.isNotBlank())
        require(expectedSha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
        val candidates = listOf(cacheFile(bookId, expectedSha256), cacheFile(bookId))
        return candidates.firstOrNull { it.isFile && checksum(it).equals(expectedSha256, ignoreCase = true) }
    }

    private fun cacheDirectory() = File(cacheRoot, "cloud-payloads").canonicalFile

    private fun cacheFile(bookId: String, sha256: String? = null): File = cloudPayloadFile(cacheRoot, bookId, sha256)
}
