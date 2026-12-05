package com.crimsonlibrary.app

import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.ChapterFrame
import androidx.media3.extractor.metadata.id3.Id3Decoder
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import java.io.File

/** Bounded ID3 CHAP extraction; unsupported containers use ordered-track fallback. */
@UnstableApi
object AudioChapters {
    data class Chapter(val startMs: Long, val title: String)
    fun read(file: File): List<Chapter> = runCatching {
        file.inputStream().use { input ->
            val header = ByteArray(10)
            var read = 0
            while (read < header.size) { val n = input.read(header,read,header.size-read); if (n <= 0) return emptyList(); read += n }
            if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) return emptyList()
            if ((6..9).any { header[it].toInt() and 128 != 0 }) return emptyList()
            var size = 0
            for (i in 6..9) size = (size shl 7) or (header[i].toInt() and 127)
            require(size in 0..(2 * 1024 * 1024)) { "ID3 metadata exceeds limit" }
            val bytes = ByteArray(size + 10); System.arraycopy(header,0,bytes,0,10); read = 10
            while (read < bytes.size) { val n = input.read(bytes,read,bytes.size-read); require(n > 0) { "Truncated ID3 metadata" }; read += n }
            val metadata = Id3Decoder().decode(bytes,bytes.size) ?: return emptyList()
            (0 until metadata.length()).mapNotNull { index ->
                val frame = metadata[index] as? ChapterFrame ?: return@mapNotNull null
                if (frame.startTimeMs < 0) return@mapNotNull null
                val title = (0 until frame.subFrameCount).mapNotNull { i -> frame.getSubFrame(i) as? TextInformationFrame }
                    .firstOrNull { it.id == "TIT2" }?.values?.firstOrNull()?.trim()?.take(200)?.takeIf { it.isNotEmpty() }
                Chapter(frame.startTimeMs.toLong(), title ?: frame.chapterId.take(200))
            }.distinctBy { it.startMs }.sortedBy { it.startMs }.take(512)
        }
    }.getOrElse { emptyList() }
}
