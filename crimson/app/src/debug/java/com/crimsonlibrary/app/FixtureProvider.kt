package com.crimsonlibrary.app

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/** Test-only content provider, exercising the same URI import path as document providers. */
class FixtureProvider : ContentProvider() {
    private fun file(uri: Uri): File {
        val name = requireNotNull(uri.lastPathSegment)
        require(name in listOf("sample.epub", "sample.pdf", "sample.cbz", "broken.epub", "plain.epub", "reader.epub", "reader2.epub", "invalid-reader.epub", "gutenberg.epub", "multipage.pdf", "long.pdf", "image-heavy.pdf", "heavy-reader-stress.epub", "audiobook.wav", "bad-audio.wav", "android-sample.pdf", "chaptered.mp3", "chaptered.m4b", "chaptered.flac", "queue-one.wav", "queue-two.wav", "recovery-one.zip", "recovery-two.zip", "chapters.zip", "format.mp3", "format.m4a", "format.m4b", "format.aac", "format.flac", "format.ogg", "real-sample.mobi", "navigation.mobi", "cloud-first.zip", "shelf-full-0.epub", "shelf-full-1.epub", "shelf-full-2.epub", "adaptive.epub"))
        return File(requireNotNull(context).cacheDir, name)
    }
    override fun onCreate() = true
    override fun getType(uri: Uri): String = "application/octet-stream"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val f = file(uri)
        return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf(f.name, f.length())) }
    }
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor = ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY)
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0
}
