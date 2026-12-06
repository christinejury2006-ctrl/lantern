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


## Cross-PR reconciliation checkpoint (2026-12-06)

The current PR #9 branch `crimson/library-lifecycle-design` has advanced independently from PR #7 and changes `LocalLibrary.kt` substantially. Its database is Room version 13, while PR #7's current base remains version 8. PR #9 adds `BookFile` rows with stable file IDs and SHA-256 identity, plus cloud-copy and recommendation-decision tables and migrations through 8→13. Do not add an annotation migration against the older v8 schema or copy migration definitions into this branch.

The identity boundary currently present in PR #9 is:

- `Book.id`: library/catalogue book record.
- `BookFile.id`: exact imported file asset; `BookFile.sha256` is unique in the current schema.
- `Bookmark.bookId`: existing bookmark compatibility remains book-scoped and should not be repurposed for highlights.
- `ListeningPosition.fileId`: existing precedent for file-scoped playback state.

When the PRs are reconciled, the annotation record should reference `BookFile.id` (not title, filename, or `Book.id`) so highlights belong to the exact EPUB asset. Keep annotation position independent from `Book.epubLocator` / reading progress and from the legacy `Bookmark` table. A future annotation table should retain a stable annotation ID, file ID, locator JSON, quote/context, style/tint, optional note, anchor format version, created/updated timestamps and an explicit recovery/unsupported state. Deleting a file should follow the agreed file lifecycle policy; it must not silently transfer annotations to a different file merely because the title matches.

PR #9 currently reports a dirty/non-mergeable relationship against PR #7 in GitHub's pull-request metadata. That integration conflict must be resolved by its owner before a schema migration is added. This note is an architecture recommendation based on the current PR #9 branch contents, not a claim that Work/Edition entities or annotation persistence have already shipped.

## CI correction record

The first PR #10 build exposed two unresolved references to the companion anchor-version constant in the DTO default arguments. They now use the fully qualified `ReadiumEpubAnnotationBridge.CURRENT_ANCHOR_VERSION`. The adapter also checks `supportsDecorationStyle(Decoration.Style.Highlight::class)` before applying highlights, returning all requested IDs as unsupported when the navigator cannot render that style. It rejects blank or duplicate decoration IDs before submission because Readium requires IDs to be unique within a decoration group. The follow-up workflows must validate these changes; no passing result is claimed here.


## Record-policy tests

The adapter now delegates file-asset, anchor-version, quote-consistency, blank-ID and duplicate-ID checks to the pure `EpubAnnotationRecordPolicy`. JUnit coverage exercises the accepted record path and each rejection class. The bridge still owns Readium locator JSON parsing and decoration submission; this test seam does not pretend to test WebView rendering or device lifecycle behavior.

## Duplicate-ID ordering hardening

A review found an ordering edge case: if a record's locator JSON failed to parse before its ID was entered into the duplicate set, a later record with the same ID could be accepted. The bridge now claims each nonblank ID before parsing or validating the record. The first occurrence therefore owns the ID even when malformed or otherwise unsupported; later duplicates are rejected deterministically. A focused policy test covers this malformed-first-record ordering case. This remains record-policy coverage, not a full navigator/WebView integration test.

## Reader-host integration seam and stale-session guard

The existing ReadiumReaderActivity is the EPUB host: it owns the live EpubNavigatorFragment, active Book, and the selected BookFile row while opening the publication. Its current toolbar already centralizes reader actions (Contents, Marks, settings); the footer handles navigation and bookmark capture. The annotation bridge belongs beside this existing navigator, not in the separate legacy Compose EpubReader path.

The host must pass the selected BookFile.id as the bridge's fileAssetId. It must retain the bridge only for that navigator session, and on any asynchronous selection callback compare both draft identifiers against the active file and session before persisting. EpubAnnotationRecordPolicy.belongsToActiveSession now provides that exact-asset/exact-session check, with tests for a book switch, a new reader session and blank session identifiers. This protects the handoff boundary; it does not itself persist a draft or cancel platform callbacks.

The immediate integration sequence after schema reconciliation is: instantiate the bridge after the navigator is attached; expose a selection action in the existing toolbar; capture the draft on the lifecycle scope; validate the active session; persist through a file-scoped annotation repository transaction; only then show a saved state and clear selection. The marks surface should distinguish legacy bookmarks from text annotations and navigate using each record's own locator. Do not label an in-memory decoration as saved.
