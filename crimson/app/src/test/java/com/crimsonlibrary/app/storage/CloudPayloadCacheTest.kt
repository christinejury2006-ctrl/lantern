package com.crimsonlibrary.app.storage

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.Rule

class CloudPayloadCacheTest {
    @get:Rule val temp = TemporaryFolder()

    private fun hash(file: File): String = MessageDigest.getInstance("SHA-256")
        .digest(file.readBytes()).joinToString("") { "%02x".format(it) }

    @Test fun downloadsAndVerifiesCloudOnlyPayload() = runBlocking {
        val payload = "verified book payload".toByteArray()
        val expected = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val provider = FakeProvider(payload)
        val cache = CloudPayloadCache(temp.root, provider) { file -> hash(file) }
        val original = File(temp.root, "originals/book.epub")
        val resolved = cache.resolve("book-1", "remote-1", expected, original)
        assertTrue(resolved.isFile)
        assertEquals(expected, hash(resolved))
        assertFalse(original.exists())
        cache.discard("book-1")
        assertFalse(resolved.exists())
    }

    @Test fun damagedLocalOriginalFallsBackToVerifiedCloudCacheAndIsPreserved() = runBlocking {
        val payload = "good remote book".toByteArray()
        val expected = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val original = File(temp.root, "originals/book.epub").apply { parentFile?.mkdirs(); writeText("damaged local copy") }
        val cache = CloudPayloadCache(temp.root, FakeProvider(payload)) { file -> hash(file) }
        val resolved = cache.resolve("book-3", "remote-3", expected, original)
        assertTrue(resolved.isFile)
        assertEquals(expected, hash(resolved))
        assertEquals("damaged local copy", original.readText())
    }

    @Test fun rejectsPayloadThatDoesNotMatchCatalogueChecksum() = runBlocking {
        val provider = FakeProvider("tampered".toByteArray())
        val cache = CloudPayloadCache(temp.root, provider, { "0".repeat(64) })
        try {
            cache.resolve("book-2", "remote-2", "1".repeat(64), File(temp.root, "missing.epub"))
            throw AssertionError("Expected checksum rejection")
        } catch (expected: IllegalArgumentException) {
            assertFalse(File(temp.root, "cloud-payloads/book-2.payload").exists())
        }
    }

    private class FakeProvider(private val bytes: ByteArray) : CloudStorageProvider {
        override val providerId = "fake"
        override suspend fun upload(localFile: File, objectKey: String, displayName: String, mimeType: String, sha256: String, bookFormat: String?, onProgress: (Long, Long) -> Unit) = error("unused")
        override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject {
            destination.parentFile?.mkdirs()
            destination.writeBytes(bytes)
            return RemoteObject("fake", objectId, "key", "book", "application/octet-stream", bytes.size.toLong(), null, false, null)
        }
        override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject = error("unused")
        override suspend fun inspect(objectId: String): RemoteObject? = null
        override suspend fun listObjects(): List<RemoteObject> = emptyList()
        override suspend fun uploadManifest(localFile: File, bookId: String, sha256: String): RemoteObject = error("unused")
        override suspend fun listManifests(): List<RemoteObject> = emptyList()
        override suspend fun delete(objectId: String) = Unit
        override suspend fun openDownload(objectId: String, sink: java.io.OutputStream) = Unit
    }
}
