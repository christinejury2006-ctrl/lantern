package com.crimsonlibrary.app.storage

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.OutputStream

class GoogleDriveStorageProviderTest {
    @Test
    fun discoveryReturnsOnlyGatewayObjectsWithProviderIdentity() = runTest {
        val gateway = FakeGateway()
        val provider = GoogleDriveStorageProvider(gateway)

        val objects = provider.listObjects()

        assertEquals(1, objects.size)
        assertEquals(GoogleDriveStorageProvider.PROVIDER_ID, objects.single().providerId)
        assertEquals("book-123", objects.single().objectKey)
        // Drive appProperties are discovery hints, not proof that the payload was rehashed.
        assertFalse(objects.single().verified)
        assertTrue(gateway.listCalled)
    }

    @Test
    fun manifestDiscoveryUsesSeparateObjectType() = runTest {
        val gateway = FakeGateway()
        val manifests = GoogleDriveStorageProvider(gateway).listManifests()
        assertEquals(1, manifests.size)
        assertEquals("manifest", manifests.single().objectType)
        assertEquals("manifest:book-123", manifests.single().objectKey)
    }

    @Test
    fun coverDiscoveryUsesSeparateObjectType() = runTest {
        val covers = GoogleDriveStorageProvider(FakeGateway()).listCovers()
        assertEquals(1, covers.size)
        assertEquals("cover", covers.single().objectType)
        assertEquals("cover:book-123", covers.single().objectKey)
    }

    @Test
    fun coverUploadRejectsOversizedImageBeforeDriveTransfer() = runTest {
        val gateway = FakeGateway()
        val cover = File.createTempFile("crimson-cover", ".png").apply {
            outputStream().use { output -> output.write(ByteArray(8 * 1024 * 1024 + 1)) }
        }
        try {
            try {
                GoogleDriveStorageProvider(gateway).uploadCover(cover, "book-123", "a".repeat(64))
                throw AssertionError("Expected oversized cover rejection")
            } catch (_: IllegalArgumentException) {
                assertFalse(gateway.uploadCalled)
            }
        } finally { cover.delete() }
    }

    @Test
    fun remoteVerificationRequiresMatchingCatalogueChecksum() = runTest {
        val gateway = FakeGateway()
        val verified = GoogleDriveStorageProvider(gateway).verifyRemote("drive-object-123", "a".repeat(64))
        assertTrue(verified.verified)
        assertEquals("a".repeat(64), verified.sha256)
    }

    @Test
    fun remoteVerificationRejectsDifferentChecksum() = runTest {
        val gateway = FakeGateway(remoteHash = "b".repeat(64))
        try {
            GoogleDriveStorageProvider(gateway).verifyRemote("drive-object-123", "a".repeat(64))
            throw AssertionError("Expected checksum mismatch to be rejected")
        } catch (_: IllegalStateException) {
            assertTrue(true)
        }
    }

    @Test
    fun manifestUploadRejectsChangedLocalFileBeforeCallingDrive() = runTest {
        val gateway = FakeGateway()
        val local = File.createTempFile("crimson-manifest", ".json").apply { writeText("{\"schemaVersion\":1}") }
        try {
            try {
                GoogleDriveStorageProvider(gateway).uploadManifest(local, "book-123", "a".repeat(64))
                throw AssertionError("Expected checksum mismatch to be rejected")
            } catch (_: IllegalArgumentException) {
                assertFalse(gateway.uploadCalled)
            }
        } finally { local.delete() }
    }

    @Test
    fun coverUploadRejectsChangedLocalImageBeforeCallingDrive() = runTest {
        val gateway = FakeGateway()
        val local = File.createTempFile("crimson-cover", ".png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        try {
            try {
                GoogleDriveStorageProvider(gateway).uploadCover(local, "book-123", "a".repeat(64))
                throw AssertionError("Expected cover checksum mismatch to be rejected")
            } catch (_: IllegalArgumentException) {
                assertFalse(gateway.uploadCalled)
            }
        } finally { local.delete() }
    }


    @Test
    fun queueUploadIdentityMustMatchExpectedQueueAndPayload() {
        val hash = "a".repeat(64)
        val uploaded = RemoteObject(GoogleDriveStorageProvider.PROVIDER_ID, "queue-id", "audio-queue:current",
            "queue.json", "application/json", 128, hash, true, 1, "queue-v1", "audio_queue")
        validateAudioQueueUploadIdentity(uploaded, 128, hash)
        assertTrue(runCatching {
            validateAudioQueueUploadIdentity(uploaded.copy(objectKey = "manifest:book-1"), 128, hash)
        }.isFailure)
        assertTrue(runCatching {
            validateAudioQueueUploadIdentity(uploaded.copy(sizeBytes = 129), 128, hash)
        }.isFailure)
    }

    @Test
    fun queueReadBackMustMatchTheUploadedObjectIdentity() {
        val hash = "a".repeat(64)
        val uploaded = RemoteObject(GoogleDriveStorageProvider.PROVIDER_ID, "queue-id", "audio-queue:current",
            "queue.json", "application/json", 128, hash, true, 1, "queue-v1", "audio_queue")
        validateAudioQueueRemoteVerification(uploaded, uploaded, 128, hash)
        assertTrue(runCatching {
            validateAudioQueueRemoteVerification(uploaded, uploaded.copy(objectId = "different-id"), 128, hash)
        }.isFailure)
        assertTrue(runCatching {
            validateAudioQueueRemoteVerification(uploaded, uploaded.copy(objectType = "manifest"), 128, hash)
        }.isFailure)
    }

    private class FakeGateway(private val remoteHash: String? = null) : GoogleDriveGateway {
        var listCalled = false
        var uploadCalled = false
        override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject =
            RemoteObject("gateway", objectId, "book-123", "A Test Book", "application/epub+zip",
                4096L, remoteHash ?: expectedSha256, true, 1L)

        override suspend fun upload(
            file: File, objectKey: String, displayName: String, mimeType: String,
            expectedSha256: String, bookFormat: String?, onProgress: (Long, Long) -> Unit, objectType: String
        ): RemoteObject { uploadCalled = true; return error("Not used in this test") }

        override suspend fun download(
            objectId: String, destination: File, onProgress: (Long, Long?) -> Unit
        ): RemoteObject = error("Not used in this test")

        override suspend fun inspect(objectId: String): RemoteObject? = null

        override suspend fun listCovers(): List<RemoteObject> = listOf(
            RemoteObject("gateway", "cover-object-123", "cover:book-123", "book-123.cover.png",
                "image/png", 128L, "b".repeat(64), false, 1L, "cover-v1", "cover")
        )

        override suspend fun listManifests(): List<RemoteObject> = listOf(
            RemoteObject("gateway", "manifest-object-123", "manifest:book-123",
                "book-123.crimson.json", "application/json", 512L, "abc123",
                false, 1L, "manifest-v1", "manifest")
        )

        override suspend fun listObjects(): List<RemoteObject> {
            listCalled = true
            return listOf(
                RemoteObject(
                    providerId = "gateway",
                    objectId = "drive-object-123",
                    objectKey = "book-123",
                    displayName = "A Test Book",
                    mimeType = "application/epub+zip",
                    sizeBytes = 4096L,
                    sha256 = "abc123",
                    verified = false,
                    createdAtEpochMillis = 1L
                )
            )
        }

        override suspend fun delete(objectId: String) = Unit
        override suspend fun stream(objectId: String, sink: OutputStream) = Unit
        override suspend fun sha256(file: File): String = "abc123"
    }
}
