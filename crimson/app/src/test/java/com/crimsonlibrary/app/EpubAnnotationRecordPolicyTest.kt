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

    @Test fun acceptsDraftOnlyForExactActiveAssetAndSession() {
        val draft = EpubHighlightDraft(
            id = "draft-1",
            fileAssetId = "file-a",
            readerSessionId = "session-1",
            locatorJson = "{}",
            quote = "A sentence from the book.",
            tintArgb = 0x66F2C94C
        )
        assertTrue(EpubAnnotationRecordPolicy.belongsToActiveSession(draft, "file-a", "session-1"))
        assertFalse(EpubAnnotationRecordPolicy.belongsToActiveSession(draft, "file-b", "session-1"))
        assertFalse(EpubAnnotationRecordPolicy.belongsToActiveSession(draft, "file-a", "session-2"))
        assertFalse(EpubAnnotationRecordPolicy.belongsToActiveSession(draft.copy(readerSessionId = ""), "file-a", ""))
    }

    @Test fun acceptsMatchingRecord() {
        assertTrue(
            EpubAnnotationRecordPolicy.isEligible(
                record(), "file-a", "A sentence from the book."
            )
        )
    }

    @Test fun rejectsDifferentFileAsset() {
        assertFalse(
            EpubAnnotationRecordPolicy.isEligible(
                record(fileAssetId = "file-b"), "file-a", "A sentence from the book."
            )
        )
    }

    @Test fun rejectsUnknownAnchorVersion() {
        assertFalse(
            EpubAnnotationRecordPolicy.isEligible(
                record(anchorVersion = ReadiumEpubAnnotationBridge.CURRENT_ANCHOR_VERSION + 1),
                "file-a", "A sentence from the book."
            )
        )
    }

    @Test fun rejectsBlankOrMismatchedQuote() {
        assertFalse(
            EpubAnnotationRecordPolicy.isEligible(
                record(quote = " "), "file-a", " "
            )
        )
        assertFalse(
            EpubAnnotationRecordPolicy.isEligible(
                record(), "file-a", "A different sentence."
            )
        )
    }

    @Test fun rejectsBlankAndDuplicateIds() {
        val seen = mutableSetOf<String>()
        assertFalse(EpubAnnotationRecordPolicy.claimId(record(id = " "), seen))
        assertTrue(EpubAnnotationRecordPolicy.claimId(record(), seen))
        assertFalse(EpubAnnotationRecordPolicy.claimId(record(), seen))
    }

    @Test fun malformedFirstRecordStillClaimsItsId() {
        val seen = mutableSetOf<String>()
        val malformedFirst = record().copy(locatorJson = "{")
        assertTrue(EpubAnnotationRecordPolicy.claimId(malformedFirst, seen))
        assertFalse(EpubAnnotationRecordPolicy.claimId(record(), seen))
    }
}
