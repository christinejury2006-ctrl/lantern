# Crimson offline format capability registry

This is a capability/verification summary, not a guarantee that every document of a format will open. Originals are kept in Crimson private storage through the existing verified import path.

| Format | Current capability | Evidence and limitations |
| --- | --- | --- |
| EPUB | Readium-based offline reader, navigation and saved locators | Existing reader journeys; passage restoration and diverse EPUB compatibility remain under investigation. |
| PDF | Android PdfRenderer, page navigation, bookmarks, progress, button zoom/pan | API 29 journeys and an independently published sample; zoom uses a bounded raster, can be soft and is not persisted. |
| HTML | Single-file reader; ZIP bundles with relative local resources | Generated CSS/PNG bundle tested offline. Fonts, independent bundles and broad compatibility not yet proven. Network/scripts blocked. |
| TXT | Local text reader | Encoding-aware reader present; broad physical-device and encoding coverage not established here. |
| DOCX | Offline structured reader: headings, paragraphs, direct bold/italic/underline, explicit sizes and alignment, basic lists, simple table rows/cells, embedded raster images, confirmed external hyperlinks, headings navigation, bookmarks and per-book progress | Generated API 29 fixture and JVM structure tests. No independently authored DOCX or real-device verification this increment. Full Word fidelity, merged/nested table layout, headers/footers, styles inheritance, drawings, text boxes, footnotes, tracked changes, page layout and complex numbering unsupported or incomplete. Display warns about omitted complex content. |
| MOBI (KF7 legacy) | Bounded offline subset: BOOKMOBI versions 1–7, uncompressed/PalmDOC compression, UTF-8/Windows-1252, text, HTML headings and runs, limited raster images, title/EXTH author, heading navigation, bookmarks and paragraph-level progress | One independently authored legacy CP1252 sample tested on API 29. Other books and codecs are not generally verified. HUFF/CDIC, dictionaries, advanced MOBI markup, filepos links and layout are not fully supported; parser is not a complete format engine. |
| AZW3 / KF8 | Unsupported | Clearly rejected. No DRM circumvention; encrypted files rejected. |
| Audiobooks | Media3 offline playback; single files and bounded ZIPs of ordered audio tracks; ID3 CHAP, MP4 Nero chpl and FLAC Vorbis-comment chapter navigation with track fallback | API 29 offline emulator played generated MP3 (libmp3lame), M4A/M4B and raw ADTS AAC, FLAC, OGG Vorbis and WAV. Generated MP3 ID3 CHAP, M4B Nero chpl and FLAC Vorbis-comment navigation/sleep passed; QuickTime chapter tracks, other chapter formats and broad codec/device coverage remain unverified. See `assignment-11.md`. |

No Android schema migration was needed for the DOCX/MOBI increment; existing paragraph position integers, revisioning, bookmark records, series and collections are reused. There is no current general book-deletion UI. See `known-issues.md` and `assignment-09.md` for details.
