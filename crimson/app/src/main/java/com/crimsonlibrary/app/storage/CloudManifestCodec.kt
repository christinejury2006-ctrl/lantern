package com.crimsonlibrary.app.storage

import java.security.MessageDigest

/**
 * Bounds and validates companion-manifest payloads before catalogue data is trusted.
 * The transport must still verify the Drive object's bytes against its own metadata.
 */
object CloudManifestCodec {
    const val MAX_MANIFEST_BYTES = 2L * 1024L * 1024L

    data class Encoded(val bytes: ByteArray, val sha256: String)

    fun encode(manifest: CloudLibraryManifest): Encoded {
        val bytes = manifest.toJson().toByteArray(Charsets.UTF_8)
        require(bytes.isNotEmpty() && bytes.size.toLong() <= MAX_MANIFEST_BYTES) {
            "The Crimson cloud manifest exceeds the 2 MiB safety limit."
        }
        return Encoded(bytes, sha256(bytes))
    }

    fun decode(bytes: ByteArray, expectedSha256: String): CloudLibraryManifest {
        require(bytes.isNotEmpty()) { "The cloud manifest is empty." }
        require(bytes.size.toLong() <= MAX_MANIFEST_BYTES) {
            "The cloud manifest exceeds the 2 MiB safety limit."
        }
        require(expectedSha256.matches(Regex("(?i)^[a-f0-9]{64}$"))) {
            "The cloud manifest checksum is missing or invalid."
        }
        val actual = sha256(bytes)
        require(actual.equals(expectedSha256, ignoreCase = true)) {
            "The cloud manifest failed its SHA-256 integrity check."
        }
        return CloudLibraryManifest.fromJson(bytes.toString(Charsets.UTF_8))
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
