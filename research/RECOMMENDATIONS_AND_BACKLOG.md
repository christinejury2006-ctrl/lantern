# Crimson architecture recommendations & prioritised backlog

Every item: evidence → effort (S/M/L) → dependencies → risks.

## P0 — foundations (Phase 1 gate)
| # | Item | Evidence | Effort | Depends on | Risk |
|---|---|---|---|---|---|
| B-S1 | Two-plane storage: files in user-chosen folder (local/Drive/WebDAV/S3), metadata in one SQLite DB copied with the files | Kavita SQLite [OBS], Lore Drive appdata, BookOrbit files+pg_dump | M | Phase-0 audit | Provider API variance — mitigate with one StorageProvider interface |
| B-S2 | Explicit file states: Cloud / Downloaded / Pinned + LRU cache budget | BookFusion canonical-cloud model [DOC], PocketBook local-loss reply | M | B-S1 | Users deleting "from library" by mistake — separate labelled actions |
| B-S3 | Duplicate/format edition grouping with priority list (adopt 17-format priority verbatim) | BookOrbit `DEFAULT_FORMAT_PRIORITY` [OBS], Calibre duplicates | S | extraction/formats.ts | Edition mismatch merges wrong books — match on hash+ISBN, ask user |
| B-R1 | Reader on Foliate-js (vendored, CFI anchors) behind a thin adapter | BookOrbit client [OBS] | L | — | Foliate upstream drift — pin version, keep adapter thin |
| B-R2 | Offline-first state store (progress/bookmarks/annotations, tombstones, LWW) | extraction/stateStore.ts (smoke-tested); BookOrbit KOReader pattern | M | B-S1 | Clock skew — deviceId tiebreak included |

## P1 — parity with best-in-class
| # | Item | Evidence | Effort | Depends | Risk |
|---|---|---|---|---|---|
| B-R3 | Moon+ gesture ceiling: remappable taps/swipes/keys, edge brightness, 5 flip + auto-scroll modes | MR-1/2 | M | B-R1 | Settings sprawl — curated presets |
| B-R4 | Reading statistics (time/speed per book) | MR-1 | S | B-R2 | Privacy — local-only stats |
| B-L1 | FTS5 search + scanner/watch-folder import with cover extraction | KV-1, CA-1; Exp 01/08 (9 ms @1k) | M | B-S1 | 10k-book perf unverified — re-run Exp 01 at 10k |
| B-L2 | Calibre import + metadata overlay (never rewrite user files) | CA-1, BO-2 | M | B-L1 | Dirty Calibre data — dry-run report first |
| B-A1 | Audiobook player for m4b/mp3/m4a/flac/opus with per-book position | BO-1 priority list, PB-1 | M | B-R2 | Background-playback platform rules |

## P2 — differentiation
| # | Item | Evidence | Effort | Depends | Risk |
|---|---|---|---|---|---|
| B-M1 | "Download everything" one-tap device migration + restore verifier | PB-1, BO-3 | S | B-S1/S2 | Large libraries on metered links — resumable transfers |
| B-M2 | OPDS server mode (browse own library from any reader) | KV-1 | M | B-S1 | LAN security — token auth |
| B-M3 | Optional semantic search (on-device embeddings) — only if FTS proves insufficient | BO-1 pgvector | L | B-L1 | Cost/complexity — deferred deliberately |

## Explicitly rejected
- Hosted-only canonical cloud with book-count caps (BookFusion free tier) — strands user libraries; evidence BF-1.
- PostgreSQL server requirement for a personal library (BookOrbit) — operational weight; SQLite matches measured scale (Exp 01).
- On-device format conversion (Calibre-scale) — battery/CPU; convert at import on desktop/server or pick best edition (B-S3).
- Sync via bare Dropbox/WebDAV file copy (Moon+) — no conflict model; replaced by B-R2 record merge.
- Gating base features behind subscription — adopt Kavita+ rule verbatim (KV-2).
