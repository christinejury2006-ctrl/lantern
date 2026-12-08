# Crimson EPUB highlights: reader integration

## Current implementation

The Readium reader activity owns the annotation lifecycle for the EPUB currently open:

1. The activity resolves the EPUB's `BookFile` row and uses its opaque ID as the exact annotation asset identity.
2. It creates one `ReadiumEpubAnnotationBridge` for the attached `EpubNavigatorFragment` and a fresh reader-session ID.
3. On open, it reads saved annotations through `EpubAnnotationRepository` and renders eligible records in Readium.
4. The Highlight toolbar action captures Readium's current text selection.
5. Before writing, the activity verifies that both the captured file ID and reader-session ID still match the active reader.
6. It persists the record through the Room repository, asks Readium to render it, and only then clears the current selection.
7. The Highlights action lists stored quote excerpts and navigates to the selected locator.

## Persistence and migration

Annotations are **Room-backed**, not JSON sidecars.

- Room entity/table: `EpubAnnotation` / `epub_annotations`.
- Exact ownership: `epub_annotations.fileAssetId` references `book_files.id`, with `ON DELETE CASCADE`.
- Repository: `EpubAnnotationRepository`, which scopes reads, upserts and deletes to the exact file asset.
- Current database schema: **version 15**.
- Migration: `MIGRATION_14_15` creates the annotation table and its `fileAssetId` and `updatedAt` indexes.
- The consolidated migration lineage includes the reconciled v8/v9 and v13/v14 transitions. Do not reintroduce the old branch-divergence warning or create a competing migration chain.

The reader bridge DTOs remain independent of Room. This is an intentional boundary: Readium capture/rendering does not own persistence, and the Room repository does not depend on navigator lifecycle objects.

## Safety boundaries

- A highlight is never attached by title, author, filename or current book ID.
- A stale selection from a prior book/session is rejected.
- Unknown anchor versions, malformed locators, quote mismatches, wrong-file records and duplicate IDs are reported as unsupported.
- Unsupported records are retained rather than silently deleted.
- The reader's EPUB reading-position checkpoint remains separate from annotations.
- Deleting the owning BookFile cascades its annotations.
- The user's imported EPUB bytes are never modified.

## Not yet implemented or verified

- Annotation editing/deletion, notes and multiple highlight colours.
- End-to-end Drive backup/restore and cross-device annotation recovery. Manifest representation may exist, but it must not be described as complete until the restore path writes records through the Room repository and acceptance tests prove the round trip.
- Full physical-device text selection, WebView decoration rendering across diverse EPUBs, and broad process-death acceptance.

## Maintenance rule

Do not revive `EpubAnnotationFileStore`, per-book JSON sidecars, or the obsolete Room-v8 migration-collision rationale. Any future annotation persistence change must extend the current Room v15 lineage with a forward migration and migration/restore tests.