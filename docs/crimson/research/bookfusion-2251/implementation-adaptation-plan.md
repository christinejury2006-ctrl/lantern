# BookFusion → Crimson implementation adaptation plan

**Status:** decision and execution plan; not an implementation authorization for proprietary behavior.
**Scope:** Crimson only. Lore remains isolated.
**Research source:** `docs/crimson/research/bookfusion-2251/`, especially `crimson-adaptation-assessment.md`, `phase-2-architecture.md`, `path-recovery-and-adaptation.md`, and `end-to-end-recovery-and-conflicts.md`.
**Current workstreams:** PR #7 (reader, formats, audio and offline foundation) and PR #9 (library lifecycle, cloud storage, work/edition direction and discovery). Both remain draft and must be reconciled before shared-file integration.

## 1. Executive decisions

1. **Do not clone BookFusion's database, obfuscated classes, CFI implementation, retry numbers, endpoints or proprietary assets.** Use the teardown as evidence for product requirements, failure cases and test design only.
2. **Keep Crimson's engines:** Readium for EPUB, Android PdfRenderer for PDF, the existing bounded DOCX/MOBI/HTML/TXT readers, and Media3 for standalone audiobooks. Replace an engine only after a concrete unmet requirement, a maintained/licensed alternative, and comparative tests establish a benefit.
3. **Keep original files authoritative.** Derived reader caches, extracted HTML bundles and downloaded temporary copies must never be confused with originals. No automatic deletion or cache eviction of an only copy.
4. **Treat the work/edition/file identity as foundational.** Progress, bookmarks and annotations must attach to the correct publication/file identity, not merely a title or a digest. SHA-256 identifies byte-identical copies; it is not a work or edition identity.
5. **Keep separate state machines separate:** import, cloud transfer, reading position, bookmarks, highlights, standalone audiobook playback, EPUB media overlays and TTS have different lifecycle and conflict semantics.
6. **No release-quality claims from static APK evidence.** BookFusion's server behavior remains unknown. Crimson's overall offline acceptance remains FAIL until the physical-device, process-death, format and data-preservation gates are passed.

## 2. Evidence-to-adaptation matrix

| BookFusion observation | Crimson position | Decision |
|---|---|---|
| Per-book WorkManager upload scheduling, worker retry, explicit single-book requeue and batch recovery are distinct paths | PR #9 adds Drive resumable upload state, verified objects and cloud transfer records; durable queue/retry UI remains outstanding | Adapt the separation of operation states and recovery triggers. Do not copy BookFusion retry limits or assume every network error is retryable. Extend PR #9's provider-neutral transfer contract, not a second queue. |
| Upload can reconcile an already-existing remote book and has conditional row updates | PR #9 has stable object keys, remote size/hash verification and idempotent lookup | Preserve Crimson's stronger explicit byte-verification gate. Add race/idempotency tests around the existing contract; do not infer server atomicity. |
| Reading position stores CFI, chapter/fraction, timestamp and optional media-overlay reference; null CFI has a limited numeric fallback | Crimson uses Readium locators plus quote/context/CSS selector and legacy fallback; an intermittent EPUB saved-location assertion remains unexplained | Keep Readium. Improve versioned locator identity, exact/approximate/unavailable restore reporting and visible-text assertions. Do not port BookFusion CFI. Reproduce the intermittent failure before changing code. |
| Position reconciliation compares timestamps and then percentage on a tie in one recovered client path | Crimson's local revision clock protects newer committed local saves; cross-device conflict policy is not established by local storage | Do not adopt timestamp-only last-writer-wins. Define a cloud policy separately from local revision ordering, including clock skew, tie, stale acknowledgement and user recovery. |
| Highlights use separate mark overlays and persist quote/context, offsets, chapter/path, color/note and external ID; search marks use the highlight mechanism | Crimson has bookmarks but no complete user-highlight system; Readium decoration/selection capability needs an integration audit | Build format-specific anchors and ephemeral rendering overlays using supported Readium APIs. Keep search marks transient and user highlights durable. Bind every annotation to work + edition/file identity. |
| Highlight sync is paginated; deletion has a separate tombstone path; bookmark and highlight conflict rules differ | Crimson does not yet have a complete annotation sync contract | Model annotation create/update/delete as explicit durable operations. Specify tombstones, idempotency, paging checkpoints and independent bookmark/highlight conflict rules before remote sync. Drive file backup is not annotation sync. |
| BookFusion models shelf membership, series ordering and book relationships | PR #9 already adds work/file separation, collections, catalogue discovery and richer metadata; series remains mostly metadata | Reconcile with PR #9. Preserve current collections. Add ordered series membership only after product requirements and work/edition mapping are settled. |
| EPUB overlays, TTS and standalone audio appear as distinct facilities | Crimson has a Media3 standalone audiobook service; EPUB overlay/TTS is not complete | Keep standalone audiobook progress independent. Treat SMIL/media-overlay and TTS as separate future adapters, not extensions of the audiobook track model. |
| BookFusion uses a separate PDF SDK and has a PDF highlight rendering path | Crimson uses Android PdfRenderer with page bookmarks and bounded raster zoom | Retain platform renderer unless tests identify a concrete unmet requirement. Define PDF annotations separately (page, crop/rotation-aware coordinates); do not imply PdfRenderer writes annotations into source PDFs. |
| External URL downloads and local URI imports take different paths | Crimson has SAF imports and cloud-first Drive import/restore paths | Preserve source URI provenance and distinct local-import vs cloud-transfer flows. Keep strict URL validation, size limits, staging, verification and cleanup. |

