# Crimson consolidation audit — 2026-12-06

## Consolidation branch

- Canonical integration branch: `crimson/integrated`
- Initial base: PR #7 head `af2d7cf4562fbd807aa29079d3b0f53f741db491`
- This is a non-destructive integration branch. PRs #7, #9, #10, #11 and #12 remain open/draft. No Lore files were changed.
- This branch currently contains the PR #7 baseline. The other PRs have not yet been merged into it because their current-head evidence is incomplete or their changes overlap the database/reader boundaries.

## Features with passing focused evidence on PR #7

| Feature | Evidence | Result and boundary |
|---|---|---|
| Crimson foundation / Room base | Run 47669986544 | Build/JVM and focused foundation workflow passed on the PR #7 head. |
| PDF reader | Run 47669986572 | Focused PDF integration passed. Prior reports also record page rendering/navigation, bookmarks, independent progress, offline reopen and force-stop checks on API 29 fixtures. |
| EPUB reader and saved position | Run 47669986574 | Real EPUB position regression passed. |
| EPUB pending-write/process-death checkpoint | Runs 47666906780 and 47666906690 at code `37fc1cac116a489836acb352cc4f355924d10bef` | Passed two-process force-stop and fresh-process verification, orientation, same-size changed-source detection, write ordering and restore-quality cases. This is emulator evidence, not physical-device proof. |
| HTML standalone and ZIP bundle | Run 47669986543 | Focused HTML integration passed on the PR #7 head. Earlier focused evidence includes generated CSS/PNG bundle rendering, bookmarks, internal navigation, offline reopen and force-stop. |
| DOCX and bounded legacy MOBI | Run 47669986573 | Focused document integration passed. DOCX is not full Word fidelity; MOBI support is a limited unencrypted KF7 subset, not AZW3/KF8. |
| Audiobook playback and queue | Runs 47669986575, 47669986555, 47669986640 | Focused audio, expansion and API 33 integration workflows passed. Evidence covers generated codec fixtures, chapter metadata subsets, background/notification controls and queue/process recovery. It does not establish broad real-world codec or physical headset/Bluetooth coverage. |

These focused checks are valid evidence for the tested commits and fixtures. They are not blanket release acceptance.

## Failing or incomplete checks on the latest PR #7 head

1. **Storage inventory journey — FAIL.** Run 47669986551 built the app and test APK successfully, but the emulator's library inventory screen remained in its loading state for 15 seconds. The failure was in `LibraryJourneyTest.importsBooksEditsSearchesAndRestoresCovers`: semantics reported `loading=1`, `error=0`, `title=1`. This is a Crimson UI/data-loading defect or integration gap, not an ADB disconnect.
2. **Root repository debug APK workflow — FAIL outside Crimson.** Run 47669986576 failed compiling Lore's root `app/` module. `RestoreWork.kt` cannot access Guava `ListenableFuture`; subsequent Kotlin errors cascade from that missing class. Crimson's independent module workflows passed. Do not modify Lore as part of this consolidation.
3. **Offline acceptance — NOT PASSED.** The evidence register explicitly keeps the overall offline verdict at FAIL. Offline launch/reconnect on physical devices, process death at all import boundaries, provider diversity, broader real-world EPUB/PDF coverage and other device coverage remain incomplete.
4. **EPUB callback race — PARTIAL.** The deterministic capture guard and database write-order tests pass, but they do not prove a real delayed WebView/JavaScript selection callback cannot race navigation. Physical-device verification is also absent.

## PR #9: library lifecycle, cloud storage, catalogue and Reading Nook

PR #9 contains substantial implementation, but its latest head `5b144d81062f58e6db0081232e608bc63276d07b` has no current-head workflow/status evidence. An earlier run `47525756892` passed Kotlin compilation, JVM tests and APK compilation on an older commit; its emulator instrumentation was still running when reported. That earlier result cannot certify the current branch.

Implemented code includes:
- Room migrations beyond PR #7's schema v8, lifecycle states, Archive/Trash navigation and bulk actions.
- Catalogue search, filters, sorting, duplicate candidates and multi-book collection operations.
- Google Drive authorization/provider, resumable upload, remote size/hash verification, cloud manifest, restore/download and storage budget policy.
- Reading Nook recommendations, owned/wishlist/dismissed decisions, and Google Books discovery.

