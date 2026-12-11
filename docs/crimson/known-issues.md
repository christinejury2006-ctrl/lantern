# Crimson — concise unresolved issues

Last updated: 2026-12-10. This is a working register, not an acceptance declaration. The current user-approved product scope is PDF, EPUB, legacy MOBI, audiobooks and comics only. DOCX, TXT, HTML/HTM and AZW3/KF8 are retired or unsupported.

## Defects

- EPUB text locator capture has failed intermittently on an emulator (08G run 47357764192). The visible-node selector and guarded checkpoint changes now avoid silently overwriting an exact locator when text capture fails. ID-less generated content and three force-stop cycles pass in 08H CI, but stress coverage and root-cause confirmation are incomplete.
- One audio force-stop restoration check failed on displayed time in 08I run 47387276783; later runs passed. Media-item transition and error paths were guarded against overwriting saved position, but the exact cause and sustained reliability need further investigation.
- Emulator reboot smoke intermittently resolved to the launcher or reported Error type 3 in earlier runs; app versus emulator versus harness cause is not established.

## Recently implemented and verified in CI

- **Permanent delete.** A trashed book can be deleted permanently from its Trash sheet. Remote cleanup runs first and is ordered: each recorded Drive payload, then the book's own metadata objects (`manifest:<bookId>` and `cover:<bookId>`), and only then the catalogue row (cascading to files, bookmarks, annotations, listening position and collection links) and app-owned files (private `originals/` file, an app-owned cover no other book references, cached cloud payload, cached audio-bundle tracks). A provider failure at either remote step aborts with the library fully intact, and the local tail runs non-cancellably so leaving the screen cannot strand a half-deleted book. Deletion is refused while the book is open or a position save is in flight, and for books that are not in Trash. Covered by `LibraryPurgeTest` (payload→metadata→local ordering, payload-failure abort, metadata-failure abort, local-only delete never touching the provider, open-book refusal, non-trashed refusal).
  - Device-wide Drive objects are deliberately left alone by a permanent delete: `crimson-library-state.json` (merging it only touches books that still exist) and `audio-queue:current` (queue restore already skips unavailable books and warns). A stale library-state or queue snapshot naming a deleted book is therefore expected and cannot resurrect it.
  - **Partial remote failure.** Remote cleanup is not atomic. If the payload is deleted and the metadata (manifest/cover) deletion then fails, the account keeps the metadata while the book file is gone; locally *nothing* changes — the row stays `TRASHED`, the `cloud_copies` record, private original, cover, cache, bookmarks and collection links all remain — and the message says the Drive file was deleted and the book is still in Trash. Retrying is safe and completes the job: the payload delete is re-attempted and the gateway treats a missing object (404) as already deleted, so the retry proceeds to metadata, then local removal. Covered by `LibraryPurgeTest.payloadDeletedThenMetadataFailureIsRetryable`, which asserts the partial state, the message, and that the second attempt finishes with an empty account record and no local files.
  - **Uncertain remote outcome.** A DELETE whose response is lost may still have been applied by the provider. `PurgeException.remoteCleanupStarted` is therefore true only for a *confirmed* deletion; when the payload step throws, the message claims only what is certain — "could not be confirmed deleted … nothing on this device was removed; delete again to retry — a copy that is already gone counts as deleted" — and never asserts that the account is unchanged. `LibraryPurgeTest.deleteAppliedButResponseLostIsRetryable` simulates a request that reached Drive and then failed, and shows the retry completing. While such a book sits in Trash before a successful retry, its `cloud_copies` row can name an object that no longer exists; opening a *cloud-only* book in that window fails at the provider, and the retry resolves it. Covered only against fake providers — no live Drive evidence.
  - **Cancellation.** Leaving the screen mid-purge cancels the coroutine. `CancellationException` is rethrown rather than converted into a purge failure, nothing local changes, the exclusive lease is released in `finally`, and a later retry completes (`cancellationDuringPayloadDeletePropagatesAndLeavesTheBookIntact`, `cancellationDuringMetadataDeletePropagatesAndLeavesTheBookIntact`). A failure in the local tail after a successful remote cleanup is also reported as retryable.
  - Not yet covered: bulk permanent delete, undo, and any of this against a live Drive account (see the acceptance gate below).
