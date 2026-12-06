# Assignment 08F — product development and Readium hardening

**Overall offline milestone: FAIL. Readium acceptance: UNVERIFIED.** This assignment made a functional PDF improvement and uncovered a further intermittent Readium locator-capture failure; it did not close every requested reliability gap. PR #7 remains draft.

## Product feature and changed files

PDFs now have direct page-number navigation, per-book page bookmarks with navigation/removal, and page/progress checkpoints. Position and percent are updated together with the existing revision guard; the UI reports success only after the Room update returns. Invalid page numbers are rejected. The PDF is rendered from Crimson's private copy; no cloud service is involved. Page bookmark acknowledgement follows Room insertion. PDF zoom, text selection, annotations and full accessibility are not implemented. PDF force-stop restoration was not tested in a separate process; the tested case recreates the activity.

* `PdfReader.kt` — new PDF screen and controls, page rendering, bookmark UI and guarded persistence.
* `MainActivity.kt` — routes PDF to that screen and displays PDF progress.
* `LocalLibrary.kt` — atomic PDF page/percent checkpoint query; no schema change.
* `PdfJourneyTest.kt` — four-page PDF, page jump, bookmark, progress, provider-source removal and activity recreation.
* `FixtureProvider.kt` — allow test PDF; `.github/workflows/crimson-foundation.yml` — require test and export screenshot.
* `ReadiumReaderActivity.kt` — retry transient text-anchor acquisition and label progression-only saves as approximate. This is a mitigation, not proof the intermittent issue is resolved.
* `docs/crimson/evidence/08f-restored.jpg`, `08f-pdf-blank.jpg`, and this report — inspected CI evidence.

## Acceptance and test outcomes

