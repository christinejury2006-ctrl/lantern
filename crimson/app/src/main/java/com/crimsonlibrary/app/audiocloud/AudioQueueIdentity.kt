package com.crimsonlibrary.app.audiocloud

/** Validates that a Media3 item still describes the exact catalogue source and track. */
internal fun validateQueueTrackIdentity(
    mediaId: String,
    bookId: String,
    catalogueBookId: String,
    format: String,
    trackIndex: Int,
    mediaSourceSha256: String,
    catalogueSha256: String,
    mediaSourceBytes: Long,
    catalogueBytes: Long
) {
    require(bookId.isNotBlank() && bookId == catalogueBookId) {
        "A queued track points to a different book than its media identity."
    }
    require(trackIndex in 0..199 && format in setOf("AUDIO", "AUDIO_BUNDLE")) {
        "A queued track has an invalid format or track index."
    }
    require(mediaSourceSha256.matches(Regex("(?i)^[a-f0-9]{64}$")) &&
        mediaSourceSha256.equals(catalogueSha256, true) && mediaSourceBytes > 0L &&
        mediaSourceBytes == catalogueBytes) {
        "A queued track was created from a different audiobook archive than the current catalogue original."
    }
    val sourceId = mediaId.substringBefore(':')
    require(sourceId.isNotBlank() && when (format) {
        "AUDIO" -> trackIndex == 0 && mediaId == sourceId
        "AUDIO_BUNDLE" -> mediaId == "$sourceId:$trackIndex"
        else -> false
    }) {
        "A queued track's media ID and saved track index disagree."
    }
}
