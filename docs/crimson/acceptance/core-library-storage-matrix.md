# Crimson consolidation and acceptance matrix

Canonical implementation branch: `arena/a383a1e2-lantern` (PR #7). This document distinguishes code consolidation from acceptance. A feature being present in source, or passing a focused historical test, does not make its full user journey accepted.

## Latest verification

Current source head: `d41c6db01197afda6787028be93990a65d956a32`. The integrated CI for this head is run [48590516054](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48590516054) and is in progress. The preceding run had eight successful jobs; foundation instrumentation and storage inventory were cancelled at the 30-minute limit. The storage job was invoking the entire long `LibraryJourneyTest` merely to exercise the inventory dialog. The current head separates that dialog into `StorageInventoryJourneyTest` and removes the inventory wait from the unrelated import/catalogue journey. This is a test-harness correction, not a passed test. Current-head foundation instrumentation and all emulator jobs must finish green.

The current head also adds a global library-state codec round-trip/integrity test covering collections, memberships, recommendation decisions, genre preferences and Work/Edition links, and reports rejected Drive manifests instead of silently omitting them. The APK artifact and relay typecheck are separate checks; neither substitutes for the integrated emulator suite.

Live Drive, physical audio-route, Firebase provisioning/delivery and real-device validation remain unperformed.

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
| Audiobooks | Grouped WAV, track sleep, migration, force-stop, ActivityManager-kill and reboot recovery are covered. The preceding run passed API 29/API 33 local audio journeys but failed the expanded missing-current test because its fixture invalidated the complete ZIP checksum while expecting partial track salvage. | Recovery test now expects the strict whole-archive integrity behavior and records queue count, current item, warning and restore state on timeout. Cloud-first audio import now has a grouped-ZIP instrumentation test. Both await current-head CI. Physical route-disconnect acceptance remains separate. |

The EPUB pending-write harness now checks app liveness under the app UID. The audiobook queue test no longer attempts to spoof Android's protected noisy-route broadcast from shell; deterministic pause/resume is covered, while physical route-disconnect acceptance remains separate. A second audiobook recovery test was corrected to honor archive-wide SHA-256 identity: a modified ZIP is rejected as a whole rather than partially trusted. The current CI run must verify that correction. Cloud-cache resolution, verification and deletion share a process-local lock; reader-close cleanup uses the same serialized deletion helper. The repository-root Lore APK/startup workflows are scoped away from `arena/**`; this changes CI routing only and does not modify Lore application code.

## Cloud catalogue and recovery

| Requirement | Current implementation | Remaining work |
| --- | --- | --- |
| Upload original and manifest | Google Drive provider verifies size and SHA-256; versioned manifest records metadata and reader state. | Live account evidence for upload, interruption, re-authentication and remote verification. |
| Discover on a clean install | `CloudCatalogueMaterializer` now creates metadata-only Room shelf entries from validated manifests, including format, metadata, reading progress, collections, bookmarks and EPUB annotations. It creates a cloud-copy record and a `.cloud-only-*` sentinel path that LocalImporter excludes from missing-local-file damage reports; original book payloads are not downloaded. A successful local restore promotes the file record to its normal local path. | Instrumentation tests cover idempotence, duplicate-digest avoidance and absence of a local original. Live clean-install Drive discovery remains unverified. |
| Restore ordinary books | Explicit restore downloads and verifies the original, then restores book/file/copy records and supported metadata, progress, bookmarks, collections and EPUB annotations. Existing metadata-only entries can now restore the verified original into the normal local originals directory, update the existing BookFile path, and avoid inserting a duplicate Book/BookFile. | Prove idempotence, conflict handling, missing-object behavior, cover recovery and a full independent-installation round trip with a live Drive account. |
| Audiobook backup/restore | Manifest schema now carries grouped-audiobook archive identity, ordered track entry names/sizes/SHA-256, and listening progress. `GroupedAudioCloud` maps and validates the archive against that manifest; the player persists per-track progress and a portable queue snapshot. Cloud-first import now accepts `AUDIO` and `AUDIO_BUNDLE`; grouped ZIP imports are indexed without extracting tracks and commit a cloud-only shelf row only after original and manifest verification. | A new grouped-audiobook cloud-first instrumentation test checks the remote manifest mapping and absence of a local original. It is not yet run on the current head. Live Drive backup/restore and second-install round trips remain unverified. |
| Account/device isolation | Provider and authorization foundations exist. | Verify second installation, account switching/isolation, offload/reopen and offline recovery with a real authorized Drive account. |

A manifest discovery pass must be metadata-only. It must not download the original merely to show a shelf entry. Invalid, unverifiable or unmatched manifests are counted and surfaced in the discovery status; they are not silently discarded.

## Storage enforcement

The product thresholds are **200 MiB preferred device-resident payloads** and **1 GiB protection threshold**. The canonical code now uses a shared in-process `StorageCoordinator` for reservations and active reader leases, exposed through `StorageMutationGate` and `BookAccess`. Import staging, cloud payload resolution, restore and audiobook queue/extraction paths reserve storage; queued and active readers hold leases so offload cannot remove a file in use. Cloud-payload publication, verification and deletion are serialized. Cloud-first import still uses a bounded temporary staging file, deletes it after verified remote publication, and does not retain a permanent original.

The shared `StorageCoordinator` reservations and reader leases are process-local. `StorageMutationGate` adds a cross-process OS file lock around critical storage mutation sections, but it does not make outstanding reservations durable or visible to a second process. Treat that as a narrower guarantee, not a globally durable quota ledger. A complete live Drive/device acceptance pass is still required to prove second-install, account switching, interrupted transfers and offline recovery. The storage inventory scan uses lazy directory iteration and now has interruptible IO execution plus an eight-second UI timeout. If measurement stalls, the dialog reports an explicit no-files-changed error. The current head gives inventory its own short emulator test; this still needs a passing latest-head run.

## Work / Edition model

Persistent `WorkEditionLink` records, user-facing edition search/review and other-edition views are now present. Work identity is user-confirmed; separate book/edition IDs, progress and annotations remain independent, and cloud manifests preserve the selected work link. Ambiguous matches are not silently merged. Migration and current-head instrumentation acceptance remain part of the pending CI gate.

## Firebase and notifications

The local notification centre is implemented: persistent notification history, unread count, read/clear actions and five Android channels (library, sync, downloads, account, recommendations). FCM receiver and durable token registration are present. Firebase is intentionally the existing `lore-digital-library` project with a separate Crimson Android app registration (`com.crimsonlibrary.app`) and separate `/crimsonUsers/{uid}` data root. Lore's Android app registration and `/users` documents remain untouched.

Token registration now appends work during an in-flight rotation, writes the replacement before retiring the previous token, and never deletes the previous registration before Firestore confirms the new one. A separate Cloudflare Workers Free sender is implemented at `workers/crimson-notification-relay`; it verifies Firebase ID tokens, derives the recipient UID from the token, reads only Crimson devices/settings and sends data-only FCM messages. Its service account is designed to be read-only for Firestore and send-only for FCM.

Operational acceptance remains blocked on authorized external provisioning: add the Crimson Android app in the existing Firebase project, supply its app-specific ignored `google-services.json`, enable Anonymous Authentication and FCM API, compare the live deployed Firestore rules before any rules deployment, create the least-privilege sender service account, deploy the Worker with secrets, and perform a real token-to-device delivery test. The sender endpoint is implemented but not deployed. Anonymous identity is per installation, so cross-device notifications require an explicit account-linking identity; do not claim cross-device delivery today.

## Recommendation acceptance

The 17-genre onboarding and genre-driven Google Books query/ranking paths are consolidated. Wishlist saves remain separate from recommendations and must never send Google's ownership feedback. Live personalized-feed authorization and offline-cache UI still need controlled-network and live-account evidence. The canonical branch now has bounded eligible-page replenishment (up to six relevance/newest pages), retries incomplete or failed generations without advancing their cursor, preserves earlier successful pages when a later request fails, and reports true empty-page exhaustion. Focused unit tests were added; latest-head CI is pending, so this is implemented but not yet accepted.

## Acceptance rule

Only mark a gate complete after a passing test or safely executed account/device journey on the current canonical head. Compilation, a unit-test task, an older CI run, or code inspection alone is not an end-to-end pass. Preserve original files on every failed upload, restore or offload attempt.
