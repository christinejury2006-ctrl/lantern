package com.crimsonlibrary.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EpubAnnotationRecordPolicyTest {
    private fun record(
        id: String = "highlight-1",
        fileAssetId: String = "file-a",
        quote: String = "A sentence from the book.",
        anchorVersion: Int = ReadiumEpubAnnotationBridge.CURRENT_ANCHOR_VERSION
    ) = EpubHighlightRecord(
        id = id,
        fileAssetId = fileAssetId,
        locatorJson = "{}",
        quote = quote,
        tintArgb = 0x66F2C94C,
        anchorVersion = anchorVersion
    )

    @Test fun acceptsMatchingRecord() {
        assertTrue(
            EpubAnnotationRecordPolicy.isEligible(
                record(), "file-a", mutableSetOf(), "A sentence from the book."
            )
        )
    }

    @Test fun rejectsDifferentFileAsset() {
        assertFalse(
            EpubAnnotationRecordPolicy.isEligible(
                record(fileAssetId = "file-b"), "file-a", mutableSetOf(), "A sentence from the book."
            )
        )
    }

    @Test fun rejectsUnknownAnchorVersion() {
        assertFalse(
            EpubAnnotationRecordPolicy.isEligible(
                record(anchorVersion = ReadiumEpubAnnotationBridge.CURRENT_ANCHOR_VERSION + 1),
                "file-a", mutableSetOf(), "A sentence from the book."
            )
        )
    }

    @Test fun rejectsBlankOrMismatchedQuote() {
        assertFalse(
            EpubAnnotationRecordPolicy.isEligible(
                record(quote = " "), "file-a", mutableSetOf(), " "
            )
        )
        assertFalse(
            EpubAnnotationRecordPolicy.isEligible(
                record(), "file-a", mutableSetOf(), "A different sentence."
            )
        )
    }

    @Test fun rejectsBlankAndDuplicateIds() {
        val seen = mutableSetOf<String>()
        assertFalse(
            EpubAnnotationRecordPolicy.isEligible(
                record(id = " "), "file-a", seen, "A sentence from the book."
            )
        )
        assertTrue(
            EpubAnnotationRecordPolicy.isEligible(
                record(), "file-a", seen, "A sentence from the book."
            )
        )
        assertFalse(
            EpubAnnotationRecordPolicy.isEligible(
                record(), "file-a", seen, "A sentence from the book."
            )
        )
    }
}
