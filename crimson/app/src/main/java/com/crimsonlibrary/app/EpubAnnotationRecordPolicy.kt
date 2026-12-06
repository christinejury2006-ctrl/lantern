package com.crimsonlibrary.app

/**
 * Pure record-level checks shared by the Readium renderer and unit tests.
 * Locator JSON parsing remains the bridge's responsibility.
 */
internal object EpubAnnotationRecordPolicy {
    /**
     * A selection callback may finish after the user has switched books or reopened the reader.
     * Only accept drafts still owned by the exact active asset and reader session.
     */
    fun belongsToActiveSession(
        draft: EpubHighlightDraft,
        activeFileAssetId: String,
        activeReaderSessionId: String
    ): Boolean =
        draft.fileAssetId.isNotBlank() &&
            draft.readerSessionId.isNotBlank() &&
            draft.fileAssetId == activeFileAssetId &&
            draft.readerSessionId == activeReaderSessionId

    /**
     * Claims an ID before parsing or validating the rest of a record. This prevents a malformed
     * first occurrence from allowing a later record with the same ID to win by ordering.
     */
    fun claimId(record: EpubHighlightRecord, seenIds: MutableSet<String>): Boolean =
        record.id.isNotBlank() && seenIds.add(record.id)

    fun isEligible(
        record: EpubHighlightRecord,
        expectedFileAssetId: String,
        locatorHighlight: String?
    ): Boolean {
        if (record.fileAssetId != expectedFileAssetId) return false
        if (record.anchorVersion != ReadiumEpubAnnotationBridge.CURRENT_ANCHOR_VERSION) return false
        if (record.quote.isBlank() || locatorHighlight != record.quote) return false
        return true
    }
}
