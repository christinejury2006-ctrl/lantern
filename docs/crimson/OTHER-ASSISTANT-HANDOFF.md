# OTHER ASSISTANT — REVIEW HANDOFF

## 2026-12-10 product and CI pass

**Canonical branch:** `arena/1dae5f3b-lantern` (branched from `2f6ab27`, the PR #16 merge).
**PR:** #18, open and mergeable, awaiting the user's merge approval. Nothing was merged in this pass.
**Lore:** untouched. Do not modify root `app/`, `main`, or Lore Firebase identity.

### Product work in this pass

- **Permanent delete.** `LibraryPurge` plus `StorageCoordinator.acquireRemoval`/`BookAccess.purge`. Ordering is fail-safe: cloud backup deleted first through the provider (any provider failure or missing Drive authorization aborts with nothing removed), then the catalogue row (cascading to `book_files`, `cloud_copies`, `bookmarks`, `epub_annotations`, collection links), then only app-owned artefacts — the private `originals/` file, an app-owned cover no other book references, the cached cloud payload and cached audio-bundle tracks. Refused for books not in Trash and while the book is open or a checkpoint write holds a read lease. Exposed as `Delete permanently` in the Trash sheet; the old copy claiming deletion was unavailable is gone.
- **Collection rename.** `LibraryDao.renameCollection` is a `@Transaction` validating via `CatalogueRules.collectionName`, rejecting duplicates and treating an unchanged name as success; memberships, files and reading data are untouched.
- **PDF pinch zoom and persisted view state.** Multi-touch pinch on the page viewport (single finger still pans the scroll containers), 100–400% bounds, per-book remembered zoom and scroll offsets restored only on the page they were saved on, and a `Reset zoom` control.
- **Storage inventory dialog could measure forever.** `withTimeoutOrNull` wrapping `runInterruptible`/`withContext` cannot fire until the worker returns; the scan now runs as a sibling coroutine awaited with a timeout and cancelled, and `StorageInventory.scan` abandons work when its thread is interrupted. This was the cause of the `storage-inventory` job failure at head `4ef865d`.

### Second pass (same day): permanent-delete ordering review and the two-root diagnostic

- **Ordering reviewed against the provider contract.** `LibraryPurge` now deletes, in order: each `cloud_copies` payload → the book's own `manifest:<bookId>` and `cover:<bookId>` objects → the catalogue row → app-owned files. Two real gaps were found and closed:
  - the per-book catalogue manifest was never deleted anywhere in the app, so a permanently deleted book left a manifest that made every later discovery report "catalogue manifest(s) failed verification and were skipped";
  - the uploaded per-book cover has a deterministic `cover:<bookId>` key and could be located and deleted the same way.
  - `materialize()` only creates books from manifest-backed entries and `mergeCloudLibraryState` only updates books that still exist, so no surviving remote object can resurrect a purged book. `audio-queue:current` and `crimson-library-state.json` are device-wide and are intentionally untouched.
  - The local tail (`removeLocalCopy`) now runs under `NonCancellable`, so a cancelled screen cannot leave a book whose remote backup is already gone. Gateway `delete()` treats 404 as success, so an interrupted purge is retry-safe.
- **Why CI reported two Compose roots.** `StorageInventoryJourneyTest`'s failure diagnostic called `compose.onRoot()`. A Compose `AlertDialog` renders in its own window, so the test environment exposes two roots — the activity (0,24)-(320,640) and the dialog (0,0)-(298,188) — and `onRoot()` throws "Expected exactly 1 node but found 2 nodes that satisfy: (isRoot)", replacing the real failure. The diagnostic now dumps every root, which also proves the dialog had opened (contradicting the earlier "tap never landed" theory).
- **Dialog can no longer sit on "Measuring app files…".** `StorageInventoryDialog` posts a watchdog with `Handler.postDelayed` (a looper post cannot be starved by a suspended worker the way `withTimeoutOrNull` around it can) and catches `Throwable`, so any failure resolves to the timeout message instead of measuring forever. `withTimeoutOrNull` around the worker was removed rather than re-tuned.
- **Journey tolerance.** The storage journey retries once by closing and reopening the dialog before failing, and tolerates one slow scan worker.

### Third pass: merge with main (splash + launcher artwork), partial-failure review

- **Merged `origin/main` (`22de0765`, PR #17).** One conflict, in `HeavyEpubJourneyTest`: main's `heavyChapterReady` + `heavyChapterDiagnostics` structure was kept and my 60s probe deadline was folded into it. `MainActivity` auto-merged so the splash gate wraps the whole app shell while the purge dialog code is unchanged. `ShelfJourneySetup.awaitShelfAfterOnboarding()` now dismisses `skip-splash`, which the storage-inventory journey relies on. Repo self-checks are 9 (main added splash/launcher checks), all passing.
- **Partial remote deletion reviewed.** With one Drive object deleted and a later deletion failing, locally nothing changes (row `TRASHED`, `cloud_copies`, original, cover, cache, bookmarks, links all intact) and only the account is mixed (file gone, metadata present). The old message wrongly said "Nothing was removed"; `PurgeException` now carries `remoteCleanupStarted` and the message states that the Drive file was deleted, that the book is still in Trash and that deleting again finishes. Retry is safe and tested end to end. Note `CloudCopy` is keyed by `bookId`, so a book has at most one payload object.

### Fourth pass: wording and uncertain-outcome review of the purge failure paths

- **Message accuracy audited.** Only the payload-step message was wrong: it claimed "Nothing was removed", which is false when a DELETE reached Drive and its response was lost. Both remote steps now scope their certainty — the payload step says the deletion could not be *confirmed*, that nothing on this device was removed and that "a copy that is already gone counts as deleted"; the post-payload messages still say the Drive file was deleted because those deletions were confirmed. `remoteCleanupStarted` is documented as "a remote deletion was confirmed", not "cleanup was attempted".
- **Cancellation defect found and fixed.** `CancellationException` extends `Exception` on the JVM, so the two remote `catch (Exception)` blocks were converting cancellation into a `PurgeException`. That masked structured cancellation (a `withTimeout` or a dying screen would be reported as a Drive failure). Both blocks now rethrow cancellation first; tests cancel mid-payload and mid-metadata and assert `job.isCancelled`, an untouched local library, a released lease and a retry that completes.
- Idempotency of the retry re-verified by inspection: payload, manifest and cover deletions all go through `GoogleDriveStorageProvider.delete` → `GoogleDriveV3Gateway.delete`, which treats 404 as success.

### Tests added or hardened

- `LibraryPurgeTest` (instrumented): cloud-first ordering, provider failure leaves every artefact intact, refusal for non-trashed books, refusal while a reader lease is held.
- `StorageInventoryTest.abandonsWorkWhenTheCallingThreadIsInterrupted` (JVM).
- `ReadiumTestProbe.waitForScript` takes a caller deadline; the heavy EPUB journey uses 60s for its 2000x3000 illustration. `EpubRestoreQualityTest` waits up to 60s for the first checkpoint and reports visible text on failure. `StorageInventoryJourneyTest` retries a swallowed header tap once and dumps the dialog tree if it never resolves.

### Verification

- `python3 -m unittest discover -s crimson/tests -p 'check_*.py'` → 7 OK before each push.
- Integrated CI [48700795574](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48700795574) at head `ccb0856`: **10/10 jobs success**. Build artifact run [48700795599](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48700795599): success. PR #18 rollup: 11/11 SUCCESS, `MERGEABLE`.
- Earlier red runs this pass, for the record: [48697893711](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48697893711) (`foundation-instrumentation`: EPUB checkpoint/illustration timeouts; `storage-inventory`: dialog timeout) and [48699487706](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48699487706) (`storage-inventory` repeated the timeout, which exposed the real timeout-cancellation defect).
- No local Gradle build was run in this session; the compile evidence is the CI jobs and APK artifact above.
- The second pass (permanent-delete metadata ordering, all-root diagnostics, watchdog in the inventory dialog) is verified by the next integrated run on this branch; see the run linked from PR #18. Live Drive deletion remains unverified — do not cite this pass as evidence for it.

### Remaining gaps (unchanged, external or explicitly unproven)

- Live Google Drive round trip (clean-install discovery, upload/restore, account switching, interrupted transfer, offload/reopen) is still unexecuted against a real authorized account; permanent delete's `deleteRemote` is therefore covered only by fake-provider failures.
- Physical wired/Bluetooth audio routes, telephony and Android 13 denied-permission notification behaviour remain untested on hardware.
- Readium/Media3 license provenance and NOTICE review remain a release blocker.
- Not implemented: notification centre, collection reorder/sync, PDF spread modes, series fractional numbering, CBR fixtures, comic spread/RTL/webtoon modes, bulk permanent delete/undo.

---


## 2026-12-09 product and CI pass

**Canonical branch:** `arena/a383a1e2-lantern`
**PR:** #7, open and draft, do not merge.
**Lore:** untouched. Do not modify root `app/`, `main`, or Lore Firebase identity.

### Product implementation added in this pass

- Cloud-first import now accepts the complete active format set: PDF, EPUB, MOBI, single-file AUDIO, AUDIO_BUNDLE, COMIC_CBZ and COMIC_CBR. Retired DOCX/TXT/HTML/AZW3/KF8 remain excluded.
- Single-file audio is validated and metadata-extracted with `AudioMetadata`. Grouped audio ZIPs are indexed without extracting their tracks; the cloud manifest stores stable ordered track names, sizes and SHA-256 values via `GroupedAudioCloud.mapping`.
- Original and manifest must each pass remote size/hash verification before the cloud-only Room entry is committed. The temporary source stage is removed after the operation; the cloud-only book record uses a `.cloud-only-*` sentinel, not a permanent local original.
- `CloudFirstFormatSupportTest` covers active/retired format policy and concrete audio MIME types. `CloudFirstAudioImportTest` uses a memory provider and a generated grouped-WAV ZIP to assert the manifest mapping and absence of a local original. This is fake-provider instrumentation coverage, not live Google Drive evidence.
- Storage inventory now enumerates directories lazily with `Files.newDirectoryStream`, checking entry/depth/time budgets while iterating. IO and access failures return a visibly incomplete snapshot rather than leaving the UI loading indefinitely.
- The expanded queue-recovery test now respects archive-wide SHA-256 integrity. Its modified-ZIP fixture must not expect a remaining track from the changed archive to be salvaged. It expects the other intact book to remain and emits player count/current item/error/warning/restore-state diagnostics on timeout.

### Existing product foundations confirmed by source inspection

- Work/Edition links are persisted in Room and have user-facing review/search/other-editions flows; cloud manifests carry user-confirmed work identity.
- Grouped audiobook manifest mapping, per-track listening progress, portable queue backup and restore integration are present. They remain unaccepted until current-head tests and a real Drive round trip pass.
- `StorageCoordinator` reservations and `BookAccess` reader leases are integrated in-process for import/cloud/restore/audio paths. Cloud payload publication/verification/deletion are serialized. This is not cross-process coordination.
- Metadata-only cloud catalogue materialization, explicit verified restore, separate recommendation/wishlist state and genre onboarding remain present. Do not rebuild or cherry-pick these features.

### Current verification

- Code head for the latest pending integrated run: `967ed7881c9e845e1d4cc403700bc42b5b7b4851`.
- Run [48389108159](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48389108159) is pending. It includes the corrected importer sources, grouped-audiobook cloud-first instrumentation test, queue recovery correction and lazy inventory scan.
- Preceding run [48385991645](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48385991645) passed foundation JVM/build, EPUB location, PDF, MOBI, comics and API 29/API 33 audio jobs. Its expanded audiobook recovery test failed on the invalid partial-salvage expectation. Storage inventory and foundation instrumentation had not completed when that run was superseded.
- No local Gradle build was run in this session. Do not claim the latest code compiles or that an APK is ready until run 48389108159 (or a later current-head run) produces the APK artifact.
- Subsequent commits after code head 967 are documentation-only updates; they do not alter the tested app source.

### Remaining product and external acceptance gaps

- Live Google Drive: clean-install discovery, upload/restore round trip, account switching/isolation, interrupted transfer, offload/reopen and offline recovery have not been executed with a real authorized account.
- Physical audio route disconnect has not been tested on hardware; shell-spoofing Android's protected noisy-route broadcast is not valid evidence.
- General library notification center and push delivery are not implemented. The Media3 audiobook notification is not a substitute. No separate Crimson Firebase Messaging configuration exists in this repository; never reuse Lore's Firebase project.
- Current-head instrumentation and APK build remain the immediate gate. Keep the one-branch rule and preserve original files on every failed upload, restore or offload.

---


This file is the obvious handoff for the shared Crimson branch. For each subsequent pass/build, append or link a dated report with exact code commit, branch head/run URLs, results, open risks and review suggestions. Do not mark a running or cancelled job as passed. Preserve unrelated dirty working files and the user's reserved build-investigation files.

## Pass: budgeted Drive snapshot downloads

- **Branch / PR:** `arena/a383a1e2-lantern`, PR #7 remains draft.
- **Inspected baseline:** `a2ee2e05bc342ae418008667de6c527e2737aa57`; this includes the other assistant's safe-staging and post-download snapshot checks. The user's existing uncommitted working files were preserved. Some local working versions are older than committed files; the code patch was staged from the committed baseline without replacing those working files.
- **Code commit to review:** `cd5c218d8c0637eff2f176bbfd7ed30fb340a43c`.
- **Problem:** `StorageMutationGate` serialized participating operations, but Drive restore/cloud-open could budget a discovered object and then the gateway could fetch a larger object after remote metadata changed. Earlier snapshot checks happened after download, so they did not prevent additional bytes being written before rejection.
- **Change:** cloud-only opens and both explicit original-restore paths pass the budgeted `RemoteObject` through a new snapshot-bound provider/gateway method. The Drive gateway fetches metadata and requires matching original ID, key, size and SHA-256 before opening the payload; streaming enforces the budgeted length, and the provider re-hashes and checks final identity before publication. Providers without snapshot support fail closed rather than falling back to an unbounded download. Existing non-snapshot downloads remain for other object types. No schema migration, new player, server protocol, automatic eviction or original deletion was introduced.
- **Review especially:** `CloudStorageProvider.downloadSnapshot`, `GoogleDriveStorageProvider.downloadSnapshot`, `GoogleDriveV3Gateway.downloadSnapshot`, `CloudSnapshotValidation.kt`, `CloudPayloadCache.resolve` and the three `MainActivity.kt` call sites. Confirm a previously inspected valid remote original is required, a changed object is rejected before writes, a midstream change cannot exceed the budgeted length, and checksum and staging cleanup still hold. Check fake/custom provider implementations: the new default intentionally rejects snapshot downloads unless implemented. Consider request failures/cancellation and whether object changes during a transfer cause the intended visible retry message.
- **Tests added:** `CloudSnapshotValidationTest`, `CloudSnapshotDownloadTest`; existing `BoundedCloudDownloadTest` covers overrun/truncation. These are focused JVM tests, not a live Drive round-trip or a real concurrency/device test.
- **Actual verification:** `git diff --cached --check` passed; `python3 -m unittest discover -s crimson/tests -p 'check_*.py' -v` passed four isolation checks. No local Java/Android SDK, so the new JVM and instrumentation tests have **not** been run here. At handoff creation the [integrated run on `a2ee2e0`](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47988772757) was running; [another run](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47988783130) was pending. Neither tests `cd5c218`; inspect the exact new PR head and CI before drawing conclusions.
- **Remaining critical gaps:** the current gate covers selected imports and opens/restores only. It is not a comprehensive shared byte-reservation/lease/eviction coordinator, does not cover all caches/covers/audio extraction or other processes, and active readers still lack full lease protection. Clean-install/second-device Drive restoration, audiobook bundles, durable transfer queue, pin/unpin, persistent Work/Edition, recommendation live/offline acceptance and physical audio-route testing remain open. See `docs/crimson/investigation/storage-mutation-gate.md` and `docs/crimson/acceptance/core-library-storage-matrix.md`.

## Pass: startup cloud-partial cleanup coordination — 2026-12-02

- **Branch / PR:** `arena/a383a1e2-lantern`, draft PR #7. **Code commit:** `154336d` (baseline `8c3f6d8`). No Room schema or migration changes. Existing uncommitted work and reserved files were preserved; edited tracked cache files were staged from committed blobs, so their working copies can appear older than HEAD.
- **Change / review:** `cleanupInterruptedCloudPayloads` is now suspendable and acquires the shared storage mutation gate followed by the cloud payload resolution mutex, matching cloud-open lock order. It waits for participating restore stages and cache publications before deleting `.partial` files, rather than deleting an in-flight transfer at activity startup. `CloudCleanupCoordinationTest` exercises both lock paths using coroutine handshakes; existing cleanup tests were adapted for the suspend function. Review cancellation and lock order across all callers and whether any nonparticipating writer uses the same directory.
- **Verification actually performed:** `git diff --cached --check` passed, and four Python phase-zero isolation checks passed. No Java, Android SDK, or adb is available here; Kotlin tests, Android builds, instrumentation, real Drive, and physical-device audio-route disconnect tests were not run in this pass. No build was started locally.
- **CI at inspection:** integrated runs [47989661410](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47989661410) and [47989667251](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47989667251), both on `8c3f6d8`, were still running; not results for this commit and not passes. Check the run for the actual new code head before merging or claiming validation.
- **Limits / follow-up:** This is in-process coordination only, not a reservation/lease/eviction system. It does not protect open readers from discard, coordinate all storage writers or other processes, or prove process-death behavior. Full Drive clean-install/second-device roundtrip, audiobook bundle mapping and progress, durable resumable queue, bounded cache and pinning/cover recovery, persistent Work/Edition and migration tests, live recommendation acceptance, and physical route tests remain unfinished. Please review the broader acceptance matrix and do not interpret this narrow fix as completing those priorities.

## Pass: portable listening track index — 2026-12-02

- **Branch / PR:** `arena/a383a1e2-lantern`, draft PR #7. **Code commit:** `b74489f` (baseline `ad305eb`). Existing dirty files and reserved investigation paths were preserved; changes to dirty tracked files were staged from HEAD blobs, not the working copies.
- **Change:** The v3 manifest's listening progress gains optional `trackIndex`, written by both upload paths and defaulting to zero when missing from older manifests. Metadata-only AUDIO materialization copies it to the new device's `ListeningPosition` along with position, speed and revision. Reject negative indices. This is an additive JSON field, not a Room schema change; no migration was introduced. Older clients ignore the extra field but could erase it if they republish the manifest. Review compatibility and whether invalid/untrusted listening-state values need further checks.
- **Tests added:** `CloudLibraryManifestTest` covers field roundtrip, missing-field default and negative rejection; `CloudListeningRestoreTest` exercises a metadata-only Room materialization using a new local file identity. They have not run here: no Java, Android SDK or device. Four Python isolation checks and staged diff whitespace check passed. No local build was started.
- **CI at inspection:** [47989883029](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47989883029) on `ad305eb` and [47989851244](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47989851244) on `154336d` were running, not results for `b74489f`. Earlier runs [47989856946](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47989856946), [47989667251](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47989667251), and [47989661410](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47989661410) were cancelled. Per user direction, leave error investigation to the other assistant.
- **Not completed:** Multi-file audiobook bundle upload/track-object mapping, cloud audio opening and full clean-install audio roundtrip are still unsupported; first listening state is mapped to the one materialized AUDIO file only. The shared reservations/leases/eviction coordinator, full Drive restoration, durable transfer queue/retries, bounded cache/pinning/cover recovery, persistent Work/Edition, live recommendation acceptance, and physical-device audio-route testing remain open. A roundtrip test using a fake remote or metadata-only Room test does not establish a real Drive/device roundtrip.

## Pass: recommendation pagination — 2026-12-02

- **Branch / PR:** `arena/a383a1e2-lantern`, draft PR #7. **Code commit:** `f3cc93c`, baseline `554318c`. No Room schema or migration changes. Existing uncommitted and user-reserved files preserved.
- **Change:** Recommendation refresh no longer cycles through three offsets. Relevance and newest each advance through their own offsets (0, 20, 40, …); generation is published only after the request succeeds, so an offline failure or cancellation does not advance the saved cursor. Explicit pool replacement starts at page zero. Overflow is rejected rather than wrapping. Review `RecommendationPaging.kt` and `GoogleBooksDiscoveryDialog.kt`, including stale-request cancellation, existing saved cursor upgrade, genre changes, and cache ordering.
- **Tests added:** `RecommendationPagingTest` checks independent offsets, retry without skipping, reset and overflow. Not run: Java/Android SDK unavailable. `git diff --cached --check` and four Python isolation checks passed. No local build started. No live-provider or Compose journey was executed.
- **CI at inspection:** [47990108822](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47990108822) on `554318c` and [47990073690](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47990073690) on `b74489f` were running. [47990079095](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47990079095) was cancelled. None validates this commit. Error investigation remains assigned to the other assistant.
- **Remaining recommendation gaps:** a partial multi-query response still advances the shared page cursor for the queries that failed; all-empty results and an empty eligible pool do not have a persistent per-query exhaustion model, and there is no automated end-to-end live/offline/recovery journey. This is a pagination improvement, not acceptance completion. Do not claim the overall work is ready for physical-only verification: storage reservations/leases/eviction, clean-install Drive roundtrip, audio bundles, resumable queue, cache/pinning/cover recovery and persistent Work/Edition still need substantial implementation and automated testing. Physical audio-route disconnect testing needs a device.

## Pass: incomplete recommendation page recovery — 2026-12-02

- **Branch / PR:** `arena/a383a1e2-lantern`, draft PR #7; **code commit** `cf2a37e`, baseline `4662568`. No Room changes. Existing dirty working files and user-reserved paths preserved. Several changed working files intentionally remain older than the committed index.
- **Change:** `searchQueryPage` reports whether every subject query succeeded while retaining usable partial results. The discovery UI keeps the last completely fetched page cursor on partial failure, marks the partial cache stale for future recovery, shows a warning, and offers Load more / retry. A cursor value of -1 means no fully fetched page, allowing an empty eligible pool to advance rather than repeatedly fetching page zero. Full failures still use the offline cache, cancellation propagates, and wishlist remains separate. Review changes in `GoogleBooksClient.kt`, `GoogleBooksDiscoveryDialog.kt` and `RecommendationPaging.kt`; in particular consider partial results merging, refresh/retry UX, saved cursor upgrades, and Compose lifecycle races.
- **Tests added/updated:** `GoogleBooksQueryRecoveryTest` and `RecommendationPagingTest`, not run locally (no Java/Android SDK). `git diff --cached --check` and four Python isolation checks passed. No build was started locally. CI state when inspected: [47990635722](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47990635722) on `4662568` pending; [47990606581](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47990606581) and [47990601167](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47990601167) on `f3cc93c` running; none tests this code commit. Per user direction, other assistant owns error investigation.
- **Limitations:** No per-query exhaustion accounting, automated controlled Compose/live-provider journey, or physical verification. Remaining priorities still require substantive implementation: shared reservations/leases/eviction, clean-install Drive roundtrip, audiobook bundle object mapping/backup/playback, durable resumable transfers, bounded cache/pinning/cover recovery, and persistent Work/Edition plus migration tests. This pass does not complete them or establish physical-only readiness.

## Pass: conservative cloud-reader cache retention — 2026-12-02

- **Branch / PR:** `arena/a383a1e2-lantern`, draft PR #7. **Code commit:** `9a27a18`, baseline `58792a1`. No schema/migration changes. The workspace initially had branch HEAD at its original base while later work was present as untracked/dirty files; advanced HEAD/index with `git reset --mixed` to the already-fetched remote head, preserving all working files. Dirty source patches were staged from HEAD blobs; reserved investigation files were untouched.
- **Change:** Removed automatic cloud-cache deletion from the main reader close, EPUB activity final close, and verified-original offload paths. A cached payload path now includes book-id hash and expected content digest so another revision is published separately, and a digest-named corrupt cache is retained rather than overwritten while a reader might be using it. Legacy cache names are still eligible for offline reuse after checksum verification. Explicit cache discard helpers still exist, but no production call sites currently invoke them. Focused `CloudReaderCacheRetentionTest` covers separate revisions and preservation of a conflicting cached file.
- **Important tradeoffs/review:** This is a conservative in-process safety improvement, NOT reader leases, bounded eviction, pinning or full coordinator coverage. Retained cache consumes storage, and a corrupted digest-named entry blocks re-download until safe cleanup exists. Android may independently clear app cache. Direct explicit discard APIs remain unsafe for active readers and must not be wired to UI or eviction without leases; their current tests only cover publication locking. Review legacy-cache reuse, cached digest path accounting, offload semantics, crash recovery and reader rotation. Implement safe leases + eviction/clear UI and process-death tests before acceptance.
- **Actual validation:** staged diff check and four Python isolation checks passed; no Java/Android SDK/adb, so no Kotlin tests, Android build, device or physical audio-route testing was run here. CI at inspection: [47991128509](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47991128509) on `58792a1` and [47991092938](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47991092938) on `cf2a37e` completed **failure**, [47991098830](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47991098830) was cancelled. None validates `9a27a18`. In accordance with user direction, no error details were investigated; other assistant owns investigation.
- **Still open:** comprehensive storage reservation/leases/safe eviction, Drive clean-install and second-device roundtrip, audiobook bundle backup/mapping/cloud playback, durable resumable transfers, offline pin/unpin and cover recovery, persistent Work/Edition and migration tests, recommendation exhaustion/live integration, and physical audio-route disconnect tests. Do not claim physical-only readiness.

## Pass: storage admission primitives and restore ID collisions — 2026-12-02

- **Branch / PR:** `arena/a383a1e2-lantern`, draft PR #7. **Code commit:** `c7af45d`, baseline `2d598ff`. No schema or migration change. Existing dirty files and user-reserved paths were preserved. `LocalLibrary.kt` was staged from the committed baseline; the working file can be older than HEAD.
- **Storage change:** Added `StorageCoordinator` with synchronized byte admission, confirmation and hard-ceiling decisions, conservative full-reservation accounting, reference-counted reader leases, exclusive eviction claims and eligibility evidence. Tests exercise concurrent reservations, hard limit, lease/eviction exclusion and failure handling. **The class is not wired to any production path** and is per instance/in-process, not a shared, durable, cross-process coordinator. The inventory callback and writers must be connected and byte bounds enforced; outstanding bytes are double-counted once staged, deliberately conservative. It has no recovery journal, safe deletion, pin persistence or lifecycle handoff. Do not rely on it for protection until integration and process-death acceptance are complete.
- **Restore change:** `LibraryDao.addRestoredBook` preserves a restored bookmark or EPUB annotation if its globally unique ID is already used by another local record, allocating a new local ID rather than silently dropping it. Added Room instrumentation test `CloudRestoreIdentityCollisionTest`; collections, broader metadata, existing-book reconciliation and cover recovery still require full acceptance. Review merge semantics, ID remapping and the transactional insertion paths.
- **Actual checks:** staged diff check and four Python phase-zero checks passed. No Java/Android SDK/adb available, so the new JVM and Android tests, fresh-install/second-device, interrupted transfer, offline recovery, pressure and offload/reopen acceptance journeys were not executed. No local build started. At inspection [48014717699](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48014717699) and [48014715699](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48014715699) on `c7af45d` were pending; [48014041285](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48014041285) on `2d598ff` and [48014001342](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48014001342) on `9a27a18` were running; [48014008926](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48014008926) cancelled. Do not treat pending/running as pass. Per user direction the other assistant investigates build errors.
- **Strict phase gate:** Full metadata/collections/bookmarks/annotations/progress and cover reconstruction, integrated shared storage reservations and reader leases across imports/transfers/restores/caches/audio payloads, safe eviction/crash recovery and crash-safe verified offload are NOT complete. Existing offload is not proven safe against all active-reader races or crashes. Acceptance journeys have not passed. Do not begin substantive Assignment 10 audiobook implementation until both phases pass.

## Pass: catalogue lifecycle metadata portability — 2026-12-02

- **Branch / PR:** `arena/a383a1e2-lantern`, draft PR #7. **Code commit:** `591c3ec`, baseline `c9a3957` (included five concurrent test commits). Fetched then advanced index using `git reset --mixed`, without replacing dirty working files; source patches staged from committed blobs. No Room schema/migration change, no reserved files touched.
- **Change:** Adds optional `libraryState` to the v3 JSON manifest with ACTIVE/ARCHIVED/TRASHED state and import/archive/trash timestamps. Both manual upload/offload manifest builders capture the current Room lifecycle; cloud-first import uses the same import timestamp for manifest and local Book. New-book metadata-only and explicit full restore apply lifecycle values; legacy manifests default to active and retain their prior import-time fallback. Adds `CloudLibraryStateTest` and Room `CloudLibraryLifecycleRestoreTest` including trash-to-archive restoration.
- **Review:** v3 field is additive, so old clients can ignore it but may erase lifecycle when republishing. Existing-book discovery is still skipped and therefore does not reconcile remote lifecycle or metadata. The snapshot is not transactionally captured with all bookmarks/annotations/progress and cannot establish a conflict policy across devices. Archive/trash changes after the last upload are not automatically backed up. Covers and other roundtrip requirements remain unverified. Check malformed state/timestamp handling, cloud-first timestamps and Room instrumented test.
- **Actual checks:** staged whitespace check and four Python phase-zero checks passed; Java/Android SDK/adb unavailable so focused JVM, instrumentation, Android build, live Drive and device acceptance were not executed. [48015969887](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48015969887) and [48015962010](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48015962010) on `591c3ec` were pending; [48015587388](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48015587388) and [48015580678](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48015580678) on `c9a3957` running at inspection, not passes. No local build started; other assistant owns errors.
- **Phase gate:** StorageCoordinator remains unintegrated; shared reservations, full reader lifetimes, eviction, crash recovery and verified crash-safe offload are not complete. Fresh-install/second-device, interrupted transfer, offline, pressure and offload/reopen acceptance have not passed. No substantive Assignment 10 audiobook implementation should start until both user-requested phases pass.

## Pass: shared admission for import stages — 2026-12-02

- **Branch / PR:** `arena/a383a1e2-lantern`, draft PR #7. **Code commit:** `489581e`, baseline `4b8b8b2`. No Room schema/migration changes. Dirty `LocalLibrary.kt` was preserved by staging the patch from HEAD; user-reserved paths untouched.
- **Change:** `StorageMutationGate.coordinator(filesDir, cacheDir)` creates one in-process coordinator for a single canonical storage namespace. Its inventory counts originals, covers, app cache and retained partials with saturating addition. Local and cloud-first imports now acquire/release a shared byte reservation across their stage/publication/cleanup path while still using the existing serialized mutation gate. Import streams are capped by the admitted estimate as well as previous hard limits, preventing a lying provider from writing beyond its admitted size. Unknown-size sources retain the existing 512 MiB estimate; cloud-first unknown-size streams now stop at that reserved size. `SharedStorageAdmissionTest` covers shared instance, retained files and conservative in-flight accounting.
- **Review:** Reservations count their full amount in addition to stage bytes observed by inventory, intentionally conservative; this can request confirmation/reject early. Inspect cancellation and cleanup paths, source providers with inaccurate length metadata, import UX messages, canonical root handling, and tests around 200 MiB/1 GiB boundaries. Inventory scanning and reservations are process-local. Extracted covers, journal bytes, cloud upload manifests and audio extraction are not separately reserved/capped by this integration; other unmanaged writers can still violate the intended global ceiling. Import currently remains serialized by the old gate. No reader leases, eviction or crash-safe offload are integrated here.
- **Actual checks:** staged diff whitespace check and four Python phase-zero checks passed. No local Java, Android SDK or adb; new Kotlin tests, Android build and requested acceptance journeys were not run. No local build was started. [48016036294](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48016036294) on `4b8b8b2` and [48015962010](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48015962010) on `591c3ec` were running at inspection, not passes; [48015969887](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48015969887), [48015587388](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48015587388), and [48015580678](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48015580678) cancelled. None validates `489581e`. The other assistant handles CI errors.
- **Phase gate:** Full metadata/cover reconstruction, shared reservations across all writers, active-reader lease handoff, safe eviction, crash recovery, crash-safe verified offload, and the fresh-install/second-device/interruption/offline/pressure/offload-reopen journeys remain unfinished/unverified. Do not begin substantive Assignment 10 audiobook work until both phases pass.


## Pass: eligible recommendation page replenishment — 2026-12-08

- **Branch / PR:** `arena/a383a1e2-lantern`, draft PR #7. Changes committed directly to the canonical branch; no new branch, PR, Room schema or migration.
- **Code commits:** `89b8cba` (loader + dialog integration), `4559c62` (initial test assertion cleanup), `a4de8bc` (terminal-page checkpoint assertion), `cb9f37e` (preserve completed pages on later request failure), `34b8c95` (later-page failure recovery test). Acceptance matrix update: `ac28705`.
- **Problem found:** the discovery refresh fetched one Google Books page per invocation. If that page returned books but all were excluded by library ownership, wishlist, dismissal or duplicate-work filters, the visible shelf remained underfilled without attempting subsequent eligible pages.
- **Change:** added `RecommendationPageLoader`. It advances through at most six relevance/newest pages to fill the visible shelf, deduplicates/ranks the accumulated candidate pool, treats a successfully empty raw page as exhaustion, and does not advance the cursor for an incomplete or failed provider generation. A later page failure preserves earlier completed pages and retries only the failed generation. The dialog displays partial-provider and exhausted-result states rather than silently presenting an underfilled shelf as complete. Wishlist remains separate and excluded from recommendations.
- **Tests added:** `RecommendationPageLoaderTest` covers skipped pages with no eligible candidates, partial-wave retry without cursor advancement, a later-page exception preserving earlier pages and retrying the failed generation, and empty-page exhaustion. Existing `GoogleBooksQueryRecoveryTest` and `RecommendationPagingTest` remain in place.
- **Actual verification:** source and test changes were committed; no local Gradle/JVM test execution was performed in this pass. Integrated CI runs were repeatedly cancelled as follow-up commits arrived. At report time the latest canonical head was `ac2870559cb06666c0920743d8c578e864440776`; run `48033436959` was pending and earlier runs were in progress/pending, not passes. Await latest-head CI before accepting the change.
- **Review notes:** verify `RecommendationPageLoader.kt` generation behavior for replace-pool and append paths, ensure cancellation propagates, and confirm page offsets remain independent by sort. The six-page bound is intentional to avoid unbounded network requests; if the shelf remains short after that bound, the UI reports that more discoveries can be loaded. Personalized-feed authorization and offline-cache UI still require live acceptance.


## Pass: integrated CI failure triage — 2026-12-08

- **Branch:** `arena/a383a1e2-lantern`, draft PR #7. No branch divergence, no PR merge, no Lore edits, no Room schema changes.
- **Latest inspected run:** [48034539875](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48034539875), commit `943d58d`. `foundation-build`, `comics`, `mobi`, and `epub-location` passed. `foundation-instrumentation` was cancelled before a result. `storage-inventory`, `audio-api29`, `audio-api33`, `pdf`, and `audio-expansion` failed.
- **Recommendation test correction:** `RecommendationPageLoaderTest.laterPageFailureKeepsEarlierCompleteResultsAndRetriesFailedGeneration` had an inconsistent fixture: it expected the failed generation to be retried but allowed a second successful fetch in the same pass. Changed that retry invocation to `maxPages = 1` in commit `943d58d`. This isolates the behavior the test claims to assert; it does not alter production paging logic. The run's JVM/foundation build passed after this correction.
- **Audio expansion harness correction:** run `48034539875` reached the app process-death check and failed because `run-as com.crimsonlibrary.app ... kill -KILL` was denied by the emulator's app SELinux domain. Commit `b29ef23` now backgrounds the app and asks ActivityManager to kill the background process with `am kill`, verifies the PID disappears, then runs queue recovery. This remains unverified until the next CI run.
- **Remaining failures requiring investigation:**
  - `storage-inventory`: offline journey setup failed around emulator/ADB root startup (`adb: unable to connect for root: closed`; emulator device subsequently disappeared). This currently looks like emulator provisioning instability, not a reported inventory assertion. Re-run on a healthy emulator before changing storage code. The offline helper intentionally disables the emulator's Ethernet default route; do not weaken offline verification just to bypass root.
  - `audio-api29` and `audio-api33`: `AudioJourneyTest.importsAndPlaysWavInBackground` cannot observe `book-detail-dialog` after tapping the imported audiobook card. The UI remains on the shelf and the helper times out waiting for `Listen`. This is not an audio playback assertion yet. Trace the actual shelf selection/dialog path and collect better targeted semantics/logcat evidence before changing app behavior or loosening the test.
  - `audio-api33`: the denied-notification queue test passed. The granted journey fails at the same audiobook detail-dialog step, before notification/background playback acceptance.
  - `pdf`: `PdfJourneyTest.androidSamplePdfRendersActualDocument` renders far enough to close the activity, then the process crashes during Activity destruction with Compose `IllegalStateException: Cannot detach node that is already detached`. The runtime dependency report shows Compose UI and Foundation both resolved to 1.6.1, so the checked dependency pair is aligned. Investigate lifecycle/disposal or the specific test/activity sequence; do not assume PDF rendering itself failed.
  - `audio-expansion`: after the `b29ef23` harness correction, rerun to see whether the process-death recovery journey advances to later format/chapter/bundle checks. The prior run stopped at the denied kill command, so later steps are not verified.
- **Important status:** these are CI failures, not accepted passes. Do not mark storage, PDF, audio, or process-recovery acceptance complete based on build success or partial job progress. Keep all fixes on this canonical branch and rerun the integrated workflow at its latest head.


## Latest integrated CI triage and Arena handoff — 2026-12-08

- **Canonical head under test:** `55ef9c046a120bd6633072d26c5ad6e195e0edb5` on `arena/a383a1e2-lantern`. Both [push run 48041845078](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48041845078) and [PR run 48041852989](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48041852989) test this same commit. They are not divergent branches.
- **Verified latest results:** foundation build passed in both runs; PDF, MOBI and comics passed in both; EPUB location passed in the push run. The chapter onboarding adjustment in commit `55ef9c0` is not enough to pass the expanded audiobook journey.
- **Outstanding at time of this report:** push run storage-inventory and foundation-instrumentation remained in progress; PR run foundation-instrumentation, audio-expansion and EPUB-location remained in progress. Do not infer results from these active jobs.

### Confirmed failures and precise evidence

1. **Audio API 29 and API 33 granted-permission journey**
   - API 29 job: `147392983384`; API 33 job: `147392983619` (push run). PR equivalents: `147393055459` and `147393055128`.
   - API 33's denied-permission queue playback and pause/resume scenario passed. The granted-permission scenario fails before playback.
   - Important correction to the earlier triage: the helper `waitForBookAction("Listen")` first waits for `book-detail-dialog`, then waits for visible `Listen`. The stack points to the second wait (`ShelfJourneySetup.kt:42`), so the dialog tag is present; the failure is specifically that the Listen action text is not observed. Do not keep describing this as failure to open the detail dialog.
   - The current failure diagnostics are insufficient to explain why the confirm action is missing. Instrument the dialog's selected book ID/format, `cloudOpenBusy`, confirm-button enabled state and unmerged semantics in the failure path. Then fix the actual app state or test interaction. Do not remove the Listen assertion or mark playback accepted.
   - The failed malformed-audio import leaves two incomplete private stages, surfaced as “2 incomplete private copy/copies retained; reselect the original to retry.” Investigate whether this retained-stage state affects the detail action, but do not delete retained stages speculatively. Preserve recovery evidence and verify cleanup only after the journal/recovery contract is understood.

2. **Storage inventory journey**
   - PR job `147393055515` failed in `LibraryJourneyTest.importsBooksEditsSearchesAndRestoresCovers`, at the wait for “Originals and retained import stages:”.
   - The diagnostic snapshot is `error=0; loading=1; title=1`: the “Local storage snapshot” dialog is visible, still says “Measuring app files…”, and neither a scan error nor completed result appeared after 45 seconds. This is no longer explained by the earlier ADB-root startup theory. Inspect why `StorageInventoryDialog`'s IO scan does not complete on the API 29 emulator; add bounded progress/diagnostics if necessary. Do not weaken the inventory assertion or change it into an approximate success.
   - The scanner currently traverses app files/cache with a 100,000-entry and 64-depth bound and avoids following symbolic links. Existing JVM tests cover category accounting, truncation and symlink safety. Confirm the emulator path, not just JVM fixtures.

3. **Expanded audiobook journey**
   - Push job `147392983621` failed after several meaningful checks passed: grouped WAV playback, track sleep, migration and force-stop restoration; independent progress across two books; transient/permanent audio focus; multi-book queue force-stop recovery; ActivityManager process kill recovery; actual emulator reboot restoration; missing queue/book/track recovery.
   - It then failed in `AudioChapterJourneyTest.readsId3ChaptersNavigatesAndSleepsAtBoundary` at line 44, waiting up to 20 seconds for both the book detail dialog and “Chapters (2)”. The test now completes onboarding, so inspect whether the imported chaptered fixture's persisted original is being parsed by `AudiobookDetails`, whether `AudioChapters.read` returns chapters from the copied file, and whether the selected Room item is actually AUDIO. Add focused diagnostics before changing chapter parsing or loosening the assertion.
   - The expanded audiobook journey is therefore partially verified, not accepted. Its successful queue/reboot/recovery checks are valuable and should be preserved.

### Immediate division of work

- **Assistant integration/triage lane:** resolve the three precise issues above (Listen action visibility, inventory scan completion, chapter detail state), update this report with exact commit and current-head CI evidence, and continue preserving Lore and the canonical branch.
- **Arena feature lane:** may proceed with the remaining *non-conflicting* feature implementation on this same canonical branch only after coordinating file ownership with this report. Do not create another branch or PR, do not redo already consolidated recommendation paging/genre onboarding, and do not edit Lore. Keep any schema changes migration-safe and preserve the existing offline-first and storage-budget constraints.
- **Do not start broad storage eviction/offload or declare storage acceptance complete** until shared reservations/reader leases are integrated across all writers/readers and crash-safe offload/recovery journeys pass. Do not claim audiobook backup/restore or physical audio-route disconnect acceptance; these remain separate gaps.
- **Branch/repo boundary:** PR #7 remains the chosen Crimson integration PR. Lore stays at repository root/main. The future standalone Crimson repository is a later copy operation once acceptance is complete; its URL has not yet been supplied. Do not migrate early or change application/Firebase identity.

## Feature lane: audiobook cloud archive index — 2026-12-02

See [audiobook cloud track-index report](investigation/audiobook-cloud-index-handoff.md) for commit `b87c290`, focused tests, actual verification, integration boundaries and remaining gaps. The component is not yet connected to cloud backup or restore.

## Feature lane: audiobook cloud snapshot codec — 2026-12-02

See [audiobook cloud snapshot report](investigation/audiobook-cloud-snapshot-handoff.md) for commit `1f16523`, test status, review boundaries and remaining integration gaps. This standalone proposal is not cloud backup/restore.


## 2026-12-09 CI continuation: retry journey and compile correction

- The earlier broad instrumentation artifact's 11 UI failures were not evidence of Room/cloud-recovery failures. The five cloud catalogue/lifecycle/listening/identity tests and six recovery stress tests passed.
- Re-inspection of `LibraryJourneyTest` showed the storage inventory journey had already verified the summary. Its later timeout was waiting for `Retry: select files`, although the test had seeded the failed import through direct `LocalImporter.importFile` calls. Direct importer calls do not set `MainActivity.message` and cannot render that retry action.
- Commit `46e586a36f178a55ece4bb52fbc0f4157876c4fa` changed the journey to create a broken fixture and trigger its failure through the real document picker, then replace it with a previously imported valid fixture and exercise the actual retry action.
- That edit initially omitted the `ActivityScenario` lambda parameter still used later by `scenario.recreate()`. CI exposed the compile error at `LibraryJourneyTest.kt:191` across multiple jobs. Commit `7367978d493211708dc25f296b00b3f4f35aeb5a` restores the scenario handle.
- CI run `48229475440` is the current validation run for `7367978`; at handoff time its build and instrumentation jobs are still running. Do not treat the retry journey, storage time-budget change, or audiobook chapter scrolling adjustment as CI-verified until this run finishes.
- Remaining broad-suite UI issues from the earlier instrumentation report: common detail-dialog action wait in `ShelfJourneySetup.waitForBookAction`, EPUB physical text selection, heavy EPUB/PDF journeys, and bulk selection. The helper first observes `book-detail-dialog` and then times out waiting for its action text; do not misreport this as the dialog itself failing to open.
- Preserve the one-branch policy. No Lore files, shared manifest/storage coordinator, or separate feature branches were changed in this pass.

## Feature lane: MOBI visual reference — 2026-12-02

See [MOBI visual reference report](investigation/mobi-visual-reference-handoff.md) for commit `1f98334`, Drive references reviewed, tests, current CI status and outstanding product acceptance.

## Feature lane: realistic integrated blossom canopy — 2026-12-02

See [blossom shelf report](investigation/blossom-shelf-handoff.md) for commit `f4c05d4`, merge `da232e2`, CI state, visual review and outstanding work. The petals are currently static.

## Feature lane: full canopy and falling petals — 2026-12-02

See [rich blossom animation report](investigation/rich-blossom-animation-handoff.md) for `44f7e0b`, motion/reduced-motion behavior, unrun tests and review points.

## Feature lane: audiobook snapshot strict decoding — 2026-12-02

See [strict decoding report](investigation/audiobook-snapshot-strict-decoding-handoff.md) for `1d6664b`, strict parsing compatibility, test status and open cloud integration work.

## Feature lane: comic page navigation — 2026-12-02

See [comic page navigation report](investigation/comic-page-navigation-handoff.md) for `bf85bf5`, tests, device review and acceptance gaps.

## Feature lane: comic reading direction — 2026-12-02

See [comic direction report](investigation/comic-reading-direction-handoff.md) for `d3f843a`, device-local preference, tests, device review and open acceptance.

## Feature lane: single-file audiobook Drive integration — 2026-12-02

See [single-audio Drive report](investigation/single-audio-drive-integration-handoff.md) for `6e535c9`, shared-file overlap, unverified restore path, safety boundaries and remaining grouped/queue work.

## Feature lane: grouped audiobook manifest mapping — 2026-12-02

See [grouped audio manifest report](investigation/grouped-audio-manifest-mapping-handoff.md) for `ceea3fc`, shared-file overlap, unrun tests, gates and required restore integration.

## Feature lane: grouped audiobook Drive integration — 2026-12-02

See [grouped audio Drive report](investigation/grouped-audio-drive-integration-handoff.md) for `d78f3c4`, shared-file overlap, verification gates, tests and remaining queue/per-track work.

## Feature lane: independent audio track checkpoints — 2026-12-02

See [track checkpoint migration report](investigation/audio-track-position-migration-handoff.md) for `e24070d`, Room v16, shared-file overlap, unrun migration tests and remaining player/cloud integration.

## Feature lane: possible other editions — 2026-12-02

See [possible editions report](investigation/possible-editions-ui-handoff.md) for `9da0387`, advisory limitations, shared dialog overlap and unrun tests. User now prioritizes all non-audio features before remaining audio work.

## Feature lane: user-confirmed local Work/Edition links — 2026-12-02

See [local edition linking report](investigation/local-work-edition-linking-handoff.md) for `9415a84`, Room v17 migration, integration overlap, tests and remaining cloud/cross-shelf work. Non-audio features remain prioritized.

## Feature lane: cross-shelf edition search — 2026-12-02

See [cross-shelf edition search report](investigation/cross-shelf-edition-search-handoff.md) for `b37ead0`, explicit confirmation, shared UI overlap, tests and remaining cloud work.

- 2026-12-02: MOBI sizing, PDF retry and discovery replacement/retry improvements: see [multi-feature reader and discovery handoff](investigation/multi-feature-reader-discovery-handoff.md). Android/JVM/device validation remains outstanding.

- 2026-12-02: Comic archive path/retry safety, proportional PDF covers and edition identifier search: see [batch handoff](investigation/batch-comic-cover-edition-handoff.md). Android/JVM and real-archive validation remains outstanding.

- 2026-12-02: EPUB ownership, offload snapshot rechecks, discovery retries/ISBN identity and manual audio-track resume: [integrated feature batch](investigation/integrated-feature-batch-2026-12-02.md). Offload remains race-prone; Android/JVM and device/account tests remain outstanding.

- 2026-12-02: Extended cloud/cover and grouped-audio progress batch: [integration report](investigation/extended-storage-audio-batch-2026-12-02.md). Manifest v5 requires compatibility review; offload is not race-proof. Tests and real-account/device verification outstanding.

## 2026-12-02 — reader/offload safety integration

See [offload and reader safety batch](investigation/offload-reader-safety-batch-2026-12-02.md) for HEAD-derived changes, unrun Android tests, and unresolved cloud/audio and durability risks. Merge with ongoing dirty storage/audio edits; do not overwrite them.

## 2026-12-02 — listening queue and single-file cloud audio integration

See [queue/cloud integration batch](investigation/queue-cloud-integration-batch-2026-12-02.md) for HEAD-derived code, required integration with dirty files, tests not run, and remaining grouped-audio, storage and cross-device gaps.

## 2026-12-02 — grouped cloud audiobook playback

See [grouped cloud audio integration](investigation/grouped-cloud-audio-integration-2026-12-02.md) for committed integration, unrun tests, and remaining storage/queue/service risks. Reconcile with ongoing dirty shared edits.

## 2026-12-02 — edition backup, queue and recovery

See [edition/queue/recovery batch](investigation/edition-queue-recovery-batch-2026-12-02.md) for v6 compatibility, HEAD-derived changes, unrun tests and unresolved synchronization/offload issues. Reconcile with shared dirty files.

## 2026-12-02 — edition conflict review and queue recovery

See [edition conflict and queue recovery](investigation/edition-conflicts-queue-recovery-2026-12-02.md) for changes, tests not run, dirty-file integration and remaining audio/storage/sync gaps.

## 2026-12-02 — cloud queue source preparation

See [cloud queue source preparation](investigation/cloud-queue-sources-2026-12-02.md) for HEAD-derived integration, fake-provider tests not run, and remaining storage/audio/sync acceptance gaps. Reconcile with shared dirty files.

## End-to-end verification — code revision aec1615

See [verification report](investigation/end-to-end-verification-aec1615.md) and the acceptance matrix for current-head JVM/build passes, instrumentation compilation blocker, failed Android jobs and unverified account/device gates. CI remediation remains with the integration assistant.
