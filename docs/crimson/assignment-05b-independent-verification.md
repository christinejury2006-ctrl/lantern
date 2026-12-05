# Assignment 05B — independent recovery review and stress evidence

**Verdict: FAIL.** The offline-library acceptance gate remains open. This is a source-level review and targeted Android instrumentation, not a certification of durable imports or reading positions. PR #7 stays draft. Baseline reviewed: `f4ba8b7dd19672c9007329850f5b6330f22ff86c`; earlier baseline CI [46991071891](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46991071891) reported success for both build and emulator jobs. Four structural checks reran locally and passed. Local Java/SDK/adb are unavailable; actual tests execute on the GitHub API 29 x86_64 emulator.

## Import state diagram (source trace)

```text
SAF URI selected
  | query display name/optional SIZE (exceptions swallowed; size may be unknown)
  v
.open UUID.partial -> copy + SHA-256 together, limit 512 MiB -> fsync(file)
  | death/cancel/I/O: partial retained, no journal; recovery reports, cannot resume
  v
compare optional provider size -> duplicate hash check -> marker sniff
  | duplicate/invalid/death: partial retained, no record/journal (cannot resume)
  v
write .journal-tmp + fsync -> rename .pending
  | death: temp journal may remain; no scanner for .journal-tmp
  v
rename .partial -> UUID (same directory)
  | death after rename: .pending + published copy; recovery rehashes
  v
rehash published bytes -> Room transaction inserts book and file
  | death mid-hash: published + journal; recovery retries verification
  | death during transaction: SQLite should commit both or neither; not power-loss proven
  v
DB committed -> delete .pending -> success returned to UI
  | death after DB commit / before journal deletion: recovery checks hash & existing record,
  | removes journal only on matching ID/path; no file deletion
  v
indexed file -> startup full length/hash audit, missing/changed marked unavailable
```

All transitions may be interrupted, including `fd.sync`, rename, hash read, Room commit and journal removal. There is no persisted record before the completed copy has been hashed; no persisted SAF grant, staging offset, upload-like resume, or journal-before-copy. Unknown/misreported provider sizes and an early clean EOF can produce a truncated but self-consistent copy. PDF/EPUB detection is only magic/marker checking; self-consistent hash **does not prove complete or readable content**. Current successful import message can therefore be shown for incomplete/malformed input. Local copies without completed journals cannot be auto-reconciled; reported copies and duplicate journals accumulate; there is no user-facing inspect/export/reselect/discard flow. Recovery is idempotent only in tested synthetic committed/staged/duplicate cases, not established across all failures. File and directory rename durability on sudden power loss has not been verified; directory metadata is not explicitly fsynced.

The successful-copy journal matches the copied bytes, not an independent trusted checksum of the source. The `.pending` deletion is best effort and not checked; repeated recovery should finalize an existing record, but a duplicate hash with another ID is kept and reported indefinitely. Database and filesystem are not a single transaction; no automatic deletion of a published copy occurs. A record with missing/altered bytes is disabled only after startup audit; an alteration after the audit is not checked on open. `root.listFiles()` null is treated as an empty directory by recovery, and `mkdirs()` return is ignored, so I/O/permissions errors can appear as a clean scan. A malformed `.pending` is retained/reported; unknown `.journal-tmp` isn't reported. Imported files are app-private; SAF originals are read only, not persistently permission-granted; no INTERNET permission. Hash checks at startup scale with total library size.

## Position persistence trace

Reader event -> `onPosition` on UI -> `PositionClock.next(current.positionRevision)` -> `checkpointScope.launch(Dispatchers.IO)` -> `dao.savePosition(... revision)` -> conditional Room update. The callback returns immediately without confirmation. **There is no user-visible or programmatic acknowledged-save signal**. The update is durable only after the Room/SQLite write completes; UI cannot distinguish a queued/in-flight update from a committed one. A force-stop may kill queued jobs; no durable queue, lifecycle flush, retry or transactional acknowledgement. On exception a warning is scheduled on main; process death may prevent it appearing. Rapid events receive increasing revisions and SQL rejects older revisions, but the clock is process-local and multiple processes/old snapshots are not coordinated. `lastOpened`/status changes with the update; a save returning zero rows is ignored. A save error message is not reset on opening another book.

Restore uses a shelf snapshot, not a fresh per-open database read. Reopening before an earlier write completes can seed an older position; `scrollTo` after a single frame can clamp to 0 before the layout is ready, and closing immediately can write that value. Scroll positions are pixel offsets, so reflow/size changes are not stable locators. Reader cancellation is caught as a generic `Exception` during load, and background/recreation resets UI state. These are source-review findings, not verified user-visible reproduction. No actual UI checkpoint -> force-stop -> relaunch -> last **acknowledged** position test is currently possible because the app does not expose acknowledgement. A DB close/reopen is not a process kill and cannot test queued loss.

## Failure-injection matrix

