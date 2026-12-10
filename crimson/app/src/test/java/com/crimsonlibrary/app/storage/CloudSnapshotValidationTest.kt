package com.crimsonlibrary.app.storage

import org.junit.Assert.*
import org.junit.Test

class CloudSnapshotValidationTest {
    private val expected = RemoteObject(
        providerId = "google_drive", objectId = "drive-object", objectKey = "book-id",
        displayName = "book.epub", mimeType = "application/epub+zip", sizeBytes = 42,
        sha256 = "a".repeat(64), verified = false, createdAtEpochMillis = null
    )

    @Test fun matchingSnapshotAllowsMetadataWithoutRuntimeVerificationClaim() {
        validateOriginalMetadataSnapshot(expected, expected.copy(sha256 = "A".repeat(64)))
    }

    @Test fun rejectsChangesBeforeDownloading() {
        val changed = listOf(expected.copy(sizeBytes = 43), expected.copy(objectId = "other"),
            expected.copy(objectKey = "other"), expected.copy(sha256 = "b".repeat(64)),
            expected.copy(objectType = "cover"), expected.copy(providerId = "other"))
        changed.forEach { current ->
            try {
                validateOriginalMetadataSnapshot(expected, current)
                fail("A changed snapshot must be rejected")
            } catch (_: IllegalArgumentException) { }
        }
    }

    @Test fun missingSnapshotChecksumIsRejected() {
        try {
            validateOriginalMetadataSnapshot(expected.copy(sha256 = null), expected)
            fail("Expected missing checksum rejection")
        } catch (_: IllegalStateException) { }
    }
}
