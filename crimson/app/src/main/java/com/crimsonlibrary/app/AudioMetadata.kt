package com.crimsonlibrary.app

import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import java.io.File

/** Platform container/track validation, not a guarantee that every codec is decodable. */
object AudioMetadata {
    fun validate(file: File) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(file.path)
            val track = (0 until extractor.trackCount).map { extractor.getTrackFormat(it) }
                .firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            requireNotNull(track) { "No supported audio track found" }
            val index = (0 until extractor.trackCount).first { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            extractor.selectTrack(index)
            require(extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0 && !extractor.getSampleCryptoInfo(android.media.MediaCodec.CryptoInfo())) { "Encrypted audio is not supported" }
            require(track.containsKey(MediaFormat.KEY_DURATION) && track.getLong(MediaFormat.KEY_DURATION) > 0) { "Audio duration is unavailable" }
        } finally { extractor.release() }
    }
    fun title(file: File): String? {
        val retriever = MediaMetadataRetriever()
        return try { retriever.setDataSource(file.path); retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.take(200)?.takeIf { it.isNotEmpty() } }
        finally { retriever.release() }
    }
    fun extract(file: File, root: File, id: String): ExtractedMetadata {
        val metadata = MediaMetadataRetriever()
        try {
            metadata.setDataSource(file.path)
            val title = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.takeIf { it.isNotEmpty() }?.take(500)
            val author = (metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))?.trim()?.takeIf { it.isNotEmpty() }?.take(500)
            val cover = runCatching {
                val data = metadata.embeddedPicture ?: return@runCatching null
                require(data.size <= 8 * 1024 * 1024)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outWidth.toLong() * bounds.outHeight <= 100_000_000)
                var sample = 1
                while (bounds.outWidth / sample > 600 || bounds.outHeight / sample > 900) sample *= 2
                val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return@runCatching null
                try {
                    val folder = File(root, "covers").apply { mkdirs() }
                    val temporary = File(folder, ".$id.tmp"); val target = File(folder, "$id.png")
                    temporary.outputStream().use { check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it)); it.fd.sync() }
                    check(temporary.renameTo(target)); "covers/$id.png"
                } finally { bitmap.recycle() }
            }.getOrNull()
            return ExtractedMetadata(title = title, author = author, coverPath = cover)
        } finally { metadata.release() }
    }
}
