# Assignment 08C — preliminary engine evaluation (incomplete)

Status: **not accepted, implementation not started**. The application still uses the rejected fixed-section reader. The experiment below is instrumentation-only and does not replace it. EPUB acceptance and overall offline acceptance remain **FAIL**. Do not merge PR #7.

## Candidates and provisional direction

| Candidate | Suitability and open questions |
| --- | --- |
| [Readium Kotlin toolkit](https://github.com/readium/kotlin-toolkit/tree/3.0.0) | Leading candidate: native Android EPUB parser and WebView navigator, EPUB 2/3, scrolling preference, reflow, TOC and serializable publication locators. App supplies bookmark storage and UI. Its navigator requires Fragment lifecycle integration; support across spine boundaries and exact visible-text restoration after reflow require device tests, not inference from API names. BSD-3-Clause; LCP is a separately licensed optional component, not included in this experiment. |
| [FolioReader-Android](https://github.com/FolioReader/FolioReader-Android) | BSD-3-Clause Android reading app/library, but latest default-branch commit observed 2020-01-09. The maintenance gap is a significant integration and security risk. EPUB version coverage, scrolling and locator precision have not been independently verified. |
| [epublib](https://github.com/psiegman/epublib) | Primarily a parsing library, not a complete maintained Android reflow navigator. Rendering, scrolling, TOC UI and stable locator handling would still need building. License and current maintenance need verification before distribution. |
| [Thorium Reader](https://github.com/edrlab/thorium-reader) | BSD-3-Clause established reader but a desktop application, not a drop-in native Android engine; its Readium foundations make the Android toolkit a more direct candidate. |

**Provisional ADR:** evaluate Readium rather than continue patching fixed chunks. This is not yet a final production dependency decision: Android behavior, transitive license inventory, content isolation/network policy, fragment restoration after process death, exact locator precision and coverage across representative publications must pass review and tests. Locators can contain href, fragments, progression and textual context; the existence of these fields does not prove that the navigator produces or restores an exact text anchor in every case. Scrolling within a resource is not automatically proof of seamless scrolling across the spine.

## Experiment

An androidTest-only Readium 3.0.0 compatibility test opens a generated local EPUB, checks reading order/TOC, round-trips a locator, and constructs a scroll-mode navigator factory. It does **not** display the navigator, demonstrate continuous scrolling, test reflow or process death, or establish offline security. Core library desugaring and an explicit Fragment test dependency were needed. CI runs 47221289327 and 47221834541 failed on setup/compilation; 47222497647 exposed a missing Fragment compile dependency. Run [47223022263](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47223022263) compiled the app and test APK, but the emulator job failed: two existing activity lifecycle tests timed out and logcat also reported a test-process InitializationProvider class-loading crash. The annotations do not establish the cause or individually confirm the Readium test outcome. CI is not green.

## Remaining work

Finish candidate research and licensing inventory; implement a lifecycle-safe navigator with explicit offline/network policy, Room migration for engine locator JSON and bookmarks, and settings and TOC integration while preserving imports and old data. Verify representative EPUB 2/3 fixtures, image/font handling, spine transitions, exact position and bookmarks after multiple reflows, actual force-stop/reopen, offline behavior and screenshots on emulator. Review new third-party licenses before shipping. Broader import durability is a separate unresolved gate.
