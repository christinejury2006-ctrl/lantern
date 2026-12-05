package com.crimsonlibrary.app

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class AudioBundleTest {
    private fun zip(vararg names: String): File {
        val file = File.createTempFile("audio-bundle", ".zip").apply { deleteOnExit() }
        ZipOutputStream(file.outputStream()).use { out -> names.forEach { out.putNextEntry(ZipEntry(it)); out.write(byteArrayOf(1,2,3)); out.closeEntry() } }
        return file
    }
    @Test fun naturalOrderPlacesTenAfterTwo() {
        assertEquals(listOf("1 intro", "2 middle", "10 end"), AudioBundle.listNames(zip("10 end.mp3", "2 middle.mp3", "1 intro.mp3")))
    }
    @Test fun rejectsTraversalAndCaseDuplicateBeforeExtracting() {
        listOf(zip("../escape.mp3"),zip("same.mp3","SAME.MP3")).forEach { file ->
            val dest = File(file.parentFile,"unsafe-${System.nanoTime()}")
            assertThrows(Exception::class.java) { AudioBundle.extract(file,dest) }
            assertFalse(dest.exists())
        }
    }
}
