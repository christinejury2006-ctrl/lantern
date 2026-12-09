package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.security.MessageDigest
import com.crimsonlibrary.app.audiocloud.AudioBundleArchiveIndex

class AudioBundleTest {
    private fun zip(vararg names: String): File {
        val file = File.createTempFile("audio-bundle", ".zip").apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { out -> names.forEach { out.putNextEntry(ZipEntry(it)); out.write(byteArrayOf(1,2,3)); out.closeEntry() } }
        return file
    }
    @Test fun naturalOrderPlacesTenAfterTwo() {
        assertEquals(listOf("1 intro", "2 middle", "10 end"), AudioBundle.listNames(zip("10 end.mp3", "2 middle.mp3", "1 intro.mp3")))
    }
    @Test fun displayedChapterOrderMatchesPersistedArchiveTrackIndices() {
        val file = zip("chapter10.mp3", "chapter2.mp3", "chapter01.mp3", "bonus.m4b")
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val index = AudioBundleArchiveIndex.build(file, digest)
        val indexedNames = index.tracks.map { it.entryName.substringAfterLast('/').substringBeforeLast('.') }
        assertEquals(AudioBundle.listNames(file), indexedNames)
        assertEquals(listOf("chapter01", "chapter2", "chapter10", "bonus"), indexedNames)
    }
    @Test fun rejectsTraversalAndCaseDuplicateBeforeExtracting() {
        listOf(zip("../escape.mp3"),zip("same.mp3","SAME.MP3")).forEach { file ->
            val dest = File(file.parentFile,"unsafe-${System.nanoTime()}")
            assertThrows(Exception::class.java) { AudioBundle.extract(file,dest) }
            assertFalse(dest.exists())
        }
    }
}
