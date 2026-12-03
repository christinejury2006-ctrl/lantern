# Crimson development baseline and foundation closeout

This closes the investigation phase for Assignments 05, 05B and 05C; their detailed evidence remains in the corresponding reports. We are proceeding with product development. **Offline milestone acceptance remains FAIL**, not a judgment that all existing code is unusable. PR #7 stays draft pending independent build and code review and acceptance. No Lore code, configuration or workflow is changed.

## Decisions finalized
- Crimson is an independent offline-first Android application (`com.crimsonlibrary.app`) with its own release/configuration. No cloud implementation, credentials or Lore integration in this milestone. Preserve provider originals; do not remove local originals based only on a future upload. Remote retrieval and SHA-256 comparison are required before any future user-authorized removal; remote permanent deletion is separate.
- Room stores library records; private storage holds original bytes. SHA-256 identifies copies and supports integrity checks, not semantic validation. No destructive cleanup of ambiguous retained files. Import and Room cannot be one atomic transaction; verified journals reconcile the gap.
- A position acknowledgement means the conditional database update returned successfully, not that a queued write will survive process death. Revision ordering prevents older writes overwriting newer committed ones. Keep product development moving while testing these contracts with actual readers.
- EPUB is a priority but is not supported merely because its container can be imported. Format adapters have separate acceptance and must preserve originals. No DRM bypass is assumed.

