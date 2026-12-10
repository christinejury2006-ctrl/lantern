package com.crimsonlibrary.app.storage

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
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

    private fun cleanupGate(): CrossProcessStorageMutex =
        CrossProcessStorageMutex().apply { configure(File(temp.root, "no-backup/storage.lock")) }

    @Test fun startupCleanupRemovesOnlyInterruptedPartialPayloads() = runBlocking {
        val directory = File(temp.root, "cloud-payloads").apply { mkdirs() }
        val partial = File(directory, "book.payload.abcd.partial").apply { writeText("incomplete") }
        val complete = File(directory, "verified.payload").apply { writeText("complete") }
        assertEquals(1, cleanupInterruptedCloudPayloads(temp.root, cleanupGate()))
        assertFalse(partial.exists())
        assertTrue(complete.exists())
    }

    @Test fun startupCleanupRemovesOnlyInterruptedPartials() = runBlocking {
        val directory = File(temp.root, "cloud-payloads").apply { mkdirs() }
        val partial = File(directory, "book.payload.transfer.partial").apply { writeText("incomplete") }
        val complete = File(directory, "book.payload").apply { writeText("verified") }
        assertEquals(1, cleanupInterruptedCloudPayloads(temp.root, cleanupGate()))
        assertFalse(partial.exists())
        assertTrue(complete.isFile)
        assertEquals("verified", complete.readText())
    }

    @Test fun downloadsAndVerifiesCloudOnlyPayload() = runBlocking {
        val payload = "verified book payload".toByteArray()
        val expected = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val provider = FakeProvider(payload)
        val cache = CloudPayloadCache(temp.root, provider) { file -> hash(file) }
        val original = File(temp.root, "originals/book.epub")
        val resolved = cache.resolve("book-1", "remote-1", expected)
        assertTrue(resolved.isFile)
        assertEquals(expected, hash(resolved))
        assertFalse(original.exists())
        cache.discard("book-1")
        assertFalse(resolved.exists())
    }

    @Test fun cloudResolverNeverReturnsOrDeletesCanonicalOriginal() = runBlocking {
        val payload = "valid local original".toByteArray()
        val expected = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val original = File(temp.root, "originals/book.epub").apply {
            parentFile?.mkdirs()
            writeBytes(payload)
        }
        val provider = FakeProvider(payload)
        val cache = CloudPayloadCache(temp.root, provider) { file -> hash(file) }
        val resolved = cache.resolve("book-safe", "remote-safe", expected)
        assertFalse(original.canonicalPath == resolved.canonicalPath)
        assertEquals(expected, hash(resolved))
        assertTrue(original.isFile)
        assertEquals(expected, hash(original))
    }

    @Test fun verifiedCloudCacheIsReusedWithoutAnotherDownload() = runBlocking {
        val payload = "cached book".toByteArray()
        val expected = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val provider = FakeProvider(payload)
        val cache = CloudPayloadCache(temp.root, provider) { file -> hash(file) }
        val original = File(temp.root, "missing/book.epub")
        val first = cache.resolve("book-cache", "remote-cache", expected)
        val second = cache.resolve("book-cache", "remote-cache", expected)
        assertEquals(first.canonicalPath, second.canonicalPath)
        assertEquals(1, provider.downloadCount)
    }

    @Test fun concurrentResolversShareTheVerifiedDownloadAcrossInstances() = runBlocking {
        val payload = "one verified shared payload".toByteArray()
        val expected = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val delegate = FakeProvider(payload)
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val provider = object : CloudStorageProvider by delegate {
            override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject {
                started.complete(Unit)
                release.await()
                return delegate.download(objectId, destination, onProgress)
            }
        }
        val firstCache = CloudPayloadCache(temp.root, provider) { file -> hash(file) }
        val secondCache = CloudPayloadCache(temp.root, provider) { file -> hash(file) }
        val first = async { firstCache.resolve("book", "remote", expected) }
        started.await()
        val second = async { secondCache.resolve("book", "remote", expected) }
        kotlinx.coroutines.yield()
        release.complete(Unit)
        assertEquals(first.await(), second.await())
        assertEquals(1, delegate.downloadCount)
        assertEquals(expected, hash(first.await()))
        assertTrue(File(temp.root, "cloud-payloads").listFiles().orEmpty().none { it.name.endsWith(".partial") })
    }

    @Test fun discardWaitsForAnInFlightPublication() = runBlocking {
        val payload = "publish then discard".toByteArray()
        val expected = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val delegate = FakeProvider(payload)
        val started = kotlinx.coroutines.CompletableDeferred<Unit>()
        val release = kotlinx.coroutines.CompletableDeferred<Unit>()
        val provider = object : CloudStorageProvider by delegate {
            override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject {
                started.complete(Unit)
                release.await()
                return delegate.download(objectId, destination, onProgress)
            }
        }
        val cache = CloudPayloadCache(temp.root, provider) { file -> hash(file) }
        val resolving = async { cache.resolve("book-discard", "remote", expected) }
        started.await()
        val discarding = async { cache.discard("book-discard") }
        kotlinx.coroutines.yield()
        release.complete(Unit)
        val published = resolving.await()
        discarding.await()
        assertFalse("A queued discard must run after publication, not race its rename", published.exists())
        assertEquals(1, delegate.downloadCount)
    }

    @Test fun distinctBookIdsDoNotShareCacheFiles() = runBlocking {
        val firstPayload = "first".toByteArray()
        val secondPayload = "second".toByteArray()
        fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val firstCache = CloudPayloadCache(temp.root, FakeProvider(firstPayload)) { file -> hash(file) }
        val secondProvider = FakeProvider(secondPayload)
        val secondCache = CloudPayloadCache(temp.root, secondProvider) { file -> hash(file) }
        val first = firstCache.resolve("a/b", "remote-a", digest(firstPayload))
        val second = secondCache.resolve("a_b", "remote-b", digest(secondPayload))
        assertFalse(first.canonicalPath == second.canonicalPath)
        assertEquals("first", first.readText())
        assertEquals("second", second.readText())
    }

    @Test fun damagedLocalOriginalFallsBackToVerifiedCloudCacheAndIsPreserved() = runBlocking {
        val payload = "good remote book".toByteArray()
        val expected = MessageDigest.getInstance("SHA-256").digest(payload).joinToString("") { "%02x".format(it) }
        val original = File(temp.root, "originals/book.epub").apply { parentFile?.mkdirs(); writeText("damaged local copy") }
        val cache = CloudPayloadCache(temp.root, FakeProvider(payload)) { file -> hash(file) }
        val resolved = cache.resolve("book-3", "remote-3", expected)
        assertTrue(resolved.isFile)
        assertEquals(expected, hash(resolved))
        assertEquals("damaged local copy", original.readText())
    }

    @Test fun rejectsPayloadThatDoesNotMatchCatalogueChecksum() = runBlocking {
        val provider = FakeProvider("tampered".toByteArray())
        val cache = CloudPayloadCache(temp.root, provider, { "0".repeat(64) })
        try {
            cache.resolve("book-2", "remote-2", "1".repeat(64))
            throw AssertionError("Expected checksum rejection")
        } catch (expected: IllegalArgumentException) {
            assertTrue(File(temp.root, "cloud-payloads").listFiles().orEmpty().none { it.isFile })
        }
    }

    @Test fun startupCleanupRemovesInterruptedNewAndExistingRestoreStages() = runBlocking {
        val directory = File(temp.root, "cloud-payloads").apply { mkdirs() }
        val newRestore = File(directory, ".restore-123.partial").apply { writeText("partial new restore") }
        val existingRestore = File(directory, ".restore-existing-456.partial").apply { writeText("partial existing restore") }
        val verified = File(directory, "book.payload").apply { writeText("verified payload") }
        assertEquals(2, cleanupInterruptedCloudPayloads(temp.root, cleanupGate()))
        assertFalse(newRestore.exists())
        assertFalse(existingRestore.exists())
        assertEquals("verified payload", verified.readText())
    }

    private class FakeProvider(private val bytes: ByteArray) : CloudStorageProvider {
        var downloadCount = 0
        override val providerId = "fake"
        override suspend fun upload(localFile: File, objectKey: String, displayName: String, mimeType: String, sha256: String, bookFormat: String?, onProgress: (Long, Long) -> Unit) = error("unused")
        override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject {
            downloadCount++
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
