# Crimson EPUB annotation adapter spike

**Branch:** `chatgpt/crimson-epub-annotation-spike`  
**Base:** PR #7 head `8cf4126dc4f66118d625279c07806b09c554d64a`  
**Scope:** Readium 3.0.0 selection capture and decoration rendering only.  
**Persistence:** deliberately not wired; no Room schema change.

## Verified Readium API surface

The app pins `org.readium.kotlin-toolkit:readium-navigator:3.0.0`. The corresponding upstream tag exposes:

- `EpubNavigatorFragment : SelectableNavigator, DecorableNavigator`.
- `SelectableNavigator.currentSelection(): Selection?` and `clearSelection()`.
- `Selection(locator, rect)`, where the locator identifies the selected publication content.
- `DecorableNavigator.applyDecorations(decorations, group)`.
- `Decoration(id, locator, style, extras)`.
- `Decoration.Style.Highlight(tint: Int, isActive: Boolean)`.

These were checked against the Readium Kotlin Toolkit **3.0.0** source tag, not inferred from current documentation:
- `readium/navigator/src/main/java/org/readium/r2/navigator/SelectableNavigator.kt`
- `readium/navigator/src/main/java/org/readium/r2/navigator/DecorableNavigator.kt`
- `readium/navigator/src/main/java/org/readium/r2/navigator/epub/EpubNavigatorFragment.kt`

## What this increment adds

`ReadiumEpubAnnotationBridge` is a thin adapter bound to one navigator instance, one exact file asset ID, and one reader-session ID.

- Captures Readium's current selection as a versioned locator JSON plus the selected quote.
- Keeps the exact file asset ID and reader-session ID on the draft to prevent accidental cross-book/session attachment.
- Clears the native selection only when the host chooses to do so.
- Converts stored records back into Readium highlight decorations in a dedicated group.
- Reports malformed, wrong-asset and unknown-version records as unsupported instead of silently dropping them from the caller's repository.
- Replaces the decoration group as a complete snapshot, following Readium's API contract.

## Deliberate boundaries

- No database entity, DAO, migration, sync, note editor, highlight list UI or confirmation flow.
- No source EPUB bytes are modified.
- No quote-based fuzzy re-anchoring is claimed. The Readium locator is the anchor; quote is retained for display and later recovery.
- No stale callback can be persisted by this class: the host must compare the draft's `fileAssetId` and `readerSessionId` with its active reader session before saving.
- A "Saved" message must wait until a repository transaction succeeds. Capturing a draft is not persistence.

The existing PR #7 `Bookmark` table remains untouched. PR #9 owns the newer Work/Edition/File identity and database evolution. The eventual annotation foreign key must be agreed against that model before adding Room tables.

## Required device/emulator acceptance before product integration

1. Select text in a real EPUB and verify the captured quote and locator match the visible selection.
2. Apply a decoration and verify it follows the selected passage through navigation and reflow.
3. Reopen the same file asset and re-render the decoration from a stored record.
4. Change font size, theme, line height and margins; verify exact, approximate or unsupported status rather than silently moving the mark.
5. Switch rapidly between two EPUBs while a selection is pending; reject a draft whose asset/session IDs no longer match.
6. Feed malformed locator JSON, unknown anchor version and another asset's record; preserve them and report them unsupported.
7. Verify no decoration is rendered for an unsupported record and the original EPUB SHA-256 is unchanged.

This spike is an adapter/API proof, not a completed annotation feature. Room persistence and end-user controls remain the next integration slice after PR #9's identity contract is reconciled.
