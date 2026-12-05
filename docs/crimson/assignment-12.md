# Assignment 12: HTML reader — partial

## Implemented

- Shared `HtmlControls.kt` gives the standalone and ZIP readers persisted text zoom and bookmark add/list/jump/remove. Bookmarks use existing Room records and pixel offsets; no migration. `HtmlAppearance.kt` offers Light, Dark and System selection without enabling scripts. Dark mode adds a minimal CSS override, while light preserves author styles. Settings are shared across HTML books.
- Standalone `HTML`/`HTM` reads bounded title, author and description metadata. The reader strips active elements and `base`; its local resource root is now isolated per book rather than the whole originals folder. A standalone picker import does **not** import sibling resources. Bundle extraction remains bounded and isolated in a disposable per-book private cache; the retained ZIP is authoritative.
- Scripts, content/network access and unsafe bundle paths remain blocked. ZIP entry-document fragment navigation works; links to other HTML files are deliberately blocked. The product currently has no Archive, Trash or restore UI, so this increment cannot verify their preservation.

## Verified

Application/test commit: `3a15eae156411d3690e068ff6505f03ebbc9527d`. Fresh [debug APK](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47539469199/artifacts/15941515130); the foundation build job succeeded although its instrumentation job failed as described below.

[HTML focused run 47539469194](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47539469194) passed JVM and APK builds and offline API 29 generated fixtures:

- ZIP with linked CSS and PNG, nested directory, source deletion, restored position, bookmark add/jump and force-stop/relaunch restoration, plus simulated journal recovery.
- Standalone `.htm` import, embedded CSS source, an absent image, disabled JavaScript and network loads, scrolling, bookmark creation, text zoom, and selecting dark/system. Dark background pixels were checked on the emulator. Tests do not prove font rendering, system-theme adaptation under both OS settings, text copy or independently authored HTML.
- Unit checks exercise sanitation, allowed paths and dark CSS. ZIP traversal validation has existing tests; no claim is made that these tests exhaust WebView attack surfaces.

Targeted [audio](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47539469106), [existing audio](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47539469147), [API 33 audio](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47539469200), [PDF](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47539469098) and [document](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47539469195) workflows passed on that head.

## Not complete / remaining work

- Linked sibling assets for standalone imports require a safe directory-import flow. ZIP relative CSS/images are tested; fonts and nested cross-document links are not verified. Multi-document internal navigation is not implemented, and bookmarks cannot identify a different page.
- Verify force-stop restoration for standalone HTML, real-world fonts, malformed HTML, relative link traversal, copy/selection, theme effects on both formats and OS themes, missing assets, and a broader malicious corpus. No physical-device evidence.
- The [broad foundation run 47539469199](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47539469199) **failed** the `RealEpubJourneyTest` saved-location assertion. Its build job passed; whether this failure relates to HTML is unknown. A manual workflow-dispatch rerun was refused with HTTP 403, so this is not a successful broad regression.
- User-requested Archive/Trash/restore are not present in this branch. Overall Assignment 12 is **partial**, not a completed HTML-reader acceptance.
