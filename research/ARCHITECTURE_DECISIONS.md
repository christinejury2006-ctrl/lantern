# Crimson architecture decisions (Assignment 03 synthesis)

Each: evidence → alternatives → decision → limitations → implications.

## ADR-1 Two-plane storage: ADOPTED with snapshot discipline
Evidence: PORTABLE_DATABASE_SPEC (WAL checkpoint procedure), PERFORMANCE_VALIDATION (10k export/import sub-second). Alternatives: live shared DB (prohibited & unsafe), JSON-only (fidelity), Firestore-as-truth (provider lock, PR #7 deferral). Decision: files content-addressed (Plane A) + Room SQLite exported only as checkpointed snapshots inside the versioned backup folder (Plane B). Limitation: single-writer; two devices never share a live DB — they exchange merge records. Implication: PR #7's `exportSchema` must flip to true and a manifest layer added before Phase 1 ships.

## ADR-2 Providers: local-first, no cloud by default
Evidence: STORAGE_PROVIDER_REALITY (15 GB shared-quota correction, cost table, egress). Decision: SAF/local default; WebDAV, Drive-folder (not appDataFolder for books), S3 optional behind one interface; appDataFolder reserved for tiny manifests. No provider is required; none is promised unlimited or free. Implication: sync work stays out (Assignment-03 prohibition honoured).

## ADR-3 Sync: per-type merge policies, HLC ordering
Evidence: SYNC_CONFLICT_MODEL defect review of `stateStore.ts` (global LWW, skew, tombstones). Decision: adopt the policy table there; global LWW is retired. Implication: extraction `stateStore.ts` must be revised before reuse; nothing syncs until then.

## ADR-4 Reader: upstream Foliate (MIT), pinned, behind a gate — BookOrbit copies rejected
Evidence: FOLIATE_ANDROID_POC (AGPL+additional-terms finding; CFI verified; Android run blocked: no JDK/SDK in sandbox). Alternatives: Readium Kotlin (BSD-3, toolchain upgrade), BookOrbit vendored files (licence-rejected). Decision: PoC proceeds with upstream foliate only; Readium comparison on the same corpus decides. Limitation: BookOrbit's loader fixes are unavailable; MOBI/fixed-layout quality unproven on Android. Implication: existing Crimson reader untouched until the gate passes.

## ADR-5 Formats: per-format engines, non-destructive conversion, separate audio stack
Evidence: FORMAT_ENGINE_DECISIONS. Decision as tabled there. Limitation: DOCX fidelity depends on converter structure tests; audiobook chapters vary by container tagging.

## ADR-6 Branch strategy
Evidence: BRANCH_RECONCILIATION (disjoint change sets, same base `1bfd1ba`, semantic gaps listed). Decision: research merges into PR #7's branch when the owner authorises, not before; Lore stays isolated.

**Net architecture:** a local-first, offline-complete library whose entire state = content-addressed files + one snapshot-able SQLite file + a versioned manifest; portable between phones by copying a folder; $0 recurring cost by default; every future cloud/sync feature is an optional transport over per-type mergeable records — never a new home for the user's books.
