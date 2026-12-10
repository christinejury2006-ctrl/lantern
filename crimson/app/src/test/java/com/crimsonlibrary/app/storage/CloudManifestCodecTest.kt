package com.crimsonlibrary.app.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CloudManifestCodecTest {
    private fun manifest() = CloudLibraryManifest(
        bookId = "codec-book", originalObjectKey = "codec-book",
        originalSha256 = "a".repeat(64), originalSizeBytes = 123L,
        displayName = "Codec.txt", mimeType = "text/plain", format = "TXT",
        title = "Codec", author = "Tester", updatedAtEpochMillis = 10L
    )

    @Test fun encodeAndDecodeVerifyPayload() {
        val encoded = CloudManifestCodec.encode(manifest())
        assertEquals(manifest(), CloudManifestCodec.decode(encoded.bytes, encoded.sha256))
    }

    @Test fun alteredPayloadIsRejected() {
        val encoded = CloudManifestCodec.encode(manifest())
        val altered = encoded.bytes.copyOf().also { it[it.lastIndex] = (it.last().toInt() xor 1).toByte() }
        assertThrows(IllegalArgumentException::class.java) {
            CloudManifestCodec.decode(altered, encoded.sha256)
        }
    }

    @Test fun missingChecksumIsRejected() {
        val encoded = CloudManifestCodec.encode(manifest())
        assertThrows(IllegalArgumentException::class.java) {
            CloudManifestCodec.decode(encoded.bytes, "")
        }
    }

    @Test fun oversizedPayloadIsRejectedBeforeParsing() {
        val oversized = ByteArray((CloudManifestCodec.MAX_MANIFEST_BYTES + 1).toInt())
        assertThrows(IllegalArgumentException::class.java) {
            CloudManifestCodec.decode(oversized, "a".repeat(64))
        }
    }
}
