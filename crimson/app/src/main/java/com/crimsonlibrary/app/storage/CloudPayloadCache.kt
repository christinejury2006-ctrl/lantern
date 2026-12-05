package com.crimsonlibrary.app.storage

import java.io.File
import java.util.UUID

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
        originalFile: File
    ): File {
        require(bookId.isNotBlank() && objectId.isNotBlank())
        require(expectedSha256.matches(Regex("(?i)^[a-f0-9]{64}$"))) {
            "A trusted catalogue checksum is required before opening a cloud-only book."
        }
        if (originalFile.isFile) {
            require(checksum(originalFile).equals(expectedSha256, ignoreCase = true)) {
                "The local original failed its catalogue checksum. It was not opened."
            }
            return originalFile
        }
        val root = File(cacheRoot, "cloud-payloads").canonicalFile
        root.mkdirs()
        val safeId = bookId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val cached = File(root, "$safeId.payload").canonicalFile
        require(cached.parentFile == root) { "Invalid cloud cache path." }
        if (cached.isFile && checksum(cached).equals(expectedSha256, ignoreCase = true)) return cached
        cached.delete()
        val partial = File(root, "$safeId.${UUID.randomUUID()}.partial")
        try {
            provider.download(objectId, partial)
            require(partial.isFile && checksum(partial).equals(expectedSha256, ignoreCase = true)) {
                "The downloaded book did not match the catalogue checksum."
            }
            check(partial.renameTo(cached)) { "Could not commit the verified cloud cache file." }
            return cached
        } catch (failure: Exception) {
            partial.delete()
            cached.delete()
            throw failure
        }
    }

    fun discard(bookId: String) {
        val safeId = bookId.replace(Regex("[^A-Za-z0-9._-]"), "_")
        File(File(cacheRoot, "cloud-payloads"), "$safeId.payload").delete()
    }
}