| Point / scenario | Test/evidence | Actual status |
|---|---|---|
| During copying / mid-hash / cancellation | Synthetic unjournaled partial retained across three recovery calls (`RecoveryStressTest`); copy and SHA happen together | Simulated persisted state only. No actual provider stream/process termination, no last-byte guarantees. |
| After full copy before journal | Same unjournaled state; cannot distinguish completed copy from partial | Simulated, unrecoverable automatically. |
| During journal write / fsync / rename | Source review only | Not injected; `.journal-tmp` is not reconciled. |
| Journal exists; staged or published copy | Existing `LibraryDatabaseTest` simulates and recovers staged/published copies, tests repeated recovery | Instrumentation executed in baseline CI; no actual process death. |
| During post-publication hash | Existing synthetic published+journal state mimics aftermath | Simulated only; not interrupted while hashing. |
| After Room insert, before journal finalization | New stress test creates matching committed DB row and stale journal; calls recovery three times | Synthetic DB/filesystem snapshot; no actual kill between statements. |
| Missing/corrupt journal candidates | Existing instrumentation tests retain mismatched/missing candidate; no DB row | Executed previously, synthetic. |
| Duplicate / repeated recovery | New stress test retains duplicate copy/journal; no second row after three runs. Existing unique constraint test rolls back book insert | Synthetic; concurrent SAF imports and actual kill untested. |
| Missing/altered file audit | New stress test asserts DB records and altered bytes remain and audit reports both | Synthetic; post-audit change before read not tested. |
| Unknown orphan UUID / stale malformed journal | Source review, earlier incomplete/orphan reporting logic | User-facing recovery/export not implemented; test gaps remain. |
| Rapid writes | New stress test sends revisions 100→1 serially; highest committed revision survives | Simulated out-of-order writes, not parallel Compose writes/background. |
| Background immediately after position update | No instrumented reader test | Not executed. |
| Force-stop immediately after update; relaunch | Empty-library force-stop/reboot smoke in prior CI; existing committed DB close/reopen test | Real emulator force-stop only for empty library; no book, no reader update, no save acknowledgement. Requirement unverified. |
| Offline launch/background | OfflineLaunchTest plus prior workflow disabling Wi-Fi/data | Executed on emulator; no actual selected/imported book opened. |
| Network loss/reconnect while reading | No reader scenario | Not executed. |
| Reboot with real import/position | Empty-library smoke only | Not executed. |

## Independent review: key unresolved defects

1. **P0 acceptance blocker:** malformed/truncated PDFs/EPUBs and unknown-size provider streams can pass detection and be shown as successful imports. Full validated format engines and completeness evidence are absent.
2. **P0 acceptance blocker:** no acknowledged position persistence and a queued coroutine is lost on kill. SQL revision ordering is not a durability protocol.
3. **P0 acceptance blocker:** interrupted copies and old unindexed files cannot be recovered through any UI; they are preserved but can accumulate indefinitely. Reconciliation needs an explicit non-destructive inspect/reselect/export workflow and durable pre-copy metadata/grant strategy.
4. **P1:** startup file audit is expensive and can return misleading results when directory listing fails. Integrity cannot prevent changes between audit and reader open.
5. **P1:** Compose scroll restore timing, stale shelf snapshot and process-local revisions are insufficient for precise locators or process/lifecycle durability.
6. **P1:** open/import processing uses foreground coroutines; rotation/cancellation/force-stop, storage exhaustion, SAF providers, schema migration and actual device restart have not been fault-injected. Recovery catches cancellation at top level appropriately, but blocking stream reads do not check cooperative cancellation, and the reader catches cancellation generically.
7. **P2:** unknown/orphan/journal-temp data lack a safe user-driven reconciliation mechanism. No files should be auto-deleted to disguise this gap.

## Evidence and scope

New tests are in `crimson/app/src/androidTest/java/com/crimsonlibrary/app/RecoveryStressTest.kt`. They create synthetic crash snapshots in emulator private cache and invoke the real Room/recovery functions. They are **not** a real force-stop during import or checkpoint. Test execution is reported separately below after CI. Earlier successful run [46990226309](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46990226309) built/tested commit `3976627b22d8b007a97e759159999652e9a84ac1`, and performed empty-library emulator stop/reboot smoke only. The task requires actual interrupted-import, acknowledged position and previously-imported offline-reader tests; those remain unverified. No Lore files or cloud functionality are changed by this assignment.

### Assignment 05B execution results

[CI run 46997853516](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46997853516) passed at exact source/workflow commit `46d431a6e241537907c2252f4687100b86aee3d8`. Its API 29 emulator instrumentation job ran with Wi-Fi/data disabled and passed the XML assertion requiring **all five specifically named `RecoveryStressTest` cases** to be present, unskipped and without failures/errors; the independent build/JVM test job also passed. [Instrumentation artifact](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46997853516/artifacts/15668717190); [debug APK artifact](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46997853516/artifacts/15669095145). GitHub API job status and the in-workflow XML assertion are the available evidence; artifact/log download is restricted in this sandbox, so individual XML contents were not independently retrieved here. The new five cases cover synthetic unjournaled partial, stale committed journal, duplicate retention, missing/corrupt audit and serial reverse-order revision updates. Earlier [run 46997154285](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46997154285) at `8c1084ba9e30669b57c2ac2d761e1f2bc014fed0` also passed but did not enforce the named-test assertion. The latest run uses the same limited empty-library process restart smoke; no live SAF interruption or position durability test is implied.

**Acceptance remains FAIL:** no genuine process kill during import/copy/hash/Room finalization, no acknowledged reader save to test after force-stop, no actual imported-book offline-reader test, and no complete orphan resolution. Later documentation-only commits do not change test or application code.