Not accepted / why:
- PR #9 conflicts with the PR #7 baseline and owns migrations v9–v13 plus overlapping `LocalLibrary`, `MainActivity`, catalogue and reader files. This must be reconciled as one migration lineage, not copied blindly.
- Manifest-only fresh-install reconstruction is incomplete. The current manifest/import path does not consistently round-trip collections, bookmarks and reading/listening progress; restore does not fully apply reading progress and only handles a limited listening-progress case.
- Cloud cache lacks shared atomic budget reservation, active-reader leases and eviction coordination.
- Safe local offload lacks complete acceptance for immediate remote re-verification, exact local-file identity/re-hash, active-reader protection and crash-safe availability transitions.
- Durable Room-backed transfer orchestration/retry and complete interrupted import recovery remain outstanding.
- Live Google Drive account journey (upload, discovery, restore, cloud-only open, offload and second-device recovery) has not been demonstrated.
- Budget accounting is not yet unified across reader/audio caches and every payload-producing path.
- Permanent deletion/Trash expiry and Work/Edition grouping are not implemented.
- Bulk lifecycle/collection emulator acceptance and Reading Nook replenishment/exclusion acceptance on the latest head remain outstanding.
- Authenticated personalized Google Books feed has not been verified with a live Google account.

Therefore PR #9 is preserved, not classified as passed or production-ready.

## PR #10 and #11: EPUB annotations

PR #10's bridge and pure record-policy tests are present. PR #11 adds a reader host, per-file JSON sidecar persistence and a Highlights list/navigation flow. On their recorded runs, the independent build/JVM jobs passed:
- PR #10: build job in run 47626840716 passed.
- PR #11: build job in run 47627476137 passed.

The instrumentation jobs failed. PR #11's run reports emulator touch-injection failures in multiple unrelated journeys, plus assertions in bulk selection, recommendation decision persistence and the library journey. No focused end-to-end annotation selection/render/reopen/process-death journey is recorded.

Not yet verified:
- Real EPUB text selection and locator capture on device.
- Decoration rendering through navigation/reflow and after reopening.
- Stale selection rejection during actual WebView/Readium callback races.
- Corrupt sidecar recovery and process-death behavior in an end-to-end reader journey.
- Annotation edit/delete, notes, multiple colours, cloud backup and cross-device migration.
- Room persistence. The sidecar is transitional because PR #7 is Room v8 while PR #9 introduces v9–v13; a future Room migration must be designed after the schema lineage is reconciled.

The bridge/host work is retained as a partial implementation candidate, not declared a completed annotations feature. PR #11 includes the bridge code from #10, so the two should not be merged independently and duplicated.

## PR #12: Lore-style genre onboarding

The PR #12 foundation build job passed on its recorded run `47670740670`, including Crimson JVM tests. Its instrumentation job failed in a broad suite: emulator touch injection failures, bulk-selection assertion, recommendation decision persistence assertion and library UI assertion. The separate root debug APK workflow failed for the Lore `ListenableFuture` compile error.

The HTML workflow on this PR head also failed a concrete generated-fixture assertion: expected CSS background and local image pixels were not visible, although the WebView was shown and reached 100% progress. This needs diagnosis; it is not a pass.

The genre catalog/query unit tests compile and pass in the foundation build, but the first-launch onboarding flow, saved genre preferences, edit flow and genre-driven recommendations have no dedicated passing emulator journey. Live Google Books feed behavior is also unverified. PR #12 is stacked on PR #9 and cannot be integrated safely before the #9 catalogue/discovery and Room lineage are reconciled. Wishlist remains a separate user decision and must not be merged into owned-book feedback.

## Consolidation decision

- The PR #7 baseline is the current integration foundation and is now anchored on `crimson/integrated`.
- The focused passing PR #7 capabilities above are already present in that branch.
- Do not merge PR #9, #10, #11 or #12 wholesale yet. Keep their work intact. Reconcile #9's schema/lifecycle/cloud changes first; then bring the annotation host and genre onboarding into that same application and add missing focused emulator tests.
- Do not close or delete source branches/PRs until the consolidated branch has passing combined CI and the remaining acceptance gaps are explicitly tracked.
