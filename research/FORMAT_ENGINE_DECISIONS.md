# Format engine decisions (each format judged separately; originals never converted destructively)

| Format | Engine | Licence | Decision |
|---|---|---|---|
| EPUB | Foliate-js upstream (web) **vs** Readium Kotlin (native) — comparison gate pending Android run | MIT / BSD-3 | Decide after FOLIATE_ANDROID_POC unblocks; Readium is PR #7 audit's candidate (toolchain: needs Kotlin 1.9.24+/Gradle 8.6+ combo). No default until both open the same corpus |
| PDF | Android `PdfRenderer` (platform) | platform | Adopt for rendering; accept limits (no search/selection/annotations in the bare API — those need a text layer Crimson must add or defer) |
| MOBI/AZW3 | Foliate `mobi.js` (KF8) | MIT | Reading-copy path only; legacy MOBI6 quirks expected; corpus-test. Readium does not cover MOBI |
| HTML | Foliate/webview rendering of sanitised HTML | MIT/platform | Adopt with script-stripping sanitiser |
| DOCX | Convert to EPUB reading copy (Pandoc-class pipeline: headings→TOC, tables, images, links preserved; test on structured docs) | tool-dependent (Pandoc GPL — use as external/server-side step or reimplement subset) | Original DOCX retained as Plane-A file; converted EPUB linked as edition of same logical book; conversion marked with provenance |
| TXT | Native plain renderer / wrap to HTML | — | Adopt (trivial) |
| Audiobooks (m4b/mp3/m4a/flac/opus) | **Separate architecture:** Media3/ExoPlayer foreground service, chapter metadata from container, per-file position in state store, sleep timer, speed control | Media3 Apache-2.0 | Independent of the ebook reader; shares only library/state planes |

Non-destructive rule (all formats): Plane-A originals are immutable; conversions are derived editions with `derivedFrom: sha256` provenance, deletable without touching the original.
