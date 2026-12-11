package com.crimsonlibrary.app.storage

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.crimsonlibrary.app.LibraryDatabase
import com.crimsonlibrary.app.LocalImporter
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CloudFirstAudioImportTest {
    private class MemoryProvider : CloudStorageProvider {
        override val providerId = "memory-drive"
        private val bytes = mutableMapOf<String, ByteArray>()
        private val objects = mutableMapOf<String, RemoteObject>()
        private var sequence = 0

        private fun save(file: File, key: String, name: String, mime: String, hash: String, format: String?, type: String): RemoteObject {
            val id = "object-${++sequence}"
            val data = file.readBytes()
            val record = RemoteObject(providerId, id, key, name, mime, data.size.toLong(), hash, true,
                System.currentTimeMillis(), format, type)
            bytes[id] = data
            objects[id] = record
            return record
        }

        override suspend fun upload(localFile: File, objectKey: String, displayName: String, mimeType: String,
            sha256: String, bookFormat: String?, onProgress: (Long, Long) -> Unit) =
            save(localFile, objectKey, displayName, mimeType, sha256, bookFormat, "original")

        override suspend fun uploadManifest(localFile: File, bookId: String, sha256: String) =
            save(localFile, "manifest:$bookId", "$bookId.json", "application/json", sha256, "manifest-v1", "manifest")

        override suspend fun verifyRemote(objectId: String, expectedSha256: String): RemoteObject {
            val data = requireNotNull(bytes[objectId])
            val hash = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it.toInt() and 255) }
            require(hash.equals(expectedSha256, true))
            return requireNotNull(objects[objectId])
        }
        override suspend fun inspect(objectId: String) = objects[objectId]
        override suspend fun listObjects() = objects.values.filter { it.objectType == "original" }
        override suspend fun listManifests() = objects.values.filter { it.objectType == "manifest" }
        override suspend fun delete(objectId: String) { objects.remove(objectId); bytes.remove(objectId) }
        override suspend fun download(objectId: String, destination: File, onProgress: (Long, Long?) -> Unit): RemoteObject {
            val record = requireNotNull(objects[objectId])
            destination.parentFile?.mkdirs()
            destination.writeBytes(requireNotNull(bytes[objectId]))
            return record
        }
        override suspend fun openDownload(objectId: String, sink: OutputStream) { sink.write(requireNotNull(bytes[objectId])) }
        fun manifest(bookId: String): String {
            val objectId = objects.values.single { it.objectKey == "manifest:$bookId" }.objectId
            return requireNotNull(bytes[objectId]).toString(Charsets.UTF_8)
        }
    }

    private fun wav(): ByteArray {
        val rate = 8000
        val size = rate * 2 * 2
        val data = ByteArrayOutputStream()
        java.io.DataOutputStream(data).use { out ->
            fun i(v: Int) { repeat(4) { out.writeByte(v shr (it * 8)) } }
            fun s(v: Int) { out.writeByte(v); out.writeByte(v shr 8) }
            out.writeBytes("RIFF"); i(size + 36); out.writeBytes("WAVEfmt "); i(16)
            s(1); s(1); i(rate); i(rate * 2); s(2); s(16); out.writeBytes("data"); i(size)
            repeat(size / 2) { s(0) }
        }
        return data.toByteArray()
    }

    @Test fun groupedAudiobookCloudFirstImportPublishesTrackMappingWithoutLocalOriginal() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val db = LibraryDatabase.get(app)
        val dao = db.library()
        val before = dao.shelf().first().map { it.id }.toSet()
        // Use the test content provider so the importer sees a known DISPLAY_NAME/SIZE,
        // exercising the same verification path as a real document provider. A file:// URI
        // has no provider size and fails SourceVerification ("Source size unavailable").
        val source = File(app.cacheDir, "cloud-first.zip")
        val provider = MemoryProvider()
        ZipOutputStream(source.outputStream()).use { zip ->
            listOf("1 Opening.wav", "2 Middle.wav", "3 Finale.wav").forEach { name ->
                zip.putNextEntry(ZipEntry(name)); zip.write(wav()); zip.closeEntry()
            }
        }
        var id: String? = null
        try {
            val result = LocalImporter(app, dao).importCloudFirst(
                Uri.parse("content://com.crimsonlibrary.app.test.fixtures/cloud-first.zip"),
                provider, allowOverBudget = true
            )
            assertTrue(result, result.startsWith("Imported to Google Drive (cloud-only):"))
            val book = dao.shelf().first().single { it.id !in before }
            id = book.id
            val file = dao.audioForBook(book.id)!!
            assertEquals("AUDIO_BUNDLE", file.format)
            assertTrue(file.relativePath.startsWith(".cloud-only-"))
            assertFalse(File(app.filesDir, "originals/${file.relativePath}").exists())
            val manifest = CloudLibraryManifest.fromJson(provider.manifest(book.id))
            assertEquals("AUDIO_BUNDLE", manifest.format)
            assertEquals(CloudLibraryManifest.EDITIONS_VERSION, manifest.schemaVersion)
            assertEquals(3, manifest.bundleMapping()!!.tracks.size)
            assertEquals(listOf("1 Opening.wav", "2 Middle.wav", "3 Finale.wav"),
                manifest.bundleMapping()!!.tracks.map { it.entryName })
            assertTrue(manifest.listeningProgress.isEmpty())
        } finally {
            id?.let { db.openHelper.writableDatabase.execSQL("DELETE FROM books WHERE id = ?", arrayOf(it)) }
            source.delete()
        }
    }
}
