package com.crimsonlibrary.app.storage

import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudSnapshotDownloadTest {
    @get:Rule val temp = TemporaryFolder()
    private val bytes = "snapshot fixture".toByteArray()
    private val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private val remote = RemoteObject("google_drive", "remote", "book", "book.epub", "application/epub+zip",
        bytes.size.toLong(), digest, false, null)

    @Test fun cacheRequestsTheBudgetedSnapshotInsteadOfAnUnboundedDownload() = runBlocking {
        var seen: RemoteObject? = null
        val provider = object : CloudStorageProvider {
            override val providerId = "google_drive"
            override suspend fun downloadSnapshot(expected: RemoteObject, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject {
                seen = expected
                destination.writeBytes(bytes)
                return expected.copy(verified = true)
            }
            override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject = error("unbounded download must not be used")
            override suspend fun upload(localFile: File, objectKey: String, displayName: String, mimeType: String, sha256: String, bookFormat: String?, onProgress: (Long, Long) -> Unit): RemoteObject = error("unused")
            override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject = error("unused")
            override suspend fun inspect(objectId: String): RemoteObject? = null
            override suspend fun listObjects(): List<RemoteObject> = emptyList()
            override suspend fun uploadManifest(localFile: File, bookId: String, sha256: String): RemoteObject = error("unused")
            override suspend fun listManifests(): List<RemoteObject> = emptyList()
            override suspend fun delete(objectId: String) = Unit
            override suspend fun openDownload(objectId: String, sink: OutputStream) = Unit
        }
        val cache = CloudPayloadCache(temp.root, provider) { file ->
            MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        }
        val result = cache.resolve("book", "remote", digest, remote)
        assertEquals(remote, seen)
        assertArrayEquals(bytes, result.readBytes())
    }

    @Test fun cacheRejectsASnapshotForAnotherBook() = runBlocking {
        val provider = object : CloudStorageProvider {
            override val providerId = "google_drive"
            override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject = error("must not download")
            override suspend fun upload(localFile: File, objectKey: String, displayName: String, mimeType: String, sha256: String, bookFormat: String?, onProgress: (Long, Long) -> Unit): RemoteObject = error("unused")
            override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject = error("unused")
            override suspend fun inspect(objectId: String): RemoteObject? = null
            override suspend fun listObjects(): List<RemoteObject> = emptyList()
            override suspend fun uploadManifest(localFile: File, bookId: String, sha256: String): RemoteObject = error("unused")
            override suspend fun listManifests(): List<RemoteObject> = emptyList()
            override suspend fun delete(objectId: String) = Unit
            override suspend fun openDownload(objectId: String, sink: OutputStream) = Unit
        }
        try {
            CloudPayloadCache(temp.root, provider) { digest }.resolve("different-book", "remote", digest, remote)
            fail("Expected mismatched snapshot to be rejected")
        } catch (_: IllegalArgumentException) { }
    }
}
