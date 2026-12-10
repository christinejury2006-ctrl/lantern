# Assignment 05C — source integrity and position acknowledgements

**Overall offline acceptance: FAIL.** This is a partial implementation, not a claim that arbitrary sources or books are complete. PR #7 remains draft; Lore is unchanged. Baseline `0a4ebd17a9293329226ffed55f035da1d3141793`. `46998534110` at that baseline failed its instrumentation execution step; GitHub check annotation reports shell exit 1 but redirected logs were inaccessible in this sandbox, so the cause is **unknown**. Earlier [46997853516](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46997853516) passed at `46d431a6e241537907c2252f4687100b86aee3d8`; do not conceal the later failure.

## Import architecture

```text
PENDING -> COPYING -> VERIFYING -> COMMITTED
               |           |            (DB row committed; success)
               v           v
             FAILED     RECOVERABLE -> COMMITTED (verified journal + bytes + DB transaction)
               \---------> RECOVERABLE (explicit retry; not yet provided in UI)
```

`ImportStateLog` persists an advisory state sidecar by file sync and rename and rejects invalid transitions. It does not prove that a transaction committed, and recovery trusts a verified journal plus rehash and Room, not the sidecar. Recovery may record COMMITTED for legacy sidecars after an independently verified journal is replayed. If state writes fail after the DB commits, the DB is authoritative. Interrupted state/log writes may leave temporary files; no automatic deletion is performed. A duplicate is marked FAILED while the redundant private staged copy is retained. `FAILED` and `RECOVERABLE` are not yet presented as a full import queue; no UI to retry, inspect, export or remove abandoned copies exists.

During copy the app gets provider size, streams and SHA-256 hashes the source into a bounded private stage, flushes/fsyncs it, queries size again, reopens and independently reads/hash-compares the source, rechecks size, writes a verified journal, publishes the stage, rehashes the destination, and only then inserts book/file rows transactionally. Unknown/zero size, changed size, mismatched bytes, early EOF relative to reported size, failed second open/read or mismatched destination do not produce a new successful import. Cancellation propagates; data already copied is retained. Old journals without explicit source-verification provenance are not replayed into the library; they remain for manual review. A process can die at any transition; only fully verified journaled copies are automatically replayed. Interrupted copying lacks a persistent provider grant/offset and must be reselected; no safe user-facing recovery flow is implemented.

**Fundamental limit:** a provider may lie about length, return the same truncated bytes on both reads, change data after the last read, or return a self-consistent malformed file. A hash merely shows byte agreement, not external completeness. Format detection remains only PDF header / EPUB marker / TXT and HTML heuristic, not structural validation. Thus code cannot guarantee “no incomplete book is presented successfully” for hostile/incorrect providers or malformed files. Do not silently call an unknown-size source complete. True semantic assurance requires reliable provider snapshots/metadata plus tested format-specific parsers and validation; even TXT has no universally inferable intended length. State sidecars and directory-entry durability under power loss are unverified.

## Position acknowledgement

```text
reader position -> revision assigned -> Saving position… -> IO/Room update
    | process death while queued/in flight -> no acknowledgement, last committed DB value remains
    | cancellation -> propagated, no success
    | exception -> failure message (no acknowledgement)
    | zero rows -> superseded (no success)
    +-- update returns 1 after SQLite operation -> PositionSaveResult.Committed -> Position saved
```

`PositionSaver` distinguishes committed/superseded/failed; a UI message is only shown for the latest requested revision, after the update returns. Stale callbacks do not overwrite newer messages. Ordered SQL revision guards continue to reject older writes. A process-local supervisor keeps writes alive across composable cancellation but does **not** survive force-stop; there is no durable queue, retry, guaranteed background flush, or restored pending UI. Cancellation can race with an already committed SQLite operation: absence of a success acknowledgement must not be taken as proof that a commit did not occur. Room's committed stored position should survive ordinary reopen; actual UI-to-force-stop/relaunch of the last acknowledged position is not tested. Reader restoration remains a layout-dependent pixel offset; a newer update can be visible on screen while only an earlier position is acknowledged.

## Tests and failure injection

JVM `SourceVerificationTest` writes synthetic inputs and checks stable reads, missing/changed size, truncated copy, same-size mutations, short second reads, read exceptions and stream closure. `PositionSaveTest` gates an artificial write, checks no early acknowledgement, exception, zero rows, and cancellation. `ImportStateTest` checks allowed/rejected state transitions. Existing Android instrumentation exercises synthetic post-copy, post-publication, post-DB, missing/corrupt/duplicate journal snapshots, stale writes and DB reopen. These are simulated boundaries, not actual process kills during provider copying, second read, journal fsync, database commit, UI backgrounding or force-stop. Tests of actual SAF providers, destination write failures, out-of-space, migration and real acknowledged-position restoration remain open. CI success for a JVM task is not a device acceptance test.

## Acceptance matrix

| Requirement | Status |
|---|---|
| Provider size / two source reads / destination hash | Implemented; JVM tests and CI status below. Provider trust and source change after verification remain limits. |
| No incomplete or malformed input can be admitted | **FAIL** — untrustworthy provider or malformed but stable file can pass marker checks; full parsers absent. |
| Explicit import states and recovery | **PARTIAL** — state sidecars and transition checks exist; durable replay only for verified journals, no complete recovery UI, no power-loss proof. |
| Acknowledgement follows database write | **PARTIAL** — API/UI reports committed only on returned SQLite update; actual UI/force-stop behavior not demonstrated. |
| Force-stop/reboot last acknowledged position | **UNVERIFIED** — no live reader/ack/kill/relaunch test. |
| Offline library and data integrity acceptance | **FAIL** — real imported book offline and all crash boundaries untested. |

## Changed files
`SourceVerification.kt`, `ImportBytes.kt` (existing helper), `LocalLibrary.kt`, `ImportJournal.kt`, `ImportState.kt`, `PositionSave.kt`, `MainActivity.kt`; source verification, state and acknowledgement JVM tests; Android synthetic recovery tests updated to mark verified fixtures. Added `kotlinx-coroutines-test` for deterministic unit tests. No Lore changes or cloud behavior.

## Verification evidence

- [Run 47001931174](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47001931174), source `990c648fad7aeb2c4df96d37f9acb847b4a2de0f`, **passed** the independent build, JVM tests, API 29 emulator instrumentation, nonempty/passing XML and six named unskipped recovery/ordering cases, and limited empty-library force-stop/network/reboot smoke. [Instrumentation reports](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47001931174/artifacts/15669318584); [debug APK](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47001931174/artifacts/15669864992). The added legacy-unverified-journal case is synthetic and checks retention on repeated recovery.
- [Run 47000679118](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47000679118), source `9e50a654`, **failed** the emulator execution step with shell exit 1; the build passed, and its cause remains unknown because redirected logs were inaccessible. Later success does not establish a diagnosis.
- [Run 47001483824](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47001483824), source `36694e81`, **failed** the emulator execution step with shell exit 2 and no test-report artifact. A subsequent commit changed the multiline diagnostic to a single shell command; the next run passed. The exact failure is not established from available annotations.
- Four local Python isolation tests and `git diff --check` passed. Local Android execution remains unavailable because Java and the Android SDK/device are absent. The latest source CI is distinct from any later documentation-only run.