## 3. Workstream order and gates

### W0 — Reconcile the two draft branches (P0, before shared-file feature work)

- Record the exact PR #7 and PR #9 head commits and their common base.
- Produce a file-overlap map for `crimson/app/src/main`, Gradle, manifests, Room schema/migrations, tests and CI workflows.
- Reconcile duplicate implementations by behavior, not by blindly choosing the newest file. Preserve the stronger tests and all migration paths.
- Confirm the current Room schema version, work/file/edition model, progress ownership, collection relationships and Drive manifest compatibility.
- Keep both PRs draft. Do not merge, force-push, rewrite history or change Lore.
- Deliverable: a concise integration map with exact commits, conflict decisions, migration order and CI gates.

**Exit gate:** one documented source of truth for each shared module and a safe merge sequence. No feature work that duplicates PR #9's transfer, catalogue, storage-budget or lifecycle code.

### W1 — EPUB location and reader reliability (P0)

- Inspect current Readium integration and existing locator persistence/save scheduling.
- Reproduce the historical saved-location failure with a deterministic fixture and a test that asserts the visible passage/resource, not merely a parseable locator.
- Cover rapid navigation, delayed JavaScript callbacks, process death after acknowledged save, reopen, rotation, font/layout changes, missing/changed resources, malformed locator and older locator versions.
- Fix only a reproduced defect. Never weaken or delete the existing assertion to obtain a pass.
- Add explicit restore quality: exact, approximate fallback, or unavailable; retain enough context to explain a fallback to the user.
- Verify EPUB publication/resource identity before applying a saved locator.

**Exit gate:** repeated emulator journeys pass with no weakened assertions; unresolved failure remains explicitly open if not reproduced. Physical-device acceptance is still required for release.

### W2 — Annotation architecture and EPUB vertical slice (P1)

- Audit the pinned Readium version's supported selection and decoration APIs and current security boundary.
- Define a versioned anchor contract: publication/work ID, edition/file ID, resource href, engine locator, progression, quote, prefix/suffix context and anchor version. Store only fields actually supported and needed; avoid collecting unnecessary text.
- Define separate durable models for bookmark, highlight and note. Search highlights remain ephemeral.
- Render annotations as a presentation overlay/decorations without mutating publication DOM or source bytes.
- Implement local-only EPUB highlight create, reopen, edit colour/note, navigate-to, and delete with restart/offline tests. Do not add cloud sync in this slice.
- Specify a later PDF anchor contract separately, including page index and rotation/crop-aware coordinates.

**Exit gate:** annotations survive process death and font/reflow changes where resolvable; ambiguous/missing anchors are surfaced, never silently attached to a different passage. No migration until reviewed against PR #9's edition model.

### W3 — Durable cloud transfer and recovery (P1, owned by PR #9)

- Extend the existing provider-neutral transfer records for explicit states, retry classification, attempt/checkpoint metadata, cancellation, auth-required and terminal failure.
- Make user-visible retry/requeue a deliberate action; do not auto-retry permanent auth, permission, quota or integrity failures.
- Resume Drive sessions only from provider-acknowledged progress. Revalidate remote size and SHA-256 before recording success or allowing local offload.
- Add idempotent repeated-upload, duplicate worker, process-death, session-expiry, low-storage, permission-revocation, short/corrupt transfer and restore-race tests.
- Build a durable queue and status/recovery UI without duplicating the Drive gateway or storage budget policy.
- Keep originals until a separate explicit offload acceptance journey proves verified remote retrieval on a second install/device.

