# Crimson offline format capability registry

This is a capability/verification summary, not a guarantee that every document of a format will open. HTML/HTM, DOCX, TXT and AZW3/KF8 are not supported Crimson formats. The user-approved product scope is PDF, EPUB, legacy MOBI, audiobooks and comics. Comics require a dedicated CBZ/CBR image-page reader, which is not yet implemented. Originals are kept in Crimson private storage through the existing verified import path.

| Format | Current capability | Evidence and limitations |
| --- | --- | --- |
| EPUB | Readium-based offline reader, navigation and saved locators | Existing reader journeys; passage restoration and diverse EPUB compatibility remain under investigation. |
| PDF | Android PdfRenderer, page navigation, bookmarks, progress, button zoom/pan | API 29 journeys and an independently published sample; zoom uses a bounded raster, can be soft and is not persisted. |
| MOBI (KF7 legacy) | Bounded offline subset: BOOKMOBI versions 1–7, uncompressed/PalmDOC compression, UTF-8/Windows-1252, text, HTML headings and runs, limited raster images, title/EXTH author, heading navigation, bookmarks and paragraph-level progress | One independently authored legacy CP1252 sample tested on API 29. Other books and codecs are not generally verified. HUFF/CDIC, dictionaries, advanced MOBI markup, filepos links and layout are not fully supported; parser is not a complete format engine. |
| Audiobooks | Media3 offline playback; single files and bounded ZIPs of ordered audio tracks; ID3 CHAP, MP4 Nero chpl and FLAC Vorbis-comment chapter navigation with track fallback | API 29 offline emulator played generated MP3 (libmp3lame), M4A/M4B and raw ADTS AAC, FLAC, OGG Vorbis and WAV. Generated MP3 ID3 CHAP, M4B Nero chpl and FLAC Vorbis-comment navigation/sleep passed; QuickTime chapter tracks, other chapter formats and broad codec/device coverage remain unverified. See `assignment-11.md`. |

The remaining MOBI reader uses its own paragraph/anchor model and does not depend on the retired DOCX reader. Comic import and reader acceptance are still outstanding. There is no current general book-deletion UI. See `known-issues.md` and `assignment-09.md` for details.
