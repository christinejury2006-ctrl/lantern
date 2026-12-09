package com.crimsonlibrary.app.storage

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AudioBundleProofTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun proofBindsArchiveAndTracksAndRetainsFilesOnMismatch() {
        val archive = File(temp.root, "audio.zip")
        ZipOutputStream(archive.outputStream()).use { out ->
            for (name in listOf("track02.mp3", "track01.mp3")) {
                out.putNextEntry(ZipEntry(name)); out.write(name.toByteArray()); out.closeEntry()
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(archive.readBytes()).joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val index = AudioBundleArchiveIndex.build(archive, digest)
        val manifest = CloudLibraryManifest(schemaVersion = CloudLibraryManifest.BUNDLE_VERSION, bookId = "book-1", originalObjectKey = "book-1",
            originalSha256 = digest, originalSizeBytes = archive.length(), displayName = "audio.zip", mimeType = "application/zip", format = "AUDIO_BUNDLE",
            title = "Book", author = "Author", audioBundleSnapshot = GroupedAudioCloud.mapping("book-1", index), updatedAtEpochMillis = 1)
        AudioBundleProof.save(temp.root, manifest, archive)
        AudioBundleProof.verify(temp.root, "book-1", digest, archive.length(), archive)
        assertThrows(IllegalArgumentException::class.java) { AudioBundleProof.verify(temp.root, "other", digest, archive.length(), archive) }
        val originalSize = archive.length()
        archive.appendBytes(byteArrayOf(1))
        assertThrows(IllegalArgumentException::class.java) { AudioBundleProof.verify(temp.root, "book-1", digest, originalSize, archive) }
        assertTrue(archive.isFile)
    }
}
