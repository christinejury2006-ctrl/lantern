# CRIMSON — COMPETITIVE ARCHITECTURE BLUEPRINT

*Synthesis of `research/teardowns/`, `research/comparisons/`, `research/experiments/`. Evidence labels: [OBS] source inspected · [DOC] official documentation · [INF] inference. Nothing herein relies on private source or bypassed restrictions.*

## 1. Borrow, per application
- **BookFusion** — canonical-cloud mental model with per-device disposable copies; sync of progress/bookmarks/highlights as tiny records on *every* tier; highlight export (CSV/MD/HTML/PDF); Calibre as import source. Reject its caps: 10-book free ceiling and downgrade-forces-deletion (BF-1/BF-2).
- **BookOrbit** — the 17-format priority list and read-along ranking (adopted in extraction); DB-as-source-of-truth with "never edit book files"; Foliate-js vendored reader; metadata-overlay migrations that only read snapshots; backup = dump + secrets + files + rescan. Reject PostgreSQL as a requirement for personal scale.
- **PocketBook** — Drive/Dropbox as pluggable file backends; "download all to device in one click"; file-type grouping; ambition on formats incl. comics. Improve on its sync reliability for collections.
- **Moon+** — the interaction ceiling, not the code: remappable gestures (24 ops/15 events), edge-slide brightness, 5 flip animations + 5 auto-scroll modes, hyphenation/justification, per-book statistics. (Visual comparison against the supplied concept video is blocked — the video is absent from this repo; Moon+ teardown flags it.)
- **Calibre** — book↔editions model, duplicates *surfaced* never auto-merged, layered metadata pipeline (embedded parser → external sources → DB overlay), FTS indexing, `metadata.opf`-style interchange. Reject on-device conversion.
- **Kavita** — SQLite single-file database, watch-folder scanner with reconciliation, one-interface-per-service modularity, OPDS, and the Kavita+ honesty rule: never gate base features. Reject server-required phone UX and comic-first data weight.

## 2. Combined Crimson design
**Storage (two planes, provider-independent).** Plane A — files: user-owned folder reachable through one `StorageProvider` interface (local, Google Drive appdata-style, WebDAV, S3-compatible, future self-hosted BookOrbit-like server). Originals content-addressed, never mutated. Plane B — state: one SQLite database (metadata, editions, progress, bookmarks, annotations, collections) with FTS5; the DB file lives beside the library manifest so *copying two artefacts migrates everything*. Device copies are a pinned+LRU cache with explicit Cloud/Downloaded/Pinned badges (evidence: STORAGE.md; Exp 02 cost model). Measured basis: 1,000-book FTS index builds in 9 ms locally, queries sub-millisecond (Exp 01/08) — Postgres/pgvector unjustified at personal scale.
**Reader.** Foliate-js pinned and vendored (BookOrbit pattern), CFI-anchored progress/annotations so notes survive edition swaps; column pagination distilled in extraction/pagination.ts; Moon+ gesture/typography ceiling as the UI spec (backlog B-R3/R4); m4b/mp3/flac audiobook playback with positions in the same state store.
**Sync.** Offline-first record merge (extraction/stateStore.ts: tombstones, last-write-wins, deviceId tiebreak — smoke-tested). Files sync lazily; records sync eagerly. Lore's verified-backup discipline retained; its Google-only coupling removed behind the provider interface.
**Costs.** Default $0 recurring (user's existing storage). Bring-your-own S3-class storage for a 22 GB library ≈ $1.3–6/yr vs $95.99/yr BookFusion Power at the same size (COSTS.md). If Crimson ever charges: Kavita+ rule — internet-cost features only, base features and user files never gated.
**Formats.** BookOrbit priority list verbatim (17 formats) + DOCX/RTF/TXT/HTML normalised to EPUB at import (desktop/server-side, Calibre pattern); DRM neither stripped nor supported — detected and explained (BookFusion rejects, PocketBook licenses; Crimson documents).
**Migration.** New device = sign into the same provider folder (or copy files+DB), press Scan; scanner reconciles records↔files and regenerates covers (BookOrbit's Refresh-covers+Scan, Lore's restore) — verified by protocol in Exp 05.
**Independence.** No account, no vendor quota, no proprietary format between the user and their library: SQLite + plain files + optional `metadata.opf` export means Crimson can die and the library survives.

## 3. Rejected approaches (and why)
Hosted-only canonical cloud with caps (library hostage risk); Postgres-operated-by-user; Moon+-style bare file-copy sync (no conflicts); on-device conversion; subscription gating of base features; pgvector semantic search now (unproven need vs FTS at ≤10k books).

## 4. Risks & open evidence gaps
Ten experiments: 4 RUN locally, 6 DOCUMENTED with on-device protocols not yet executed (no target-app accounts/devices in this environment) — Phase 1 must execute Exp 03/04/05 physically before shipping sync. Concept video missing → Moon+ visual delta unverified. Trove undefined in repo → no claims. 10k-book grid/scroll perf must be re-measured (Exp 01 protocol) before the Phase 1 gate. "REA guidelines" undefined → extraction followed the assignment's own stated criteria.

*Full traceability: research/evidence/SOURCES.md · Priorities & effort: research/RECOMMENDATIONS_AND_BACKLOG.md*
