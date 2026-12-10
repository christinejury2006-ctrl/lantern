# Feature reuse matrix and integration sequence

Baseline, definitions and scoped evidence: [README](README.md), [Lore inventory](lore-inventory.md), [LightReader static evidence](lightreader-evidence.md). Test existence and runtime execution are different: only cited Crimson CI runs establish their documented emulator cases. LightReader column is static indicators, never a claim of runtime behavior.

| Feature | Lore implementation | LightReader evidence | Crimson implementation | Recommended action |
| --- | --- | --- | --- | --- |
| PDF pages/zoom | `ReaderScreen.kt` shared `PdfDocSession` around PdfRenderer; pager/list, bitmap release | MuPDF native libraries and page/view classes | `PdfReader.kt` PdfRenderer page-at-a-time and zoom; `PdfJourneyTest`, `PdfRestartTest` | Adapt serialized session/cache lifecycle ideas only after memory and cancel tests; avoid new engine now. |
| PDF nested outline / chapter page | `PdfOutline.kt` PDFium flatten depth/page, max 400; reader routes page | `getOutline`, `OutlineActivity`, `PDFBookChapter` class names | No outline in `PdfReader.kt`; explicit jump | High-value independent adapter proposal; inspect PDFium license/ABI; test nested page destinations, inaccessible files and error states. No new dependency approved. |
| PDF text search/selection | Not established in inspected PDF reader source | MuPDF search/text/selection/markup symbols | Not implemented in `PdfReader.kt` | Defer engine/API choice and text/OCR distinctions; runtime validate LightReader separately. |
| EPUB navigation/reflow | `BookIo.kt`, Compose pagination/`PageMeasure.kt` | EPUB activity/view/chapter and native library | Readium 3 navigator and locator | Keep Readium; adapt UX only, not Lore page-index architecture. |
| Progress and restore | `LanternStore.kt` page/time, restore gating | Lifecycle and reader classes, not proof of persistence | Room position revision; Readium locators and restore lock; pending-death CI | Preserve current checkpoint semantics; test delayed real JS and edition identity. |
| Bookmarks/annotations | Page marks; `AccountSync.kt` timestamp union | PDF bookmark and markup symbols, no runtime proof | Local Room bookmarks; PR #10 owns annotation adapter | Reuse scenario tests, not page-only data model; coordinate #10, don't duplicate. |
| Offline import/recovery | Import plan, batch, validation, temporary verified commit | Local-books activity; offline reading not proven | SHA-256 `ImportJournal`, private originals and recovery | Keep Crimson implementation; adapt mismatch/crash/batch tests. |
| Local eviction / lifecycle | Confirmed backup gate and optional pin in `Downloads.kt` | Unknown | #7 inventory/import; #9 lifecycle/retention/cloud work | #9 owns design; never evict only confirmed local copy; verify crash/retry/pin tests. |
| Google sign-in/Drive | GoogleAuth appData scope; DriveLibrary verify and retry | Not evaluated; no network protocol reuse | No #7 Google integration; #9 provider ownership | Adapt requirements for consent, identity and fake-transport scenarios through #9 boundaries. AppData is app-scoped, not automatic cross-app migration. |
| Upload/download queues/journals | WorkManager and disk queues; upload restarts from zero, restore resumes verified prefix | Unknown | #9 transfer queue and journaling | Do not duplicate; compare tests for retries, dropped response, account switch, interrupted restore and corruption. |
| Account/sign-out | Profile namespaces, generation invalidation, account job cancellation | Login activity only; semantics unknown | #7 local-only | Design with #9: isolate owner, preserve unsynced data, cancel/tag work, disallow stale callbacks. |
| Reader appearance | Font, size, colors/mode, timestamp-merged preferences | Settings resources and scroll direction identifiers | Readium preferences/reflow | Adapt settings UX where useful; keep Crimson locators; do not infer LightReader UI. |
| Notifications/background | WorkManager, scoped event IDs, FCM and local system notices | Some notification-related manifest permissions, no delivery evidence | Audiobook service; #9 owns transfers | Reuse event-id and retry test cases, no Lore/Firebase dependency. |
| Search/collections | Shelf filters and import planning, account snapshot | Generic search class; scope unknown | `Bookshelf.kt`, `Collections.kt`, `CatalogueRules.kt` | Keep Crimson Room query/model; sequence after storage boundary. |
| Audiobook | Outside this investigation's primary Lore reader scope | Not assessed | `Audio*` implementation already exists in #7 | Complete existing tests/ownership later; do not expand other book formats. |

