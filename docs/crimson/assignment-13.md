# Assignment 13: Reader and media completion — in progress

## First DOCX increment

The existing Crimson DOCX reader already used bounded local ZIP/XML parsing, paragraph-based progress and bookmarks, basic inline formatting, tables, embedded images, headings and confirmed external links. This increment adds `w:hyperlink` internal anchor navigation to `w:bookmarkStart` targets, including targets in table paragraphs. Missing targets show an error rather than opening an external application. Duplicate anchor names resolve to the first occurrence; reading position remains paragraph-based. This is not complete Word fidelity: floating image positioning, complex tables and styles, exact pagination, fields and many other constructs remain unsupported or approximate.

Lore inspection: `app/src/main/java/com/lantern/library/data/Models.kt` defines text, EPUB and PDF formats; searches of Lore's `app/src/main` for DOCX/MOBI readers did not identify an applicable DOCX renderer. No Lore code was copied or modified; Crimson's existing parser and reader were extended.

Changed files: `crimson/app/src/main/java/com/crimsonlibrary/app/DocxDocument.kt`, `DocxReader.kt`, `crimson/app/src/test/java/com/crimsonlibrary/app/DocxDocumentTest.kt`, and `crimson/app/src/androidTest/java/com/crimsonlibrary/app/DocxJourneyTest.kt`. Parser tests exercise internal anchors and duplicate names; the offline generated-document journey exercises navigating an internal link before checking tables, images, bookmarks and position restoration.

At code commit `af2a556180012c0895a292598246be4a0e03b6c5`, [document reader workflow 47566807970](https://github.com/christinejury2006-ctrl/lantern/actions/runs/47566807970) passed JVM tests, APK builds and API 29 offline DOCX and independent legacy MOBI journeys. Emulator results do not establish physical-device behavior. Other workflows at this head were still running when this milestone was recorded; consult their published run results before making claims.

## Still incomplete

Assignment 12 remains open: see [assignment-12.md](assignment-12.md) for the distinction between single-file HTML and private folder/ZIP bundles, verification and remaining security/recovery work. The intermittent EPUB saved-location failure remains unreproduced and unfixed; passing repeated runs do not establish a root cause. DOCX, MOBI/AZW3, audiobook, unified reader and broad accessibility, persistence, security and physical-device coverage are not complete. No DRM circumvention is implemented. PR #7 remains draft; PR #9 and Lore are outside this work.