**Exit gate:** live authorized-account upload, discovery, restore, offline cache/open, second-device recovery and safe offload all recorded. Until then, cloud-first paths are experimental.

### W4 — Library identity, series and shelves (P2)

- Finish the work → edition → file relationship and edition-specific progress/annotation ownership.
- Keep collections many-to-many and independent of physical file deletion.
- Add ordered series membership only after manual and imported metadata requirements are clear.
- Review duplicate candidates using ISBN/ASIN, publisher, language, publication date and edition evidence; title/author alone must never trigger automatic merge.
- Ensure archive/trash/restore and cloud manifests preserve all progress, bookmarks, annotation links and collection memberships.

**Exit gate:** migration tests from every shipped schema version; multiple editions and formats; duplicate bytes; changed source; archive/restore; no orphaned references.

### W5 — Audiobook, media overlay and TTS (P2)

- Preserve Media3's standalone queue and per-file progress.
- Specify grouped audiobook identity, track ordering, chapter anchors and cloud manifest before adding cloud audiobook transfer.
- Research Readium media-overlay/SMIL support independently; define text locator ↔ audio segment ↔ timestamp mapping.
- Treat TTS as a separate speech adapter with voice/language, interruption and accessibility requirements.
- Do not claim media-overlay or TTS support from a settings field or service declaration.

**Exit gate:** generated and independently authored publications/audio, interruption/restart/offline tests, and real wired/Bluetooth/lock-screen device verification.

### W6 — Format and engine expansion (P2/P3)

- Keep AZW3/KF8 explicitly unsupported until a lawful, maintained, Android-compatible implementation is selected and independently tested. No DRM circumvention.
- Expand MOBI, DOCX, HTML and PDF against independently authored corpora and hostile/malformed fixtures; maintain explicit per-feature capability disclosure.
- Evaluate alternatives only against documented defects, fidelity, maintenance, licence, package size, security and Android compatibility.
- Refresh all third-party notices and transitive licence inventory before release.

## 4. Immediate Arena assignment

**Assignment: Crimson integration and reader reliability gate (large, bounded, implementation-oriented).**

1. Start by reconciling PR #7 and PR #9 at their current remote heads. Do not assume the branch refs or prior commit IDs are still current.
2. Produce the W0 integration map and commit it under `docs/crimson/`; include exact PR heads, shared-file conflicts, Room migration order, and the single owner for each overlapping module.
3. In the same assignment, take W1 as the main code task: inspect the current Readium locator save/restore path, build deterministic regression fixtures for the historical EPUB location failure, and fix it only if reproducible. Add missing tests around acknowledged save/reopen, delayed callbacks and stale resource identity.
4. If the failure cannot be reproduced, do not invent a fix. Record attempts, fixture details and the remaining uncertainty, then deliver a concrete next implementation slice for W2 based on the actual Readium APIs in the pinned dependency.
5. Do not implement cloud annotation sync, a second transfer queue, a replacement EPUB engine, a schema migration, or changes overlapping PR #9 without first documenting and resolving the integration boundary.
6. Run relevant JVM, build, EPUB, foundation and offline workflows. Report exact commit and workflow URLs, including failures. Do not weaken assertions or claim physical-device verification.
7. Keep PR #7 and PR #9 open/draft; do not merge. No Lore code/configuration/workflow changes.

**Required handoff:** a committed report with W0 decisions, W1 reproduction matrix/results, code changes (if justified), test evidence, unresolved risks and the next smallest W2 implementation slice. Preserve all prior research and evidence indexes.

## 5. Acceptance and release truth

- A passing generated-fixture test is evidence for that fixture, not universal format support.
- Simulated interruption is not process death; emulator coverage is not physical-device coverage.
- A successful upload request is not verified remote storage. A verified remote copy is not proof of second-device restore.
- A local annotation is not synchronized annotation. A bookmark is not a highlight.
- A valid locator is not proof that the correct visible passage was restored.
- A supported container or file extension is not proof that every codec/encoding/layout is supported.
- No automatic deletion of authoritative originals; no silent data loss; no merging editions on title/author alone.
- Keep the overall offline acceptance verdict FAIL until all release gates are actually demonstrated.