## Baseline verified
- Branch `arena/a383a1e2-lantern`, starting HEAD `fc386169f2357ef85336b33199aae4c35b4926f6`. Tracked working tree was clean; pre-existing untracked concept videos/images/audio remain untouched and excluded from the implementation commits. PR #7 confirmed open and draft.
- Room schema version 2: `books` (metadata, status, position and revision) and `book_files` (book foreign key, format, private relative path, size and unique SHA-256). Migration 1→2 adds position revision; no destructive fallback. App-private `originals/` contains copied bytes and journal/state sidecars. There is no cloud or deletion of selected originals.
- Imports require provider-reported size and matching independent reads, stage fsync, verified journal, publication and destination hash before transactional records. Recovery replays verified copies idempotently and retains ambiguous data. State sidecars are advisory; they are not atomic with Room. Unknown-size providers fail closed.
- Position saves use a process-local revision clock, conditional Room update, explicit committed/superseded/failed results and latest-request UI feedback. Queued work is volatile; a cancellation may race an already committed update. Text pixel positions are layout-dependent and end-to-end restoration is not established.
- At baseline, latest completed source [CI 47001931174](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47001931174) passed build, JVM and API 29 instrumentation including six named synthetic cases and an empty-library restart smoke. The documentation-only [47002760784](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47002760784) was in progress during the initial check. Earlier instrumentation failures [47000679118](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47000679118) and [46998534110](https://github.com/christinejury2006-ctrl/lantern/actions/runs/46998534110) remain unexplained; [47001483824](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47001483824) failed shell execution without a test artifact. Later passing runs do not diagnose them. Local Java/Android SDK unavailable.

## Build on now
Shelf search, SAF multi-file import and retained-copy recovery, private storage, Room transactions, and basic PDF/TXT/HTML readers exist. Build and targeted synthetic emulator tests have run, but actual imported-file workflows, visual UI and reader acceptance have not been verified. EPUB import is marker-based and does not open in a reader. These are development foundations, not production-quality support claims.

## Defects to fix during immediate reader work
- Actual reader position restoration, especially text scroll after layout, is not proven; don't promise crash-safe reading progress. Exercise save acknowledgement, background, force-stop and reopen on imported books as reader development proceeds.
- Import can reject unknown-size providers and stable corrupt/truncated files can pass heuristics. Provide clear errors and test actual providers and parsers; do not assert all imported files are readable. Abandoned private copies lack a user-facing recovery flow.
- CI has intermittent or unexplained emulator execution failures. Keep failures visible and investigate when reproducible; do not weaken the tests. None of these findings requires halting non-destructive shelf development; actual reliability is a release gate.

## Risks to handle alongside features
Read performance and startup full-file audit on large libraries, process-local save queues, file system power-loss behavior, accessibility and responsive design, missing covers, metadata fidelity, untrusted archive/parser resource limits, device-specific PDFs, reader memory usage and future migrations. No automatic deletion of recovery candidates. Do not reopen chosen storage and identity decisions without new evidence.

## Required before production release
Independent build and code review; real-device and emulator imported-book offline journeys; real force-stop/relaunch through import and acknowledged reading positions, plus lifecycle/rotation; tested migrations and interrupted writes; robust format-specific parsing and malicious/corrupt/large fixtures; accessible functional management and recovery; user-visible error handling and data preservation. Document results by format/device and distinguish simulated faults from process death. Cloud must separately satisfy isolation, security and remote hash verification. Until those gates pass the offline milestone is not accepted.

## Required format roadmap (not support claims)
| Format | Approach | Current status |
|---|---|---|
| EPUB | Integrate a maintained EPUB toolkit such as Readium, after compatible version/license and secure local resource handling are verified; use semantic locators, TOC and bounded extraction. | Marker-based import only; reader absent. |
| PDF | Android PdfRenderer, improve navigation/zoom and lifecycle; test malformed/encrypted files and memory limits. | Basic page rendering implemented; end-to-end usage unverified. |
| MOBI | Evaluate a licensed Android-compatible unencrypted MOBI parser/converter; retain original and test separately from AZW3. | Not imported or read. |
| AZW3 | Evaluate separate KF8/AZW3 parser/conversion path and licensing; preserve original, no DRM bypass. | Not imported or read. |
| HTML | Offline sanitized parser/renderer; improve structure and encoding with no unrestricted remote content. | Basic JSoup plain-text rendering implemented; end-to-end unverified. |
| DOCX | Evaluate Apache POI or suitable Android-compatible parser and a document renderer; constrain ZIP/resource use. | Not imported or read. |
| TXT | Streaming text reader with encoding detection and stable logical locators. | Basic UTF-8 reader up to 5 MiB implemented; end-to-end unverified. |
| Audiobooks | Media3 playback with foreground media session, audio focus, controls, bookmarks and durable time position. | Not imported or played. |

No format is declared accepted until representative files are imported, opened and used offline in tested workflows.

## First product milestone
Add persistent title/author editing to book details, reflected by the existing searchable shelf. Metadata edits affect only Room fields, not original bytes or reading progress; blank titles cannot be saved and blank authors become Unknown author. Errors remain visible and no delete is introduced. `LocalLibrary.kt`, `MainActivity.kt`, `LibraryDatabaseTest.kt` and Crimson CI workflow changed; the test checks database reopen and preservation of position and file record, not UI operation or actual file bytes. CI results are recorded separately after execution. Next: improve shelf presentation and import-management UX, implement bounded metadata/cover extraction, then collections and a real EPUB reader, with lifecycle and recovery tests as each feature lands.

### Milestone verification
- [Run 47004238833](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47004238833) passed at `97a9882056ebecf702b240ab845808a69a70b280`: isolation checks, JVM tests, APK build, API 29 instrumentation, seven required named unskipped tests (including metadata persistence), and limited empty-library restart smoke. [APK](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47004238833/artifacts/15671312817), [instrumentation](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47004238833/artifacts/15671233285), [JVM results](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47004238833/artifacts/15670468768). No screenshot or interactive device demonstration was captured. The editing UI is implemented and compiles; the DAO persistence test passed on the emulator; the UI flow is not end-to-end verified or accepted.
- [Run 47003369669](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47003369669), source `ca77d0e`, passed instrumentation including the named metadata test but **failed** the combined JVM-test/build step; the available annotation only gives exit 1 and redirected logs were inaccessible. Cause unknown. A later workflow separates JVM/build steps and uploads JVM reports; its success does not diagnose that failure. The rerun API and workflow dispatch were unavailable to this integration.
- Baseline documentation-only [run 47002760784](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47002760784) subsequently passed. Local four Python isolation tests and `git diff --check` passed; the Lore paths and non-Crimson workflows have no diff against the branch base. Generated concept assets remain untracked.
