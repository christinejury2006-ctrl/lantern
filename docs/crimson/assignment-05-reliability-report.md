# Assignment 05 — Crimson reliability and offline acceptance

**Verdict: FAIL — offline milestone is not accepted.** The changes below reduce risks; they do not prove complete recovery, last-position durability, or all device acceptance scenarios. PR #7 remains a draft. Lore code, workflows, credentials and configuration were not changed.

## Baseline and evidence

Baseline branch head `069331ddafc64fb723b644647b550bb62aae78bf` before this assignment. Its independent [Crimson CI run 46985848436](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46985848436) passed the build, JVM tests, structural checks and **compiled** the instrumentation APK; it did not execute device tests. Four Python structural tests were re-executed locally and passed. Local Gradle/device execution remained unavailable: no local JDK/Android SDK/adb. Prior code had no import journal, asynchronous independent position writes, no startup integrity scan and no executed device acceptance tests. See the existing `phase-1-implementation-report.md` for the earlier detailed review.

## Root causes and changes

### Import, interrupted copying and file/database boundaries
**Before:** `LocalImporter.importFile` wrote a temporary file, renamed it and then inserted Room rows; crash/cancellation or database failure between rename and commit could leave an unindexed copy with no recovery mechanism. Early source EOF was not checked against provider-declared length. Copies could be missing or modified while rows remained. Existing import success classified a format using header/container markers, not full parsing.

**After (implemented, partially verified):** `ImportJournal.kt` records completed staged imports with ID, metadata, byte count and full SHA-256 using a synced temporary journal and rename. Before database insertion, `LocalImporter` verifies the published copy. On launch it inspects completed journals, checks length/hash, promotes a valid retained stage or indexes a published copy, and uses Room's existing transaction and unique SHA-256 index; it recognizes an already-committed matching book. Partial copies, corrupt/missing journal candidates, duplicate retained copies, and legacy unindexed UUID files are kept and reported, not silently deleted. A source provider's declared size is checked when available. Startup verifies known file length/hash and marks changed/missing books unavailable. A process-local mutex coordinates imports/recovery/audit. Original SAF files are never intentionally changed or removed; only a completed recovery journal is deleted after successful commit. Normal duplicate or interrupted copies may consume local storage until a future explicit recovery/cleanup UI is implemented.

**Limits:** an interrupted copy without a completed journal cannot be automatically resumed, and users currently cannot browse/export/retry retained partial/unindexed copies in the UI. Provider size can be missing or inaccurate; EOF, file markers, and even a matching staged hash do not prove an ebook is complete/valid. The filesystem and database do not form one atomic transaction; recovery is eventual, and directory-fsync/power-loss semantics, disk-full, malicious filesystem contents and database corruption remain unverified. Recovery is only run at launch; damage after the scan can still be encountered while reading. Full-file scan on startup can be slow on large libraries. The hash audit is not a backup, and no automatic original deletion/cloud feature exists.

### Reading position and lifecycle
**Before:** Compose dispatched independent IO coroutines for every position update. Database updates lacked ordering; a delayed older write could overwrite a newer one. Initial zero scroll and asynchronous layout could overwrite a restored offset; reader/UI state did not survive process death.

**After (implemented, partially verified):** Room schema v2 adds a `positionRevision` with an explicit 1→2 migration. `PositionClock` assigns increasing process-local revisions seeded by persisted revision; SQL only accepts a strictly newer revision. A supervised application-process IO scope owns queued checkpoint writes instead of the composable scope. Text restore waits for content and a frame, then skips the first scroll event. Android tests exercise out-of-order revision rejection and committed position after a database close/reopen.

**Limits:** queued/in-flight writes can still be lost if the process is force-stopped before SQLite commits; application-scope jobs are not durable work. A database close/reopen is **not** a process-kill/reboot test. Position is a pixel offset for text, not a stable semantic locator; frame timing, reflow, font changes, selection reopening while a write is pending, backgrounding, errors and navigation ordering are not proven. Migration 1→2 has not been independently exercised with an actual v1 database fixture. No device-level test yet proves the user's last visible position after force-stop or reboot.

### Offline/lifecycle
Crimson's manifest has no Internet permission and no cloud/auth integration; its data path is app-private. `OfflineLaunchTest` launches and backgrounds/resumes the activity on an Android emulator with emulator Wi-Fi and mobile data disabled by CI. This is an actual narrow offline smoke test, **not** evidence that every imported format reads offline or that a network transition cannot cause every possible crash. CI separately attempts an empty-library force-stop/relaunch, network toggle and reboot smoke check; result is reported in the run notes below. No feature scope (EPUB engine, metadata/cover extraction, cloud) was added.

## Files changed and why

- `crimson/app/src/main/java/com/crimsonlibrary/app/ImportJournal.kt`: persist completed staging metadata and verify SHA-256/length.
- `LocalLibrary.kt`: schema/migration, guarded position SQL, provider size check, startup recovery and integrity scan, duplicate/orphan preservation and serialization.
- `PositionClock.kt`: ordered revision assignment.
- `MainActivity.kt`: gate shelf until scan/recovery, display warnings/disable damaged files, application-scope checkpoints and delayed text restore.
- `crimson/app/src/test/.../ImportJournalTest.kt`: JVM journal/hash/corruption and revision-clock tests.
- `crimson/app/src/androidTest/.../LibraryDatabaseTest.kt`: Room rollback, recovery of staged/published copies, corruption/missing candidates, stale revision and committed database reopen tests.
- `crimson/app/src/androidTest/.../OfflineLaunchTest.kt`: no-Internet-permission launch and lifecycle smoke test.
- `.github/workflows/crimson-foundation.yml`: separate Crimson emulator job, disabled emulator network for instrumentation, nonempty XML verification, report artifact and narrow restart smoke checks. Existing Lore workflows unchanged.
- This report and `phase-1-implementation-report.md`: evidence, limitations and gate status.

