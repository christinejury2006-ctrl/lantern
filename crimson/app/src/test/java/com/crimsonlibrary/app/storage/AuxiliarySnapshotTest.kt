package com.crimsonlibrary.app.storage

import org.junit.Assert.assertThrows
import org.junit.Test

class AuxiliarySnapshotTest {
    private fun remote(type: String = "manifest") = RemoteObject(
        providerId = "google_drive", objectId = "object-1", objectKey = "$type:book-1",
        displayName = "metadata", mimeType = "application/json", sizeBytes = 10,
        sha256 = "a".repeat(64), verified = false, createdAtEpochMillis = null, objectType = type
    )

    @Test fun acceptsOnlyTheVerifiedListedSnapshot() {
        val listed = remote()
        validateDownloadedAuxiliary(listed, listed.copy(verified = true), "manifest")
        assertThrows(IllegalArgumentException::class.java) { validateDownloadedAuxiliary(listed, listed, "manifest") }
        assertThrows(IllegalArgumentException::class.java) { validateDownloadedAuxiliary(listed, listed.copy(verified = true, objectId = "different"), "manifest") }
        assertThrows(IllegalArgumentException::class.java) { validateDownloadedAuxiliary(listed, listed.copy(verified = true, sha256 = "b".repeat(64)), "manifest") }
        assertThrows(IllegalArgumentException::class.java) { validateDownloadedAuxiliary(listed, listed.copy(verified = true, sizeBytes = 11), "manifest") }
        assertThrows(IllegalArgumentException::class.java) { validateDownloadedAuxiliary(listed, listed.copy(verified = true), "cover") }
    }
}
