# Comic, PDF cover, and edition search batch — 2026-12-02

## Changes
- `ComicArchive.kt`: retain original archive entry names when opening pages with backslash paths; reject duplicate normalized page paths instead of silently opening an ambiguous page. Bound CBR entry counts and solid replay output, reject invalid/split replay entries, and validate raster dimension. These restrictions can reject ambiguous or oversized archives instead of guessing page identity.
- `ComicReader.kt`: retry indexing or rendering after an error, and clear old page state while indexing a changed/retried archive.
- `PdfPageSizing.kt`, `BookMetadata.kt`: fit generated PDF covers within 400 by 800 without stretching tall pages; existing reader raster limits unchanged.
- `EditionSearch.kt`: manual edition lookup can match ISBNs/ASINs with or without hyphens, still requiring explicit user confirmation and all query terms.
- `ComicArchivePathTest.kt`, `PdfPageSizingTest.kt`, `EditionSearchTest.kt`: targeted tests for these changes.

## Verification and integration
`python3 crimson/tests/check_phase0.py`: four checks passed; these do not exercise the changed features. Staged diff whitespace check passed. Java, Android SDK and an emulator are unavailable here; JVM and Android tests, CBR/CBZ real-world fixtures, visual PDF cover fidelity, and retry journeys remain unrun. Shared dirty edits were preserved; the integration assistant should reconcile staged HEAD-derived files with its worktree changes. No schema, storage-policy, cloud, or audio files were changed. CBR compatibility and archive resource safety need corpus/fault testing; the bounded replay sink is not a substitute for device stress tests. Safe eviction, cloud restoration and catalogue reconciliation, reading journeys and other acceptance items remain open.