## Tests: written vs executed

1. Structural Python checks: **written, executed locally, 4 passed** (`python3 -m unittest discover -s crimson/tests -p 'check_*.py' -v`). These inspect configuration only.
2. JVM `ImportJournalTest`, existing `FileInspectorTest` and `ImportBytesTest`: **written, executed by Crimson CI as part of successful `testDebugUnitTest`**. Journal test uses a temporary filesystem and synthetic content, not an Android SAF provider.
3. Android Room and recovery tests: **written and executed on GitHub's API 29 x86_64 emulator**, with Wi-Fi and mobile data disabled for the instrumentation command. [Run 46988526237](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46988526237), source `6133da3f`, reports both jobs passed and explicitly verifies nonempty successful instrumentation XML. [Instrumentation report artifact](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46988526237/artifacts/15663342395); [debug APK](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46988526237/artifacts/15662248755). Tests simulate retained staged/published files and corrupt/missing candidates; they do not kill the app midway through an actual SAF stream.
4. Offline activity test: **written and executed in the same emulator run**. It checks absent INTERNET permission and launch/background/resume; it does not open a previously imported book, exercise the reader, verify UI warning content or prove every network transition.
5. Force-stop/restart and network-transition smoke script: **written** in the later Crimson workflow; see subsequent verification note for its actual result. These checks use an empty library and do not establish data/position durability.
6. **Not executed:** hardware device, actual SAF picker/provider imports, force-stop during a copy or checkpoint, process-kill/reboot after a saved position, database migration from v1, power interruption, disk-full, concurrent duplicate import, real EPUB/PDF/TXT/HTML offline reader flows, reconnect with an active book, change after integrity scan, and Lore side-by-side install. Tests marked unexecuted remain open even though source compiles.

## Acceptance gate

| Requirement | Verdict | Evidence / gap |
|---|---|---|
| Interrupted imports recover safely | **FAIL** | Synthetic fully copied/journaled stage and published-file cases passed; interrupted unjournaled streams cannot resume or be recovered via UI; real termination not tested. |
| No incomplete book presented as successful | **FAIL** | Known provider size mismatch and post-copy hash are checked, but unknown size/partial provider streams and incomplete PDF/EPUB structures can pass heuristics. |
| Positions survive process termination/restart | **FAIL** | Committed SQLite position survives close/reopen and stale revisions are rejected in emulator tests; pending async writes can be lost and actual process/reboot position scenario is untested. |
| Local books remain accessible offline | **FAIL** | Network-disabled empty-library launch and synthetic database/file tests passed; actual imported book and reader were not exercised offline. |
| Network loss does not crash | **FAIL** | No network permission and a limited offline launch/lifecycle smoke test; no comprehensive loss/reconnect test during reading/import. |
| Database and filesystem stay consistent | **FAIL** | Completed journals can be reconciled; incomplete, duplicate, corrupt and legacy orphans are retained/reported but not resolved; atomic cross-store guarantee does not exist. |

Required next steps: durable import transaction/reselection workflow, reconcile all retained copies without deletion, parse/validate each format, save acknowledgements and lifecycle-safe position checkpoints, proper stable locators, Room migration tests, SAF provider fault injection, process/force-stop/reboot tests with real imported books, storage exhaustion and physical-device verification. Do not declare the library trustworthy for personal originals or advance to cloud sync based on the above smoke tests.

## Final CI and restart-smoke evidence

[Crimson run 46989272490](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46989272490) at `79a56491f6e615392372ac47a97453c493eb13e4` **completed successfully** for both build and API 29 emulator jobs. The job API shows successful execution of the instrumentation/restart script and nonempty-passing XML check. In addition to targeted tests, the script installed the debug APK, force-stopped it, launched the empty library, enabled emulator Wi-Fi, checked that the app process existed, rebooted the emulator, and launched/checks the app process again. The test script completed, but this is only a narrow smoke check: it did not verify actual Wi-Fi state, import a book through SAF, or check a reading position across force-stop/reboot. The offline launch instrumentation was run with emulator Wi-Fi and data disabled beforehand. [Instrumentation report](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46989272490/artifacts/15661789016) and [debug APK](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46989272490/artifacts/15662408416) are GitHub artifacts. GitHub Actions job metadata and success statuses were accessible; full logs/individual test XML could not be downloaded in this sandbox because artifact/log delivery redirects to a blocked host. Do not infer additional test coverage from the job's success.

A later documentation-only commit records these results; it does not change app source or CI logic. The overall acceptance verdict remains **FAIL** for the unresolved gaps above.

**Additional source change after the above run:** checkpoint database exceptions are caught and displayed as a warning instead of escaping an application-scope coroutine; this error UI itself still requires a device/failure-injection test. The next CI run must compile that source before treating even the build as verified.

**Latest source verification:** [run 46990226309](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46990226309) passed the build and API 29 instrumentation/restart-smoke jobs for commit `3976627b22d8b007a97e759159999652e9a84ac1`, including the checkpoint-error warning change. [Instrumentation artifact](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46990226309/artifacts/15662939821); [debug APK](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46990226309/artifacts/15662614161). Test XML was checked nonempty/passing by CI, but individual XML/logs could not be downloaded into this sandbox. No new acceptance claims are inferred from this run. This result note is documentation-only.
