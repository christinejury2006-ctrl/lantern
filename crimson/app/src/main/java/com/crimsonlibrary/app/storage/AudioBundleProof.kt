package com.crimsonlibrary.app.storage

import java.io.File
import java.security.MessageDigest
import java.util.UUID

/** Cache a verified mapping alongside, but never inside, the original audiobook archive. */
internal object AudioBundleProof {
    private const val LIMIT = 2L * 1024 * 1024

    private fun path(cacheDir: File, bookId: String, sha256: String): File {
        require(bookId.isNotBlank() && sha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
        val key = MessageDigest.getInstance("SHA-256").digest(bookId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(File(cacheDir, "audio-proofs"), "$key.${sha256.lowercase()}.json")
    }

    fun verify(cacheDir: File, bookId: String, sha256: String, size: Long, archive: File) {
        val file = path(cacheDir, bookId, sha256)
        require(file.isFile && file.length() in 1L..LIMIT) { "The audiobook track mapping is unavailable; reconnect to Drive." }
        val manifest = CloudLibraryManifest.fromJson(file.readText(Charsets.UTF_8))
        require(manifest.bookId == bookId && manifest.originalObjectKey == bookId &&
            manifest.originalSha256.equals(sha256, true) && manifest.originalSizeBytes == size &&
            manifest.format.equals("AUDIO_BUNDLE", true)) { "The audiobook track mapping does not match the catalogue." }
        GroupedAudioCloud.verifyArchive(manifest, archive)
    }

    fun save(cacheDir: File, manifest: CloudLibraryManifest, archive: File) {
        GroupedAudioCloud.verifyArchive(manifest, archive)
        val data = manifest.toJson().toByteArray(Charsets.UTF_8)
        require(data.size.toLong() in 1L..LIMIT)
        val target = path(cacheDir, manifest.bookId, manifest.originalSha256)
        val dir = target.parentFile!!
        check(dir.isDirectory || dir.mkdirs())
        if (target.exists()) {
            verify(cacheDir, manifest.bookId, manifest.originalSha256, manifest.originalSizeBytes, archive)
            return
        }
        val temp = File(dir, "${UUID.randomUUID()}.partial")
        try {
            temp.outputStream().use { it.write(data); it.fd.sync() }
            publishRestoredFile(temp, target)
        } finally { temp.delete() }
    }
}
