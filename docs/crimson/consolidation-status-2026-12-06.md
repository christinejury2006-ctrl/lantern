# Crimson single-branch consolidation status
Date: 2026-12-06

> **Archived snapshot, superseded 2026-12-10.** This report records the state and decisions on `arena/a383a1e2-lantern` on December 6; its PR, branch and cleanup instructions below are historical, not current. PR #7 later merged as `43e13ce3`, was reverted by PR #14, and the revert was merged to `main` at `2f673189`. The pre-separation tree remains intact on `arena/6506ffb7-lantern` at that exact `2f673189` commit. The current separation restores the active Crimson project from `arena/a383a1e2-lantern` at `2392cb20` and removes the Lore app from the new `main` tree only after verifying every removed path exists on the snapshot branch. The standalone `crimson-app/` prototype discussed later in this report is not the active app; it remains available in the snapshot and its source branch. PRs #10, #11 and #12 are now closed. See the root README and current build-verification note for the post-separation layout and checks.

## Canonical development line

- Repository: `christinejury2006-ctrl/lantern`
- Sole development branch: `arena/a383a1e2-lantern`
- Sole review PR: #7
- Current recorded head when this report was written: `e6e0cb034d452e5db6797dc7bb71823f7ce822a9`
- PR #7 remains open and draft. It must not be merged into `main` without explicit authorization.
- No feature development is to happen on side branches or stacked PRs. All changes, migrations, documentation and verification fixes belong on the canonical branch.

This report is an integration inventory, not a release acceptance statement.

## Latest verification update

- Shared branch head after the annotation journey test: `236e744f367d2d3cd383e689999e04011353a1f0`.
- GitHub has recognized the consolidated workflow `.github/workflows/crimson-ci.yml` and queued run [47678951342](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47678951342), containing all ten integrated jobs.
- At the time of this update, all ten jobs were still queued. No current-head build or instrumentation result is claimed.
- The new `EpubAnnotationJourneyTest` exercises long-press selection, save and reopen/list retrieval. It remains unverified until the unified instrumentation job runs.

## Feature inventory

| Area | Current shared-branch state | Acceptance state |
|---|---|---|
| EPUB | Readium 3.0 navigator, saved locator, source identity/hash validation, reflow-aware restoration and checkpoint tests. | Focused historical tests passed on earlier PR #7 commits. Current integrated head needs a fresh combined run. Physical-device and delayed WebView callback-race evidence remain incomplete. |
| PDF | Android PdfRenderer reader, page navigation, zoom, progress/bookmark restoration. | Focused historical emulator journey passed on an earlier PR #7 commit. Current combined run required. |
| HTML | Standalone HTML and bounded ZIP bundle reader/import with local-resource handling. | Focused historical HTML journey passed on an earlier PR #7 commit. Current combined run required; standalone sibling-resource and broad charset coverage remain bounded. |
| DOCX | Custom OOXML reader for supported document structure. | Focused historical document journey passed on an earlier PR #7 commit. Not full Word fidelity; complex layout/objects remain unsupported. |
| MOBI | Bounded legacy MOBI/KF7 parser and reader path. | Focused historical document journey passed on an earlier PR #7 commit. DRM, KF8, HUFF/CDIC and unsupported variants remain rejected. |
| AZW3/KF8 | Active app does not claim support. | Not accepted. A parser candidate exists only in the older standalone prototype described below. |
| TXT | Encoding-aware reader including UTF-8 and UTF-16 BOM handling. | Unit coverage exists; current integrated build still needs fresh CI. |
| Audiobooks | Media3 service/player, queue, track/chapter metadata, per-file listening state and import paths are on the canonical branch. | Not accepted. Earlier current-head API 29 and API 33 journeys failed; the API 29 failure reported the expected `Listen` action absent. Re-run and fix in the integrated app. |
| Cloud storage and migration | PR #9's Drive provider, cloud-copy records, resumable transfer, manifest/restore, lifecycle, catalogue, storage policy and migrations are merged into PR #7's branch. | Not accepted as complete. Fresh-install manifest reconstruction, complete progress/bookmark/collection round-trip, cache leases/eviction, durable transfer retries, unified payload budget, safe offload and live second-device recovery remain open. |
| Google Books / Reading Nook | PR #9 discovery and decision persistence are present. PR #12's 17-genre catalog, query recipes, genre onboarding screen, saved genre choices and genre-aware discovery changes have now been applied directly to this branch. Wishlist remains a separate Discover/Wishlist choice and is not sent as an ownership decision. | Genre catalog unit tests were supplied by PR #12, but first-launch/edit/persistence/recommendation journeys need a fresh integrated emulator run and live-service verification. |
| EPUB highlights | PR #10's Readium selection/decoration bridge and record policy, plus PR #11's reader host behavior, are now integrated directly into this branch. Persistence was adapted from PR #11's transitional JSON sidecar to the current Room schema: version 14→15, keyed to exact `BookFile.id`, with cascade deletion. Reader actions save highlights and list/navigate saved highlights. | Partial implementation. Room persistence and policy tests have been added, but real text selection, decoration rendering, reopening, malformed-record recovery and process-death behavior still require end-to-end emulator acceptance. |
| Wishlist | Separate from owned-book decisions; not treated as HAVE_IT/OWNED. | Preserve this distinction during all discovery changes. |

