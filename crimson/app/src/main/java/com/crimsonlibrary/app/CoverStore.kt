package com.crimsonlibrary.app

import android.content.Context
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

/** Imports a user-selected replacement cover into Crimson's private, bounded cover store. */
object CoverStore {
    private const val INPUT_LIMIT = 8 * 1024 * 1024
    private const val PIXEL_LIMIT = 80_000_000L
    private const val MAX_WIDTH = 1200
    private const val MAX_HEIGHT = 1800

    suspend fun importCover(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        val mime = context.contentResolver.getType(uri)
        require(mime?.startsWith("image/") == true && mime != "image/svg+xml") {
            "Choose a supported image file for the cover."
        }
        val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
            val output = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                require(output.size() + count <= INPUT_LIMIT) { "Cover image exceeds the 8 MiB limit." }
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        } ?: error("Could not open the selected cover image.")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0 &&
            bounds.outWidth.toLong() * bounds.outHeight <= PIXEL_LIMIT) {
            "The selected file is not a safe, readable image."
        }
        var sample = 1
        while (bounds.outWidth / sample > MAX_WIDTH || bounds.outHeight / sample > MAX_HEIGHT) sample *= 2
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("Crimson could not decode this cover image.")
        val id = UUID.randomUUID().toString()
        val root = File(context.filesDir, "covers").canonicalFile
        root.mkdirs()
        val target = File(root, "$id.png").canonicalFile
        require(target.parentFile == root && !target.exists())
        val temporary = File(root, ".$id.partial")
        try {
            temporary.outputStream().use { output ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) { "Could not encode the cover image." }
                output.fd.sync()
            }
            check(temporary.renameTo(target)) { "Could not publish the cover image safely." }
            "covers/$id.png"
        } catch (error: Exception) {
            temporary.delete()
            target.delete()
            throw error
        } finally {
            bitmap.recycle()
        }
    }

    fun deleteOwned(context: Context, relativePath: String?) {
        if (relativePath == null || !relativePath.matches(Regex("covers/[0-9a-fA-F-]{36}\\.(png|jpg|webp|gif)"))) return
        val root = File(context.filesDir, "covers").canonicalFile
        val file = File(context.filesDir, relativePath).canonicalFile
        if (file.parentFile == root) file.delete()
    }
}
