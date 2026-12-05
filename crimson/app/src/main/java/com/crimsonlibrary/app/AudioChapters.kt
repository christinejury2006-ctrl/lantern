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
    fun read(file: File): List<Chapter> = readId3(file).ifEmpty { readMp4(file) }.ifEmpty { readFlacComments(file) }
    private fun readId3(file: File): List<Chapter> = runCatching {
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
    /** Nero chpl chapters in the MP4 moov/udta container; QuickTime chapter tracks are not parsed. */
    private fun readMp4(file: File): List<Chapter> = runCatching {
        java.io.RandomAccessFile(file, "r").use { source ->
            val length = source.length(); var visited = 0
            fun scan(start: Long, end: Long, depth: Int): List<Chapter> {
                require(depth <= 3 && start >= 0 && end <= length && start <= end)
                var position = start
                while (position + 8 <= end) {
                    require(++visited <= 10000) { "Too many MP4 boxes" }
                    source.seek(position); val smallSize = source.readInt().toLong() and 0xffffffffL
                    val typeBytes = ByteArray(4); source.readFully(typeBytes); val type = String(typeBytes, Charsets.US_ASCII)
                    val headerSize = if (smallSize == 1L) 16L else 8L
                    require(position + headerSize <= end)
                    val size = when (smallSize) { 0L -> end - position; 1L -> source.readLong(); else -> smallSize }
                    require(size >= headerSize && size <= end - position) { "Invalid MP4 box" }
                    val content = position + headerSize; val boxEnd = position + size
                    if (type == "moov" || type == "udta") {
                        val found = scan(content, boxEnd, depth + 1); if (found.isNotEmpty()) return found
                    } else if (type == "chpl" && depth > 0) {
                        require(content + 9 <= boxEnd)
                        source.seek(content + 5); val count = source.readInt(); require(count in 1..512)
                        val result = mutableListOf<Chapter>()
                        repeat(count) { index ->
                            require(source.filePointer + 9 <= boxEnd)
                            val ticks = source.readLong(); require(ticks >= 0)
                            val titleLength = source.readUnsignedByte(); require(source.filePointer + titleLength <= boxEnd)
                            val data = ByteArray(titleLength); source.readFully(data)
                            val title = data.toString(Charsets.UTF_8).trim().take(200).ifEmpty { "Chapter ${index + 1}" }
                            result += Chapter(ticks / 10_000, title)
                        }
                        return result.distinctBy { it.startMs }.sortedBy { it.startMs }
                    }
                    position = boxEnd
                }
                return emptyList()
            }
            scan(0,length,0)
        }
    }.getOrElse { emptyList() }
    /** FLAC Vorbis comments using CHAPTERnnn / CHAPTERnnnNAME convention. */
    private fun readFlacComments(file: File): List<Chapter> = runCatching {
        java.io.DataInputStream(file.inputStream().buffered()).use { input ->
            val magic = ByteArray(4); input.readFully(magic)
            require(magic.contentEquals(byteArrayOf(102, 76, 97, 67)))
            var total = 0; var last = false; var result = emptyList<Chapter>()
            while (!last) {
                val header = input.readUnsignedByte(); last = header and 128 != 0
                val length = (input.readUnsignedByte() shl 16) or (input.readUnsignedByte() shl 8) or input.readUnsignedByte()
                total += length; require(total <= 2 * 1024 * 1024)
                val bytes = ByteArray(length); input.readFully(bytes)
                if (header and 127 != 4) continue
                val buffer = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
                fun text(): String {
                    require(buffer.remaining() >= 4); val size = buffer.int
                    require(size >= 0 && size <= buffer.remaining()); val data = ByteArray(size); buffer.get(data)
                    return data.toString(Charsets.UTF_8)
                }
                text(); require(buffer.remaining() >= 4); val count = buffer.int; require(count in 0..4096)
                val values = mutableMapOf<String, String>(); val duplicates = mutableSetOf<String>()
                repeat(count) {
                    val value = text(); val separator = value.indexOf('=')
                    if (separator > 0) {
                        val key = value.substring(0, separator).uppercase(java.util.Locale.ROOT)
                        if (values.containsKey(key)) duplicates.add(key) else values[key] = value.substring(separator + 1)
                    }
                }
                val pattern = Regex("CHAPTER[0-9]{3,6}")
                result = values.entries.mapNotNull { (key, value) ->
                    if (!pattern.matches(key) || key in duplicates || "${key}NAME" in duplicates) return@mapNotNull null
                    val match = Regex("(\\d{2,3}):(\\d{2}):(\\d{2})\\.(\\d{3})").matchEntire(value) ?: return@mapNotNull null
                    val (h, m, sec, ms) = match.destructured
                    val hour = h.toLong(); val minute = m.toLong(); val second = sec.toLong()
                    if (minute >= 60 || second >= 60) return@mapNotNull null
                    val title = values["${key}NAME"]?.trim()?.take(200)?.takeIf { it.isNotEmpty() } ?: key
                    Chapter(((hour * 60 + minute) * 60 + second) * 1000 + ms.toLong(), title)
                }.sortedBy { it.startMs }.distinctBy { it.startMs }.take(512)
            }
            result
        }
    }.getOrElse { emptyList() }
}
