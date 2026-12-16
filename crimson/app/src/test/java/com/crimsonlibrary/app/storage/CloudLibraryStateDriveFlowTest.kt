package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.LibraryCollection
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest

class CloudLibraryStateDriveFlowTest {
    @Test fun listedLibraryStateDownloadsWithinItsBoundAndPassesIntegrityValidation() = runTest {
        val state = CloudLibraryState(
            collections = listOf(LibraryCollection("collection-1", "Favorites")),
            recommendationGenreIds = listOf("fantasy"),
            updatedAtEpochMillis = 1234L
        )
        val encoded = CloudLibraryStateCodec.encode(state)
        val remote = stateObject("state-1", encoded.bytes, encoded.sha256)
        val gateway = StateGateway(encoded.bytes, remote)
        val provider = GoogleDriveStorageProvider(gateway)
        val listed = provider.listLibraryStates().single()
        val destination = File.createTempFile("crimson-state-download", ".json")

        try {
            assertEquals(GoogleDriveStorageProvider.LIBRARY_STATE_TYPE, listed.objectType)
            val downloaded = provider.download(listed.objectId, destination)
            validateDownloadedAuxiliary(listed, downloaded, GoogleDriveStorageProvider.LIBRARY_STATE_TYPE)
            assertEquals(state, CloudLibraryStateCodec.decode(destination.readBytes(), encoded.sha256))
        } finally {
            destination.delete()
        }
    }

    @Test fun uploadingAStateSnapshotNeverDeletesEarlierDriveSnapshots() = runTest {
        val encoded = CloudLibraryStateCodec.encode(CloudLibraryState(updatedAtEpochMillis = 2000L))
        val uploaded = stateObject("state-new", encoded.bytes, encoded.sha256, createdAt = 2000L)
        val older = stateObject("state-old", byteArrayOf(1), "b".repeat(64), createdAt = 1000L)
        val gateway = StateGateway(encoded.bytes, uploaded, listOf(older, uploaded))
        val provider = GoogleDriveStorageProvider(gateway)
        val source = File.createTempFile("crimson-state-upload", ".json").apply {
            writeBytes(encoded.bytes)
        }

        try {
            val result = provider.uploadLibraryState(source, encoded.sha256)
            assertEquals("state-new", result.objectId)
            assertTrue(result.verified)
            assertTrue("Existing Drive snapshots must remain untouched.", gateway.deletedObjectIds.isEmpty())
        } finally {
            source.delete()
        }
    }

    @Test fun genericReplacementCleanupRetainsVersionedLibraryState() {
        assertFalse(shouldDeletePreviousDriveCopy(GoogleDriveStorageProvider.LIBRARY_STATE_TYPE))
        assertTrue(shouldDeletePreviousDriveCopy("original"))
    }

    @Test fun backupDeduplicationUsesNewestSnapshotNotAnOlderMatchingCopy() {
        val oldLocalMatch = stateObject("state-old", byteArrayOf(1), "a".repeat(64), createdAt = 1000L)
        val currentDriveHead = stateObject("state-head", byteArrayOf(2), "b".repeat(64), createdAt = 2000L)

        assertEquals("state-head", reusableLatestLibraryStateSnapshot(listOf(oldLocalMatch, currentDriveHead))?.objectId)
    }

    @Test fun conflictingNewestSnapshotsAreNotTreatedAsAReusableHead() {
        val first = stateObject("state-a", byteArrayOf(1), "a".repeat(64), createdAt = 2000L)
        val second = stateObject("state-b", byteArrayOf(2), "b".repeat(64), createdAt = 2000L)

        assertNull(reusableLatestLibraryStateSnapshot(listOf(first, second)))
    }

    @Test fun identicalNewestSnapshotsCanBeReusedWithoutCreatingRedundantCopies() {
        val first = stateObject("state-a", byteArrayOf(1), "a".repeat(64), createdAt = 2000L)
        val second = stateObject("state-b", byteArrayOf(1), "a".repeat(64), createdAt = 2000L)

        assertEquals("state-a", reusableLatestLibraryStateSnapshot(listOf(first, second))?.objectId)
    }

    private fun stateObject(
        id: String,
        bytes: ByteArray,
        sha256: String,
        createdAt: Long = 1000L
    ) = RemoteObject(
        providerId = "gateway",
        objectId = id,
        objectKey = GoogleDriveStorageProvider.LIBRARY_STATE_KEY,
        displayName = "crimson-library-state.json",
        mimeType = "application/json",
        sizeBytes = bytes.size.toLong(),
        sha256 = sha256,
        verified = false,
        createdAtEpochMillis = createdAt,
        bookFormat = "library-state-v1",
        objectType = GoogleDriveStorageProvider.LIBRARY_STATE_TYPE
    )

    private class StateGateway(
        private val payload: ByteArray,
        private val state: RemoteObject,
        private val listedStates: List<RemoteObject> = listOf(state)
    ) : GoogleDriveGateway {
        val deletedObjectIds = mutableListOf<String>()

        override suspend fun upload(
            file: File,
            objectKey: String,
            displayName: String,
            mimeType: String,
            expectedSha256: String,
            bookFormat: String?,
            onProgress: (Long, Long) -> Unit,
            objectType: String
        ): RemoteObject = state.copy(
            objectKey = objectKey,
            displayName = displayName,
            mimeType = mimeType,
            sizeBytes = file.length(),
            sha256 = expectedSha256,
            bookFormat = bookFormat,
            objectType = objectType,
            verified = true
        )

        override suspend fun download(
            objectId: String,
            destination: File,
            onProgress: (Long, Long?) -> Unit
        ): RemoteObject {
            destination.writeBytes(payload)
            onProgress(payload.size.toLong(), payload.size.toLong())
            return state.copy(objectId = objectId, sizeBytes = payload.size.toLong(), sha256 = sha256(payload))
        }

        override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject =
            state.copy(objectId = objectId, sha256 = expectedSha256, verified = true)

        override suspend fun inspect(objectId: String): RemoteObject? = null
        override suspend fun listObjects(): List<RemoteObject> = emptyList()
        override suspend fun listLibraryStates(): List<RemoteObject> = listedStates
        override suspend fun delete(objectId: String) { deletedObjectIds += objectId }
        override suspend fun stream(objectId: String, sink: OutputStream) = Unit
        override suspend fun sha256(file: File): String = sha256(file.readBytes())

        private fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
