# Crimson EPUB highlights: reader integration

## Current implementation

The Readium reader activity now owns the annotation lifecycle for the EPUB currently open:

1. The activity resolves the EPUB's BookFile row and uses its opaque ID as the annotation asset identity.
2. It creates one ReadiumEpubAnnotationBridge for the attached EpubNavigatorFragment and a fresh reader-session ID.
3. On open, it attempts to read and render saved annotations for that exact file asset.
4. The Highlight toolbar action captures Readium's current text selection.
5. Before writing, the activity verifies both the captured file ID and reader-session ID still match the active reader.
6. It writes the annotation record to private app storage, asks Readium to render the record, and only then clears the current selection.
7. The Highlights action lists the stored quote excerpts and navigates to the selected locator.

## Transitional storage decision

The current PR #7 database is Room schema v8. PR #9 has a divergent migration chain that already uses versions 9 through 13. Adding an annotation table to PR #7 now would create a migration-number collision when the branches are reconciled.

For this reader integration slice, EpubAnnotationFileStore therefore stores records in one private JSON sidecar per BookFile ID. The filename is a SHA-256 digest of that opaque ID, not a title or source path. Writes use a temporary file, flush its contents, and request an atomic same-directory replacement. If the filesystem reports that atomic moves are unsupported, the store falls back to a same-directory replacement move. Temporary files are cleaned up after either outcome.

Corrupt sidecars are retained and reported as needing recovery; opening the EPUB itself is not blocked by a sidecar read failure. A failed read prevents a subsequent upsert from overwriting the unreadable file, preserving the original bytes for recovery.

This is a local persistence adapter only. It is not included in cloud manifests, does not sync between devices, and is not a substitute for the eventual Room repository. The record DTO and file-scoped identity remain independent of this storage choice.

## Safety boundaries

- A highlight is never attached by title, author, filename, or current book ID.
- A stale selection from a prior book/session is rejected.
- Unknown anchor versions, malformed locators, quote mismatches, wrong-file records and duplicate IDs are reported as unsupported.
- Unsupported records are retained rather than silently deleted.
- The reader's existing EPUB reading-position checkpoint remains separate from annotations.
- The user's imported EPUB bytes are never modified.

## Not yet implemented or verified

- Annotation editing/deletion, notes and multiple highlight colours.
- Cloud backup/restore and cross-device migration of annotation records.
- Full device-level text selection, WebView decoration rendering and process-death acceptance.
- Room migration after PR #7 and PR #9 have a reconciled database lineage.
