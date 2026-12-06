package com.crimsonlibrary.app

import java.io.File
import java.util.zip.ZipFile

/** Preliminary classification, not a full parser or a guarantee that a file is readable. */
object FileInspector {
    fun detect(file: File, name: String): String {
        val head = file.inputStream().use { input ->
            val buffer = ByteArray(4096)
            var total = 0
            while (total < buffer.size) {
                val n = input.read(buffer, total, buffer.size - total)
                if (n <= 0) break
                total += n
            }
            buffer.copyOf(total)
        }
        require(head.isNotEmpty()) { "File is empty" }
        if (head.size >= 68 && head.copyOfRange(60,68).toString(Charsets.US_ASCII) == "BOOKMOBI") {
            val kindle = KindleContainer.inspect(file)
            require(!kindle.encrypted) { "Encrypted or DRM-protected Kindle books are not supported" }
            require(kindle.generation != KindleContainer.Generation.KF8) { "KF8/AZW3 detected; this format is not yet readable" }
            require(kindle.generation == KindleContainer.Generation.LEGACY) { "Unsupported Kindle format version ${kindle.version}" }
            require(kindle.compression in listOf(1, 2)) { "Unsupported Kindle compression (including HUFF/CDIC)" }
            MobiDocument.read(file)
            return "MOBI"
        }
        if (head.take(1024).toByteArray().toString(Charsets.ISO_8859_1).contains("%PDF-")) return "PDF"
        if (head.size >= 4 && head[0] == 0x50.toByte() && head[1] == 0x4b.toByte()) {
            return ZipFile(file).use { zip ->
                require(zip.size() <= 10000) { "ZIP has too many entries" }
                when {
                    zip.getEntry("META-INF/container.xml") != null -> "EPUB"
                    zip.getEntry("[Content_Types].xml") != null && zip.getEntry("word/document.xml") != null -> "DOCX"
                    else -> { require(AudioBundle.isAudioZip(file)) { "Unsupported ZIP archive. Only EPUB, DOCX and audiobook bundles are supported." }; "AUDIO_BUNDLE" }
                }
            }
        }
        if (name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT) in setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "wav")) return "AUDIO"
        val lower = name.lowercase(java.util.Locale.ROOT)
        val hasUtf16Bom = head.size >= 2 &&
            ((head[0] == 0xFF.toByte() && head[1] == 0xFE.toByte()) ||
             (head[0] == 0xFE.toByte() && head[1] == 0xFF.toByte()))
        if (lower.endsWith(".txt") && hasUtf16Bom) {
            // UTF-16 text naturally contains zero bytes. Validate it with the same bounded,
            // strict decoder used by the reader before bypassing the generic binary check.
            TextDocument.read(file)
            return "TXT"
        }
        require(!head.contains(0.toByte())) { "Unsupported binary format" }
        require(lower.endsWith(".txt")) { "Unsupported format. Crimson supports EPUB, PDF, MOBI, AZW3/KF8, DOCX, TXT and audiobooks." }
        return "TXT"
    }
}
