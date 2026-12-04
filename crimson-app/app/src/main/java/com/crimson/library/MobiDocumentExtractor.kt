package com.crimson.library

import android.os.ParcelFileDescriptor
import android.util.Base64
import com.crimson.library.mobi.KF6Book
import com.crimson.library.mobi.KF8Book
import com.crimson.library.mobi.MobiBook
import com.crimson.library.mobi.MobiReader
import java.io.ByteArrayOutputStream
import java.io.File

data class MobiExtraction(
    val title: String,
    val author: String,
    val publisher: String,
    val description: String,
    val language: String,
    val html: String,
    val coverBytes: ByteArray?,
    val coverExtension: String?
)

object MobiDocumentExtractor {
    private const val MAX_TEXT_BYTES = 64 * 1024 * 1024
    private const val MAX_INLINE_IMAGE_BYTES = 12 * 1024 * 1024

    fun extract(file: File): MobiExtraction {
        require(file.isFile && file.length() in 1..(512L * 1024L * 1024L)) {
            "This Kindle book is missing, empty or larger than Crimson's import limit."
        }
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        var book: MobiBook? = null
        try {
            book = MobiReader().readMobi(descriptor)
            val metadata = book.metadata
            var markup = extractStructuredText(book)
            require(markup.toByteArray(book.charset).size <= MAX_TEXT_BYTES) {
                "This Kindle book expands beyond Crimson's safe reading limit."
            }
            markup = markup.replace(Regex("(?is)</?(?:html|head|body)\\\\b[^>]*>"), "")
            require(markup.isNotBlank()) {
                "Crimson could not extract readable text. This book may be DRM-protected or use an unsupported Kindle format."
            }
            markup = inlineResources(markup, book)
            markup = markup.replace(Regex("(?is)<script\\b[^>]*>.*?</script\\s*>"), "")
                .replace(Regex("(?is)<iframe\\b[^>]*>.*?</iframe\\s*>"), "")
            val style = """
                <meta name="viewport" content="width=device-width, initial-scale=1">
                <style>
                body{background:#f2e5cd!important;color:#29212b!important;font-family:Georgia,serif!important;
                     font-size:18px;line-height:1.8;padding:22px 20px 48px}
                img{max-width:100%;height:auto} a{color:#64283f}
                </style>
            """.trimIndent()
            val html = if (Regex("(?i)<head\\b").containsMatchIn(markup)) {
                markup.replaceFirst(Regex("(?i)</head\\s*>"), "$style</head>")
            } else {
                "<!doctype html><html><head><meta charset=\"utf-8\">$style</head><body>$markup</body></html>"
            }
            val cover = runCatching { book.getCover() }.getOrNull()
            val extension = cover?.let { extensionFor(it) }
            return MobiExtraction(
                title = metadata.title.ifBlank { file.nameWithoutExtension },
                author = metadata.author.joinToString(", "),
                publisher = metadata.publisher,
                description = metadata.description,
                language = metadata.language,
                html = html,
                coverBytes = cover,
                coverExtension = extension
            )
        } finally {
            if (book != null) runCatching { book.close() } else runCatching { descriptor.close() }
        }
    }

    private fun extractStructuredText(book: MobiBook): String {
        val sectionCount = when (book) {
            is KF8Book -> book.sections.size
            is KF6Book -> book.sections.size
            else -> 0
        }
        if (sectionCount == 0) {
            val output = ByteArrayOutputStream()
            val input = book.getTextRecordInputStream()
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                require(output.size().toLong() + count <= MAX_TEXT_BYTES) {
                    "This Kindle book expands beyond Crimson's safe reading limit."
                }
                output.write(buffer, 0, count)
            }
            return String(output.toByteArray(), book.charset)
        }
        require(sectionCount <= 20_000) { "This Kindle book contains too many sections." }
        return buildString {
            repeat(sectionCount) { index ->
                val fragment = when (book) {
                    is KF8Book -> book.getSectionText(book.sections[index])
                    is KF6Book -> book.getSectionText(book.sections[index])
                    else -> ""
                }
                if (fragment.isNotBlank()) {
                    require(length.toLong() + fragment.length <= MAX_TEXT_BYTES) {
                        "This Kindle book expands beyond Crimson's safe reading limit."
                    }
                    append(fragment).append('\\n')
                }
            }
        }
    }

    private fun inlineResources(markup: String, book: MobiBook): String {
        val tokens = Regex("""kindle:embed:[^"'\s<>]+|recindex:\d+""")
            .findAll(markup).map { it.value }.distinct().take(256).toList()
        var result = markup
        for (token in tokens) {
            val bytes = runCatching {
                when (book) {
                    is KF8Book -> book.getResourceByHref(token)
                    is KF6Book -> book.getResourceByHref(token)
                    else -> null
                }
            }.getOrNull() ?: continue
            if (bytes.isEmpty() || bytes.size > MAX_INLINE_IMAGE_BYTES) continue
            val mime = Regex("mime=([^&]+)").find(token)?.groupValues?.get(1)
                ?: mimeFor(bytes)
            val uri = "data:$mime;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
            result = result.replace(token, uri)
        }
        return result
    }

    private fun extensionFor(bytes: ByteArray): String? = when (mimeFor(bytes)) {
        "image/jpeg" -> "jpg"
        "image/png" -> "png"
        "image/gif" -> "gif"
        "image/webp" -> "webp"
        else -> null
    }

    private fun mimeFor(bytes: ByteArray): String = when {
        bytes.size >= 8 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "image/png"
        bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "image/jpeg"
        bytes.size >= 6 && String(bytes, 0, 3) == "GIF" -> "image/gif"
        bytes.size >= 12 && String(bytes, 0, 4) == "RIFF" && String(bytes, 8, 4) == "WEBP" -> "image/webp"
        else -> "application/octet-stream"
    }
}
