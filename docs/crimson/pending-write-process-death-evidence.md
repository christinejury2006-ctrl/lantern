# Pending-write process-death evidence

## Tested revision and runs

Tested code: `37fc1cac116a489836acb352cc4f355924d10bef` on PR #7. API 29 x86_64 Google APIs emulator, not a physical device.

- [Crimson foundation build, 47666906780](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47666906780): **PASS**, independent build/JVM and instrumentation jobs. The `crimson-pending-write-evidence`, `crimson-instrumentation-results`, and `crimson-jvm-results` artifacts preserve results.
- [Crimson real EPUB position regression, 47666906690](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47666906690): **PASS**, including the host-driven experiment and eight real-EPUB navigation iterations. Artifact `crimson-epub-pending-write-evidence` contains per-phase output.
- [HTML integration, 47666906760](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47666906760): **PASS**.

The report-only commit after this revision does not change the tested code or workflows. Prior [foundation 47666248011](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47666248011) and [EPUB 47666248014](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47666248014), at `37178eb`, reached the blocked marker but failed an immediate process-liveness check after force-stop; verify did not run. The subsequent script waits for termination and checks kernel process state, including zombie state; the earlier failure alone does not establish whether the process was briefly alive or a zombie. At `6ee193c`, [EPUB 47654322802](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47654322802) failed readiness detection despite its last recorded stage being `write-requested`; no emulator disconnect or assertion failure was demonstrated. The shared script uses executable `cat` rather than relying on `test` under `run-as`.

## Separately exercised cases

All outcomes below are on the tested revision and emulator, unless identified as JVM tests:

| Case | Result and scope |
| --- | --- |
| `EpubIdentityRotationTest.acknowledgedPassageSurvivesRealOrientationChanges` | PASS in EPUB run: portrait → landscape → portrait, with acknowledged quote visible. |
| `EpubIdentityRotationTest.changedOriginalMustNotApplyOrReplaceSavedLocator` | PASS in EPUB run: same-path, same-size byte change is reported `SOURCE_CHANGED`; prior locator retained. |
| `EpubReliabilityTest.delayedOlderDatabaseWriteCannotOverwriteAcknowledgedNewerLocator` | PASS in EPUB run; checks database revision ordering, not JavaScript callback timing. |
| `ReaderCaptureGuardTest.delayedCallbackFromEarlierChapterPublicationOrPositionIsDiscarded` | PASS in foundation JVM job; suspended capture discarded after simulated location, publication, or session change. |
| `ReaderCaptureGuardTest.delayedCaptureFromOldLocationOrSessionCannotReachCheckpointSink` | PASS in foundation JVM job; suspended old capture released after simulated location/session change cannot reach an in-memory checkpoint sink. This is a deterministic guard seam, not a real WebView/JavaScript callback or Room persistence race. |
| `ReaderCaptureGuardTest.staleRestoreConfirmationCannotUnlockCheckpoint` | PASS in foundation JVM job; models the guard and lock, not an end-to-end activity race. |
| `EpubPendingWriteDeathTest.seedBlockedWrite` → `verifyAcknowledgedPositionAfterDeath` | PASS as a two-process host experiment in both runs; seed is intentionally terminated, not counted as an ordinary passing test. Verify reports `OK (1 test)` and asserts a different PID, the acknowledged locator, revision 1, and no completed-write marker. |
| EXACT | PASS in EPUB `EpubRestartTest.restoreAcknowledgedEpubPositionAfterForceStop`: saved visible quote and `EXACT: Saved passage is visible` asserted, across three restart iterations. |
| APPROXIMATE | PASS in EPUB `EpubRestoreQualityTest.missingSavedResourceIsUnavailableAndRetained`: quote-free saved resource reported approximate. |
| UNAVAILABLE | PASS in the same quality test: nonexistent saved resource reported unavailable and saved locator retained. |
| SOURCE_CHANGED | PASS in `changedOriginalMustNotApplyOrReplaceSavedLocator` as above. |

## Force-stop protocol and limits

`crimson/ci/epub-pending-write.sh` installs both APKs, clears old markers, launches seed instrumentation asynchronously, waits at most 60 seconds for the marker, checks that the target PID is alive and the completion marker absent, force-stops the target, and requires its process to terminate (or become a zombie) before launching verify. The seed host command must also terminate; it is deliberately not required to report success. The fresh verify instrumentation checks its PID differs and validates the persisted row and absence of a completion marker. The script requires `OK (1 test)` and uploads seed/verify logs and sequence evidence even on failure.

The fixture commits the acknowledged locator, holds a Room transaction, and signals that the newer write was requested before writing the blocked marker. Its latch fires immediately before the DAO call: this demonstrates an unacknowledged write request blocked by the held transaction, not that the SQL statement itself began execution. Transaction release and activity recreation are not used as substitutes for process death. In an ordinary broad instrumentation run the phase-specific test methods return early without the `pendingWritePhase` argument; that is not evidence of this experiment. The explicit host-driven phases provide the evidence.

## Failures, skips, and open limits

- The tested Crimson foundation and EPUB workflows passed; there is no Crimson compile or test assertion failure in those two tested runs. Test-result artifacts contain the full broad-run skipped-test details; phase-specific early returns in broad runs are not claimed as executed phases.
- At `37178eb`, [storage inventory 47666248054](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47666248054) failed `LibraryJourneyTest.importsBooksEditsSearchesAndRestoresCovers` on a 15-second Compose UI loading timeout. [Storage at the tested revision](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47666906679) passed. This was an actual assertion timeout, not proven infrastructure failure.
- Root/Lore [Build debug APK 47666906653](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47666906653) and [push build 47666901893](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47666901893) failed root `:app:compileDebugKotlin` on `RestoreWork.kt:97` missing `ListenableFuture`; [startup smoke 47666901863](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47666901863) failed separately. Root `app/` is identical to `origin/main` at the tested revision; these failures are not Crimson compilation failures. No Lore changes were made.
- No current tested-run emulator/ADB infrastructure failure was observed in the two reliability workflows. Logs/artifacts are available from the workflow runs; external artifact download was unavailable in this sandbox.
- Actual delayed WebView/JavaScript callbacks, locator A→B→A equality races, device lifecycle and storage differences, and all physical-device behavior remain unverified. The gate remains open pending those acceptance requirements; no format expansion is authorized by these emulator results.
