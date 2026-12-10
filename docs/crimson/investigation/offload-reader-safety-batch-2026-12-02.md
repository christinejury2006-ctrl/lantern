# Offload and reader-safety batch — 2026-12-02

Integration handoff: based on commit `5f8eb20` on `arena/a383a1e2-lantern`; see the commit containing this report for the exact revision. Changes were staged from HEAD-derived snapshots, preserving the extensively dirty shared worktree. **Integrate the committed versions with the other assistant's working copies; do not reset or overwrite those copies.**

## Implemented
- `storage/BookAccess.kt`, `storage/BookCheckpoint.kt`, `MainActivity.kt`, `ReadiumReaderActivity.kt`, `PdfReader.kt`, `MobiReader.kt`, `ComicReader.kt`: in-process per-book read/eviction leases spanning reader handoff, detached position checkpoints, and blocking reader decode/metadata operations. Readium takes its own lease for direct activity launches. Offload refuses while a participating reader/checkpoint holds a lease.
- `LocalLibrary.kt`: transactionally recheck Room book, original file, verified cloud copy, manifest metadata, progress, bookmarks, collections and EPUB annotations, then verify the local original's path, size and SHA-256 immediately before unlink. Audio offload remains blocked. This closes races with Room writes during the transaction; it does not prevent later edits, independently modified files, multiprocess access, or remote mutations.
- `storage/OffloadJournal.kt`, `MainActivity.kt`: write and fsync an intent marker before unlink; report interrupted operations on startup and never delete on recovery. Markers survive a crash for manual review. Directory entries are not explicitly fsynced; no claim of power-loss durability or automatic reconciliation.
- `androidTest/.../storage/OffloadSafetyTest.kt`, `OffloadJournalTest.kt`: added transactional stale-state/content checks, lease exclusion and interrupted-operation reporting tests. Not run here.

## Evidence and limits
- `python3 crimson/tests/check_phase0.py`: 4 passed. Staged whitespace check run before commit.
- Android/JVM build and instrumented tests **not run**: Java/Android SDK/emulator unavailable in this environment. Device, physical audio route and live Drive verification not performed.
- This is a partial safety improvement, not completion of all remaining features. Cross-process coordination, comprehensive writers, crash/power-loss and cancellation tests, cached-cloud payload eviction vs active readers, backup replacement transactionality, and manual journal resolution remain open. Metadata edits made after offload still need a subsequent backup. Keep original retention warnings.
- Cloud-only audiobook playback/offload and portable cloud queue backup/recovery remain intentionally blocked/unfinished: playback-service cache lifetime, extraction storage, track mapping and queue restart need an integrated design and tests. Existing audiobook local playback and previously added Drive restore remain unchanged in this batch.
- Heavy reader journeys, UI accessibility/viewport, migration and clean-install account recovery acceptance remain unverified; consult the acceptance matrix and prior handoffs.
