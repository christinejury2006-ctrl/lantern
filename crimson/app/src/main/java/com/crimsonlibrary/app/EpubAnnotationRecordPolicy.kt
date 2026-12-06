package com.crimsonlibrary.app

/**
 * Pure record-level checks shared by the Readium renderer and unit tests.
 * Locator JSON parsing remains the bridge's responsibility.
 */
internal object EpubAnnotationRecordPolicy {
    fun isEligible(
        record: EpubHighlightRecord,
        expectedFileAssetId: String,
        seenIds: MutableSet<String>,
        locatorHighlight: String?
    ): Boolean {
        if (record.id.isBlank() || !seenIds.add(record.id)) return false
        if (record.fileAssetId != expectedFileAssetId) return false
        if (record.anchorVersion != ReadiumEpubAnnotationBridge.CURRENT_ANCHOR_VERSION) return false
        if (record.quote.isBlank() || locatorHighlight != record.quote) return false
        return true
    }
}
