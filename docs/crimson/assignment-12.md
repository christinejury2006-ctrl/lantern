# Assignment 12: HTML reader — incomplete

## Source status at `f5c3fb35b26e65dfdae47f639a27ef653ffb6241`

- A single HTML/HTM file imported through the ordinary file picker is handled by `HtmlReader.kt`. It isolates the file, does **not** import sibling files, blocks navigation to other documents, and saves a single scroll offset. This path has not gained page-aware checkpoints. It strips active elements and `base`; a device viewport was added to make text readable and selectable.
- The separate explicit SAF folder-import path (`HtmlFolderImporter.kt` and `MainActivity.kt`) copies a selected tree into a verified private ZIP for the **bundle** reader. It retains the originals and requires known positive sizes. The retained ZIP is authoritative; extracted caches are disposable. ZIP/folder limits are 64 MiB archive, 128 MiB extracted, 16 MiB per file and 1,024 entries.
- `HtmlBundleReader.kt` permits relative navigation to HTML/HTM files within that extracted book, not external documents. It records a book-relative `html:` locator with the pixel offset and assigns locators to bookmarks using existing database columns. `f5c3fb3` addresses a cross-page bookmark navigation race discovered by the new test. This behavior is **not** implemented in the single-file reader.
- Shared HTML controls provide zoom, bookmarks and light/dark/system preferences. Bundle resources are scoped to the extracted book; scripts and network access are blocked. These defenses and tests are not a proof of complete WebView security. No database migration or Archive/Trash work was introduced.

## Published verification

At `f5c3fb3`, GitHub reports the following completed runs:

- [HTML 47561885742](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561885742): **passed** API 29 workflow, including generated folder/ZIP fixtures, nested navigation and bookmarks, force-stop restoration, security checks and standalone native selection/copy test. The fixture local font response is tested; this does not establish correct font rendering on real devices or all font formats.
- [Foundation 47561885513](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561885513): **passed** build and instrumentation jobs.
- [Real EPUB 47561885456](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561885456): **passed** eight offline saved-location iterations.
- [PDF 47561885760](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561885760), [documents 47561885457](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561885457), [audio 47561885711](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561885711), [audio expansion 47561885743](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561885743), and [Android 13 audio 47561885734](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561885734): **passed**.
- The separate root-app [debug build 47561885512](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561885512) **failed** compiling Lore `RestoreWork.kt` (missing `ListenableFuture`); this is not the Crimson foundation build. The separate [startup smoke 47561881867](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561881867) **failed** at APK build and subsequent alive checks. Lore was not modified.

Earlier [HTML 47558424785](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47558424785) and [foundation 47558424817](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47558424817) passed at `5b97928`. The later [HTML 47561257369](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561257369) failed cross-page bookmark restoration at `7d02209`, preceding the attempted `f5c3fb3` fix and passing focused run above.

## Outstanding and limitations

- The earlier [foundation 47539469199](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47539469199) **failed** the real EPUB saved-location assertion. Subsequent repeated tests passed, including [47557681518](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47557681518), [47559414683](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47559414683), [47560368228](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47560368228), [47561257323](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47561257323) and the latest run above. The failure has not been reproduced or its underlying cause established or fixed; no assertion was weakened. Code inspection suggests visible-text capture and asynchronous locator changes are areas to investigate, not a proven cause.
- Verify additional theme and font persistence, broader malicious/malformed inputs and relevant standalone force-stop and independent real-world cases. Import recovery is simulated rather than proven by killing the process during import; double-reading cannot prove an uncooperative provider supplied complete or stable originals.
- No physical-device testing has been performed. Archive/Trash are outside this branch and were not implemented or tested. Assignment 12 remains incomplete.
