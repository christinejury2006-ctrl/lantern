package com.crimsonlibrary.app.storage

/** Single source of truth for formats that can be imported directly to Drive without a local original. */
internal object CloudFirstFormatSupport {
    private val supported = setOf("PDF", "EPUB", "MOBI", "AUDIO", "AUDIO_BUNDLE", "COMIC_CBZ", "COMIC_CBR")

    fun supports(format: String): Boolean = format.uppercase() in supported

    fun mimeType(format: String): String = when (format.uppercase()) {
        "PDF" -> "application/pdf"
        "EPUB" -> "application/epub+zip"
        "MOBI" -> "application/x-mobipocket-ebook"
        "AUDIO" -> "audio/*"
        "AUDIO_BUNDLE" -> "application/zip"
        else -> "application/octet-stream"
    }
}
