package com.crimsonlibrary.app.storage

/**
 * Parses the Range header returned by Drive for an incomplete resumable upload.
 *
 * Drive reports the highest contiguous byte it has persisted, inclusive.
 * A missing Range header explicitly means that no bytes have been received.
 */
internal object DriveUploadProgress {
    fun acknowledgedOffset(rangeHeader: String?, totalBytes: Long): Long {
        require(totalBytes > 0L) { "Upload size must be positive." }
        if (rangeHeader.isNullOrBlank()) return 0L

        val match = Regex("^bytes=(\\d+)-(\\d+)$").matchEntire(rangeHeader.trim())
            ?: throw IllegalStateException("Google Drive returned an invalid upload Range header.")
        val start = match.groupValues[1].toLongOrNull()
            ?: throw IllegalStateException("Google Drive returned an invalid upload Range start.")
        val endInclusive = match.groupValues[2].toLongOrNull()
            ?: throw IllegalStateException("Google Drive returned an invalid upload Range end.")

        require(start == 0L && endInclusive >= start && endInclusive < totalBytes) {
            "Google Drive returned an out-of-bounds upload Range header."
        }
        return endInclusive + 1L
    }
}
