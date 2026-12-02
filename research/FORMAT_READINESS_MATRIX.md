# Format readiness matrix
Status: Ready = engine+metadata path clear · Experimental = plausible, unproven · Blocked = no verified path. Nothing here is Android-verified.

| Format | Engine | Original preserved | Metadata | Offline | Limitations | Licence | Status |
|---|---|---|---|---|---|---|---|
| EPUB | Foliate upstream (WebView) vs Readium Kotlin — gate pending | Yes | OPF parse | Yes | WebView run unverified; Readium toolchain upgrade | MIT / BSD-3 | Experimental |
| PDF | Android PdfRenderer | Yes | Info dict/XMP partial | Yes | No text layer (search/selection) in bare API | platform | Experimental |
| MOBI | Foliate mobi.js | Yes | EXTH | Yes | MOBI6 quirks; **EPUB success proves nothing here** | MIT | Experimental |
| AZW3/KF8 | Foliate mobi.js KF8 | Yes | EXTH | Yes | DRM'd AZW3 excluded (never strip) | MIT | Experimental |
| HTML | Sanitised WebView | Yes | <title>/meta | Yes | Script stripping may break layout | platform | Experimental |
| DOCX | Convert→EPUB reading copy (headings/tables/images/links must survive; structure tests owed) | Yes — original retained, copy linked `derivedFrom` | core.xml | Yes | Converter fidelity unproven; Pandoc is GPL (external step only) | mixed | Blocked pending converter choice |
| TXT | Native renderer | Yes | filename only | Yes | Encoding detection | — | Ready (design) |
| Audiobooks | **Separate Media3 foreground-service stack** (chapters, speed, sleep timer) — not the text reader | Yes | container tags (m4b chapters) | Yes | Background-playback rules; per-file positions | Apache-2.0 | Experimental (design only) |
