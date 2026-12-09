# Crimson consolidation and acceptance matrix

Canonical implementation branch: `arena/a383a1e2-lantern` (PR #7). This document distinguishes code consolidation from acceptance. A feature being present in source, or passing a focused historical test, does not make its full user journey accepted.

## Latest verification for code revision `aec1615`

GitHub Actions run [48242840812](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48242840812) passed the foundation isolation checks, JVM test task and debug APK build, but failed instrumentation-test APK compilation on unresolved Compose assertion imports. All ten jobs concluded failure; no current-head Android end-to-end journey is accepted from this run. Live Drive, physical audio routes and real-device validation were not performed. The second run for the same revision also failed; earlier cancelled runs are not evidence of passing. See [verification report](../investigation/end-to-end-verification-aec1615.md) for details and remaining gates. Historical status below does not supersede this result. The integration assistant owns CI remediation.

## Consolidation accounting

| Source | What is on the canonical branch | Disposition |
| --- | --- | --- |
| PR #9, library lifecycle/cloud foundation | Merged into the canonical branch. Lifecycle, catalogue/search, collections, Google Drive provider, manifests, import/restore/offload foundations and recommendation foundation are represented. | Consolidated. Cloud/storage acceptance remains open. |
| PR #10, EPUB annotation adapter | The bridge, record policy, policy tests and adapter design note match the PR #10 feature-branch blobs exactly. | Consolidated. Do not cherry-pick again. |
| PR #11, EPUB annotation host | The reader integration has been adapted to the canonical reader. `EpubAnnotationRepository` persists exact-file annotations through Room; persistence and reader-journey tests are present. The PR's `EpubAnnotationFileStore` sidecar is intentionally absent and must not be restored. | Consolidated through the Room implementation, not by copying the transitional sidecar. |
| PR #12, genre onboarding | The 17-genre catalogue, onboarding UI, Google Books discovery dialog and genre tests match the PR #12 feature-branch blobs exactly. The wishlist remains a separate destination and is excluded from recommendation results. | Consolidated. Live Google-account feed acceptance remains open. |

No parallel application, database lineage, branch or PR is needed for these features. Do not merge PRs #10, #11 or #12 into #7 again.

## Product boundary

Active formats: **PDF, EPUB, MOBI, audiobooks and comics (CBZ/CBR)**. Each has its own reader/playback path. DOCX, TXT, HTML/HTM, HTML bundles and AZW3/KF8 are retired from active support and must not be restored as acceptance targets.

Lore remains under the repository root `app/` and `main`. Crimson remains under `crimson/app/`, application ID `com.crimsonlibrary.app`. Never modify Lore to make Crimson checks pass.

## Core reader acceptance

| Area | Evidence present | Remaining status |
| --- | --- | --- |
| PDF | On the 4 Dec 8 integrated run, PDF navigation, offline force-stop recovery and zoom screenshot passed. The latest integrated run is being rerun on the newer canonical head. | Focused pass exists; latest-head integrated run must complete. |
| EPUB | Large chapter/illustration/120-item spine, repeated visible-passage restart, reliability, identity/orientation and restore-quality checks passed on the 4 Dec 8 integrated run. | The pending-write process-death harness failed because shell UID could not signal the app UID while checking liveness. The check now uses `run-as com.crimsonlibrary.app`; latest-head verification is pending. |
| MOBI | Offline MOBI journey passed on the 4 Dec 8 integrated run. | Latest-head rerun pending. |
| Comics | Offline comic import, page navigation, bookmarks and restore passed on the 4 Dec 8 integrated run. | Latest-head rerun pending. |
| Audiobooks | Grouped WAV, track sleep, migration and force-stop restoration passed. The queue test failed at an assertion after attempting to spoof the protected `AUDIO_BECOMING_NOISY` system broadcast from shell. | The test now exercises deterministic pause/resume and independent queue progress instead of claiming a shell-spoofed system event. Actual physical route-disconnect acceptance remains separate. Latest-head API 29/API 33 reruns pending. |

The latest canonical commits corrected two test-harness issues: app-UID liveness verification in the EPUB pending-write experiment, and a non-reliable spoof of Android's protected noisy-route broadcast in the audiobook queue test. These changes do not waive reader assertions. The earlier integrated run **47987386490** on head `f09cdaf316aaf4ae79c4c1b195fbb59b9a387834` was cancelled by a newer PR run and produced no pass/fail evidence. The cache-safety code changes are at `26049d6241e0773c2850a098271ef55b71003d87`; subsequent commits only update acceptance and investigation documentation. Cache resolution, verification and deletion share the process-local lock, and reader-close cleanup uses the same serialized deletion helper. The latest PR CI run is pending and has not yet assigned jobs; no test result is available for the cache-safety changes. Treat latest-head tests as pending. The repository-root Lore APK/startup workflows are scoped away from `arena/**`; this changes CI routing only and does not modify Lore application code.

## Cloud catalogue and recovery

| Requirement | Current implementation | Remaining work |
| --- | --- | --- |
| Upload original and manifest | Google Drive provider verifies size and SHA-256; versioned manifest records metadata and reader state. | Live account evidence for upload, interruption, re-authentication and remote verification. |
| Discover on a clean install | `CloudCatalogueMaterializer` now creates metadata-only Room shelf entries from validated manifests, including format, metadata, reading progress, collections, bookmarks and EPUB annotations. It creates a cloud-copy record and a `.cloud-only-*` sentinel path that LocalImporter excludes from missing-local-file damage reports; original book payloads are not downloaded. A successful local restore promotes the file record to its normal local path. | Instrumentation tests cover idempotence, duplicate-digest avoidance and absence of a local original. Live clean-install Drive discovery remains unverified. |
| Restore ordinary books | Explicit restore downloads and verifies the original, then restores book/file/copy records and supported metadata, progress, bookmarks, collections and EPUB annotations. Existing metadata-only entries can now restore the verified original into the normal local originals directory, update the existing BookFile path, and avoid inserting a duplicate Book/BookFile. | Prove idempotence, conflict handling, missing-object behavior, cover recovery and a full independent-installation round trip with a live Drive account. |
| Audiobook backup/restore | Manifest schema has a listening-progress shape, but supported manifest formats omit `AUDIO_BUNDLE`; cloud-only audiobook opening is not supported. | Implement bundle identity, per-track progress/index and grouped-file mapping before claiming audiobook cloud backup/restore. |
| Account/device isolation | Provider and authorization foundations exist. | Verify second installation, account switching/isolation, offload/reopen and offline recovery with a real authorized Drive account. |

A manifest discovery pass must be metadata-only. It must not download the original merely to show a shelf entry.

## Storage enforcement

The product thresholds are **200 MiB preferred device-resident payloads** and **1 GiB protection threshold**. Import and some restore/open paths have individual checks. The cloud-payload cache now serializes same-process resolution, cache verification, and cache deletion against publication. Reader-close cleanup uses the same lock; active-reader lease protection and cross-process coordination are still not implemented.

This is not yet one shared storage reservation/lease/eviction coordinator. Import staging, cloud transfers, restores, covers, reader caches, comic extraction and audio buffers are not yet governed by a single process-wide accounting mechanism. Cache-operation locking does not provide storage budgeting, cross-process coordination, active-reader lease protection or bounded provider output. Cloud-first import still stages the selected source temporarily.

## Work / Edition model

The catalogue has book/file records and advisory duplicate candidates, but no persistent Work-to-Edition identity. Architecture notes exist; the model and user-facing grouping are not implemented. Do not add a competing schema casually. Any future migration must preserve existing book IDs, file locations, progress and annotations, keep ambiguous matches separate, and include migration and duplicate/format tests.

## Recommendation acceptance

The 17-genre onboarding and genre-driven Google Books query/ranking paths are consolidated. Wishlist saves remain separate from recommendations and must never send Google's ownership feedback. Live personalized-feed authorization and offline-cache UI still need controlled-network and live-account evidence. The canonical branch now has bounded eligible-page replenishment (up to six relevance/newest pages), retries incomplete or failed generations without advancing their cursor, preserves earlier successful pages when a later request fails, and reports true empty-page exhaustion. Focused unit tests were added; latest-head CI is pending, so this is implemented but not yet accepted.

## Acceptance rule

Only mark a gate complete after a passing test or safely executed account/device journey on the current canonical head. Compilation, a unit-test task, an older CI run, or code inspection alone is not an end-to-end pass. Preserve original files on every failed upload, restore or offload attempt.
