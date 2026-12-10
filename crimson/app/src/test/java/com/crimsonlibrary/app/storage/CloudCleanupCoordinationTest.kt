package com.crimsonlibrary.app.storage

import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CloudCleanupCoordinationTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun cleanupWaitsForAnActiveRestoreStage() = runBlocking {
        val gate = CrossProcessStorageMutex().apply {
            configure(File(temp.root, "no-backup/storage.lock"))
        }
        val directory = File(temp.root, "cloud-payloads").apply { mkdirs() }
        val stage = File(directory, ".restore-active.partial")
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val restore = async {
            gate.withLock {
                stage.writeText("in-flight restore")
                started.complete(Unit)
                finish.await()
                assertTrue(stage.exists())
                assertTrue(stage.delete()) // publication owns and removes its stage
            }
        }
        started.await()
        val cleanup = async { cleanupInterruptedCloudPayloads(temp.root, gate) }
        yield()
        assertFalse("Cleanup must wait for the active restore", cleanup.isCompleted)
        assertTrue(stage.exists())
        finish.complete(Unit)
        restore.await()
        assertEquals(0, cleanup.await())
    }

    @Test fun cleanupWaitsForCachePublicationEvenWithoutTheStorageGate() = runBlocking {
        val gate = CrossProcessStorageMutex().apply {
            configure(File(temp.root, "no-backup/storage.lock"))
        }
        val bytes = "cache payload".toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val started = CompletableDeferred<Unit>()
        val finish = CompletableDeferred<Unit>()
        val provider = object : CloudStorageProvider {
            override val providerId = "fake"
            override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject {
                destination.writeBytes(bytes)
                started.complete(Unit)
                finish.await()
                assertTrue("The in-flight partial must survive", destination.isFile)
                return RemoteObject("fake", objectId, "key", "book", "application/octet-stream", bytes.size.toLong(), hash, false, null)
            }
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
        val download = async { cache.resolve("book", "remote", hash) }
        started.await()
        val cleanup = async { cleanupInterruptedCloudPayloads(temp.root, gate) }
        yield()
        assertFalse("Cleanup must wait for cache publication", cleanup.isCompleted)
        finish.complete(Unit)
        val complete = download.await()
        assertEquals(0, cleanup.await())
        assertArrayEquals(bytes, complete.readBytes())
    }
}
