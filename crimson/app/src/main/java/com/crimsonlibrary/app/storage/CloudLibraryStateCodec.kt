package com.crimsonlibrary.app.storage

import java.security.MessageDigest

/** Bounded integrity envelope for the device-wide library-state object. */
object CloudLibraryStateCodec {
    data class Encoded(val bytes: ByteArray, val sha256: String)

    fun encode(state: CloudLibraryState): Encoded {
        val bytes = state.toJson().toByteArray(Charsets.UTF_8)
        require(bytes.isNotEmpty() && bytes.size.toLong() <= CloudLibraryState.MAX_BYTES) {
            "Global library state exceeds the 2 MiB metadata limit."
        }
        return Encoded(bytes, sha256(bytes))
    }

    fun decode(bytes: ByteArray, expectedSha256: String): CloudLibraryState {
        require(bytes.isNotEmpty() && bytes.size.toLong() <= CloudLibraryState.MAX_BYTES)
        require(expectedSha256.matches(Regex("(?i)^[a-f0-9]{64}$")))
        require(sha256(bytes).equals(expectedSha256, true)) {
            "Global library state failed its SHA-256 integrity check."
        }
        return CloudLibraryState.fromJson(bytes.toString(Charsets.UTF_8))
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
