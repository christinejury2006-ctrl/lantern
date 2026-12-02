# Final format readiness (no untested format is called "supported")
| Format | Engine (proposed) | Licence | Validation still required | Status |
|---|---|---|---|---|
| EPUB | Readium Kotlin / Foliate upstream | BSD-3 / MIT | ANDROID_READER_TEST_PROTOCOL (both) | Experimental |
| PDF | PdfRenderer (+ text layer TBD) | platform | render corpus + search decision | Experimental |
| MOBI | Foliate mobi.js | MIT | MOBI6 corpus on device | Experimental |
| AZW3 | Foliate mobi.js (KF8) | MIT | KF8 corpus; DRM files excluded | Experimental |
| HTML | sanitised WebView | platform | sanitiser fixtures | Experimental |
| DOCX | converter TBD (Pandoc external-GPL / POI Apache-2.0) | mixed | converter choice + heading/table/image/link fixtures | Blocked |
| TXT | native + encoding detection | — | encoding fixtures | Ready (design) |
| Audiobooks | Media3 service (separate stack) | Apache-2.0 | playback/chapter/sleep-timer spike | Experimental (design) |
Originals preserved for every format; conversions are derived editions only.