| Criterion | Status | Results and limits |
|---|---|---|
| Meaningful library feature | PASS for tested PDF workflow | [47321290469](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47321290469) ran the PDF UI test offline: open private copy after source removal, jump to page 3, save bookmark, navigate away/back by bookmark, verify page 3 / 75% in Room, recreate activity and reopen page 3. No real PDF force-stop/reboot verification. |
| Representative EPUB corpus | UNVERIFIED | Still too narrow. See fixture inventory below. No additional independently published EPUB was added in 08F; compatibility across real-world publishers is not established. |
| Images, long chapters, tables, lists, links, typography and spine/TOC | PASS for generated cases; UNVERIFIED broadly | Same CI runs existing generated EPUB probes and Gutenberg long-book test. The DOM assertions check a link exists; they do not prove every hyperlink action or visual typography. No representative corpus. |
| Malformed/incomplete EPUB does not crash | PASS for tested fixtures; UNVERIFIED broadly | Existing broken EPUB/import and invalid-reader cases pass; arbitrary corruption and all failure modes are not proven. |
| Passage locator through force-stop/reflow | UNVERIFIED | The prior passing journey was followed by [47320511910](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47320511910) failure: after scrolling, persisted locator had progression but no selector/highlight. Retry and approximate-label mitigation landed in `75290e5`; [47321290469](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47321290469) passed stricter selector/quote checks, font, margin, theme and genuine force-stop restoration. A single post-fix success does not establish the cause or eliminate intermittency. |
| Bookmarks/progress per book, committed acknowledgements | PASS for covered cases | Existing independent-book Room test, EPUB bookmark and actual force-stop journey pass; PDF test checks its own bookmark and progress. Success is shown only after the write. Abrupt death before acknowledgement can lose in-flight progress. |
| Actual historical database migration | UNVERIFIED | No historical on-device database fixture is available in this repository. Final CI passes the three-process v4 SQLite **reconstructed schema** test with force-stops; it preserves seeded metadata, references, bookmarks, history and sentinel files, not actual historical book/cover data. Legacy chapter/offset mapping cannot be exact; persistent reader warning discloses approximation. |
| Multiple actual Android document providers / unavailable provider | UNVERIFIED | PDF test removes a debug content-provider source after import and opens app-owned copy. This is a controlled provider-loss simulation, not a test of different DocumentsUI/cloud providers. Existing offline EPUB journey uses a debug provider. |
| Reboot failure cause | UNVERIFIED | Previous failures and package-before/after observations are detailed in [08E](assignment-08e-report.md). 08F successful emulator reboots do not reproduce or diagnose the intermittent Error type 3/launcher behavior. We cannot attribute cause to app, emulator or harness on current evidence. |
| License inventory and release obligations | UNVERIFIED | [08E audit](assignment-08e-report.md#license-audit-and-release-obligations) records 173 Gradle and 62 Readium JS dependency declarations and notice files. Exact pinned provenance for some notices, actual shipped contents, NOTICE and in-app packaging remain release blockers; `approx-string-match` notice is current upstream, not verified against its 1.1.0 tag. Apache, BSD, MIT/ISC and font OFL obligations and legal review remain as listed there. |
| Offline launch/read/navigate/bookmark/save/force-stop/reopen | PASS for exercised EPUB fixture; UNVERIFIED generally | CI disables Wi-Fi and mobile data before connected tests and explicit EPUB seed/force-stop/restart. This also means the Gutenberg connected test was run with network disabled, correcting the narrower description in 08E; Gutenberg itself was not the subject of the explicit force-stop test. Real providers and devices remain untested. |
| Reboot and reopen / reconnect without restart | UNVERIFIED | Empty-library reboot smoke passed in final run, not a saved-book reboot/reopen test; no live reconnection-without-restart test. |
| Overall offline acceptance | FAIL | Process death at import boundaries, actual provider/device resilience, and reboot/reconnect acceptance remain unproven. |

## Fixture-level inventory

* Generated `Reader Journey` and `Reader Journey Two`: PASS final CI; rich markup, multi-spine, image, reflow, independent data, real force-stop exact selector/quote verification. [47320511910](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47320511910) failed selector/quote capture on the first fixture before the retry mitigation; investigate if recurs.
* Readium/Project Gutenberg *Children's Literature*, SHA-256 `e347761940e47f7e5072a9521bfafafc0edee5333426b188f32762ab27252c9e`: PASS final CI for import, metadata/cover, nested TOC and long content; broader interactions and force-stop UNVERIFIED. Its metadata claims US public-domain status; other-jurisdiction and cover rights need review.
* `sample.epub`, `plain.epub`: PASS existing import/metadata/cover tests. `broken.epub`, `invalid-reader.epub`: PASS expected controlled rejection/error cases; these do not cover all malformed files.
* Generated `multipage.pdf`: PASS page navigation/bookmark/provider-loss/activity recreation case; not a real-world PDF corpus or a force-stop test.
* v4 SQLite: PASS reconstructed schema migration in three processes; no historical device-produced fixture available. Original/cover are sentinel data, not actual media.

## CI and visually inspected captures

[47319369357](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47319369357) passed build, JVM, emulator suites and offline/reboot steps before the locator retry; [47320511910](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47320511910) failed the EPUB quote assertion; [47321290469](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47321290469) passed build, JVM tests, 25 connected tests, exact EPUB restart and three-process migration, and empty-library reboot smoke. Emulator is API 29 only; compilation is not runtime verification.

[Restored EPUB screenshot](evidence/08f-restored.jpg) was visually inspected and shows readable passages and controls. The [PDF capture](evidence/08f-pdf-blank.jpg) was also inspected and is blank white despite passing Compose UI assertions, including a displayed PDF image semantics node. Even after waiting for a composited frame it remains blank: it is **not** proof of visible PDF rendering, and the cause remains open. UI test success should not be mistaken for visual confirmation. Both are actual emulator annotation captures, not mockups.

## Next concrete task

Fix and visually verify the blank PDF capture/render discrepancy on emulator, add a genuine PDF force-stop/reopen test, then expand to licensed real EPUB fixtures and real DocumentsUI providers. Obtain a historical Crimson database and media set, stress-repeat quote capture and reboot with logs, and complete license provenance/packaging before release. Connectivity-dependent future features are not represented as local functionality.