- **Collection rename** and **PDF pinch zoom with persisted zoom/pan** as described below.
- **Storage inventory dialog cannot hang.** The scanner now runs as a sibling coroutine that the dialog awaits with a timeout and cancels, because a timeout wrapping `runInterruptible`/`withContext` cannot fire until the worker returns; the scanner also abandons work as soon as its thread is interrupted. Covered by a JVM interruption test and the storage-inventory journey.
- Verified by integrated run [48700795574](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48700795574) at head `ccb0856` (10/10 jobs) plus build artifact run [48700795599](https://github.com/christinejury2006-ctrl/lantern/actions/runs/48700795599).

## Known limitations

- EPUB image-only content has approximate progression/bookmark fallback, explicitly labelled; exact legacy chapter/offset mapping is unavailable. No promise is made for all complex text layouts or changed EPUB contents.
- Collections are local named groups, and series metadata is manually entered per book. Collections can be created, renamed (unique name, ≤80 characters, memberships untouched) and deleted; no sync, reorder, automated series discovery or fractional series numbering yet. Removing a collection does not delete books.
- Audiobook coverage is limited to generated samples on API 29; broad codec/container diversity and API 33+ notification permission behavior remain unverified. See Assignment 10 below.
- Readium runtime license declarations and notices require pinned provenance, shipping/NOTICE review and legal sign-off before release; see assignment 08E. Media3 adds transitive dependencies; refresh the runtime inventory and distribution notices before release.

## Unverified behaviour / acceptance gates

- Real process death during every SAF import boundary, third-party provider diversity, and historical device database/media migration remain unverified.
- Offline reboot with a saved book and reconnect without restarting remain unverified. 08G corrected earlier claims that disabling radios alone established network disconnection.
- PDF/EPUB coverage remains limited to tested fixtures and API 29 emulator; multi-device compatibility, complex PDFs and broad real-world EPUB corpus remain unverified. Overall offline acceptance remains **FAIL**.
- **Live Google Drive deletion is unverified.** Permanent delete's remote steps (`delete` on payload, manifest and cover) are exercised only with fake providers. Drive's 404-means-deleted behaviour is asserted by code inspection of the gateway, not by a real account: a clean-install discovery, upload, permanent delete and re-discovery round trip has not been run.

- PDF zoom scales a bounded raster; high magnification (up to 400%) is softer than native text. Buttons, pinch-to-magnify, per-book remembered zoom and scroll offsets, and a Reset zoom control are implemented; page tiling is not, and pinch is not covered by an automated gesture test, only by the zoom-button journey.
- This branch still has no grouped work/edition picker and its existing per-book position cannot be represented as independent progress for multiple editions of one work.

### Assignment 09 partial reader expansion
- An independently authored legacy MOBI sample passed an offline emulator journey, but the custom reader is intentionally limited to unencrypted KF7 BOOKMOBI with uncompressed/PalmDOC text and UTF-8/CP1252. HUFF/CDIC and AZW3/KF8 are unsupported. Do not interpret one sample as broad Kindle compatibility. See `format-capabilities.md` and `assignment-09.md`.

### Assignment 10 audiobook increment
- MP3 ID3 CHAP, MP4 Nero `chpl`, and FLAC Vorbis comment `CHAPTERnnn` lists are supported; QuickTime chapter tracks, chapters in other containers and complex metadata remain unverified. Unsupported chapter metadata falls back to file-track navigation. Chapter sleep checks the boundary periodically, so it may pause slightly after it. Track-end sleep pauses after the next track transition, not sample-exactly at the boundary.
- Queue snapshots now restore multiple books after force-stop and process kill in targeted API 29 tests. Recovery validation and failure coverage have gaps detailed in `assignment-11.md`; added books start at their beginning. Progress is per file-track, not an independently persisted chapter record; chapter is derived from current position.
- MediaExtractor checks the first sample for encryption, but this is not proof that every encrypted/partially encrypted file is rejected; no DRM circumvention is implemented. Container acceptance does not prove the audio decoder can play every encoding.
- No real-device, actual wired headset/Bluetooth control, lock-screen interaction, or diverse independently authored audiobook verification. API 29 and 33 emulator tests exercise notification controls/background/screen-off and generated files, not a hardware route. See `assignment-10.md`.

### Assignment 11 remaining acceptance gaps
- Queue reconstruction skips unavailable items and warns; if the active item is missing it selects the first remaining entry paused rather than applying the missing item's position to another book. The snapshot is bounded to 4,096 entries; validation is based on source ID, track ID and title, not a content hash. Current position is periodically checkpointed (two seconds while playing), so sudden death can lose the latest interval. Restart after device reboot, missing active book, invalid saved JSON, disappearing files during playback, repeat/shuffle and duplicates under races have not received targeted tests.
- Simulated noisy broadcast pauses playback; physical wired/Bluetooth routes, calls, focus ducking/resume policy, service-stop behavior and Android 13 denied-permission notification visibility/control remain unverified. No blanket claim of complete interruption coverage.
- Earlier foundation [47503067116](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47503067116) failed from unstaged fixtures and a lazy-list UI assertion. The staged tests now run in dedicated workflows and the sort check accounts for lazy viewports; [47528254995](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47528254995) passed the broad suite. See `assignment-11.md` for explicit staged-test exclusions and focused runs.

### Assignment 11B follow-up
- Missing current track/book, actual emulator reboot with explicit app relaunch, and repeated transient/permanent focus requests from a separate test APK were exercised on API 29. The fallback is paused and warns; its position is not transferred to another book. Missing-file behavior after reboot is tested separately rather than in one combined scenario.
- Physical headphones, Bluetooth and telephony remain unverified; one-service/two-controller testing does not prove every possible session race. See `assignment-11.md` for actual results.

### Retired and unsupported formats

- HTML/HTM and HTML ZIP bundles are retired. Their reader, import paths, tests and CI job have been removed.
- DOCX and TXT are not part of Crimson's supported format set. Their reader/import paths, metadata extraction and acceptance tests must not be restored.
- AZW3/KF8 is not supported. The supported Kindle subset is legacy unencrypted MOBI/KF7 only.
- Do not reintroduce any of these formats unless the user explicitly changes the product scope.


### Release licensing and notices
- The shipped APK carries four notice-bearing entries only: `assets/licenses/UNRAR-LICENSE.txt`, two Readium CSS font licences and OkHttp's public-suffix `NOTICE`. No packaged attribution text was found for Media3/ExoPlayer2, PDFium, AndroidX or Kotlin; Readium's own BSD-3-Clause text is not shipped. Details and the legal-review checklist are in `release-licensing.md`.
- `crimson/third-party-notices/` (70 files) and `crimson/READIUM-LICENSE.txt` are repository documentation only: they are not wired into `sourceSets`/assets, so they do not reach the APK. There is no in-app licences screen, and `packaging.resources.excludes` strips `META-INF/AL2.0` and `META-INF/LGPL2.1`.
- Inventory vs shipped notices: the runtime graph resolves 240 components. All six parent-only POM unknowns are now resolved from the parent POMs themselves (Guava family → Apache-2.0, protobuf-javalite → BSD-3-Clause, slf4j-api → MIT, animal-sniffer-annotations → MIT). `com.android.tools:desugar_jdk_libs` (GPL-2.0 with classpath exception) is still missing from the resolution-based inventory and is tracked by hand; redistributing a desugared APK needs legal sign-off. Junrar's UnRar licence restricts use to build a RAR-compatible archiver; CBR support needs sign-off. PDFium's wrapper has no reachable repository, and Firebase/Play AARs carry `third_party_licenses.*` that never reach the APK — both are open review items.
- Nothing here is legally cleared and no Play/distribution-channel validation was done.

### Emulator-load test fragility
- `HeavyEpubJourneyTest` (2000×3000 illustration, 120-item spine) intermittently misses its 60s probe deadline inside the broad `foundation-instrumentation` suite while passing in its dedicated `epub-location` job in the same commit (run `48810730429`: broad suite failed, epub-location passed). It now states that it runs in the dedicated job, following the same arrangement as the audio and MOBI restart suites, instead of raising the deadline until it passes under any load. The deadline itself is unchanged.
- `EpubReliabilityTest` failed twice and passed three times across runs `48802144638`, `48807112283`, `48804907146`, `48808958376` and `48810730429` with no EPUB code change between them. Its UI waits are 15–30s on a shared emulator; the failure is environmental rather than a demonstrated regression, and it needs either a dedicated emulator or hardware before it can be called stable.
- `LibraryJourneyTest.importsBooksEditsSearchesAndRestoresCovers` failed once at a 10s "Cover of sample" wait after `ActivityScenario.recreate()` (run `48812282873`, the post-suite seeding run) while passing in runs `48800064626`, `48804907146` and `48810730429` with identical app code. Cold-emulator recomposition after `recreate()` is the likely cause; it needs a dedicated emulator or more time per run rather than a longer silent wait.
- These are reportable test-environment limits, not licence or product defects; no assertion or timeout was relaxed to get green. The licence work itself adds no UI work to these paths: `LicensesScreenTest` passes by name, and the licence screen is only composed when the user opens it.

### Live Google Drive round trip
- Prepared but not executed: `live-drive-test-plan.md` defines a disposable-account, disposable-book test with explicit no-touch rules for the owner's Drive. It requires owner approval before any deletion step and has not been run.

### Comic reader: implementation added, acceptance still incomplete
- A dedicated CBZ/CBR image-page reader now exists. CBZ imports use bounded ZIP indexing and on-demand page extraction; CBR imports use Junrar read-only extraction. Pages are naturally sorted, decoded one at a time to a bounded raster, and reading position/bookmarks use the shared catalogue.
- A CBZ offline import, cover, page navigation, bookmark and resume journey is included in the integrated CI workflow. Do not call it accepted until that CI run passes.
- CBR needs an independently authored RAR4/RAR5 fixture and an end-to-end emulator journey. Current tests validate RAR signatures and the CBZ path, not full CBR extraction.
- Large comic performance remains unbenchmarked. In particular, solid RAR archives may require replaying earlier entries to reach later pages. Password-protected and multi-volume CBR archives are rejected. Two-page spread, RTL mode, continuous/webtoon mode and page-rotation controls are not implemented.
- Per-page decoding is bounded: image entries are capped at 96 MiB, total uncompressed page data at 2 GiB, page count at 20,000 and decoded dimensions at 120 million pixels. These are safety limits, not a promise that every unusually large scanned page will render.
