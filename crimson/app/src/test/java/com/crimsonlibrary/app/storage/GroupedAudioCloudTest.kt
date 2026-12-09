package com.crimsonlibrary.app.storage

import com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GroupedAudioCloudTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun verifiesRealArchiveAgainstBoundTrackMappingBeforeRestore() {
        val archive = folder.newFile("book.zip")
        ZipOutputStream(archive.outputStream()).use { zip ->
            listOf("chapter10.mp3", "chapter2.mp3").forEach { name ->
                zip.putNextEntry(ZipEntry(name)); zip.write(name.toByteArray()); zip.closeEntry()
            }
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(archive.readBytes()).joinToString("") { "%02x".format(it) }
        val index = AudioBundleArchiveIndex.build(archive, hash)
        val mapping = GroupedAudioCloud.mapping("book-1", index)
        val manifest = CloudLibraryManifest(schemaVersion = CloudLibraryManifest.BUNDLE_VERSION,
            bookId = "book-1", originalObjectKey = "book-1", originalSha256 = hash, originalSizeBytes = archive.length(),
            displayName = "book.zip", mimeType = "application/zip", format = "AUDIO_BUNDLE", title = "Book", author = "Author",
            audioBundleSnapshot = mapping, listeningProgress = listOf(ManifestListeningProgress("file-1", 5, 100, 1f, 10, false, 1, 1)),
            updatedAtEpochMillis = 20)
        GroupedAudioCloud.verifyArchive(CloudLibraryManifest.fromJson(manifest.toJson()), archive)
        archive.appendBytes(byteArrayOf(1))
        assertThrows(IllegalArgumentException::class.java) { GroupedAudioCloud.verifyArchive(manifest, archive) }
    }
}
