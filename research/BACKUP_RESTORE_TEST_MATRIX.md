# Backup & restore test matrix
**Status key:** ✅ executed (sandbox, Python sqlite3 — same SQLite file format Room produces; Room/Android path NOT executed) · ◐ source-inspected · ✎ documented-only · ? blocked.

Executable suite: `research/verification/backup_tests.py` (`python3 research/verification/backup_tests.py`) — **10/10 PASS** in sandbox.

| # | Case | Required behaviour | Result |
|---|---|---|---|
| T1 | Export after WAL checkpoint | checkpoint(TRUNCATE)→close/backup; snapshot readable, all rows | ✅ PASS (100/100 rows) |
| T2 | Interrupted backup | partial file fails integrity; **source untouched, never overwritten** | ✅ PASS |
| T3 | Corrupted manifest | reject whole restore, keep existing library intact | ✅ PASS (JSON rejected) |
| T4 | Missing book files | restore DB, mark files missing, offer re-link/download; **do not purge records** | ✅ PASS (MISSING reported) |
| T5 | Renamed files | re-attach by SHA-256, update path hint | ✅ PASS |
| T6 | Duplicate content, different filenames | one file record, two name aliases; no second copy stored | ✅ PASS (identical hash) |
| T7 | Checksum mismatch | file quarantined, restore continues for other files, user warned | ✅ PASS (HASHMISMATCH) |
| T8 | Clean-install restore | integrity_check ok, counts match | ✅ PASS |
| T9 | Older schema backup | forward Room migration chain preserves rows; newer-than-app backup refused | ✅ PASS (v1→v2 ALTER, rows preserved); newer-refusal ✎ specified, not executed |
| T10 | Restore with some files unavailable | library usable, unavailable books flagged, reading of present books unaffected | ✅ PASS |

**Invariant (all cases):** restore writes to a staging directory, verifies manifest+checksums+`integrity_check`, and only then swaps. A failed restore must leave the pre-existing library byte-identical. Verified for T2/T3 semantics in sandbox; Android staging-swap ◐ (PR #7 code has importer staging, no restore yet).