## PR and branch accounting

### PR #9
Closed and merged into PR #7's branch. Its code is part of the canonical line; merge does not mean every cloud/storage acceptance item has passed.

### PR #12: `crimson/lore-genre-onboarding`
Its six-file feature diff has been applied to the canonical branch. The original PR remains open as a recovery/evidence source until combined CI and feature acceptance pass. Do not merge it separately or copy its older versions of shared files over the current branch.

### PR #11: `chatgpt/crimson-epub-annotation-host`
Its annotation bridge/host behavior has been adapted into the canonical branch. The original JSON sidecar was not copied: current Room v14 had already reconciled the PR #7/#9 migration lineage, so annotations use Room v15 instead. Its old identity/rotation test patch was not copied because the canonical branch already has newer orientation and recreation tests. Keep PR #11 open until the integrated annotation tests pass.

### PR #10: `chatgpt/crimson-epub-annotation-spike`
Its bridge and record-policy code are included through the PR #11 superset. Do not merge PR #10 independently or duplicate those classes. Its API spike notes are copied into `docs/crimson/annotations/`. Keep the PR as an evidence source until the combined annotation implementation is verified.

### Documentation-only branches
- `docs/crimson-architecture`: architecture document copied to `docs/crimson/architecture.md`.
- `chatgpt/crimson-annotation-foundation`: annotation domain contract copied to `docs/crimson/annotations/annotation-foundation-contract.md`.
- `crimson/integrated`: its old consolidation report was reviewed but not adopted as authoritative because it is far behind the current head and names a different canonical branch. Current findings are recorded here.

### Older standalone prototype: `crimson/independent-app-foundation`
This branch contains a separate Android application under `crimson-app/`, package `com.crimson.library`, with its own Room model and readers. It is not the active `crimson/app/` project. It contains a KF8/AZW3 parser candidate and Media3/Readium code, but its README has inconsistent reader-availability claims and the branch's changed-file inventory did not include a matching end-to-end test suite. Do not merge the second application wholesale. Preserve it until the KF8 parser, licensing/provenance, resource bounds and compatibility can be evaluated; port only a verified, compatible component if it earns a place in the active app.

## CI consolidation

- The nine feature-specific Crimson workflow files have been replaced by one `.github/workflows/crimson-ci.yml`.
- The unified workflow retains ten jobs: foundation build, foundation instrumentation, storage inventory, audiobook API 29, audiobook expansion, audiobook API 33, document/MOBI, HTML, PDF and EPUB position/recovery.
- The root `.github/workflows/build-apk.yml` remains the separate root-app/Lore build, but its push and pull-request triggers are scoped to root `app/` and root Gradle changes. It must not be treated as the Crimson build.
- A prior generic root APK failure was a Lore `RestoreWork.kt` / Guava `ListenableFuture` failure, not a Crimson compilation result.
- At the last historical check on PR #7 head `4edf6a9`, Crimson foundation build/JVM/APK compilation passed, while storage inventory and audiobook emulator journeys failed and the foundation instrumentation was still running. Those results predate the genre, annotation and unified-CI changes above.
- No passing combined CI result is recorded for the current consolidation head in this report. Do not claim the current head is green or release-ready until the unified workflow runs and every failure is resolved or explicitly accepted.

## Cleanup rule

Do not close/delete PR #10, #11, #12 or their source branches until:
1. The canonical branch contains the required implementation and tests described above.
2. The unified workflow is recognized by GitHub and completes on the canonical PR head.
3. Failed storage/audio journeys and annotation/genre acceptance gaps are resolved or explicitly recorded as deferred.
4. The older standalone KF8 candidate has a documented keep/port/discard decision.

After that review, PR #7 is the only PR that should remain as the Crimson review surface. No merge to `main` is implied by this cleanup rule.
