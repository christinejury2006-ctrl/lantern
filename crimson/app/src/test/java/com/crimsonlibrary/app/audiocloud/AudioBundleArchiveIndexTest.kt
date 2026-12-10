package com.crimsonlibrary.app.audiocloud

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AudioBundleArchiveIndexTest {
    @get:Rule val temp = TemporaryFolder()

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 0xff) }

    private fun zip(vararg entries: Pair<String, String>): File {
        val file = temp.newFile()
        ZipOutputStream(file.outputStream()).use { output ->
            entries.forEach { (name, value) ->
                output.putNextEntry(ZipEntry(name))
                output.write(value.toByteArray())
                output.closeEntry()
            }
        }
        return file
    }

    @Test fun naturalTrackOrderAndHashesDoNotDependOnZipInsertionOrder() {
        val first = zip("book/track10.mp3" to "ten", "book/track2.mp3" to "two", "book/track01.wav" to "one", "cover.jpg" to "image")
        val second = zip("cover.jpg" to "image", "book/track01.wav" to "one", "book/track2.mp3" to "two", "book/track10.mp3" to "ten")
        val one = AudioBundleArchiveIndex.build(first, sha(first.readBytes()))
        val two = AudioBundleArchiveIndex.build(second, sha(second.readBytes()))
        assertEquals(listOf("book/track01.wav", "book/track2.mp3", "book/track10.mp3"), one.tracks.map { it.entryName })
        assertEquals(listOf(0, 1, 2), one.tracks.map { it.index })
        assertEquals(one.tracks, two.tracks)
        assertEquals(sha("two".toByteArray()), one.tracks[1].sha256)
        assertEquals(3L, one.tracks[1].sizeBytes)
    }

    @Test fun checksumMismatchFailsBeforeReturningTrackMapping() {
        val archive = zip("track1.mp3" to "audio")
        assertThrows(IllegalArgumentException::class.java) { AudioBundleArchiveIndex.build(archive, "0".repeat(64)) }
        assertThrows(IllegalArgumentException::class.java) { AudioBundleArchiveIndex.build(archive, "bad hash") }
    }

    @Test fun unsafeOrCaseCollidingEntryNamesAreRejected() {
        val traversal = zip("../track.mp3" to "audio")
        assertThrows(IllegalArgumentException::class.java) { AudioBundleArchiveIndex.build(traversal, sha(traversal.readBytes())) }
        val collision = zip("book/Track.mp3" to "one", "book/track.mp3" to "two")
        assertThrows(IllegalArgumentException::class.java) { AudioBundleArchiveIndex.build(collision, sha(collision.readBytes())) }
    }

    @Test fun emptyAudioSetAndExcessiveTrackCountAreRejected() {
        val noAudio = zip("cover.jpg" to "image")
        assertThrows(IllegalArgumentException::class.java) { AudioBundleArchiveIndex.build(noAudio, sha(noAudio.readBytes())) }
        val tooMany = zip(*(0..200).map { "track$it.mp3" to "x" }.toTypedArray())
        assertThrows(IllegalArgumentException::class.java) { AudioBundleArchiveIndex.build(tooMany, sha(tooMany.readBytes())) }
    }
}
