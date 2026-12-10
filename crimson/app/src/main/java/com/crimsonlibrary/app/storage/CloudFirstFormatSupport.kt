package com.crimsonlibrary.app.storage

/** Single source of truth for formats that can be imported directly to Drive without a local original. */
internal object CloudFirstFormatSupport {
    private val supported = setOf("PDF", "EPUB", "MOBI", "AUDIO", "AUDIO_BUNDLE", "COMIC_CBZ", "COMIC_CBR")

    fun supports(format: String): Boolean = format.uppercase() in supported

    fun mimeType(format: String, displayName: String = ""): String = when (format.uppercase()) {
        "PDF" -> "application/pdf"
        "EPUB" -> "application/epub+zip"
        "MOBI" -> "application/x-mobipocket-ebook"
        "AUDIO" -> when (displayName.substringAfterLast('.', "").lowercase()) {
            "mp3" -> "audio/mpeg"
            "m4a", "m4b" -> "audio/mp4"
            "aac" -> "audio/aac"
            "flac" -> "audio/flac"
            "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            else -> "application/octet-stream"
        }
        "AUDIO_BUNDLE" -> "application/zip"
        else -> "application/octet-stream"
    }
}
