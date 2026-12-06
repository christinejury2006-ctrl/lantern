package com.crimsonlibrary.app

import java.io.File
import java.util.zip.ZipFile

/** Signature-first classification. Format-specific readers perform their own bounded validation. */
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
        if (head.size >= 68 && head.copyOfRange(60, 68).toString(Charsets.US_ASCII) == "BOOKMOBI") {
            val kindle = KindleContainer.inspect(file)
            require(!kindle.encrypted) { "Encrypted or DRM-protected Kindle books are not supported" }
            require(kindle.generation != KindleContainer.Generation.KF8) { "AZW3/KF8 is not a supported Crimson format" }
            require(kindle.generation == KindleContainer.Generation.LEGACY) { "Unsupported Kindle format version ${kindle.version}" }
            require(kindle.compression in listOf(1, 2)) { "Unsupported Kindle compression (including HUFF/CDIC)" }
            MobiDocument.read(file)
            return "MOBI"
        }
        if (head.take(1024).toByteArray().toString(Charsets.ISO_8859_1).contains("%PDF-")) return "PDF"

        val extension = name.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
        if (ComicArchive.isRarSignature(head)) {
            ComicArchive.validate(file, ComicArchive.CBR)
            return ComicArchive.CBR
        }
        if (head.size >= 4 && head[0] == 0x50.toByte() && head[1] == 0x4b.toByte()) {
            return ZipFile(file).use { zip ->
                require(zip.size() <= 50000) { "Archive has too many entries" }
                when {
                    zip.getEntry("META-INF/container.xml") != null -> "EPUB"
                    extension == "cbz" || runCatching { ComicArchive.validate(file, ComicArchive.CBZ) }.isSuccess -> {
                        ComicArchive.validate(file, ComicArchive.CBZ)
                        ComicArchive.CBZ
                    }
                    else -> {
                        require(AudioBundle.isAudioZip(file)) { "Unsupported archive. Crimson supports EPUB, PDF, MOBI, audiobooks and comics." }
                        "AUDIO_BUNDLE"
                    }
                }
            }
        }
        if (extension in setOf("mp3", "m4a", "m4b", "aac", "flac", "ogg", "wav")) return "AUDIO"
        require(false) { "Unsupported format. Crimson supports PDF, EPUB, MOBI, audiobooks and comics." }
        return ""
    }
}
