package com.crimsonlibrary.app

import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class ComicArchivePathTest {
    private fun png(): ByteArray {
        val bitmap = Bitmap.createBitmap(4, 5, Bitmap.Config.ARGB_8888)
        return try {
            ByteArrayOutputStream().use { out ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
                out.toByteArray()
            }
        } finally { bitmap.recycle() }
    }

    private fun archive(names: List<String>): File {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File.createTempFile("comic-path", ".cbz", context.cacheDir)
        ZipOutputStream(file.outputStream()).use { zip ->
            val bytes = png()
            names.forEach { name -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
        }
        return file
    }

    @Test fun backslashEntryCanBeIndexedAndDecoded() {
        val file = archive(listOf("chapter\\001.png"))
        try {
            val entry = ComicArchive.pages(file, ComicArchive.CBZ).single()
            assertEquals("chapter/001.png", entry.name)
            val context = ApplicationProvider.getApplicationContext<Context>()
            val bitmap = ComicArchive.decodePage(file, ComicArchive.CBZ, entry, context.cacheDir)
            try { assertEquals(4, bitmap.width); assertEquals(5, bitmap.height) } finally { bitmap.recycle() }
        } finally { file.delete() }
    }

    @Test fun ambiguousNormalizedPagePathsAreRejected() {
        val file = archive(listOf("chapter/001.png", "chapter\\001.png"))
        try {
            try { ComicArchive.pages(file, ComicArchive.CBZ); fail("expected duplicate path rejection") }
            catch (expected: IllegalArgumentException) { assertTrue(expected.message.orEmpty().contains("duplicate")) }
        } finally { file.delete() }
    }
}
