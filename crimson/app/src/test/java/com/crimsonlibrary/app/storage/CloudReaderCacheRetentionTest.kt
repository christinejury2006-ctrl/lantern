package com.crimsonlibrary.app.storage

import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudReaderCacheRetentionTest {
    @get:Rule val temp = TemporaryFolder()

    private fun hash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }

    private class Provider(var bytes: ByteArray) : CloudStorageProvider {
        override val providerId = "fake"
        override suspend fun upload(localFile: File, objectKey: String, displayName: String, mimeType: String, sha256: String, bookFormat: String?, onProgress: (Long, Long) -> Unit): RemoteObject = error("unused")
        override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject {
            destination.writeBytes(bytes)
            return RemoteObject("fake", objectId, "book", "book", "application/octet-stream", bytes.size.toLong(), null, false, null)
        }
        override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject = error("unused")
        override suspend fun inspect(objectId: String): RemoteObject? = null
        override suspend fun listObjects(): List<RemoteObject> = emptyList()
        override suspend fun uploadManifest(localFile: File, bookId: String, sha256: String): RemoteObject = error("unused")
        override suspend fun listManifests(): List<RemoteObject> = emptyList()
        override suspend fun delete(objectId: String) = Unit
        override suspend fun openDownload(objectId: String, sink: OutputStream) = Unit
    }

    @Test fun newRevisionDoesNotReplacePayloadHeldByAnotherReader() = runBlocking {
        val firstBytes = "first revision".toByteArray()
        val secondBytes = "second revision".toByteArray()
        val provider = Provider(firstBytes)
        val cache = CloudPayloadCache(temp.root, provider) { hash(it.readBytes()) }
        val first = cache.resolve("book", "remote", hash(firstBytes))
        provider.bytes = secondBytes
        val second = cache.resolve("book", "remote", hash(secondBytes))
        assertNotEquals(first.canonicalPath, second.canonicalPath)
        assertArrayEquals(firstBytes, first.readBytes())
        assertArrayEquals(secondBytes, second.readBytes())
        assertEquals(first, cache.existingVerified("book", hash(firstBytes)))
        assertEquals(second, cache.existingVerified("book", hash(secondBytes)))
    }

    @Test fun corruptCacheIsPreservedRatherThanReplacedWhilePossiblyInUse() = runBlocking {
        val bytes = "verified".toByteArray()
        val provider = Provider(bytes)
        val cache = CloudPayloadCache(temp.root, provider) { hash(it.readBytes()) }
        val cached = cache.resolve("book", "remote", hash(bytes))
        cached.writeText("modified")
        try {
            cache.resolve("book", "remote", hash(bytes))
            fail("A conflicting payload must not be replaced")
        } catch (expected: IllegalStateException) {
            assertEquals("modified", cached.readText())
        }
    }
}
