# Assignment 08G — PDF rendering and reader reliability

**PDF: PASS for the tested API 29 fixture journeys; broad PDF compatibility UNVERIFIED. Readium reliability UNVERIFIED. Overall offline milestone FAIL.** PR #7 remains draft; existing PDF and Readium architectures and old renderer are retained.

## Blank screenshot investigation

The 08F test closed the pipe returned by `executeShellCommand("screencap ...")` immediately, then exited `ActivityScenario`; that does not wait for the shell command to complete. The semantics assertion only showed that Compose laid out an `Image` node, not that expected document pixels were actually on the displayed frame. This is a credible capture/lifecycle race, supported by the corrected test's visible frames, but we did **not** reproduce the old race with tracing and cannot prove it was the sole cause of each old blank. We found no PDF decoding failure in these fixtures.

The new test waits for actual composited `UiAutomation.takeScreenshot()` pixels of a fixture-specific page colour, checks page controls and content together, and drains `screencap` to EOF before closing the activity. No arbitrary screenshot delay is used. The separately published Android sample is checked for dark pixels within the Compose image and visually inspected. These checks are stronger than toolbar/semantics-only assertions; the pixel oracle for the generated fixture is colour, not OCR.

## Criterion-by-criterion outcomes

| Requirement | Result | Evidence / scope |
|---|---|---|
| First PDF page visibly renders | PASS for tested fixtures | [Generated first page](evidence/08g-pdf-first.jpg) and [Android sample](evidence/08g-pdf-android.jpg) visually show document text/image and matching 1/4 or 1/10. |
| Next/previous and page/content synchronization | PASS for generated fixture | Screen-pixel checks for page 1 red, page 2 green, return to page 1, page 3 blue and page 4 orange, alongside corresponding page labels. Android sample next-page semantics also checked; not every document/rendering feature. |
| Bookmark returns to correct page | PASS for generated fixture | Create page 3 bookmark, navigate to page 4 and select the bookmark; label and blue page-3 pixels match. Bookmark persists and is listed after force-stop. |
| PDF progress survives genuine force-stop/reopen | PASS for generated fixture | Separate instrumentation seed, `adb shell am force-stop`, then fresh instrumentation process; Room page index 2/75% and bookmark checked and [page 3 visibly restored](evidence/08g-pdf-restored.jpg). |
| Different PDFs independent | PASS for tested pair | First book stored at page 3 while a separate 40-page book opens at page 1; jump to 39 and next to 40, checking page-specific coloured pixels. |
| Long PDF navigation | PASS for tested 40-page generated fixture; UNVERIFIED broadly | [Page 39 screenshot](evidence/08g-pdf-long.jpg) visibly shows its text and colour; keyboard obscures lower controls in this capture. Pages 39 and 40 were checked, not every page or very large/complex PDFs. |
| Multiple PDF fixtures | PASS | Four-page generated, 40-page generated, and independently published Android sample, detailed below. |
| Offline/provider independence | PASS for controlled test; UNVERIFIED across real providers/devices | Emulator airplane mode plus Wi-Fi/data disabled; instrumentation checks no active network with INTERNET capability at seed and restart. Test deletes debug provider source, verifies app-private copy SHA-256 against stored hash, navigates/bookmarks/saves, force-stops and visibly reopens. Reader receives `filesDir/originals/<relativePath>` from `MainActivity`, not provider URI. This simulates provider loss; not a test of distinct external DocumentsUI providers. |
| Readium exact locator regression | UNVERIFIED overall; PASS for final exercised cycles | [47357764192](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47357764192) again failed: saved locator had progression but no quote/selector despite the earlier retry mitigation. Capture now walks visible document text and derives its actual selector instead of trusting a possibly mismatched first-visible-element block; bounded retry and approximate fallback disclosure remain. [47361382777](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47361382777) passed strict selector/quote, font/margin/theme reflow, and three genuine force-stop/reopen cycles checking both each saved quote and the original baseline quote. [Final restored EPUB screenshot](evidence/08g-epub-restored.jpg) visually shows passage text. One successful run and three cycles do not establish long-term reliability or prove the earlier failure's root cause. |
| Shelf/search/imports/metadata, EPUB and Room | PASS for existing emulator regression scope; UNVERIFIED generally | Final CI's connected tests and separate restart/migration cases pass. Migration is the reconstructed v4 SQLite fixture, not a historical device database. No Lore files modified. |
| Offline milestone | FAIL | Real-world provider diversity, actual historical database/media, full real-process-death import coverage, reboot/reopen and reconnect without restart remain open; see [08F](assignment-08f-report.md). |

## PDF fixture inventory

* `multipage.pdf`: generated on-device with four numbered pages and distinct solid colours. PASS first/next/previous/jump/bookmark, deleted-source copy, persisted progress, force-stop visible reopen.
* `long.pdf`: separately generated on-device, 40 numbered pages with repeating colours. PASS independent initial page and page 39/40 navigation. A 40-page fixture does not establish unlimited-document safety.
* `android-pdfrenderer-sample.pdf`: 10-page Android PdfRendererBasic sample from [android/graphics-samples](https://github.com/android/graphics-samples/tree/01240b77599c7b0eef0d2bf10648728f05d80c11/PdfRendererBasic), SHA-256 `861a7cac1c6b2c7015c8614019e6056dcce49e777b94866316755bfd065eb5b1`. PASS private-copy import, visual first page and next control. The repository's sample LICENSE says non-image/audio files Apache-2.0; test-only license copy accompanies asset, and embedded-image provenance/release obligations still merit review. No claim that this is representative of all commercial PDFs.

## CI and corrections to 08E/08F

* [47356274276](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47356274276) passed visible PDF and three EPUB restart cycles with the prior radio-disable setup. **Offline was not actually established** in that run.
* [47357764192](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47357764192) failed the quote assertion, showing the earlier mitigation was not reliably sufficient.
* [47358616536](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47358616536) passed connected tests but failed the new offline assertion: an internet-capable active network remained despite `svc wifi/data disable`. Thus earlier 08E/08F claims that those commands alone proved an entirely offline journey are withdrawn.
* [47360597507](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47360597507) failed because Android rejected the airplane-mode broadcast from shell UID. The final emulator workflow uses `adb root` to issue the protected broadcast; this is test-harness privilege, not an app requirement.
* [47361382777](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47361382777) PASS build, JVM tests, 28 connected instrumentation tests, active-network-verified PDF seed/force-stop/restart, active-network-verified EPUB seed and three exact-quote force-stop cycles, reconstructed migration and empty-library reboot smoke. API 29 emulator only. Connection assertions are at seed/restart boundaries, not continuous packet capture.

Captures are actual emulator screenshot annotations reassembled as JPEG and visually inspected. Android sample shows `PdfRendererBasic`, sample text and green illustration; generated captures show the numbered pages. Screenshot compression reduces legibility of small sample text.

## Changed files and follow-up

`PdfJourneyTest.kt`, `PdfRestartTest.kt`, `OfflineAssertions.kt`, `EpubReaderJourneyTest.kt`, `EpubRestartTest.kt`, `FixtureProvider.kt`, debug manifest, workflow and Android sample/license add the runtime checks. `ReadiumTextLocator.kt` changes text-anchor selection; no production PDF architecture redesign. Evidence is under `docs/crimson/evidence/`.

Next: stress-repeat exact EPUB locator capture on varied real books/devices, including text spanning multiple elements, and investigate any failure with WebView/selector diagnostics; expand real PDF corpus and provider tests; complete historical migration and reboot/reconnect gates. The full license audit and release blockers remain in [08E](assignment-08e-report.md#license-audit-and-release-obligations).
