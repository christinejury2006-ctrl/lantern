# Multi-feature reader and discovery pass — 2026-12-02

Changes in this pass:
- MOBI reader: device-local 80–160% text-size controls scale paragraph text, headings, line height, and explicit run sizes without changing paragraph identities, bookmarks or progress. `MobiReader.kt`, `MobiTextSizing.kt`, `MobiTextSizingTest.kt`.
- PDF reader: failed page renders can be retried in place; a changed file path also triggers a new render. `PdfReader.kt`.
- Google Books discovery: replacement loads retain personalized seed results, request at least one genre wave, and keep the existing visible shelf/cache on an incomplete replacement. Incomplete paging preserves the previous committed generation for retry instead of persisting a partial pool. `GoogleBooksDiscoveryDialog.kt`, `RecommendationPageLoader.kt`, `RecommendationReplacementTest.kt`.

Validation: `python3 crimson/tests/check_phase0.py` passed (4 tests). Staged diff whitespace check performed before commit. This environment has no Java/Android SDK, so new and existing JVM, Android, UI and device tests were not run. The Python checks do not exercise these features.

Integration: tracked files above were staged from committed HEAD to avoid overwriting shared dirty edits; reconcile those edits when integrating. No storage, schema, or audio changes were made. Verify MOBI controls at large system font, viewport and saved progress after size changes, PDF retry after transient errors, discovery partial failures, cache subject changes, cancellation and paging with a real provider. Reader reliability on heavy documents, offline migration, Drive backup/restore, storage eviction and remaining acceptance matrix items remain open; this is not a completion claim.
