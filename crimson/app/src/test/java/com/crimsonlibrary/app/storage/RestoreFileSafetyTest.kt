package com.crimsonlibrary.app.storage

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RestoreFileSafetyTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun occupiedDestinationIsNeverTruncatedOrDeleted() {
        val original = temp.newFile("original").apply { writeText("user original") }
        try {
            claimRestoreDestination(original)
            fail("Must refuse an occupied destination")
        } catch (_: IllegalStateException) { }
        assertEquals("user original", original.readText())
    }

    @Test fun publishingDoesNotReplaceAnExistingOriginal() {
        val original = temp.newFile("existing").apply { writeText("existing original") }
        val stage = temp.newFile("stage").apply { writeText("verified cloud content") }
        try {
            publishRestoredFile(stage, original)
            fail("Must not replace an existing original")
        } catch (_: java.nio.file.FileAlreadyExistsException) { }
        assertEquals("existing original", original.readText())
        assertEquals("verified cloud content", stage.readText())
    }

    @Test fun publishCreatesDestinationWithoutAnotherPayloadCopy() {
        val stage = temp.newFile("stage").apply { writeText("verified cloud content") }
        val destination = File(temp.root, "restored")
        publishRestoredFile(stage, destination)
        assertTrue(java.nio.file.Files.isSameFile(stage.toPath(), destination.toPath()))
        assertTrue(stage.delete())
        assertEquals("verified cloud content", destination.readText())
    }

    private fun remote(
        objectId: String = "drive-id",
        objectKey: String = "book-id",
        size: Long = 128L,
        sha: String = "a".repeat(64),
        verified: Boolean = false
    ) = RemoteObject(
        providerId = "google_drive", objectId = objectId, objectKey = objectKey,
        displayName = "Book.epub", mimeType = "application/epub+zip",
        sizeBytes = size, sha256 = sha, verified = verified, createdAtEpochMillis = null
    )

    @Test fun restoreAcceptsOnlyTheDiscoveredVerifiedOriginal() {
        validateDownloadedOriginal(remote(), remote(verified = true))
    }

    @Test fun restoreRejectsChangedChecksumOrSize() {
        val discovered = remote()
        try {
            validateDownloadedOriginal(discovered, remote(sha = "b".repeat(64), verified = true))
            fail("Must reject a changed Drive checksum")
        } catch (_: IllegalArgumentException) { }
        try {
            validateDownloadedOriginal(discovered, remote(size = 129L, verified = true))
            fail("Must reject a changed Drive size")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun restoreRejectsChangedObjectIdentity() {
        try {
            validateDownloadedOriginal(remote(), remote(objectId = "replacement-id", verified = true))
            fail("Must reject a replacement Drive object")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun restoreRejectsUnverifiedDownload() {
        try {
            validateDownloadedOriginal(remote(), remote())
            fail("Must reject an unverified download")
        } catch (_: IllegalArgumentException) { }
    }

}
