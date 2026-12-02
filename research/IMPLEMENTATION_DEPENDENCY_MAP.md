# Implementation dependency map (for the development workstream)

```
Room schema (exportSchema=true) ─┬─> Content-addressed import ──> Library UI (grid/search FTS5)
                                 ├─> Backup/restore (manifest) ──> Provider targets (WebDAV/Drive/S3)
                                 ├─> State records (HLC/UUIDv7) ──> [GATED] sync transport
                                 └─> Reader position store ──────> Reader (engine TBD by spike)
Reader spike (Foliate vs Readium) ──> Reader integration ──> Annotations/bookmarks UI
Metadata parsers (EPUB OPF etc.) ──> Import enrichment ──> Collections/tags
Media3 spike ──> Audiobook playback (independent of reader)
DOCX converter choice ──> DOCX import (independent, deferrable)
```
**Order:** 1) Room schema + migrations harness → 2) import/integrity → 3) backup/restore → 4) library/search UI → 5) reader spike → 6) reader + positions/annotations → 7) providers as backup targets → 8) audiobooks → 9) DOCX → 10) [separately authorised] sync transport.
**Must resolve first:** reader spike before any reader-dependent UI; exportSchema before first release build; tombstone/collection spec (ratified) before any sync code.
**Safely deferrable without rework:** DOCX, S3/WebDAV providers, audiobooks, semantic search, OPDS — all sit behind interfaces defined by steps 1–3.
