package com.crimsonlibrary.app

import android.graphics.Color
import org.json.JSONObject
import org.readium.r2.navigator.Decoration
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import java.util.UUID

/**
 * A captured EPUB selection. The locator is the authoritative anchor; quote is retained
 * separately for display and future recovery UI. This DTO deliberately does not own persistence.
 */
data class EpubHighlightDraft(
    val id: String,
    val fileAssetId: String,
    val readerSessionId: String,
    val locatorJson: String,
    val quote: String,
    val tintArgb: Int,
    val anchorVersion: Int = ReadiumEpubAnnotationBridge.CURRENT_ANCHOR_VERSION,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * Persisted representation consumed by the reader bridge. Keep this independent of Room so
 * the annotation table can be added after PR #7 / PR #9's schema and file-identity boundary
 * are reconciled.
 */
data class EpubHighlightRecord(
    val id: String,
    val fileAssetId: String,
    val locatorJson: String,
    val quote: String,
    val tintArgb: Int,
    val anchorVersion: Int = ReadiumEpubAnnotationBridge.CURRENT_ANCHOR_VERSION
)

data class EpubDecorationResult(
    val appliedIds: List<String>,
    val unsupportedIds: List<String>
)

/**
 * Thin adapter over Readium 3.0.0's SelectableNavigator and DecorableNavigator APIs.
 *
 * One instance belongs to one reader session and one exact file asset. Never reuse it when
 * switching books. The host must persist drafts before presenting a "Saved" confirmation.
 */
@OptIn(ExperimentalReadiumApi::class)
class ReadiumEpubAnnotationBridge(
    private val navigator: EpubNavigatorFragment,
    private val fileAssetId: String,
    private val readerSessionId: String = UUID.randomUUID().toString()
) {
    init {
        require(fileAssetId.isNotBlank()) { "A stable file asset ID is required." }
    }

    /** Returns null when there is no current selection or Readium cannot provide a text quote. */
    suspend fun captureSelection(tintArgb: Int = DEFAULT_HIGHLIGHT_TINT): EpubHighlightDraft? {
        val selection = navigator.currentSelection() ?: return null
        val locator = selection.locator
        val quote = locator.text.highlight?.takeIf { it.isNotBlank() } ?: return null
        return EpubHighlightDraft(
            id = UUID.randomUUID().toString(),
            fileAssetId = fileAssetId,
            readerSessionId = readerSessionId,
            locatorJson = locator.toJSON().toString(),
            quote = quote,
            tintArgb = tintArgb
        )
    }

    /** Clears the native selection after the app has handled it. */
    fun clearSelection() {
        navigator.clearSelection()
    }

    /**
     * Replaces this reader's annotation decoration group. Records for another asset, unknown
     * anchor versions, or malformed locators are reported as unsupported and remain untouched
     * in the caller's repository.
     */
    suspend fun render(records: List<EpubHighlightRecord>): EpubDecorationResult {
        val decorations = mutableListOf<Decoration>()
        val unsupported = mutableListOf<String>()

        if (!navigator.supportsDecorationStyle(Decoration.Style.Highlight::class)) {
            return EpubDecorationResult(
                appliedIds = emptyList(),
                unsupportedIds = records.map { it.id }
            )
        }

        val seenIds = mutableSetOf<String>()
        records.forEach { record ->
            // Decoration IDs must be unique within Readium's group. Reject duplicate or blank
            // IDs rather than allowing one saved record to overwrite another unpredictably.
            if (record.id.isBlank() || !seenIds.add(record.id)) {
                unsupported += record.id
                return@forEach
            }
            if (record.fileAssetId != fileAssetId || record.anchorVersion != CURRENT_ANCHOR_VERSION) {
                unsupported += record.id
                return@forEach
            }
            val locator = runCatching {
                Locator.fromJSON(JSONObject(record.locatorJson))
            }.getOrNull()
            if (locator == null || record.quote.isBlank() || locator.text.highlight != record.quote) {
                unsupported += record.id
                return@forEach
            }
            decorations += Decoration(
                id = record.id,
                locator = locator,
                style = Decoration.Style.Highlight(
                    tint = record.tintArgb.takeIf { it != Color.TRANSPARENT } ?: DEFAULT_HIGHLIGHT_TINT
                ),
                extras = mapOf("fileAssetId" to record.fileAssetId)
            )
        }

        navigator.applyDecorations(decorations, ANNOTATION_DECORATION_GROUP)
        return EpubDecorationResult(
            appliedIds = decorations.map { it.id },
            unsupportedIds = unsupported
        )
    }

    companion object {
        const val CURRENT_ANCHOR_VERSION = 1
        const val ANNOTATION_DECORATION_GROUP = "crimson-user-annotations"
        const val DEFAULT_HIGHLIGHT_TINT: Int = 0x66F2C94C
    }
}