## Current PR #7 / #9 collisions

Non-mutating `git merge-tree --write-tree 2355a07e359723d67e896f173ba29a52de137648 5b144d81062f58e6db0081232e608bc63276d07b` uses common base `c75a93b77ada985aedf4a0018df814aba65a60b0` and reports **seven actual content conflicts**:

1. `crimson/app/src/main/java/com/crimsonlibrary/app/LocalLibrary.kt` — #7 Room v8/revision fields versus #9 Room v13/cloud-copy, recommendations and transfer migrations. #9 owns migration evolution; plan a single ordered migration chain and data-preservation tests, not a competing schema.
2. `crimson/app/src/main/java/com/crimsonlibrary/app/ReadiumReaderActivity.kt` — #7 open-time size/SHA-256 gate, restore-quality lock and stale-callback guard versus #9 verified temporary cloud payload path/lifecycle. Agree source identity and temp ownership across recreation/final finish; do not discard either side's security/recovery semantics.
3. `crimson/app/src/main/java/com/crimsonlibrary/app/MainActivity.kt` — reader/open and cloud/lifecycle entry points need one orchestration boundary.
4. `crimson/app/src/main/java/com/crimsonlibrary/app/Bookshelf.kt` — shelf UI/query lifecycle behavior overlaps.
5. `crimson/app/src/androidTest/java/com/crimsonlibrary/app/LegacyMigrationRestartTest.kt` — migration expectations must match the agreed chain.
6. `crimson/app/src/androidTest/java/com/crimsonlibrary/app/LibraryDatabaseTest.kt` — schema/fixture changes need reconciliation.
7. `crimson/app/src/test/java/com/crimsonlibrary/app/CatalogueRulesTest.kt` — catalogue semantics overlap.

Other files, including `.github/workflows/crimson-foundation.yml`, were automatically merged in this dry run; auto-merge is **not** semantic compatibility. Re-evaluate at integration time against both current heads. PR #9 `docs/crimson/library-lifecycle-and-editions.md` is a design proposal: its Work/Edition/File separation is not yet an implemented Work table. PR #9 owns Room v13 and cloud storage. No merge, migration, code change or resolution is authorized by this research.

## Recommended order, with gates

1. **Offline reliability:** preserve original/verified copy and import journal; complete live delayed WebView callback, failure injection, device acceptance and safe lifecycle recovery. Do not close gate based on compilation or seam test.
2. **PDF and EPUB stability:** exercise page rendering limits, nested outline design and Readium restore/reflow/orientation; measure slow/large/corrupt documents. Keep existing engines until evidence supports change.
3. **Progress/bookmarks:** establish exact versus approximate outcomes, source identity and acknowledged writes; agree edition/file-scoped migration with #9 and annotation boundary with #10. Include two-process death and actual delayed capture tests.
4. **Library lifecycle/storage:** reconcile seven conflicts with #9 owners; agree archive/trash/permanent delete, private-file ownership, temporary cloud payload leases and a single validated migration path.
5. **Google Drive backup/restoration:** #9 ownership; determine provider/auth scope, appData accessibility, verified upload/download, owner isolation, fake and live-service test plans. Never promise old Lore appData is visible to Crimson.
6. **Cross-device migration:** explicit consent and export/import protocol, edition mapping, tombstone/mark deletion semantics, clock-conflict policy, failure/retry and two-account tests; no unverified server assumptions.
7. **Search, collections and management:** integrate with agreed Work/Edition/File lifecycle, preserve collection membership and query semantics; scope to PDF/EPUB.
8. **Audiobook completion:** finish and verify current subsystem after lifecycle ownership stabilizes; keep this separate from adding book formats.
9. **Reader enhancements/polish:** PDF TOC, accessible navigation, search/selection, appearance and performance, after stability evidence and dependency/license review.

At each stage, define measurable acceptance, exact tests and ownership before implementation. Physical-device testing is still mandatory; DOCX, MOBI, HTML, AZW3 and TXT remain deferred regardless of existing experimental files.
